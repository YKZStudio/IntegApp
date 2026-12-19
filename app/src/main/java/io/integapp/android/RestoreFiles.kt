package io.integapp.android

import java.io.File

/** Per-installation transaction. All calls are serialized by IntegStore.
 * The undo directory exists only between the first possible mutation and commit.
 * After a process death replay is idempotent: a consumed old file is already restored.
 */
internal class RestoreFiles(private val directory: File) {
    private val staged = File(directory, ".restore-new")
    private val undo = File(directory, ".restore-undo")
    private val committed = File(directory, ".restore-done")
    private val names = listOf("storage.json", "grants.json")

    fun recover() {
        if (undo.exists()) {
            for (name in names) {
                val old = File(undo, name)
                val current = File(directory, name)
                if (old.exists()) check(old.renameTo(current))
                if (File(undo, "$name.absent").exists() && current.exists()) check(current.delete())
            }
            check(undo.deleteRecursively())
        }
        if (staged.exists()) check(staged.deleteRecursively())
        if (committed.exists()) check(committed.deleteRecursively())
    }

    fun replace(includeGrants: Boolean, prepare: (File) -> Unit) {
        recover()
        check(staged.mkdir())
        try {
            prepare(staged)
            check(undo.mkdir())
            for (name in if (includeGrants) names else names.take(1)) {
                val current = File(directory, name)
                if (current.exists()) {
                    check(current.isFile && current.renameTo(File(undo, name)))
                } else {
                    check(File(undo, "$name.absent").createNewFile())
                }
                check(File(staged, name).renameTo(current))
            }
            // A single directory rename is the commit point, not deletion of individual backups.
            check(undo.renameTo(committed))
        } catch (failure: Exception) {
            try {
                recover()
            } catch (rollback: Exception) {
                throw PackageError(message(R.string.backup_rollback_error, directory.name)).apply {
                    addSuppressed(failure)
                    addSuppressed(rollback)
                }
            }
            throw failure
        }
        // Cleanup may be retried on restart, but a committed restore must count as successful.
        committed.deleteRecursively()
        staged.deleteRecursively()
    }
}

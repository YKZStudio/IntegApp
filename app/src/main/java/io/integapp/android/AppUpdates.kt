package io.integapp.android

import org.json.JSONObject
import java.io.File
import java.util.UUID

private val versionPart = Regex("[0-9]+|[^0-9.]+")

/** Dotted versions, optional v prefix, prerelease and build metadata. Compare digit runs
 * without integer overflow; older free-form version labels still sort naturally. */
internal fun compareAppVersions(candidate: String, installed: String): Int {
    fun version(label: String) = label.lowercase().removePrefix("v").substringBefore('+')
    fun parts(value: String) = versionPart.findAll(value).map { it.value }.toList()
    fun compare(a: List<String>, b: List<String>, prerelease: Boolean): Int {
        for (index in 0 until maxOf(a.size, b.size)) {
            if (prerelease && (index >= a.size || index >= b.size)) return a.size.compareTo(b.size)
            val x = a.getOrNull(index) ?: "0"
            val y = b.getOrNull(index) ?: "0"
            val nx = x[0] in '0'..'9'
            val ny = y[0] in '0'..'9'
            val order = when {
                nx && ny -> {
                    val left = x.trimStart('0')
                    val right = y.trimStart('0')
                    if (left.length == right.length) left.compareTo(right) else left.length.compareTo(right.length)
                }
                nx != ny -> if (nx) -1 else 1
                else -> x.compareTo(y)
            }
            if (order != 0) return order
        }
        return 0
    }
    val a = version(candidate)
    val b = version(installed)
    val core = compare(parts(a.substringBefore('-')), parts(b.substringBefore('-')), false)
    if (core != 0) return core
    if ('-' !in a || '-' !in b) return ('-' in b).compareTo('-' in a)
    return compare(parts(a.substringAfter('-')), parts(b.substringAfter('-')), true)
}

internal data class InstallConsent(
    val grants: Set<Capability> = emptySet(),
    val allowDowngrade: Boolean = false,
    val trustReplacement: Boolean = false
)

internal data class AppUpdate(
    val previous: MiniApp,
    val order: Int,
    val retained: Set<Capability>,
    val migrations: List<Migration>
)

internal data class Migration(
    val from: Int, val to: Int, val rename: Map<String, String>, val defaults: Map<String, String>
)

private fun migrationCheck(ok: Boolean) {
    if (!ok) throw PackageError(message(R.string.error_data_migration))
}

internal fun JSONObject.dataVersion(): Int {
    if (!has("dataVersion")) return 1
    val version = opt("dataVersion") as? Int ?: 0
    migrationCheck(version in 1..10000)
    return version
}

internal fun readMigrations(manifest: JSONObject): List<Migration> {
    if (!manifest.has("migrations")) return emptyList()
    val array = manifest.optJSONArray("migrations") ?: throw PackageError(message(R.string.error_data_migration))
    migrationCheck(array.length() <= 64)
    val seen = mutableSetOf<Pair<Int, Int>>()
    return List(array.length()) { i ->
        val item = array.optJSONObject(i) ?: throw PackageError(message(R.string.error_data_migration))
        val from = item.opt("from") as? Int ?: 0
        val to = item.opt("to") as? Int ?: 0
        migrationCheck(from in 1..10000 && to in 1..10000 && kotlin.math.abs(to - from) == 1 && seen.add(from to to))
        migrationCheck(item.keys().asSequence().all { it in setOf("from", "to", "rename", "defaults") })
        fun entries(name: String): Map<String, String> {
            if (!item.has(name)) return emptyMap()
            val map = item.optJSONObject(name) ?: throw PackageError(message(R.string.error_data_migration))
            migrationCheck(map.length() <= STORAGE_ENTRIES)
            return map.keys().asSequence().associateWith { key ->
                val value = map.opt(key) as? String ?: throw PackageError(message(R.string.error_data_migration))
                migrationCheck(key.isNotBlank() && key.length <= STORAGE_KEY_LIMIT && value.length <= STORAGE_VALUE_LIMIT)
                if (name == "rename") migrationCheck(value.isNotBlank() && value.length <= STORAGE_KEY_LIMIT)
                value
            }
        }
        val rename = entries("rename")
        migrationCheck(rename.values.toSet().size == rename.size)
        Migration(from, to, rename, entries("defaults"))
    }
}

internal fun InstallPlan.updating(previous: MiniApp, granted: Set<Capability>, options: JSONObject?): InstallPlan {
    if (previous.signer != null && previous.signer != app.signer) throw PackageError(message(R.string.error_author_changed))
    val down = app.dataVersion < previous.dataVersion
    // A downgrade target may predate this schema. Its successor can ship the reverse path.
    val available = if (down) migrations + readMigrations(readManifest(previous.assets)) else migrations
    val path = mutableListOf<Migration>()
    var current = previous.dataVersion
    while (current != app.dataVersion) {
        val next = current + if (down) -1 else 1
        path += available.firstOrNull { it.from == current && it.to == next }
            ?: throw PackageError(message(R.string.error_data_migration))
        current = next
    }
    return copy(
        options = this.options.map { it.copy(enabledByDefault = options?.opt(it.id) as? Boolean ?: it.enabledByDefault) },
        update = AppUpdate(previous, compareAppVersions(app.version, previous.version), granted.intersect(app.permissions), path)
    )
}

internal fun migrateData(data: JSONObject, path: List<Migration>): JSONObject {
    // Work on a private snapshot. Renames are simultaneous (including swaps) and never
    // overwrite an unrelated value. Defaults are insert-only, even for empty strings.
    for (step in path) {
        val changes = step.rename.filterKeys { data.has(it) }
        migrationCheck(changes.values.none { data.has(it) && it !in changes })
        val saved = changes.keys.associateWith { data.remove(it) }
        changes.forEach { (old, new) -> data.put(new, saved.getValue(old)) }
        step.defaults.forEach { (key, value) -> if (!data.has(key)) data.put(key, value) }
        migrationCheck(data.length() <= STORAGE_ENTRIES)
    }
    return data
}

/** Everything lives on one filesystem. While .rollback-ID exists, the old tree wins,
 * even if the process died after promoting the candidate but before its read-back. */
internal class UpdateFiles(private val live: File) {
    private val root = checkNotNull(live.parentFile)
    private val undo = File(root, ".rollback-${live.name}")
    private fun trash() = File(root, ".removed-${UUID.randomUUID()}")

    fun recover() {
        if (!undo.exists()) return
        val rejected = trash()
        if (live.exists()) check(live.renameTo(rejected))
        check(undo.renameTo(live))
        rejected.deleteRecursively()
    }

    fun <T> replace(staged: File, verify: () -> T): T {
        check(!undo.exists() && live.renameTo(undo))
        val retired = trash()
        val result = try {
            check(staged.renameTo(live))
            val verified = verify()
            check(undo.renameTo(retired)) // atomic commit; deletion is just cleanup
            verified
        } catch (failure: Exception) {
            try {
                recover()
            } catch (rollback: Exception) {
                throw PackageError(message(R.string.error_update_recovery)).apply {
                    addSuppressed(failure)
                    addSuppressed(rollback)
                }
            }
            throw failure
        }
        retired.deleteRecursively()
        return result
    }
}

package io.integapp.android

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

internal class BackupRegressionTest : BackupStoreFixture() {
    @Test fun existingGrantWriteFailureKeepsPreviousData() = withFiles(failOpen = "grants.json") {
        val target = installed()
        val failure = assertThrows(IOException::class.java) { plan(target).applySelection() }
        assertEquals("write failed: grants.json", failure.message)
        assertTrue(store.grants(target).isEmpty())
        assertEquals(listOf(id), target.directory.parentFile!!.list()!!.toList())
        assertEquals("An interrupted app must keep its previous data", "before", store.storage(target, "get", "note", null))
    }

    @Test fun failedGrantReadbackKeepsPreviousDataEvenForEmptySnapshot() = withFiles(dropWrite = "grants.json") {
        val target = installed()
        assertThrows(IllegalStateException::class.java) { plan(target, emptyMap()).applySelection() }
        assertTrue(store.grants(target).isEmpty())
        assertEquals("before", store.storage(target, "get", "note", null))
    }

    @Test fun lostInstallRecordMustNotPublishAnUnconfiguredApp() = withFiles(dropWrite = "install.json") {
        val preview = plan(license = "Terms")
        val failure = assertThrows(PackageError::class.java) {
            preview.applySelection(selection.copy(licenses = setOf(id)))
        }
        assertEquals(R.string.error_install_save, failure.text.id)
        assertTrue(store.all().isEmpty())
        assertTrue(File(temp.root, "miniapps").list()!!.isEmpty())
    }

    private fun export(validate: (MiniApp) -> InstallPlan = ::readInstallPlan): ByteArray {
        val out = ByteArrayOutputStream()
        val full = FullBackup(emptyList(), store::grants, store::installedOptions, validate)
        writeBackup(out, store.backupApps(), emptyList(), full, store::storageSnapshot)
        return out.toByteArray()
    }

    @Test fun fullInputSurvivesRejectedEditSaveReloadAndBothBackupRoundTrips() = withFiles {
        val app = installed()
        val original = "a".repeat(8191) + "尾"
        val before = TextFieldValue(original)
        val attempted = TextFieldValue("B$original", TextRange(1))
        val edit = inputEdit(before, attempted)
        assertTrue(edit.rejected)
        store.storage(app, "set", "note", edit.value.text)
        assertEquals(original, store.storage(app, "get", "note", null))
        val ordinary = ByteArrayOutputStream()
        writeBackup(ordinary, store.backupApps(), emptyList(), snapshot = store::storageSnapshot)
        for (bytes in listOf(ordinary.toByteArray(), export())) {
            val backup = readBackup(bytes.inputStream(), temp.newFolder(), store::newStaging) {
                readInstallPlan(app.copy(directory = it))
            }
            try {
                val saved = backup.apps.single()
                assertEquals(original, saved.values["note"])
                store.storage(app, "set", "note", "changed")
                val restore = RestorePlan(backup, mapOf(id to app))
                restore.restore(store, saved, selection.copy(grants = emptySet()))
                assertEquals(original, store.storage(app, "get", "note", null))
            } finally {
                backup.discard()
            }
        }
    }

    @Test fun fullExportValidatesAssetsWithoutRewritingTheInstalledInstance() = withFiles {
        val app = installed()
        var inspected: MiniApp? = null
        val failure = assertThrows(PackageError::class.java) {
            export { installed ->
                inspected = installed
                throw PackageError(message(R.string.error_layout_missing_script))
            }
        }
        assertEquals(app, inspected)
        assertEquals(message(R.string.backup_damaged, id), failure.text)
        assertEquals(app, store.all().single())
        assertEquals("before", store.storage(app, "get", "note", null))
    }

    @Test fun emptyLegacyAppDoesNotBlockNativeFullBackup() = withFiles {
        installed()
        installLegacy()
        assertEquals(setOf(1, 2), store.all().map { it.format }.toSet())
        val cache = temp.newFolder("cache")
        val backup = readBackup(export().inputStream(), cache, store::newStaging) { dir ->
            readInstallPlan(store.all().single { it.isNative }.copy(directory = dir))
        }
        try {
            assertEquals(mapOf("note" to "before"), backup.apps.single { it.id == id }.values)
        } finally {
            backup.discard()
        }
    }

    @Test fun fullBackupRetainsLegacyDataWithoutInstallingOrPreselectingIt() = withFiles {
        val native = installed()
        installLegacy()
        val old = store.all().single { !it.isNative }
        store.storage(old, "set", "k", "旧内容")
        val backup = readBackup(export().inputStream(), temp.newFolder(), store::newStaging) {
            readInstallPlan(native.copy(directory = it))
        }
        try {
            val saved = backup.apps.single { it.id == old.id }
            assertTrue(saved.legacyDataOnly)
            assertNull(saved.bundle)
            val restore = RestorePlan(backup, store.all().associateBy { it.id })
            assertTrue(restore.defaults.isEmpty())
            assertFalse(old.id in restore.grantTargets)
            store.storage(old, "set", "k", "modified")
            restore.restore(store, saved, selection.copy(apps = setOf(old.id), grants = emptySet()))
            assertEquals("旧内容", store.storage(old, "get", "k", null))
        } finally {
            backup.discard()
        }
    }

    @Test fun brokenManifestIsNotSilentlyOmittedFromBackup() = withFiles {
        val app = installed()
        check(File(app.assets, "manifest.json").delete())
        assertTrue(store.all().isEmpty())
        val error = assertThrows(PackageError::class.java) { export() }
        assertEquals(message(R.string.backup_damaged, id), error.text)
    }

    @Test fun crashBeforeCommitRestoresOldDataAndRemovesNewGrantsOnNextOpen() = withFiles {
        val app = installed()
        val undo = File(app.directory, ".restore-undo").apply { mkdir() }
        val data = File(app.directory, "storage.json")
        check(data.renameTo(File(undo, data.name)))
        data.writeText("{}")
        check(File(undo, "grants.json.absent").createNewFile())
        File(app.directory, "grants.json").writeText("""{"values":["camera"]}""")
        assertFalse(store.isCurrent(app))
        repeat(2) {
            assertEquals(app, store.all().single())
            assertEquals("before", store.storage(app, "get", "note", null))
            assertTrue(store.grants(app).isEmpty())
            assertFalse(undo.exists())
        }
    }

    @Test fun crashAfterCommitDoesNotRevertRestoredFiles() = withFiles {
        val app = installed()
        val done = File(app.directory, ".restore-done").apply { mkdir() }
        File(done, "storage.json").writeText("{}")
        check(File(app.directory, ".restore-new").mkdir())
        assertEquals(app, store.all().single())
        assertEquals("before", store.storage(app, "get", "note", null))
        assertFalse(done.exists())
        assertFalse(File(app.directory, ".restore-new").exists())
    }

    @Test fun failedSecondRenameRollsBackBothLiveFiles() = withFiles {
        val app = installed()
        store.setGrant(app, Capability.Camera, true)
        assertThrows(IllegalStateException::class.java) {
            RestoreFiles(app.directory).replace(includeGrants = true) { staged ->
                File(staged, "storage.json").writeText("{}")
                // No staged grants: the second rename fails after both originals have moved.
            }
        }
        assertEquals("before", store.storage(app, "get", "note", null))
        assertEquals(setOf(Capability.Camera), store.grants(app))
        assertTrue(app.directory.list()!!.none { it.startsWith(".restore-") })
    }

    @Test fun missingEntryMustNotProduceAnUnrestorableFullBackup() = withFiles {
        val app = installed()
        check(File(app.assets, app.entry).delete())
        assertEquals(app, store.all().single())
        val failure = assertThrows(PackageError::class.java) { export() }
        assertEquals(message(R.string.backup_damaged, id), failure.text)
    }
}

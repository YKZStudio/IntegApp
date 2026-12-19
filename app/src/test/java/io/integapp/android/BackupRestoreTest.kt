package io.integapp.android

import android.content.Context
import android.util.AtomicFile
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito.*
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

/** Exercise the real restore and installation code. Substitute only Android's file APIs on the JVM. */
internal abstract class BackupStoreFixture {
    @get:Rule val temp = TemporaryFolder()
    protected val id = "test.note"
    protected val selection = RestoreSelection(setOf(id), setOf(id), emptySet(), catalog = false, modules = false)
    private val oldData = mapOf("note" to "before")
    private val newData = mapOf("note" to "after")
    protected val store by lazy {
        val context = mock(Context::class.java)
        doReturn(temp.root).`when`(context).filesDir
        // Avoid the process-wide singleton: each test needs its own installation root.
        IntegStore::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }
            .newInstance(context)
    }

    // Simulate startWrite throwing or finishWrite silently failing to replace a file. The latter
    // is why restoreData and replaceGrants read back the saved data on Android.
    protected fun withFiles(failOpen: String? = null, dropWrite: String? = null, test: () -> Unit) {
        mockConstruction(AtomicFile::class.java) { atomic, call ->
            val file = call.arguments().first() as File
            val pending = File(file.parentFile, file.name + ".new")
            doAnswer { file.inputStream() }.`when`(atomic).openRead()
            doAnswer {
                if (file.name == failOpen) throw IOException("write failed: $failOpen")
                pending.outputStream()
            }.`when`(atomic).startWrite()
            doAnswer {
                it.getArgument<FileOutputStream>(0).close()
                if (file.name == dropWrite) check(pending.delete()) else check(pending.renameTo(file))
                null
            }.`when`(atomic).finishWrite(any())
        }.use { test() }
    }

    private fun app(dir: File): MiniApp {
        val instance = UUID.randomUUID().toString()
        val app = MiniApp(2, id, "Note", "1", "", "layout.json", setOf(Capability.Camera), dir, instance, null)
        check(app.assets.mkdirs())
        File(dir, "instance").writeText(instance)
        File(app.assets, "manifest.json").writeText("""{"format":2,"id":"$id","name":"Note","version":"1",
            "entry":"layout.json","permissions":["camera"],"options":[{"id":"extra","label":"Extra"}]}""")
        File(app.assets, app.entry).writeText("""{"widgets":[]}""")
        return app
    }

    protected fun installed(): MiniApp = app(File(temp.root, "miniapps/$id")).also {
        File(it.directory, "storage.json").writeText(JSONObject(oldData).toString())
    }

    protected fun installLegacy() {
        val dir = File(temp.root, "miniapps/test.legacy")
        check(File(dir, "files").mkdirs())
        File(dir, "instance").writeText(UUID.randomUUID().toString())
        File(dir, "files/manifest.json").writeText("""{"format":1,"id":"test.legacy","name":"Old",
            "version":"1","entry":"index.html"}""")
        File(dir, "files/index.html").writeText("Legacy")
    }

    protected fun plan(existing: MiniApp? = null, data: Map<String, String> = newData, license: String? = null): RestorePlan {
        val staged = app(store.newStaging())
        val bundle = SavedPackage(readInstallPlan(staged).copy(license = license), setOf("extra"), staged.permissions)
        val backup = DataBackup(listOf(AppBackup(id, "1", data, bundle)), emptyList())
        return RestorePlan(backup, listOfNotNull(existing).associateBy { it.id })
    }

    protected fun RestorePlan.applySelection(chosen: RestoreSelection = selection) {
        try {
            restore(store, backup.apps.single(), chosen)
        } finally {
            backup.discard()
        }
    }
}

internal class BackupRestoreTest : BackupStoreFixture() {
    @Test fun mixedFormatDataOnlyBackupIncludesLegacyDataWithoutPackagingApps() = withFiles {
        installed()
        installLegacy()
        val apps = store.all()
        val legacy = apps.single { !it.isNative }
        store.storage(legacy, "set", "key", "旧数据")
        val out = java.io.ByteArrayOutputStream()
        assertEquals(2, writeBackup(out, apps, emptyList(), snapshot = store::storageSnapshot))
        val backup = readBackup(out.toByteArray().inputStream(), temp.root)
        assertEquals(mapOf(id to mapOf("note" to "before"), legacy.id to mapOf("key" to "旧数据")),
            backup.apps.associate { it.id to it.values })
        assertTrue(backup.apps.all { it.bundle == null })
    }

    @Test fun existingAppAcceptsExplicitGrantAndKeepsItsInstallationOptions() = withFiles {
        val target = installed()
        plan(target).applySelection()
        assertEquals("after", store.storage(target, "get", "note", null))
        assertEquals(target.permissions, store.grants(target))
        assertTrue(store.installedOptions(target).isEmpty())
        assertEquals(target, store.all().single())
    }

    @Test fun emptySnapshotClearsOnlyDataOnExistingInstallation() = withFiles {
        val target = installed()
        store.setGrant(target, Capability.Camera, true)
        plan(target, emptyMap()).applySelection(selection.copy(grants = emptySet()))
        assertEquals(0, store.storageSnapshot(target).length())
        assertEquals(target.permissions, store.grants(target))
        assertEquals(emptySet<String>(), store.installedOptions(target))
        assertEquals(target, store.all().single())
    }

    @Test fun unselectedAppOrIneligibleGrantCannotOverwriteData() = withFiles {
        val target = installed()
        assertThrows(IllegalStateException::class.java) {
            plan(target).applySelection(selection.copy(apps = emptySet()))
        }
        File(target.assets, target.entry).appendText("\n")
        assertThrows(IllegalStateException::class.java) { plan(target).applySelection() }
        assertEquals("before", store.storage(target, "get", "note", null))
        assertTrue(store.grants(target).isEmpty())
    }

    @Test fun reinstallBetweenPreviewAndConfirmationKeepsReplacementData() = withFiles {
        val target = installed()
        val preview = plan(target)
        store.uninstall(target)
        val replacement = installed()
        assertNotEquals(target.instance, replacement.instance)
        val failure = assertThrows(PackageError::class.java) { preview.applySelection() }
        assertEquals(R.string.error_app_removed, failure.text.id)
        assertEquals("before", store.storage(replacement, "get", "note", null))
        assertTrue(store.grants(replacement).isEmpty())
    }

    @Test fun installationAfterPreviewIsNotOverwrittenByStagedPackage() = withFiles {
        val preview = plan()
        val target = installed()
        val failure = assertThrows(PackageError::class.java) { preview.applySelection() }
        assertEquals(R.string.error_package_already_installed, failure.text.id)
        assertEquals("before", store.storage(target, "get", "note", null))
        assertTrue(store.grants(target).isEmpty())
        assertEquals(listOf(id), target.directory.parentFile!!.list()!!.toList())
    }

    @Test fun missingLicenseConsentAbortsBeforeInstallation() = withFiles {
        val preview = plan(license = "Terms")
        assertThrows(IllegalStateException::class.java) { preview.applySelection() }
        assertTrue(File(temp.root, "miniapps").list()!!.isEmpty())
    }

    @Test fun acceptedLicenseInstallsOfflineWithOptionsButNoImplicitGrants() = withFiles {
        plan(license = "Terms").applySelection(selection.copy(licenses = setOf(id), grants = emptySet()))
        val target = store.all().single()
        assertTrue(store.grants(target).isEmpty())
        assertEquals(setOf("extra"), store.installedOptions(target))
        assertEquals("after", store.storage(target, "get", "note", null))
        assertTrue(JSONObject(File(target.directory, "install.json").readText()).getBoolean("acceptedLicense"))
    }

    @Test fun silentlyLostDataWriteStopsBeforeChangingExistingGrants() = withFiles(dropWrite = "storage.json") {
        val target = installed()
        assertThrows(IllegalStateException::class.java) { plan(target).applySelection() }
        assertEquals("before", store.storage(target, "get", "note", null))
        assertTrue(store.grants(target).isEmpty())
    }

    @Test fun grantWriteFailureOnNewAppLeavesNoInstallationOrStaging() = withFiles(failOpen = "grants.json") {
        val failure = assertThrows(IOException::class.java) { plan().applySelection() }
        assertEquals("write failed: grants.json", failure.message)
        assertTrue(File(temp.root, "miniapps").list()!!.isEmpty())
    }

    @Test fun silentlyLostGrantOnNewAppDoesNotCommitStagedData() = withFiles(dropWrite = "grants.json") {
        assertThrows(IllegalStateException::class.java) { plan().applySelection() }
        assertTrue(File(temp.root, "miniapps").list()!!.isEmpty())
    }
}

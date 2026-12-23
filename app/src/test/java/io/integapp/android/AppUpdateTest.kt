package io.integapp.android

import java.io.File
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

internal class AppUpdateTest : BackupStoreFixture() {
    private val trust = InstallConsent(trustReplacement = true)

    private fun candidate(version: String = "2", schema: Int = 1, rules: String = "[]"): InstallPlan {
        val folder = store.newStaging()
        val revision = UUID.randomUUID().toString()
        File(folder, "instance").writeText(revision)
        val app = MiniApp(2, id, "Note", version, "", "layout.json", setOf(Capability.Camera, Capability.Https),
            folder, revision, null, dataVersion = schema)
        check(app.assets.mkdir())
        File(app.assets, "manifest.json").writeText("""{"format":2,"id":"$id","name":"Note","version":"$version",
            "entry":"layout.json","permissions":["camera","https"],"dataVersion":$schema,"migrations":$rules,
            "options":[{"id":"extra","label":"Extra"}]}""")
        File(app.assets, app.entry).writeText("""{"widgets":[]}""")
        return store.reviewReplacement(readInstallPlan(app))
    }

    @Test fun comparesDottedNumbersPrereleasesAndLegacyLabels() {
        assertTrue(compareAppVersions("1.10", "1.9.9") > 0)
        assertTrue(compareAppVersions("1.0-pre.2", "1.0-pre.10") < 0)
        assertTrue(compareAppVersions("1.0.0-beta", "1.0") < 0)
        assertTrue(compareAppVersions("v1.0", "1-rc.4") > 0)
        assertTrue(compareAppVersions("build10", "build9") > 0)
        assertEquals(0, compareAppVersions("v2.1+abc", "2.1.0"))
        assertTrue(compareAppVersions("9".repeat(32), "9".repeat(31)) > 0)
    }

    @Test fun updateKeepsShortcutOptionsCurrentDataAndOnlyStillValidGrants() = withFiles {
        val old = installed()
        File(old.directory, "install.json").writeText("""{"options":{"extra":true}}""")
        store.setGrant(old, Capability.Camera, true)
        val plan = candidate(schema = 2, rules = """[{"from":1,"to":2,"rename":{"note":"body"},
            "defaults":{"body":"unused","title":"Untitled"}},{"from":2,"to":1,"rename":{"body":"note"}}]""")
        assertEquals(setOf(Capability.Https), plan.addedPermissions)
        assertEquals(setOf(Capability.Camera), plan.update!!.retained)
        assertTrue(plan.options.single().enabledByDefault)
        assertFalse(plan.accepts(InstallConsent()))
        store.storage(old, "set", "note", "saved during review")
        val updated = store.finish(plan, setOf("extra"), false, trust) {}
        assertEquals(old.instance, updated.instance)
        assertNotEquals(old.revision, updated.revision)
        assertFalse(store.isCurrent(old))
        assertThrows(IllegalStateException::class.java) { store.storage(old, "set", "note", "stale") }
        assertEquals(updated, store.find(old.instance))
        assertEquals(setOf("extra"), store.installedOptions(updated))
        assertEquals(old.permissions, store.grants(updated))
        assertEquals("saved during review", store.storage(updated, "get", "body", null))
        assertEquals("Untitled", store.storage(updated, "get", "title", null))
        assertNull(store.storage(updated, "get", "note", null))
        val down = candidate(version = "1")
        assertTrue(down.downgrade)
        assertThrows(PackageError::class.java) { store.finish(down, emptySet(), false, trust) {} }
        val restored = store.finish(down, emptySet(), false, trust.copy(allowDowngrade = true)) {}
        assertEquals("saved during review", store.storage(restored, "get", "note", null))
        assertEquals("Untitled", store.storage(restored, "get", "title", null))
    }

    @Test fun sameVersionReinstallHonorsRevocationAndExplicitNewGrant() = withFiles {
        val old = installed()
        store.setGrant(old, Capability.Camera, true)
        val plan = candidate("1")
        assertEquals(0, plan.update!!.order)
        assertFalse(plan.accepts(trust.copy(grants = setOf(Capability.Camera))))
        store.setGrant(old, Capability.Camera, false)
        val next = store.finish(plan, emptySet(), false, trust.copy(grants = setOf(Capability.Https))) {}
        assertEquals(setOf(Capability.Https), store.grants(next))
        assertEquals("before", store.storage(next, "get", "note", null))
        assertFalse(store.isCurrent(old))
        val noCamera = plan.copy(app = plan.app.copy(permissions = emptySet())).updating(next, store.grants(next), null)
        assertTrue(noCamera.update!!.retained.isEmpty())
    }

    @Test fun staleReviewMissingMigrationOrRenameCollisionDoesNotAffectLiveApp() = withFiles {
        val old = installed()
        val stale = candidate()
        assertThrows(PackageError::class.java) { candidate(schema = 3, rules = """[{"from":1,"to":2}]""") }
        val collision = candidate(schema = 2, rules = """[{"from":1,"to":2,"rename":{"note":"body"}}]""")
        store.storage(old, "set", "body", "other")
        assertThrows(PackageError::class.java) { store.finish(collision, emptySet(), false, trust) {} }
        assertEquals("before", store.storage(old, "get", "note", null))
        val next = store.finish(candidate(), emptySet(), false, trust) {}
        assertThrows(PackageError::class.java) { store.finish(stale, emptySet(), false, trust) {} }
        assertEquals(next, store.all().single())
        assertEquals("other", store.storage(next, "get", "body", null))
    }

    @Test fun lostStagedWriteLeavesOriginalUntouched() = withFiles(dropWrite = "storage.json") {
        val old = installed()
        store.setGrant(old, Capability.Camera, true)
        assertThrows(IllegalStateException::class.java) { store.finish(candidate(), emptySet(), false, trust) {} }
        assertEquals(old, store.all().single())
        assertEquals("before", store.storage(old, "get", "note", null))
        assertEquals(old.permissions, store.grants(old))
    }

    @Test fun corruptPromotedTreeRollsBackBeforeItBecomesVisible() = withFiles {
        val old = installed()
        val bad = candidate()
        File(bad.app.assets, "manifest.json").delete()
        assertThrows(PackageError::class.java) { store.finish(bad, emptySet(), false, trust) {} }
        assertEquals(old, store.all().single())
        assertEquals("before", store.storage(old, "get", "note", null))
        assertEquals(listOf(id), old.directory.parentFile!!.list()!!.toList())
    }

    @Test fun startupRecoversInterruptedPromotion() = withFiles {
        val old = installed()
        val live = old.directory
        assertTrue(live.renameTo(File(live.parentFile, ".rollback-$id")))
        assertTrue(live.mkdir())
        File(live, "instance").writeText("interrupted")
        assertEquals(old, store.all().single())
        assertEquals("before", store.storage(old, "get", "note", null))
    }

    @Test fun manifestIsStrictAndSupportsLargeDownloadSizes() {
        val file = File(temp.root, "manifest.json")
        file.writeText("\uFEFF" + """{"bytes":17179869184}""")
        assertEquals(16 * GIB, readManifest(temp.root).opt("bytes"))
        for (bad in listOf("[".repeat(50000), """{"id":"a.b","id":"a.c"}""", "{}{}", "{}#comment")) {
            file.writeText(bad)
            assertThrows(PackageError::class.java) { readManifest(temp.root) }
        }
        file.writeBytes(byteArrayOf(123, 34, -1, 34, 58, 49, 125))
        assertThrows(PackageError::class.java) { readManifest(temp.root) }
    }

    @Test fun unresolvedRollbackDoesNotExposePromotedRecord() = withFiles {
        val old = installed()
        assertEquals(old, store.all().single())
        val pending = File(old.directory.parentFile, ".rollback-$id")
        assertTrue(pending.mkdir())
        assertTrue(store.all().isEmpty())
        assertFalse(store.isCurrent(old))
        assertThrows(PackageError::class.java) { store.backupApps() }
    }

    @Test fun rejectsAmbiguousOrDestructiveMigrations() {
        for (bad in listOf("""{"from":1,"to":3}""", """{"from":1,"to":2,"drop":["note"]}""",
            """{"from":1,"to":2,"rename":{"a":"x","b":"x"}}""", """{"from":1,"to":2,"defaults":{"x":9}}""")) {
            assertThrows(PackageError::class.java) { readMigrations(JSONObject("""{"migrations":[$bad]}""")) }
        }
    }
}

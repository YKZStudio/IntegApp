package io.integapp.android

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class FullBackupTest {
    @get:Rule val temp = TemporaryFolder()
    private val module = """{"id":"demo.theme","format":1,"name":"Theme","host":{"hideCatalog":true}}"""
    private val modules = listOf(InstalledModule(parseModule(module), module, true))
    private val full = FullBackup(modules, { setOf(Capability.Camera) }, { setOf("extras") }, ::readInstallPlan)
    private val asset = byteArrayOf(1, 0, -1, 12)
    private val sha256 = MessageDigest.getInstance("SHA-256").apply { update(asset) }.hexDigest()
    private val manifest = """{"id":"test.note","format":2,"version":"1","name":"Note","entry":"layout.json",
        "permissions":["camera"],"options":[{"id":"extras","label":"Extras"}],
        "downloads":[{"path":"tiles/image.bin","url":"https://example.org/data","option":"extras","bytes":4,"sha256":"$sha256"}]}"""
    private val app by lazy {
        MiniApp(2, "test.note", "Note", "1", "", "layout.json", setOf(Capability.Camera),
            temp.newFolder("installed"), "original", null).also {
            it.assets.mkdirs()
            File(it.assets, "manifest.json").writeText(manifest)
            File(it.assets, "layout.json").writeText("""{"widgets":[]}""")
            File(it.directory, "downloads/tiles").mkdirs()
            File(it.directory, "downloads/tiles/image.bin").writeBytes(asset)
            File(it.directory, "instance").writeText("original")
            File(it.directory, "unrelated.txt").writeText("private")
        }
    }
    private val cache by lazy { temp.newFolder("cache") }
    private fun encode(data: JSONObject = JSONObject()): ByteArray = ByteArrayOutputStream().also { out ->
        writeBackup(out, listOf(app), emptyList(), full) { data }
    }.toByteArray()

    // JVM tests supply the Android-only layout/bitmap validator boundary.
    private fun decode(bytes: ByteArray) = readBackup(bytes.inputStream(), cache,
        { java.nio.file.Files.createTempDirectory(cache.toPath(), ".import-").toFile() }) { dir ->
        val parsed = JSONObject(File(dir, "files/manifest.json").readText())
        readInstallPlan(app.copy(id = parsed.getString("id"), version = parsed.getString("version"),
            directory = dir, instance = "new"))
    }

    private fun rewrite(bytes: ByteArray, change: (String, ByteArray) -> Pair<String, ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            ZipInputStream(bytes.inputStream()).use { input ->
                while (true) {
                    val entry = input.nextEntry ?: break
                    val (name, content) = change(entry.name, input.readBytes())
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(content)
                    zip.closeEntry()
                }
            }
        }
        return output.toByteArray()
    }

    @Test fun emptyStoreStillTransfersAppWithOptionsGrantsAndOfflineResources() {
        val backup = decode(encode())
        val saved = backup.apps.single()
        assertTrue(saved.values.isEmpty())
        assertEquals(modules, backup.modules)
        val bundle = checkNotNull(saved.bundle)
        assertEquals(setOf("extras"), bundle.options)
        assertEquals(setOf(Capability.Camera), bundle.grants)
        val dir = bundle.plan.app.directory
        assertEquals(manifest, File(dir, "files/manifest.json").readText())
        assertArrayEquals(asset, File(dir, "downloads/tiles/image.bin").readBytes())
        assertFalse(File(dir, "instance").exists())
        assertFalse(File(dir, "unrelated.txt").exists())
        val plan = RestorePlan(backup, emptyMap())
        assertTrue(plan.defaults.isEmpty())
        assertTrue(app.id in plan.grantTargets)
        backup.discard()
        assertTrue(cache.listFiles()!!.isEmpty())
    }

    @Test fun grantsRequireIdenticalInstalledAssetsAndAreNotPreselected() {
        val backup = decode(encode(JSONObject().put("k", "v")))
        assertEquals(mapOf("k" to "v"), backup.apps.single().values)
        val targets = mapOf(app.id to app)
        val plan = RestorePlan(backup, targets)
        assertTrue(plan.defaults.isEmpty())
        assertTrue(app.id in plan.grantTargets)
        File(app.assets, "layout.json").writeText("""{"widgets":{}}""")
        assertTrue(RestorePlan(backup, targets).grantTargets.isEmpty())
        backup.discard()
        assertTrue(app.assets.exists())
    }

    @Test fun modulesOnlyCanRoundTripAndPreserveDisabledState() {
        val output = ByteArrayOutputStream()
        val disabled = modules.map { it.copy(enabled = false) }
        writeBackup(output, emptyList(), emptyList(), full.copy(modules = disabled)) { error("unexpected app") }
        assertEquals(DataBackup(emptyList(), emptyList(), disabled), decode(output.toByteArray()))
    }

    @Test fun invalidPackagesAndLateModuleFailuresLeaveNoStaging() {
        val valid = encode()
        for ((suffix, from, to) in listOf(
            Triple("manifest.json", "test.note", "test.other"),
            Triple("state.json", "camera", "root"),
            Triple("state.json", "extras", "other"),
            Triple("state.json", "\"camera\"", "\"camera\",\"camera\""),
            Triple("demo.theme.json", "demo.theme", "demo.other"),
            Triple("backup.json", "\"enabled\":true", "\"enabled\":1")
        )) {
            val altered = rewrite(valid) { name, bytes ->
                name to if (name.endsWith(suffix)) bytes.decodeToString().replace(from, to).toByteArray() else bytes
            }
            assertThrows(Exception::class.java) { decode(altered) }
            assertTrue(cache.listFiles()!!.isEmpty())
        }
        val damaged = rewrite(valid) { name, bytes -> name to if (name.endsWith(".bin")) ByteArray(4) else bytes }
        assertThrows(Exception::class.java) { decode(damaged) }
        for (path in listOf("files/../grants.json", "files/code.dex", "downloads/extra", "instance")) {
            val altered = rewrite(valid) { name, bytes -> name.replace("files/layout.json", path) to bytes }
            assertThrows(Exception::class.java) { decode(altered) }
            assertTrue(cache.listFiles()!!.isEmpty())
        }
    }

    @Test fun failedSecondValidationDiscardsAllStagedPackages() {
        val second = app.copy(id = "test.second", directory = temp.newFolder("second"))
        app.directory.copyRecursively(second.directory, overwrite = true)
        File(second.assets, "manifest.json").writeText(manifest.replace(app.id, second.id))
        val out = ByteArrayOutputStream()
        writeBackup(out, listOf(app, second), emptyList(), full) { JSONObject() }
        val visited = mutableListOf<String>()
        val failure = assertThrows(PackageError::class.java) {
            readBackup(out.toByteArray().inputStream(), cache,
                { java.nio.file.Files.createTempDirectory(cache.toPath(), ".import-").toFile() }) { dir ->
                val id = JSONObject(File(dir, "files/manifest.json").readText()).getString("id")
                visited.add(id)
                if (id == second.id) throw PackageError(message(R.string.error_layout_file))
                readInstallPlan(app.copy(directory = dir))
            }
        }
        assertEquals(R.string.error_layout_file, failure.text.id)
        assertEquals(listOf(app.id, second.id), visited)
        assertTrue(cache.listFiles()!!.isEmpty())
        assertArrayEquals(asset, File(app.directory, "downloads/tiles/image.bin").readBytes())
    }

    @Test fun disabledOptionDoesNotRequireOrTransferItsResource() {
        check(File(app.directory, "downloads/tiles/image.bin").delete())
        val out = ByteArrayOutputStream()
        writeBackup(out, listOf(app), emptyList(), full.copy(options = { emptySet() })) { JSONObject() }
        val backup = decode(out.toByteArray())
        val bundle = checkNotNull(backup.apps.single().bundle)
        assertTrue(bundle.options.isEmpty())
        assertFalse(File(bundle.plan.app.directory, "downloads").exists())
        backup.discard()
        assertTrue(cache.listFiles()!!.isEmpty())
    }

    @Test fun corruptModuleEncodingFailsAfterPackageValidationAndCleansCache() {
        val malformed = rewrite(encode()) { path, bytes ->
            path to if (path.startsWith("modules/")) bytes + 0xc3.toByte() else bytes
        }
        assertThrows(java.nio.charset.CharacterCodingException::class.java) { decode(malformed) }
        assertTrue(cache.listFiles()!!.isEmpty())
    }

    @Test fun neverExportCorruptedDownload() {
        File(app.directory, "downloads/tiles/image.bin").writeBytes(ByteArray(4))
        val error = assertThrows(PackageError::class.java) { encode() }
        assertEquals(message(R.string.backup_damaged, app.id), error.text)
    }
}

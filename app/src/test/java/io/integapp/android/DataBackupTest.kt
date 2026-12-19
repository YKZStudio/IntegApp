package io.integapp.android

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class DataBackupTest {
    @get:Rule val temp = TemporaryFolder()
    private val note = MiniApp(2, "test.note", "Note", "1", "", "layout.json", setOf(Capability.Camera),
        java.io.File("unused"), "old-instance", null)
    private val other = note.copy(id = "test.other")
    private val catalog = listOf(CatalogApp("test.note", "Note", "1", "", "https://example.org/note.integapp"))
    private val index = """{"format":"io.integapp.backup","version":1,"apps":[{"id":"test.note","version":"1"}],"catalog":false}"""

    private fun read(bytes: ByteArray): DataBackup = try {
        bytes.inputStream().use { readBackup(it, temp.root) }
    } finally {
        assertTrue(temp.root.listFiles()!!.isEmpty())
    }

    private fun zip(manifest: String = index, data: String = """{"key":"value"}""", extra: String? = null): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            fun put(path: String, text: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
            put("backup.json", manifest)
            put("apps/test.note.json", data)
            if (extra != null) put(extra, "{}")
        }
        return bytes.toByteArray()
    }

    @Test fun roundTripCarriesOnlyNonEmptyStoresAndCatalog() {
        val bytes = ByteArrayOutputStream()
        val values = mapOf("笔记" to "hello\n👋🏾", "empty" to "")
        val count = writeBackup(bytes, listOf(note, other), catalog) { if (it == note) JSONObject(values) else JSONObject() }
        assertEquals(1, count)
        val files = ZipInputStream(bytes.toByteArray().inputStream()).use { zip ->
            generateSequence { zip.nextEntry?.name }.toList()
        }
        assertEquals(listOf("apps/test.note.json", "catalog.json", "backup.json"), files)
        val data = read(bytes.toByteArray())
        assertEquals(listOf(AppBackup(note.id, note.version, values)), data.apps)
        assertEquals(catalog, data.catalog)
        ZipInputStream(bytes.toByteArray().inputStream()).use { zip ->
            while (zip.nextEntry != null) {
                val entry = zip.readBytes().decodeToString()
                assertFalse(entry.contains(note.instance))
                assertFalse(entry.contains("camera"))
            }
        }
    }

    @Test fun catalogAloneCanBootstrapANewDevice() {
        val output = ByteArrayOutputStream()
        writeBackup(output, emptyList(), catalog) { error("no apps") }
        assertEquals(DataBackup(emptyList(), catalog), read(output.toByteArray()))
        assertThrows(PackageError::class.java) {
            writeBackup(ByteArrayOutputStream(), listOf(note), emptyList()) { JSONObject() }
        }
    }

    @Test fun onlyInstalledMatchingVersionsAreSelectedByDefault() {
        val original = read(zip())
        val data = original.copy(apps = original.apps + listOf(
            AppBackup(other.id, "2", mapOf("k" to "v")), AppBackup("test.missing", "1", mapOf("k" to "v"))
        ))
        val plan = RestorePlan(data, listOf(note.copy(instance = "new-instance"), other).associateBy { it.id })
        assertEquals(listOf(note.id), plan.defaults)
        assertEquals("new-instance", plan.selected(plan.defaults.toSet()).single().first.instance)
        assertEquals(listOf(other to data.apps[1]), plan.selected(setOf(other.id, "test.missing")))
        assertTrue(plan.selected(emptySet()).isEmpty())
    }

    @Test fun rejectsUntrustedArchivePathsAndUnexpectedOrMissingRecords() {
        for (extra in listOf("../storage.json", "grants.json", "catalog.json", "apps/test.other.json")) {
            assertThrows(Exception::class.java) { read(zip(extra = extra)) }
        }
        for (invalid in listOf(
            index.replace("test.note", "../other"), index.replace("test.note", "test.other"),
            index.replace("false", "true"), index.replace("backup", "package"),
            index.replace("]", ", {\"id\":\"test.note\",\"version\":\"1\"}]")
        )) assertThrows(Exception::class.java) { read(zip(manifest = invalid)) }
        val future = assertThrows(PackageError::class.java) { read(zip(index.replace(":1,", ":3,"))) }
        assertEquals(R.string.backup_version, future.text.id)
    }

    @Test fun appCountBoundaryRoundTripsAndOverflowHasNoCompletionIndex() {
        val apps = List(256) { note.copy(id = "test.note$it") }
        val data = JSONObject().put("note", "value")
        val valid = ByteArrayOutputStream()
        assertEquals(256, writeBackup(valid, apps, emptyList()) { data })
        assertEquals(apps.map { it.id }, read(valid.toByteArray()).apps.map { it.id })

        val interrupted = ByteArrayOutputStream()
        val error = assertThrows(PackageError::class.java) {
            writeBackup(interrupted, apps + other, emptyList()) { data }
        }
        assertEquals(R.string.backup_limit, error.text.id)
        ZipInputStream(interrupted.toByteArray().inputStream()).use { stream ->
            assertFalse(generateSequence { stream.nextEntry?.name }.contains("backup.json"))
        }
        assertThrows(IllegalArgumentException::class.java) { read(interrupted.toByteArray()) }
    }

    @Test fun exactStoreLimitsSurviveUnicodeRoundTrip() {
        val map = (1 until STORAGE_ENTRIES).associate { "k$it" to "" } +
            ("键".repeat(STORAGE_KEY_LIMIT) to "😀".repeat(STORAGE_VALUE_LIMIT / 2))
        val out = ByteArrayOutputStream()
        writeBackup(out, listOf(note), emptyList()) { JSONObject(map) }
        assertEquals(map, read(out.toByteArray()).apps.single().values)
    }

    @Test fun interruptedDocumentReadRemovesPartialCacheFileAndPreservesCause() {
        val error = java.io.IOException("provider closed")
        val stream = object : java.io.ByteArrayInputStream(zip()) {
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (pos > 0) throw error
                return super.read(b, off, minOf(16, len))
            }
        }
        val failure = assertThrows(java.io.IOException::class.java) { readBackup(stream, temp.root) }
        assertTrue(error === failure)
        assertTrue(temp.root.listFiles()!!.isEmpty())
    }

    @Test fun rejectsCrcMismatchEvenIfTheChangedDataIsValidJson() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { out ->
            for ((name, content) in mapOf("backup.json" to index, "apps/test.note.json" to """{"note":"original"}""")) {
                val data = content.toByteArray()
                out.putNextEntry(ZipEntry(name).apply {
                    method = ZipEntry.STORED
                    size = data.size.toLong()
                    crc = java.util.zip.CRC32().apply { update(data) }.value
                })
                out.write(data)
                out.closeEntry()
            }
        }
        val archive = bytes.toByteArray()
        assertEquals("original", read(archive).apps.single().values["note"])
        val offset = archive.toString(Charsets.ISO_8859_1).indexOf("original")
        check(offset >= 0)
        archive[offset] = 'O'.code.toByte()
        assertThrows(IllegalArgumentException::class.java) { read(archive) }
    }

    @Test fun rejectsTruncationAndInvalidOrExcessiveDataBeforeRestore() {
        val valid = zip()
        assertThrows(Exception::class.java) { read(valid.copyOf(valid.size - 10)) }
        val tooMany = JSONObject((0..STORAGE_ENTRIES).associate { it.toString() to "v" }).toString()
        for (data in listOf("{}", "{\"k\":true}", "{\" \":\"v\"}", tooMany,
            """{"k":"v","k":"w"}""", """{"k":"v"}{}""", """{"k":{}}""", """{"k":"v",}""",
            JSONObject().put("k", "x".repeat(STORAGE_VALUE_LIMIT + 1)).toString(),
            JSONObject().put("x".repeat(STORAGE_KEY_LIMIT + 1), "v").toString(),
            "x".repeat(STORAGE_LIMIT.toInt() + 1))) {
            assertThrows(Exception::class.java) { read(zip(data = data)) }
        }
    }
}

package io.integapp.android

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.util.Base64

internal class CatalogUpgradeTest {
    private val note = CatalogApp(
        "demo.note", "Note", "1.10", "Memo", "https://example.org/note", "a".repeat(64), "Alice", "Tools",
        listOf("https://example.org/preview.png"), listOf(CatalogRelease("1.0", "初版", "2026-01-02"))
    )

    @Test fun metadataRoundTripAndLegacyCompatibility() {
        val legacy = """{"format":1,"apps":[{"id":"demo.old","name":"Old","version":"1","url":"https://example.org/o","official":true}]}"""
        val old = parseCatalog(legacy).single()
        assertNull(old.sha256)
        assertFalse(old.official)
        val entries = listOf(old, note, note.copy(isModule = true))
        assertEquals(entries, parseCatalog(encodeCatalog(entries)))
        assertTrue(note.matches(" ALICE "))
        assertTrue(note.matches("tools"))
        assertTrue(note.hasUpdate("1.9"))
        assertFalse(note.hasUpdate("1.10.0"))
        assertFalse(note.hasUpdate(null))
        assertFalse(note.copy(isModule = true).hasUpdate("1"))
    }

    @Test fun theReleaseKeyNotTheFeedControlsTheOfficialBadge() {
        val json = JSONObject(encodeCatalog(listOf(note)))
        json.getJSONArray("apps").getJSONObject(0).put("official", true).put("verified", true)
        assertFalse(parseCatalog(json.toString()).single().official)
        val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
        val signature = Signature.getInstance("SHA256withRSA").run {
            initSign(pair.private)
            update(note.signingBytes())
            Base64.getEncoder().encodeToString(sign())
        }
        val signed = note.copy(signature = signature)
        assertTrue(verifyCatalogSignature(signed, pair.public))
        assertFalse(signed.official)
        assertThrows(PackageError::class.java) { parseCatalog(encodeCatalog(listOf(signed))) }
        for (changed in listOf(
            signed.copy(id = "demo.other"), signed.copy(name = "New"), signed.copy(version = "2"),
            signed.copy(description = "Other"), signed.copy(url = "https://other.example/"), signed.copy(sha256 = null),
            signed.copy(sha256 = "b".repeat(64)), signed.copy(author = "Bob"), signed.copy(category = "Other"),
            signed.copy(screenshots = emptyList()), signed.copy(history = emptyList()), signed.copy(isModule = true)
        )) assertFalse(verifyCatalogSignature(changed, pair.public))
    }

    @Test fun canonicalBytesAreIndependentOfJsonKeyOrderingAndEscapes() {
        val expected = listOf("IntegApp-Catalog/1", "app", "demo.note", "Note", "1.10", "Memo", note.url,
            note.sha256, "Alice", "Tools", "1", note.screenshots.single(), "1", "1.0", "2026-01-02", "初版")
        assertArrayEquals(expected.joinToString("\u0000").toByteArray(), parseCatalog(encodeCatalog(listOf(note))).single().signingBytes())
    }

    @Test fun boundedImagesHistoryAndInputs() {
        for (bad in listOf(
            note.copy(screenshots = List(7) { note.url }), note.copy(screenshots = listOf("http://example.org")),
            note.copy(screenshots = listOf("https://user@example.org/path")), note.copy(screenshots = listOf("https://example.org/#frag")),
            note.copy(history = List(21) { note.history.single() }), note.copy(author = "a".repeat(81)),
            note.copy(category = "tools\u202E"), note.copy(sha256 = "f"), note.copy(isModule = true, sha256 = null)
        )) assertThrows(PackageError::class.java) { parseCatalog(encodeCatalog(listOf(bad))) }
        assertThrows(PackageError::class.java) { parseCatalog("[".repeat(30_000)) }
        assertThrows(PackageError::class.java) { parseCatalog(" ".repeat(CATALOG_LIMIT + 1)) }
        assertThrows(PackageError::class.java) { parseSubmission(encodeCatalog(listOf(note.copy(sha256 = null)))) }
        assertThrows(PackageError::class.java) { parseSubmission(encodeCatalog(listOf(note, note.copy(id = "demo.second")))) }
        assertThrows(PackageError::class.java) { parseSubmission(" ".repeat(SUBMISSION_LIMIT + 1)) }
        assertEquals(4, screenshotSample(4096, 2048))
        assertThrows(IllegalArgumentException::class.java) { screenshotSample(4096, 4096) }
        assertThrows(IllegalArgumentException::class.java) { screenshotSample(Int.MAX_VALUE, 1) }
    }

    @Test fun duplicateMetadataAndDeepLocalModulesAreRejected() {
        val entry = encodeCatalog(listOf(note)).replace("\"Alice\"", "\"Alice\",\"author\":\"Bob\"")
        assertThrows(PackageError::class.java) { parseCatalog(entry) }
        assertThrows(PackageError::class.java) { parseModule("[".repeat(30000)) }
        assertThrows(PackageError::class.java) {
            parseModule("""{"format":1,"id":"a.b","name":"A","name":"B","host":{}}""")
        }
    }

    @Test fun modulesRequireMatchingDigestIdNameAndBoundedBytes() {
        val bytes = """{"format":1,"id":"demo.note","name":"Note","host":{"homeTitle":"Hello"}}""".toByteArray()
        val digest = MessageDigest.getInstance("SHA-256").apply { update(bytes) }.hexDigest()
        val module = note.copy(isModule = true, sha256 = digest)
        assertArrayEquals(bytes, verifyCatalogModule(module, bytes.inputStream()).readBytes())
        for (bad in listOf(module.copy(isModule = false), module.copy(id = "demo.fake"), module.copy(name = "Fake"),
            module.copy(sha256 = null), module.copy(sha256 = note.sha256))) {
            assertThrows(PackageError::class.java) { verifyCatalogModule(bad, bytes.inputStream()) }
        }
        assertThrows(PackageError::class.java) { verifyCatalogModule(module, ByteArray(MODULE_LIMIT + 1).inputStream()) }
    }
}

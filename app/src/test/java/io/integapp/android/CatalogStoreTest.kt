package io.integapp.android

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.mockito.Mockito.doAnswer

internal class CatalogStoreTest : BackupMergeFixture() {
    private val data = mutableMapOf<String, String>()
    private val entry = catalogEntry.copy(sha256 = "7".repeat(64))
    private val catalog = Catalog(context)

    init {
        for (key in listOf("index", "pending", "sources")) {
            doAnswer { data[key] }.`when`(prefs).getString(key, null)
        }
        doAnswer { call ->
            data[call.getArgument<String>(0)] = call.getArgument<String>(1)
            editor
        }.`when`(editor).putString(org.mockito.Mockito.anyString(), org.mockito.Mockito.anyString())
        doAnswer { data.remove("pending"); editor }.`when`(editor).remove("pending")
    }

    @Test fun submissionsAreLocalPersistedAndRequireExplicitReview() {
        val text = JSONObject(encodeCatalog(listOf(entry))).getJSONArray("apps").getJSONObject(0)
            .put("official", true).put("source", "https://example.org/ignored").toString()
        catalog.submit(text)
        assertTrue(catalog.entries().isEmpty())
        assertEquals(listOf(entry), Catalog(context).pending())
        assertThrows(PackageError::class.java) { catalog.submit(text) }
        assertThrows(IllegalArgumentException::class.java) { catalog.review(entry.copy(name = "Changed"), true) }
        assertEquals(listOf(entry), catalog.review(entry, true))
        assertTrue(catalog.pending().isEmpty())
        assertTrue(catalog.urls().isEmpty())
        assertFalse(catalog.entries().single().official)
        val changed = entry.copy(version = "2")
        catalog.submit(encodeCatalog(listOf(changed)))
        catalog.review(changed, false)
        assertTrue(catalog.pending().isEmpty())
        assertEquals(listOf(entry), catalog.entries())
    }

    @Test fun sourceAndQueueLimitsAreEnforcedBeforeChanges() {
        repeat(5) { index -> catalog.importLink("https://example.org/$index") { listOf(entry) } }
        assertThrows(PackageError::class.java) {
            catalog.importLink("https://example.org/extra") { error("must reject before fetching") }
        }
        assertEquals(5, catalog.urls().size)
        val queue = List(20) { entry.copy(id = "demo.$it") }
        data["pending"] = encodeCatalog(queue)
        assertThrows(PackageError::class.java) { catalog.submit(encodeCatalog(listOf(entry))) }
        assertEquals(queue, catalog.pending())
    }

    @Test fun failingApprovalKeepsThePendingSubmission() {
        data["index"] = encodeCatalog(List(200) { entry.copy(id = "demo.$it") })
        catalog.submit(encodeCatalog(listOf(entry)))
        assertThrows(PackageError::class.java) { catalog.review(entry, true) }
        assertEquals(listOf(entry), catalog.pending())
        assertEquals(200, catalog.entries().size)
    }

    @Test fun refreshIsolatesErrorsAndDoesNotTakeOverManualOrNewerEntries() {
        val manual = entry.copy(id = "demo.manual")
        catalog.importLink("https://example.org/feed") { listOf(entry) }
        catalog.importLink("https://example.org/down") { listOf(manual) }
        catalog.merge(listOf(manual))
        assertEquals(2, Catalog(context).urls().size)
        val failures = catalog.refresh { url ->
            if (url.endsWith("/down")) error("unavailable")
            listOf(entry.copy(version = "2"), manual.copy(version = "3"))
        }
        assertEquals(1, failures)
        assertEquals("2", catalog.entries().first { it.id == entry.id }.version)
        assertTrue(manual in catalog.entries())
        catalog.forgetSource("https://example.org/down")
        assertEquals(0, catalog.refresh { listOf(entry) })
        assertEquals("2", catalog.entries().first { it.id == entry.id }.version)
        catalog.merge(listOf(entry))
        assertEquals(0, catalog.refresh { listOf(entry.copy(version = "3")) })
        assertTrue(entry in catalog.entries())
        catalog.forgetSource("https://example.org/feed")
        assertTrue(catalog.urls().isEmpty())
        assertEquals(2, catalog.entries().size)
    }
}

package io.integapp.android

import android.content.Context
import android.content.SharedPreferences
import org.junit.Assert.*
import org.junit.Test
import org.mockito.Mockito.*

/** Only preferences are mocked. Module order, ID replacement and catalog limits use production code. */
internal abstract class BackupMergeFixture {
    protected val prefs = mock(SharedPreferences::class.java)
    protected val editor = mock(SharedPreferences.Editor::class.java, RETURNS_SELF)
    protected val context = mock(Context::class.java)
    protected val catalogEntry = CatalogApp("test.note", "Note", "1", "", "https://example.org/note")

    init {
        doReturn(prefs).`when`(context).getSharedPreferences("modules", Context.MODE_PRIVATE)
        doReturn(prefs).`when`(context).getSharedPreferences("catalog", Context.MODE_PRIVATE)
        doReturn("[]").`when`(prefs).getString("list", "[]")
        doReturn(editor).`when`(prefs).edit()
        doReturn(true).`when`(editor).commit()
    }

    protected fun modules(): Modules = Modules::class.java.getDeclaredConstructor(Context::class.java)
        .apply { isAccessible = true }.newInstance(context)

    protected fun module(n: Int, enabled: Boolean = false): InstalledModule {
        val encoded = """{"id":"test.m$n","format":1,"name":"Theme $n","host":{"homeTitle":"Title $n"}}"""
        return InstalledModule(parseModule(encoded), encoded, enabled)
    }
}

internal class BackupMergeTest : BackupMergeFixture() {
    @Test fun restoreChecksBothSelectedGroupsBeforeWritingAnything() {
        val store = modules()
        store.merge(List(MAX_MODULES) { module(it) })
        val entries = List(200) { catalogEntry.copy(id = "test.item$it") }
        doReturn(encodeCatalog(entries)).`when`(prefs).getString("index", null)
        val catalog = Catalog(context)
        val plan = RestorePlan(DataBackup(emptyList(), listOf(catalogEntry), listOf(module(MAX_MODULES))), emptyMap())
        val all = RestoreSelection(emptySet(), emptySet(), emptySet(), catalog = true, modules = true)
        clearInvocations(editor)
        val overflow = assertThrows(PackageError::class.java) { plan.preflight(all, store, catalog) }
        assertEquals(R.string.module_limit, overflow.text.id)
        val tooMany = assertThrows(PackageError::class.java) { plan.preflight(all.copy(modules = false), store, catalog) }
        assertEquals(R.string.error_catalog_count, tooMany.text.id)
        plan.preflight(all.copy(modules = false, catalog = false), store, catalog)
        verifyNoInteractions(editor)
    }

    @Test fun moduleReplacementAtCapacityPreservesBackupOrderAndEnabledState() {
        val store = modules()
        val installed = List(MAX_MODULES) { module(it) }
        store.merge(installed)
        val replacement = listOf(module(1, true), module(0, true))
        store.merge(replacement)
        assertEquals(installed.drop(2) + replacement, store.entries.value)
        assertEquals("Title 0", store.entries.value.hostModulePatch().homeTitle)
    }

    @Test fun moduleOverflowDoesNotPartiallyReplaceOrPersistModules() {
        val store = modules()
        val installed = List(MAX_MODULES) { module(it) }
        store.merge(installed)
        clearInvocations(prefs)
        val failure = assertThrows(PackageError::class.java) {
            store.merge(listOf(module(0, true), module(MAX_MODULES)))
        }
        assertEquals(R.string.module_limit, failure.text.id)
        assertEquals(installed, store.entries.value)
        verify(prefs, never()).edit()
    }

    @Test fun oversizedMergedCatalogIsRejectedBeforeWritingPreferences() {
        val entries = List(200) { catalogEntry.copy(id = "test.item$it") }
        doReturn(encodeCatalog(entries)).`when`(prefs).getString("index", null)
        val catalog = Catalog(context)
        val failure = assertThrows(PackageError::class.java) { catalog.merge(listOf(catalogEntry)) }
        assertEquals(R.string.error_catalog_count, failure.text.id)
        assertEquals(entries, catalog.entries())
        verify(prefs, never()).edit()
    }
}

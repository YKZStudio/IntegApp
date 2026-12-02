package io.integapp.android

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModulePolicyTest {
    private val patch = AppModulePatch("io.example.notes", "1.0", "Modified", mapOf(1 to "Title"), setOf(3))
    private val definition = ModuleDefinition("io.example.theme", "Theme", HostModulePatch("Workspace", true), listOf(patch))

    private fun app(debuggable: Boolean, version: String = "1.0") = MiniApp(
        2, patch.id, "Notes", version, "", "layout.json", emptySet(), File("unused"), "instance", null, debuggable
    )

    @Test fun appPatchesRequireEnabledModuleAndEligibleMatchingApp() {
        val enabled = listOf(InstalledModule(definition, "", true))
        assertEquals(patch, enabled.appModulePatch(app(debuggable = true)))
        assertNull(enabled.appModulePatch(app(debuggable = false)))
        assertNull(enabled.appModulePatch(app(debuggable = true, version = "2.0")))
        assertNull(listOf(InstalledModule(definition, "", false)).appModulePatch(app(debuggable = true)))
        assertEquals(HostModulePatch("Workspace", true), enabled.hostModulePatch())
    }
}

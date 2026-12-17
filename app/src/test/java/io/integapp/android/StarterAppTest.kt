package io.integapp.android

import java.io.File
import java.util.zip.ZipInputStream
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class StarterAppTest {
    private val assets = File("src/main/assets")
    private val languages = listOf("en", "zh")

    private fun project(app: StarterApp, language: String) =
        File(assets, "starters/$language/${app.id.substringAfterLast('.')}")

    @Test fun installerReceivesEverySourceFileAtThePackageRoot() {
        for (app in StarterApp.entries) for (language in languages) {
            val source = project(app, language)
            val expected = checkNotNull(source.list()).toMutableSet()
            val input = app.archive(language) { File(assets, it).inputStream() }
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    assertTrue(expected.remove(entry.name))
                    assertArrayEquals(File(source, entry.name).readBytes(), zip.readBytes())
                }
            }
            assertTrue(expected.isEmpty())
            val manifest = JSONObject(File(source, "manifest.json").readText())
            assertEquals(app.id, manifest.getString("id"))
        }
    }

    @Test fun existingIdBlocksReinstallRegardlessOfNameOrVersionUntilRemoved() {
        val existing = MiniApp(
            2, StarterApp.Note.id, "Other title", "9.0", "", "layout.json", emptySet(), File("unused"), "instance", null
        )
        val apps = mutableListOf(existing)
        assertTrue(StarterApp.Note.isInstalled(apps))
        assertFalse(StarterApp.Counter.isInstalled(apps))
        apps.remove(existing)
        assertFalse(StarterApp.Note.isInstalled(apps))
    }

    private fun execute(
        app: StarterApp, language: String, script: String, initial: Map<String, String>, data: JSONObject
    ): Map<String, String> {
        val steps = loadScripts(project(app, language), "logic.json", initial.keys).getValue(script)
        val run = ScriptRun(steps, initial, { error("Unexpected install option") }, { error("Unexpected asset") })
        while (run.hasNext) run.step(data)
        return run.result().fields
    }

    @Test fun textToolsKeepTheOriginalAndCountTheTransformedCodePoints() {
        for (language in languages) {
            val data = JSONObject()
            val fields = mapOf("source" to "  雪😀ßA ", "result" to "", "count" to "")
            for ((script, expected) in listOf("trim" to "雪😀ßA", "upper" to "  雪😀SSA ", "lower" to "  雪😀ßa ")) {
                val result = execute(StarterApp.TextTools, language, script, fields, data)
                assertEquals(fields["source"], result["source"])
                assertEquals(expected, result["result"])
                assertEquals(expected.codePointCount(0, expected.length).toString(), result["count"])
                assertEquals(0, data.length())
            }
        }
    }

    @Test fun counterStartsAtZeroAndOnlySavesSuccessfulChanges() {
        for (language in languages) {
            val data = JSONObject()
            fun press(script: String, value: String = data.optString("count", "")): String? =
                execute(StarterApp.Counter, language, script, mapOf("count" to value), data)["count"]

            assertEquals("1", press("increase"))
            assertEquals("2", press("increase"))
            assertEquals("1", press("decrease"))
            assertThrows(PackageError::class.java) { press("increase", "not a number") }
            assertEquals("1", data.getString("count"))
            assertEquals("0", press("reset"))
            assertEquals("0", data.getString("count"))
            assertEquals("-1", press("decrease", " "))
        }
    }
}

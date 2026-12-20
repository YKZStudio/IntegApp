package io.integapp.android

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class StarterAppTest {
    private val languages = listOf("en", "zh")

    private fun execute(
        app: String, language: String, script: String, initial: Map<String, String>, data: JSONObject
    ): Map<String, String> {
        val steps = loadScripts(File("../examples/starters/$language/$app"), "logic.json", initial.keys).getValue(script)
        val run = ScriptRun(steps, initial, { error("Unexpected install option") }, { error("Unexpected asset") })
        while (run.hasNext) run.step(data)
        return run.result().fields
    }

    @Test fun textToolsKeepTheOriginalAndCountTheTransformedCodePoints() {
        for (language in languages) {
            val data = JSONObject()
            val fields = mapOf("source" to "  雪😀ßA ", "result" to "", "count" to "")
            for ((script, expected) in listOf("trim" to "雪😀ßA", "upper" to "  雪😀SSA ", "lower" to "  雪😀ßa ")) {
                val result = execute("text", language, script, fields, data)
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
                execute("counter", language, script, mapOf("count" to value), data)["count"]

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

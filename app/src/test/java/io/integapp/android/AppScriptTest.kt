package io.integapp.android

import android.util.JsonReader
import android.util.JsonToken
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito.doAnswer
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.mockConstruction
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import java.io.Reader

class AppScriptTest {
    @get:Rule val assets = TemporaryFolder()
    private val fields = setOf("a", "b", "out")

    private fun load(body: String): List<ScriptStep> {
        assets.root.resolve("logic.json").writeText("""{"scripts":{"test":[$body]}}""")
        return loadScripts(assets.root, "logic.json", fields).getValue("test")
    }

    private fun program(body: String, a: String = "", b: String = "") = ScriptRun(
        load(body), mapOf("a" to a, "b" to b, "out" to ""),
        { if (it == "extras") "true" else "" }, { assets.root.resolve(it).takeIf { file -> file.isFile } }
    )

    private fun ScriptRun.finish(data: JSONObject = JSONObject()): ScriptResult {
        while (hasNext) step(data)
        return result()
    }

    @Test fun textCountsCodePointsAndSupportsInPlaceEdits() {
        val result = program("""
            {"op":"text.trim","target":"a","value":{"field":" a "}},
            {"op":"text.length","target":"b","value":{"field":"a"}},
            {"op":"text.concat","target":"out","value":"#","other":{"field":"b"}},
            {"op":"text.concat","target":"out","value":{"field":"a"},"other":{"field":"out"}},
            {"op":"text.upper","target":"a","value":"Straße"},
            {"op":"text.lower","target":"b","value":{"field":"a"}}
        """, a = " \tA😀e\u0301\n").finish()
        assertEquals("A😀e\u0301#4", result.fields["out"])
        assertEquals("STRASSE", result.fields["a"])
        assertEquals("strasse", result.fields["b"])
    }

    @Test fun generatedTextAndStatusRespectUtf16LimitsWithoutSplittingPairs() {
        val prefix = "x".repeat(INPUT_LIMIT - 1)
        val result = program("""
            {"op":"text.concat","target":"out","value":{"field":"a"},"other":"😀!"},
            {"op":"text.upper","target":"a","value":{"field":"b"}},
            {"op":"status","value":"${"x".repeat(399)}😀"}
        """, a = prefix, b = "ß".repeat(INPUT_LIMIT)).finish()
        assertEquals(prefix, result.fields["out"])
        assertEquals("S".repeat(INPUT_LIMIT), result.fields["a"])
        assertEquals("x".repeat(399), result.status)
    }

    @Test fun arithmeticUsesPlainDecimalsAndRoundsOnlyDivision() {
        val result = program("""
            {"op":"math.add","target":"a","value":" 0.10 ","other":"+.2"},
            {"op":"math.subtract","target":"b","value":{"field":"a"},"other":"1."},
            {"op":"math.multiply","target":"out","value":{"field":"b"},"other":"1000"},
            {"op":"math.divide","target":"b","value":"-2","other":"3"}
        """).finish()
        assertEquals(mapOf("a" to "0.3", "b" to "-0.666666666667", "out" to "-700"), result.fields)
        val tie = program("""{"op":"math.divide","target":"out","value":"-1","other":"2000000000000"}""").finish()
        assertEquals("-0.000000000001", tie.fields["out"])
    }

    @Test fun dynamicNumbersAreCheckedAfterFieldResolution() {
        val divide = """
            {"op":"field.set","target":"out","value":"old"},
            {"op":"math.divide","target":"out","value":"1","other":{"field":"a"}}
        """
        val run = program(divide, a = " -0.00 ")
        val error = assertThrows(PackageError::class.java) { run.finish() }
        assertEquals(message(R.string.error_script_divide_zero, 2), error.text)
        assertEquals("old", run.result().fields["out"])
        for (input in listOf("", " ", "NaN", "1e99999999", "１２", "9".repeat(129))) {
            val invalid = program(divide, a = input)
            assertThrows(PackageError::class.java) { invalid.finish() }
        }
        val overflow = program("""{"op":"math.add","target":"a","value":{"field":"a"},"other":"1"}""", a = "9".repeat(128))
        assertThrows(PackageError::class.java) { overflow.finish() }
    }

    @Test fun branchesUseCaseSensitiveTextAndNumericOrderingAndCanSkipToEnd() {
        val result = program("""
            {"op":"if.blank","value":{"field":"a"},"skip":1},
            {"op":"field.set","target":"out","value":"blank"},
            {"op":"if.contains","value":{"field":"out"},"other":"BLANK","skip":1},
            {"op":"field.set","target":"out","value":"wrong"},
            {"op":"if.greater","value":"10","other":"2","skip":1},
            {"op":"text.concat","target":"out","value":{"field":"out"},"other":"!"},
            {"op":"if.equal","value":{"field":"out"},"other":"blank!","skip":1},
            {"op":"status","value":"ok"},
            {"op":"if.less","value":"10.0","other":"10","skip":2},
            {"op":"status","value":"wrong"},
            {"op":"status","value":"wrong"}
        """, a = " \t\n").finish()
        assertEquals("ok", result.status)
    }

    @Test fun legacyStorageOptionsAndAssetsStillUseTheSameFields() {
        val data = JSONObject().put("old", "discard")
        val file = assets.newFile("sample.txt").apply { writeText("一二三") }
        val steps = """
            {"op":"asset.text","path":"sample.txt","target":"a"},
            {"op":"data.put","key":"saved","value":{"field":"a"}},
            {"op":"data.remove","key":"old"},
            {"op":"data.get","key":"saved","target":"out"},
            {"op":"option.get","key":"extras","target":"b"}
        """
        val result = program(steps).finish(data)
        assertEquals("一二三", result.fields["out"])
        assertEquals("一二三", data.getString("saved"))
        assertFalse(data.has("old"))
        assertEquals("true", result.fields["b"])
        file.writeBytes(ByteArray(32 * 1024 + 1))
        assertThrows(PackageError::class.java) { program(steps).finish() }
    }

    @Test fun assetTextChecksUtf8BeforeLimitingTheField() {
        val step = """{"op":"asset.text","path":"sample.txt","target":"a"}"""
        val file = assets.newFile("sample.txt")
        file.writeText("文字😀\uFFFD")
        assertEquals("文字😀\uFFFD", program(step).finish().fields["a"])
        file.writeBytes(ByteArray(INPUT_LIMIT) { 65 } + 0xc3.toByte())
        val run = program(step, a = "before")
        val failure = assertThrows(PackageError::class.java) { run.finish() }
        assertEquals(message(R.string.error_file_encoding), failure.text)
        assertEquals("before", run.result().fields["a"])
    }

    @Test fun layoutRejectsDuplicateWidgetKeysBeforeReadingTheReplacement() {
        // Android's streaming reader is a stub on the JVM. Replay {widgets:[{type,text,text}]}.
        val file = assets.newFile("ui.json")
        mockConstruction(JsonReader::class.java) { reader, call ->
            doReturn(true, true, true, true, true, false).`when`(reader).hasNext()
            doReturn("widgets", "type", "text", "text").`when`(reader).nextName()
            doReturn(JsonToken.STRING).`when`(reader).peek()
            doReturn("text", "original", "replacement").`when`(reader).nextString()
            doAnswer { (call.arguments().single() as Reader).close() }.`when`(reader).close()
        }.use { readers ->
            val failure = assertThrows(PackageError::class.java) { NativeLayout.load(file, emptySet()) }
            assertEquals(message(R.string.error_layout_widget_array), failure.text)
            verify(readers.constructed().single(), times(2)).nextString()
        }
    }

    @Test fun loaderRejectsMalformedOperandsNumbersAndOutOfBoundsBranches() {
        for (step in listOf(
            """{"op":" text.trim ","target":"a","value":"x"}""",
            """{"op":"text.trim","target":"missing","value":"x"}""",
            """{"op":"text.length","target":"a","value":42}""",
            """{"op":"text.concat","target":"a","value":"x"}""",
            """{"op":"text.concat","target":"a","value":"x","other":{"field":"a","extra":1}}""",
            """{"op":"text.lower","target":"a","value":"${"😀".repeat(4096)}x"}""",
            """{"op":"math.multiply","target":"a","value":"1e3","other":"1"}""",
            """{"op":"math.divide","target":"a","value":"1","other":"-0.00"}""",
            """{"op":"if.less","value":"1","other":"NaN","skip":1}""",
            """{"op":"if.contains","value":"x","other":{"field":"missing"},"skip":1}""",
            """{"op":"if.blank","value":"x","skip":true}""",
            """{"op":"if.greater","value":"1","other":"2","skip":1.0}""",
            """{"op":"if.equal","value":"x","other":"x","skip":0}""",
            """{"op":"if.blank","value":"x","skip":2}"""
        )) {
            assertThrows(PackageError::class.java) { load("""$step,{"op":"status","value":"ok"}""") }
        }
        assertThrows(PackageError::class.java) { load("""{"op":"if.blank","value":"","skip":1}""") }
        assertThrows(PackageError::class.java) { load("[]") }
    }

    @Test fun debugEditsAffectBranchesAndSkippedBreakpointsDoNotDisableStepping() = runBlocking {
        val run = program("""
            {"op":"text.length","target":"b","value":{"field":"a"}},
            {"op":"if.blank","value":{"field":"a"},"skip":1},
            {"op":"status","value":"empty"},
            {"op":"status","value":{"field":"b"}}
        """)
        val debugger = ScriptDebugger()
        debugger.begin("test")
        val edits = async(start = CoroutineStart.UNDISPATCHED) {
            debugger.beforeInstruction(run.line) { run.paused("test") }
        }
        assertTrue(debugger.command("status").contains("text.length"))
        debugger.command("set a A😀")
        debugger.command("break 3")
        run.replaceFields(edits.await())
        val data = JSONObject()
        run.step(data)
        while (run.hasNext) {
            debugger.beforeInstruction(run.line) { error("No snapshot expected for line ${run.line}") }
            run.step(data)
        }
        debugger.end()
        assertTrue(debugger.state.value.pauseEachStep)
        assertEquals("2", run.result().status)
    }
}

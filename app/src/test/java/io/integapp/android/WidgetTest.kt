package io.integapp.android

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Locale

class WidgetTest {
    private val assets = File("../examples/showcase")

    // Android's JsonReader is a JVM stub; use exactly the same per-record parser and link pass.
    private fun layout(encoded: String, locale: Locale = Locale.US): NativeLayout {
        val json = JSONObject(encoded)
        val builder = NativeLayout.Builder(emptySet(), locale)
        builder.pages = json.optJSONArray("pages")?.widgetOptions(locale, pages = true).orEmpty()
        builder.bottomNavigation = json.optBoolean("bottomNavigation", false)
        builder.scriptsPath = json.opt("scripts") as? String
        val widgets = json.getJSONArray("widgets")
        repeat(widgets.length()) { builder.add(widgets.getJSONObject(it)) }
        return builder.build(assets)
    }

    @Test fun translationMatchingUsesTheRequestedLocaleAndValidatesEveryVariant() {
        val map = JSONObject("""{"default":"d","zh":"z","zh-CN":"c","zh-Hans-CN":"h"}""")
        assertEquals("h", localizedText(map, Locale.forLanguageTag("zh-Hans-CN-u-nu-latn")))
        map.remove("zh-Hans-CN")
        assertEquals("c", localizedText(map, Locale.forLanguageTag("zh-Hans-CN")))
        assertEquals("z", localizedText(map, Locale.TAIWAN))
        assertEquals("d", localizedText(map, Locale.JAPAN))
        assertEquals("plain", localizedText("plain", Locale.CHINA))
        for (bad in listOf("""{"zh":"only"}""", """{"default":"d","fr":2}""",
            """{"default":"d","zh_cn":"z"}""", """{"default":"d","zh":"a","ZH":"b"}""")) {
            assertNull(localizedText(JSONObject(bad), Locale.CHINA))
        }
    }

    @Test fun showcaseConnectsTranslatedControlsAndScriptsAcrossPagesAndCards() {
        val file = File(assets, "layout.json")
        for (locale in listOf(Locale.US, Locale.CHINA)) {
            val layout = layout(file.readText(), locale)
            val zh = locale == Locale.CHINA
            assertTrue(layout.bottomNavigation)
            assertEquals(if (zh) "种子" else "Seeds", layout.pages[1].label)
            assertEquals("plan", layout.widgetPages[1])
            val card = layout.widgets[1] as NativeWidget.Card
            assertEquals(4, card.children.size)
            assertEquals("patched", (card.withModuleLabel("patched") as NativeWidget.Card).label)
            val initial = layout.fields.mapValues { it.value.initial }
            val values = JSONObject()
            fun run(name: String, edits: Map<String, String>): ScriptResult {
                val script = ScriptRun(layout.scripts.getValue(name), initial + edits, { error("option") }, { error("asset") })
                while (script.hasNext) script.step(values)
                return script.result()
            }
            val toggle = layout.fields.getValue("indoors") as NativeWidget.Control
            assertEquals("shade", run(checkNotNull(toggle.onChange), mapOf("indoors" to "true")).fields["light"])
            val result = run("append", mapOf("entry" to "  Rose  "))
            assertEquals(if (zh) "已保存种子列表" else "Seed list saved", result.status)
            assertEquals("Rose", widgetItems(values.getString("items")).last())
            assertEquals("## Rose", run("pick", mapOf("picked" to "Rose")).fields["note"])
            assertEquals("[]", run("reset", emptyMap()).fields["items"])
        }
    }

    @Test fun persistedAndScriptValuesAreNormalizedBeforeRendering() {
        val fields = layout(File(assets, "layout.json").readText()).fields
        assertEquals("40", fields.getValue("water").fieldValue("NaN"))
        assertEquals("100", fields.getValue("water").fieldValue("245"))
        assertEquals("false", fields.getValue("ready").fieldValue("yes"))
        assertEquals("sun", fields.getValue("light").fieldValue("missing"))
        assertEquals("2028-02-29", fields.getValue("day").fieldValue("2028-02-29"))
        assertEquals("", fields.getValue("day").fieldValue("2026-02-29"))
        assertEquals("", fields.getValue("hour").fieldValue("24:00"))
        assertEquals("09:30", fields.getValue("hour").fieldValue("09:30"))
        assertEquals(8191, fields.getValue("note").fieldValue("a".repeat(8191) + "😀").length)
    }

    @Test fun linkPassRejectsDanglingReferencesDuplicateIdsNestedCardsAndUndeclaredPermissions() {
        val input = """{"type":"input","id":"a","label":"a"}"""
        val card = """{"type":"card","label":"inside","widgets":[$input]}"""
        for (bad in listOf(
            "$input,$card", """{"type":"card","label":"outer","widgets":[$card]}""",
            """{"type":"card","label":"x","widgets":[{"type":"button","action":"camera.preview","label":"x"}]}""",
            """{"type":"button","label":"Go","action":"page.open","target":"absent"}""",
            """{"type":"dialog","label":"a","text":"x","script":"absent"}""",
            """{"type":"slider","id":"a","label":"a","min":2,"max":2}""",
            """{"type":"switch","id":"a","label":"a","initial":"yes"}""",
            """{"type":"progress","label":"a","source":"absent"}""",
            """{"type":"markdown","text":"x","source":"a"}""",
            """{"type":"text","text":{"default":"ok","fr":"bad\u202e"}}"""
        )) assertThrows(PackageError::class.java) { layout("""{"widgets":[$bad]}""") }
    }

    @Test fun boundedCollectionsInertMarkdownAndBackStack() {
        assertEquals(listOf("a", "b"), widgetItems("\na\r\n \n b "))
        assertEquals(listOf("[x]", "true", "2"), widgetItems("""["[x]",true,null,2]"""))
        assertEquals(100, widgetItems("a\n".repeat(115)).size)
        assertFalse(widgetItems("[".repeat(3000) + "]".repeat(3000)).isEmpty())
        val rendered = widgetMarkdown("## Title\n- **bold** `code` *italic* <img>")
        assertEquals("Title\n• bold code italic <img>", rendered.text)
        assertEquals(4, rendered.spanStyles.size)
        assertEquals(listOf("a", "b"), listOf("a", "b", "c").openPage("b"))
        assertEquals(listOf("a", "b", "c"), listOf("a", "b").openPage("c"))
    }
}

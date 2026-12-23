package io.integapp.android

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.Locale

class NativeComponentsTest {
    private val assets = File("../examples/trailbook")

    private fun layout(json: JSONObject, locale: Locale = Locale.US): NativeLayout {
        val builder = NativeLayout.Builder(emptySet(), locale)
        builder.pages = json.optJSONArray("pages")?.widgetOptions(locale, pages = true).orEmpty()
        builder.navigation = json.opt("navigation") as? String
        builder.bottomNavigation = json.optBoolean("bottomNavigation", false)
        builder.refreshScript = json.opt("onRefresh") as? String
        builder.scriptsPath = json.opt("scripts") as? String
        val items = json.getJSONArray("widgets")
        repeat(items.length()) { builder.add(items.getJSONObject(it)) }
        return builder.build(assets)
    }

    @Test fun fullExampleLinksAllControlsInBothLanguages() {
        val root = JSONObject(File(assets,"layout.json").readText())
        for (lang in listOf(Locale.US, Locale.CHINA)) {
            val result = layout(root, lang)
            assertEquals("auto", result.navigation)
            assertEquals(5, result.pages.size)
            assertEquals(4, result.pinned.size)
            val tree = result.widgets.flatMap { it.tree().toList() }
            assertEquals(ControlKind.entries.toSet(), tree.filterIsInstance<NativeWidget.Control>().map { it.kind }.toSet())
            assertEquals(groupKinds, tree.filterIsInstance<WidgetGroup>().map { it.kind }.toSet())
            assertEquals(buttonKinds, tree.filterIsInstance<NativeWidget.Button>().map { it.kind }.toSet())
            assertEquals(displayKinds, tree.filterIsInstance<DisplayWidget>().map { it.kind }.toSet())
            assertEquals(mediaKinds, tree.filterIsInstance<MediaWidget>().map { it.kind }.toSet())
            val ids = tree.filterIsInstance<NativeWidget.Button>().mapNotNull { it.nestedIndex }
            assertTrue(ids.isNotEmpty() && ids.all { it < -1 } && ids.distinct().size == ids.size)
            val init = result.fields.mapValues { it.value.initial }
            val run = ScriptRun(result.scripts.getValue(checkNotNull(result.refreshScript)), init, { error("option") }, { error("asset") })
            val data = JSONObject()
            while (run.hasNext) run.step(data)
            assertEquals("1", run.result().fields["visits"])
            assertEquals(if (lang == Locale.CHINA) "今天" else "Today", result.pages.first().label)
        }
    }

    private val leaf = """{"type":"text","text":"a"}"""
    private fun group(children: String) = """{"type":"column","widgets":[$children]}"""
    private fun nodes(text: String) = layout(JSONObject("""{"widgets":[$text]}"""))

    @Test fun boundSubtreesWithoutLimitingRootLength() {
        var root = leaf
        repeat(6) { root = group(root) }
        nodes(root)
        val row = group(List(32) { leaf }.joinToString())
        for (bad in listOf(group(root), group(List(33) { leaf }.joinToString()), group(List(8) { row }.joinToString()))) {
            assertThrows(PackageError::class.java) { nodes(bad) }
        }
        assertEquals(2000, nodes(List(2000) { leaf }.joinToString()).widgets.size)
    }

    @Test fun styleBindingsAndModuleLabelsSurviveNestedGroups() {
        val block = """{"type":"text","source":"value","style":{"visibleWhen":"toggle","background":"#132456","color":"#80FFFFFF","align":"end"}}"""
        val input = """{"type":"input","id":"value","label":"Value","filled":true,"placeholder":"Type here"}"""
        val toggle = """{"type":"switch","id":"toggle","label":"Show"}"""
        val root = nodes("$block,${group("$input,${group(toggle)}")}")
        assertEquals(2, root.fields.size)
        val patched = root.widgets.first().withModuleLabel("New") as StyledWidget
        assertEquals(0xff132456L, patched.style.background)
        assertEquals(0x80ffffffL, patched.style.color)
        assertEquals("toggle", patched.style.visibleWhen)
        val text = patched.content as NativeWidget.Text
        assertNull(text.source)
        assertEquals("New", text.value)
    }

    @Test fun invalidStylesPermissionsTargetsAndSlotsAreRejected() {
        val bar = """{"type":"toolbar","widgets":[$leaf]}"""
        for (bad in listOf("$bar,$bar", group(bar),
            """{"type":"input","label":"x","id":"x","inputType":"email","lines":2}""",
            """{"type":"input","label":"x","id":"x","onSubmit":"absent"}""",
            """{"type":"iconButton","label":"x","action":"camera.preview"}""",
            """{"type":"fab","label":"x","action":"page.open","target":"absent"}""",
            """{"type":"text","text":"x","style":{"enabledWhen":"missing"}}""",
            """{"type":"text","text":"x","style":{"weight":0}}""",
            """{"type":"text","text":"x","style":{"color":"red"}}""",
            """{"type":"text","text":"x","style":{"width":20,"fill":true}}""")) {
            assertThrows(PackageError::class.java) { nodes(bad) }
        }
    }

    @Test fun navigationAndRefreshReferencesAreChecked() {
        val root = JSONObject(File(assets,"layout.json").readText())
        for (mode in navigationKinds) assertEquals(mode, layout(root.put("navigation", mode)).navigation)
        assertThrows(PackageError::class.java) { layout(root.put("navigation", "invalid")) }
        assertThrows(PackageError::class.java) { layout(root.put("navigation", "auto").put("onRefresh", "missing")) }
    }
}

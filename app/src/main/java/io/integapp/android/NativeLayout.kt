package io.integapp.android

import android.util.JsonReader
import android.util.JsonToken
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale

internal const val INPUT_LIMIT = 8192
internal const val CARD_CHILD_LIMIT = 16

internal enum class NativeAction(val wire: String, val permission: Capability? = null, val needsField: Boolean = false) {
    Script("script.run"),
    Page("page.open"),
    RootInfo("root.info", Capability.Root),
    Benchmark("graphics.benchmark"),
    Save("storage.save", needsField = true),
    Restore("storage.load", needsField = true),
    Copy("clipboard.copy", Capability.Clipboard, true),
    Notify("notifications.show", Capability.Notifications),
    Camera("camera.preview", Capability.Camera),
    OpenFile("file.read", Capability.ReadFile, true),
    SaveFile("file.write", Capability.WriteFile, true),
    ShizukuInfo("shizuku.info", Capability.Shizuku),
    DhizukuInfo("dhizuku.info", Capability.Dhizuku)
}

internal sealed interface NativeWidget {
    data class Text(val value: String, val heading: Boolean, val source: String? = null) : NativeWidget
    data class Picture(val path: String, val label: String) : NativeWidget
    sealed interface Field : NativeWidget {
        val id: String
        val key: String?
        val initial: String
    }
    data class Input(
        override val id: String, val label: String, val lines: Int, override val key: String?,
        override val initial: String = "", val inputType: String = "text", val placeholder: String? = null,
        val supportingText: String? = null, val filled: Boolean = false, val readOnly: Boolean = false,
        val onSubmit: String? = null
    ) : Field
    data class Control(
        override val id: String, val label: String, override val key: String?, override val initial: String,
        val kind: ControlKind, val options: List<WidgetOption>, val range: IntRange, val onChange: String?
    ) : Field
    data class Button(
        val label: String,
        val action: NativeAction,
        val target: String?,
        val text: String?,
        val script: String?,
        val kind: String = "button", val icon: String? = null, val path: String? = null,
        val nestedIndex: Int? = null
    ) : NativeWidget
    data class Progress(val label: String, val source: String, val range: IntRange) : NativeWidget
    data class Markdown(val text: String?, val source: String?) : NativeWidget
    data class Card(val label: String, val children: List<NativeWidget>) : NativeWidget
    data object Divider : NativeWidget
    data class Collection(
        val label: String, val source: String, val target: String, val columns: Int, val onChange: String?
    ) : NativeWidget
    data class Dialog(val label: String, val text: String, val script: String?) : NativeWidget
}

internal class NativeLayout private constructor(
    val widgets: List<NativeWidget>,
    val fields: Map<String, NativeWidget.Field>,
    val scripts: Map<String, List<ScriptStep>>,
    val pages: List<WidgetOption>,
    val widgetPages: Map<Int, String>,
    val navigation: String,
    val refreshScript: String?,
    val pinned: Map<Int, String>
) {
    val bottomNavigation get() = navigation == "bottom"

    /** Resolve references only after all nodes (including hidden/conditional children) have been registered. */
    internal class Builder(private val permissions: Set<Capability>, private val locale: Locale) {
        private val nodes = mutableListOf<NativeWidget>()
        private val widgetPages = mutableMapOf<Int, String>()
        var pages = emptyList<WidgetOption>()
        var bottomNavigation = false
        var scriptsPath: String? = null
        var navigation: String? = null
        var refreshScript: String? = null
        private var nestedIndex = -1
        private val pinned = mutableMapOf<Int, String>()

        fun add(values: JSONObject) {
            if (values.has("page")) widgetPages[nodes.size] = values.layoutText("page", 40)
            val node = values.widget(permissions, locale, WidgetBudget(), 0) { --nestedIndex }
            node.pin?.let { pinned[nodes.size] = it }
            nodes.add(node)
        }

        fun build(assets: File): NativeLayout {
            val ids = pages.map { it.value }.toSet()
            val mode = navigation ?: if (bottomNavigation) "bottom" else "none"
            if (mode !in navigationKinds || bottomNavigation && mode != "bottom") invalid("navigation")
            if (mode != "none" && pages.size < 2 || widgetPages.values.any { it !in ids }) invalid("pages")
            // Never let duplicate chrome push the scrolling viewport entirely off screen.
            for (page in ids.ifEmpty { setOf("") }) {
                val slots = mutableSetOf<String>()
                for ((index, pin) in pinned) if (widgetPages[index]?.let { it == page } != false && !slots.add(pin)) invalid(pin)
            }
            val all = nodes.asSequence().flatMap { it.tree() }
            val fields = buildMap {
                all.filterIsInstance<NativeWidget.Field>().forEach { field ->
                    if (put(field.id, field) != null) throw PackageError(message(R.string.error_layout_input_count))
                }
            }
            val scripts = scriptsPath?.let { path -> loadScripts(assets, path, fields.keys, permissions, locale) }.orEmpty()
            fun checkScript(id: String?) {
                if (id != null && id !in scripts) throw PackageError(message(R.string.error_layout_missing_script))
            }
            fun checkField(id: String?) {
                if (id != null && id !in fields) throw PackageError(message(R.string.error_layout_missing_input))
            }
            checkScript(refreshScript)
            for (widget in all) when (widget) {
                is NativeWidget.Input -> checkScript(widget.onSubmit)
                is NativeWidget.Text -> checkField(widget.source)
                is StyledWidget -> {
                    checkField(widget.style.visibleWhen)
                    checkField(widget.style.enabledWhen)
                }
                is MediaWidget -> checkField(widget.source)
                is DisplayWidget -> {
                    checkField(widget.source)
                    checkScript(widget.script)
                }
                is NativeWidget.Button -> {
                    checkScript(widget.script)
                    if (widget.action == NativeAction.Page) {
                        if (widget.target !in ids) invalid("target")
                    } else checkField(widget.target)
                    if ((widget.action == NativeAction.Save || widget.action == NativeAction.Restore) &&
                        fields[widget.target]?.key == null
                    ) throw PackageError(message(R.string.error_layout_storage_key))
                }
                is NativeWidget.Control -> checkScript(widget.onChange)
                is NativeWidget.Dialog -> checkScript(widget.script)
                is NativeWidget.Progress -> checkField(widget.source)
                is NativeWidget.Markdown -> checkField(widget.source)
                is NativeWidget.Collection -> {
                    checkField(widget.source)
                    checkField(widget.target)
                    if (widget.source == widget.target) invalid("target")
                    checkScript(widget.onChange)
                }
                else -> Unit
            }
            return NativeLayout(nodes, fields, scripts, pages, widgetPages, mode, refreshScript, pinned)
        }
    }

    companion object {
        fun load(
            file: File, permissions: Set<Capability>, assets: File = checkNotNull(file.parentFile),
            locale: Locale = Locale.getDefault()
        ): NativeLayout {
            if (!file.isFile) throw PackageError(message(R.string.error_layout_file))
            try {
                val layout = Builder(permissions, locale)
                JsonReader(file.reader(Charsets.UTF_8)).use { reader ->
                    val seen = mutableSetOf<String>()
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextUniqueName(seen)) {
                            "widgets" -> {
                                reader.beginArray()
                                while (reader.hasNext()) layout.add(reader.readRecord(Record.Widget))
                                reader.endArray()
                            }
                            "scripts" -> {
                                if (reader.peek() != JsonToken.STRING) invalid("scripts")
                                layout.scriptsPath = reader.nextString().checkedLayoutText("scripts", 200)
                            }
                            "pages" -> layout.pages = reader.records(Record.Option, 5).widgetOptions(locale, pages = true)
                            "bottomNavigation" -> layout.bottomNavigation = reader.nextBoolean()
                            "navigation" -> {
                                if (reader.peek() != JsonToken.STRING) invalid("navigation")
                                layout.navigation = reader.nextString().checkedLayoutText("navigation", 16)
                            }
                            "onRefresh" -> {
                                if (reader.peek() != JsonToken.STRING) invalid("onRefresh")
                                layout.refreshScript = reader.nextString().checkedLayoutText("onRefresh", 80)
                            }
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                    if ("widgets" !in seen || reader.peek() != JsonToken.END_DOCUMENT) malformed()
                }
                return layout.build(assets)
            } catch (_: JSONException) {
                malformed()
            } catch (_: IOException) {
                malformed()
            } catch (_: IllegalStateException) {
                malformed()
            }
        }
    }
}

private fun malformed(): Nothing = throw PackageError(message(R.string.error_layout_widget_array))
internal fun invalid(key: String): Nothing = throw PackageError(message(R.string.error_layout_field, key))
private val fieldId = Regex("[a-zA-Z][a-zA-Z0-9_]{0,39}")
private val widgetStringFields = setOf(
    "type", "text", "path", "label", "id", "storageKey", "action", "target", "script", "page", "source", "onChange", "value", "initial",
    "icon", "placeholder", "supportingText", "inputType", "onSubmit"
)
private val translatedFields = setOf("text", "label", "initial", "placeholder", "supportingText")
private val integerFields = setOf("lines", "columns", "min", "max", "gap", "size")
private val booleanFields = setOf("filled", "readOnly")
private enum class Record { Widget, Option }

// Protect both the streaming reader and the programmatic Builder before descending.
private class WidgetBudget {
    private var count = 0
    fun visit(depth: Int) {
        if (depth > GROUP_DEPTH || ++count > GROUP_BUDGET) invalid("widgets")
    }
}

private fun JsonReader.nextUniqueName(seen: MutableSet<String>): String {
    val key = nextName()
    if (!seen.add(key)) malformed()
    return key
}

private fun JsonReader.records(kind: Record, limit: Int, budget: WidgetBudget = WidgetBudget(), depth: Int = 0): JSONArray {
    val result = JSONArray()
    beginArray()
    while (hasNext()) {
        if (result.length() == limit) malformed()
        result.put(readRecord(kind, budget, depth))
    }
    endArray()
    return result
}

private fun JsonReader.translations(): JSONObject {
    val values = JSONObject()
    val seen = mutableSetOf<String>()
    beginObject()
    while (hasNext()) {
        val key = nextUniqueName(seen)
        if (seen.size > 64 || peek() != JsonToken.STRING) malformed()
        values.put(key, nextString())
    }
    endObject()
    return values
}

private fun JsonReader.readStyle(): JSONObject {
    val style = JSONObject()
    val seen = mutableSetOf<String>()
    beginObject()
    while (hasNext()) {
        val name = nextUniqueName(seen)
        if (seen.size > 24) invalid("style")
        when (peek()) {
            JsonToken.BOOLEAN -> style.put(name, nextBoolean())
            JsonToken.NUMBER -> style.put(name, nextString().toIntOrNull() ?: invalid(name))
            JsonToken.STRING -> style.put(name, nextString())
            else -> invalid(name)
        }
    }
    endObject()
    return style
}

// Stream an unbounded top-level array, but limit every nested subtree before allocating children.
private fun JsonReader.readRecord(kind: Record, budget: WidgetBudget = WidgetBudget(), depth: Int = 0): JSONObject {
    if (kind == Record.Widget) budget.visit(depth)
    val values = JSONObject()
    val seen = mutableSetOf<String>()
    beginObject()
    while (hasNext()) {
        val key = nextUniqueName(seen)
        val token = peek()
        when {
            key in widgetStringFields && token == JsonToken.STRING -> values.put(key, nextString())
            key in translatedFields && token == JsonToken.BEGIN_OBJECT -> values.put(key, translations())
            key in integerFields && token == JsonToken.NUMBER -> values.put(key, nextString().toIntOrNull() ?: JSONObject.NULL)
            key in booleanFields && token == JsonToken.BOOLEAN -> values.put(key, nextBoolean())
            key == "style" && kind == Record.Widget -> values.put(key, readStyle())
            key == "widgets" && kind == Record.Widget -> values.put(key, records(Record.Widget, GROUP_SIZE, budget, depth + 1))
            key == "options" && kind != Record.Option -> values.put(key, records(Record.Option, 32))
            key in widgetStringFields || key in integerFields || key in booleanFields -> {
                skipValue()
                values.put(key, JSONObject.NULL)
            }
            else -> skipValue()
        }
    }
    endObject()
    return values
}

internal fun JSONArray.widgetOptions(locale: Locale, pages: Boolean = false): List<WidgetOption> {
    val limit = if (pages) 5 else 32
    val key = if (pages) "id" else "value"
    if (length() !in 1..limit) invalid(key)
    val seen = mutableSetOf<String>()
    return List(length()) { index ->
        val item = optJSONObject(index) ?: invalid(key)
        val value = item.layoutText(key, if (pages) 40 else 80)
        if (!seen.add(value) || pages && !fieldId.matches(value)) invalid(key)
        WidgetOption(value, item.display("label", locale, if (pages) 40 else 120))
    }
}

private fun JSONObject.widget(
    permissions: Set<Capability>, locale: Locale, budget: WidgetBudget, depth: Int, nextIndex: () -> Int
): NativeWidget {
    budget.visit(depth)
    val type = layoutText("type", 32)
    if (depth > 0 && (has("page") || type in setOf("toolbar", "bottomBar", "fab", "extendedFab"))) invalid("widgets")
    if (has("widgets") && type != "card" && type !in groupKinds) invalid("widgets")
    val raw = widgetBody(type, permissions, locale, budget, depth, nextIndex)
    if (!has("style")) return raw
    val style = optJSONObject("style")?.widgetStyle() ?: invalid("style")
    return StyledWidget(raw, style)
}

private fun JSONObject.widgetBody(
    type: String, permissions: Set<Capability>, locale: Locale, budget: WidgetBudget, depth: Int, nextIndex: () -> Int
): NativeWidget {
    fun label() = display("label", locale, if (type in legacyWidgets) Int.MAX_VALUE else 240)
    fun path() = layoutText("path", 190).also { if (!validPackagePath(it)) invalid("path") }
    fun range(default: IntRange = 0..100): IntRange {
        val min = integer("min", default.first)
        val max = integer("max", default.last)
        if (min < -1_000_000 || max > 1_000_000 || min >= max) invalid("min/max")
        return min..max
    }
    fun optional(key: String, max: Int = 80) = if (has(key)) layoutText(key, max) else null
    fun source() = layoutText("source", 40)
    fun content(required: Boolean): String? {
        if (has("source") && has("text") || required && !has("source") && !has("text")) invalid("text/source")
        return if (has("text")) display("text", locale, INPUT_LIMIT, multiline = true) else null
    }
    return when (type) {
        "heading", "text" -> {
            if (has("source")) {
                if (has("text")) invalid("text/source")
                NativeWidget.Text("", type == "heading", source())
            } else NativeWidget.Text(display("text", locale), type == "heading")
        }
        in displayKinds -> {
            if (has("script") && type !in displayActions) invalid("script")
            if (type != "circularProgress" && (has("min") || has("max"))) invalid("min/max")
            DisplayWidget(type, label(), content(type in displayContentRequired), optional("source", 40), range(), optional("script"))
        }
        in mediaKinds -> when (type) {
            "htmlText" -> MediaWidget(type, label(), null, content(true), optional("source", 40))
            "drawingPad" -> MediaWidget(type, label(), null, null, null)
            else -> MediaWidget(type, label(), path(), null, null)
        }
        "spacer", "verticalDivider" -> {
            val size = integer("size", if (type == "spacer") 12 else 32)
            if (size !in 1..512) invalid("size")
            WidgetSpace(type == "verticalDivider", size)
        }
        "image" -> {
            val path = layoutText("path", 190)
            if (!validPackagePath(path)) throw PackageError(message(R.string.error_layout_picture))
            NativeWidget.Picture(path, label())
        }
        in buttonKinds -> {
            val icon = optional("icon", 24)
            if (icon != null && icon !in actionIcons) invalid("icon")
            val operation = layoutText("action", 48)
            val action = NativeAction.entries.find { it.wire == operation }
                ?: throw PackageError(message(R.string.error_layout_action))
            if (action.permission != null && action.permission !in permissions) {
                throw PackageError(message(R.string.error_layout_permissions))
            }
            NativeWidget.Button(label(), action,
                if (action.needsField || action == NativeAction.Page) layoutText("target", 40) else null,
                if (action == NativeAction.Notify) display("text", locale, 240) else null,
                if (action == NativeAction.Script) layoutText("script", 80) else null,
                type, icon, if (type == "imageButton") path() else null, if (depth > 0) nextIndex() else null)
        }
        "progress" -> NativeWidget.Progress(label(), source(), range())
        "divider" -> NativeWidget.Divider
        "markdown" -> {
            if (has("source") == has("text")) invalid("text/source")
            if (has("source")) NativeWidget.Markdown(null, source())
            else NativeWidget.Markdown(display("text", locale, INPUT_LIMIT, multiline = true), null)
        }
        "dialog" -> NativeWidget.Dialog(label(), display("text", locale, 2048, multiline = true), optional("script"))
        "card", in groupKinds -> {
            val children = optJSONArray("widgets") ?: invalid("widgets")
            val limit = if (type == "card") CARD_CHILD_LIMIT else GROUP_SIZE
            if (children.length() !in 1..limit) invalid("widgets")
            val items = List(children.length()) { index ->
                val child = children.optJSONObject(index) ?: invalid("widgets")
                if (type == "card" && child.layoutText("type", 32) == "card") invalid("widgets")
                child.widget(permissions, locale, budget, depth + 1, nextIndex)
            }
            if (type == "card") return NativeWidget.Card(label(), items)
            val title = if (has("label") || type in labeledGroups) label() else null
            val gap = integer("gap", 8)
            val columns = integer("columns", 2)
            if (gap !in 0..64 || columns !in 1..6) invalid("gap/columns")
            WidgetGroup(type, title, items, gap, columns)
        }
        "list", "grid" -> {
            val columns = if (type == "list") 1 else integer("columns", 2)
            if (type == "grid" && columns !in 2..4) invalid("columns")
            NativeWidget.Collection(label(), source(), layoutText("target", 40), columns, optional("onChange"))
        }
        else -> {
            val kind = ControlKind.entries.find { it.wire == type }
            if (kind == null && type != "input") throw PackageError(message(R.string.error_layout_widget))
            val id = layoutText("id", 40)
            if (!fieldId.matches(id)) throw PackageError(message(R.string.error_layout_input))
            val key = optional("storageKey")
            if (kind == null) {
                val lines = integer("lines", 1)
                if (lines < 1) throw PackageError(message(R.string.error_layout_input))
                val initial = if (has("initial")) display("initial", locale, INPUT_LIMIT, multiline = true) else ""
                val keyboard = optional("inputType", 16) ?: "text"
                val submit = optional("onSubmit")
                if (keyboard !in inputTypes || lines > 1 && (submit != null || keyboard != "text")) invalid("inputType/onSubmit")
                return NativeWidget.Input(id, label(), lines, key, initial, keyboard,
                    if (has("placeholder")) display("placeholder", locale, 240) else null,
                    if (has("supportingText")) display("supportingText", locale, 240) else null,
                    flag("filled"), flag("readOnly"), submit)
            }
            val options = if (kind.usesOptions()) {
                (optJSONArray("options") ?: invalid("options")).widgetOptions(locale)
            } else emptyList()
            val bounds = if (kind.usesRange()) range(kind.defaultRange()) else 0..100
            if (!kind.validConfig(options, bounds)) invalid(type)
            val field = NativeWidget.Control(id, label(), key, kind.defaultValue(options, bounds), kind, options, bounds, optional("onChange"))
            val initial = optional("initial", if (type in setOf("multiChoice", "autoComplete", "search")) INPUT_LIMIT else 80) ?: return field
            if (field.fieldValue(initial) != initial) invalid("initial")
            field.copy(initial = initial)
        }
    }
}

private val legacyWidgets = setOf("heading", "text", "button", "image", "input")
private fun JSONObject.integer(key: String, fallback: Int): Int =
    if (has(key)) opt(key) as? Int ?: invalid(key) else fallback

internal fun JSONObject.layoutText(key: String, max: Int): String = (opt(key) as? String).checkedLayoutText(key, max)

private fun JSONObject.display(key: String, locale: Locale, max: Int = Int.MAX_VALUE, multiline: Boolean = false): String {
    val raw = opt(key)
    val selected = localizedText(raw, locale) ?: invalid(key)
    if (raw is JSONObject) for (tag in raw.keys()) (raw.opt(tag) as? String).checkedLayoutText(key, max, multiline)
    return selected.checkedLayoutText(key, max, multiline)
}

private fun String?.checkedLayoutText(key: String, max: Int, multiline: Boolean = false): String {
    if (isNullOrBlank() || length > max || any {
            it.isISOControl() && !(multiline && it in "\n\r\t") || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069'
        }) invalid(key)
    return trim()
}

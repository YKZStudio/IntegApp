package io.integapp.android

import android.util.JsonReader
import android.util.JsonToken
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

internal const val INPUT_LIMIT = 8192

internal enum class NativeAction(val wire: String, val permission: Capability? = null, val needsField: Boolean = false) {
    Script("script.run"),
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
    data class Text(val value: String, val heading: Boolean) : NativeWidget
    data class Picture(val path: String, val label: String) : NativeWidget
    data class Input(val id: String, val label: String, val lines: Int, val key: String?) : NativeWidget
    data class Button(
        val label: String,
        val action: NativeAction,
        val target: String?,
        val text: String?,
        val script: String?
    ) : NativeWidget
}

internal class NativeLayout private constructor(
    val widgets: List<NativeWidget>,
    val fields: Map<String, NativeWidget.Input>,
    val scripts: Map<String, List<ScriptStep>>
) {
    companion object {
        fun load(file: File, permissions: Set<Capability>, assets: File = checkNotNull(file.parentFile)): NativeLayout {
            if (!file.isFile) throw PackageError(message(R.string.error_layout_file))
            try {
                val nodes = mutableListOf<NativeWidget>()
                var scriptsPath: String? = null
                JsonReader(file.reader(Charsets.UTF_8)).use { reader ->
                    val seen = mutableSetOf<String>()
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextUniqueName(seen)) {
                            "widgets" -> {
                                reader.beginArray()
                                while (reader.hasNext()) nodes.add(reader.readWidget(permissions))
                                reader.endArray()
                            }
                            "scripts" -> scriptsPath = reader.readLayoutText("scripts", 200)
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                    if ("widgets" !in seen || reader.peek() != JsonToken.END_DOCUMENT) {
                        throw PackageError(message(R.string.error_layout_widget_array))
                    }
                }

                val fields = buildMap {
                    nodes.filterIsInstance<NativeWidget.Input>().forEach { field ->
                        if (put(field.id, field) != null) throw PackageError(message(R.string.error_layout_input_count))
                    }
                }
                val scripts = scriptsPath?.let { loadScripts(assets, it, fields.keys) }.orEmpty()
                nodes.filterIsInstance<NativeWidget.Button>().forEach { button ->
                    if (button.script != null && button.script !in scripts) throw PackageError(message(R.string.error_layout_missing_script))
                    if (button.target != null && button.target !in fields) throw PackageError(message(R.string.error_layout_missing_input))
                    if ((button.action == NativeAction.Save || button.action == NativeAction.Restore) &&
                        fields[button.target]?.key == null
                    ) throw PackageError(message(R.string.error_layout_storage_key))
                }
                return NativeLayout(nodes, fields, scripts)
            } catch (_: JSONException) {
                throw PackageError(message(R.string.error_layout_widget_array))
            } catch (_: IOException) {
                throw PackageError(message(R.string.error_layout_widget_array))
            } catch (_: IllegalStateException) {
                throw PackageError(message(R.string.error_layout_widget_array))
            }
        }
    }
}

private val fieldId = Regex("[a-zA-Z][a-zA-Z0-9_]{0,39}")
private val widgetStringFields = setOf("type", "text", "path", "label", "id", "storageKey", "action", "target", "script")

private fun JsonReader.nextUniqueName(seen: MutableSet<String>): String {
    val key = nextName()
    if (!seen.add(key)) throw PackageError(message(R.string.error_layout_widget_array))
    return key
}

private fun JsonReader.readWidget(permissions: Set<Capability>): NativeWidget {
    val values = JSONObject()
    val seen = mutableSetOf<String>()
    beginObject()
    while (hasNext()) {
        val key = nextUniqueName(seen)
        val type = peek()
        when {
            key in widgetStringFields && type == JsonToken.STRING -> values.put(key, nextString())
            key == "lines" && type == JsonToken.NUMBER -> values.put(key, nextString().toIntOrNull() ?: JSONObject.NULL)
            key in widgetStringFields || key == "lines" -> {
                skipValue()
                values.put(key, JSONObject.NULL)
            }
            else -> skipValue()
        }
    }
    endObject()

    return when (val type = values.layoutText("type", 32)) {
        "heading", "text" -> NativeWidget.Text(values.layoutText("text"), type == "heading")
        "image" -> {
            val path = values.layoutText("path", 190)
            if (!validPackagePath(path)) throw PackageError(message(R.string.error_layout_picture))
            NativeWidget.Picture(path, values.layoutText("label"))
        }
        "input" -> {
            val id = values.layoutText("id", 40)
            val lines = if (values.has("lines")) values.opt("lines") as? Int else 1
            if (!fieldId.matches(id) || lines == null || lines < 1) {
                throw PackageError(message(R.string.error_layout_input))
            }
            NativeWidget.Input(id, values.layoutText("label"), lines,
                if (values.has("storageKey")) values.layoutText("storageKey", 80) else null)
        }
        "button" -> {
            val operation = values.layoutText("action", 48)
            val action = NativeAction.entries.find { it.wire == operation }
                ?: throw PackageError(message(R.string.error_layout_action))
            if (action.permission != null && action.permission !in permissions) {
                throw PackageError(message(R.string.error_layout_permissions))
            }
            NativeWidget.Button(values.layoutText("label"), action,
                if (action.needsField) values.layoutText("target", 40) else null,
                if (action == NativeAction.Notify) values.layoutText("text", 240) else null,
                if (action == NativeAction.Script) values.layoutText("script", 80) else null)
        }
        else -> throw PackageError(message(R.string.error_layout_widget))
    }
}

private fun JsonReader.readLayoutText(key: String, max: Int): String {
    if (peek() != JsonToken.STRING) throw PackageError(message(R.string.error_layout_field, key))
    return nextString().checkedLayoutText(key, max)
}

private fun JSONObject.layoutText(key: String, max: Int = Int.MAX_VALUE): String =
    (opt(key) as? String).checkedLayoutText(key, max)

private fun String?.checkedLayoutText(key: String, max: Int): String {
    if (isNullOrBlank() || length > max || any { it.isISOControl() || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' }) {
        throw PackageError(message(R.string.error_layout_field, key))
    }
    return trim()
}

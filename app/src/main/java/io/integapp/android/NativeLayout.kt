package io.integapp.android

import org.json.JSONException
import org.json.JSONObject
import java.io.File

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
            if (!file.isFile || file.length() !in 1..65536) {
                throw PackageError(message(R.string.error_layout_file))
            }
            try {
                val layout = JSONObject(file.readText(Charsets.UTF_8))
                val array = layout.getJSONArray("widgets")
                if (array.length() !in 1..120) throw PackageError(message(R.string.error_layout_count))
                val nodes = (0 until array.length()).map { index ->
                    val item = array.getJSONObject(index)
                    when (val type = item.layoutText("type", 32)) {
                        "heading", "text" -> NativeWidget.Text(item.layoutText("text", 400), type == "heading")
                        "image" -> {
                            val path = item.layoutText("path", 190)
                            if (!validPackagePath(path)) throw PackageError(message(R.string.error_layout_picture))
                            NativeWidget.Picture(path, item.layoutText("label", 100))
                        }
                        "input" -> {
                            val id = item.layoutText("id", 40)
                            val lines = if (item.has("lines")) item.opt("lines") as? Int else 1
                            if (!fieldId.matches(id) || lines == null || lines !in 1..6) throw PackageError(message(R.string.error_layout_input))
                            NativeWidget.Input(id, item.layoutText("label", 60), lines,
                                item.optionalText("storageKey", 80))
                        }
                        "button" -> {
                            val operation = item.layoutText("action", 48)
                            val action = NativeAction.entries.find { it.wire == operation }
                                ?: throw PackageError(message(R.string.error_layout_action))
                            if (action.permission != null && action.permission !in permissions) {
                                throw PackageError(message(R.string.error_layout_permissions))
                            }
                            NativeWidget.Button(item.layoutText("label", 60), action,
                                if (action.needsField) item.layoutText("target", 40) else null,
                                if (action == NativeAction.Notify) item.layoutText("text", 240) else null,
                                if (action == NativeAction.Script) item.layoutText("script", 80) else null)
                        }
                        else -> throw PackageError(message(R.string.error_layout_widget))
                    }
                }
                if (nodes.count { it is NativeWidget.Picture } > 8) throw PackageError(message(R.string.error_layout_picture_count))
                val inputs = nodes.filterIsInstance<NativeWidget.Input>()
                val fields = inputs.associateBy { it.id }
                if (inputs.size > 8 || inputs.size != fields.size) throw PackageError(message(R.string.error_layout_input_count))
                val scripts = layout.optionalText("scripts", 200)?.let { loadScripts(assets, it, fields.keys) }.orEmpty()
                nodes.filterIsInstance<NativeWidget.Button>().forEach { button ->
                    if (button.script != null && button.script !in scripts) throw PackageError(message(R.string.error_layout_missing_script))
                    if (button.target != null && button.target !in fields) throw PackageError(message(R.string.error_layout_missing_input))
                    if (button.action in setOf(NativeAction.Save, NativeAction.Restore) &&
                        fields[button.target]?.key == null
                    ) throw PackageError(message(R.string.error_layout_storage_key))
                }
                return NativeLayout(nodes, fields, scripts)
            } catch (_: JSONException) {
                throw PackageError(message(R.string.error_layout_widget_array))
            }
        }
    }
}

private val fieldId = Regex("[a-zA-Z][a-zA-Z0-9_]{0,39}")

private fun JSONObject.optionalText(key: String, max: Int): String? =
    if (has(key)) layoutText(key, max) else null

private fun JSONObject.layoutText(key: String, max: Int): String {
    val value = opt(key) as? String
    if (value.isNullOrBlank() || value.length > max || value.any { it.isISOControl() || it in '\u202A'..'\u202E' || it in '\u2066'..'\u2069' }) {
        throw PackageError(message(R.string.error_layout_field, key))
    }
    return value.trim()
}

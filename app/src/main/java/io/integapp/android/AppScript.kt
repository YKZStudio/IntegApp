package io.integapp.android

import org.json.JSONObject
import java.io.File

internal enum class ScriptOp(val wire: String) {
    SetField("field.set"), ReadData("data.get"), WriteData("data.put"), RemoveData("data.remove"),
    ReadAsset("asset.text"), ReadOption("option.get"), Status("status"), IfEqual("if.equal")
}

internal sealed interface ScriptValue {
    data class Literal(val text: String) : ScriptValue
    data class Field(val id: String) : ScriptValue
}

internal data class ScriptStep(
    val op: ScriptOp,
    val name: String = "",
    val target: String = "",
    val value: ScriptValue = ScriptValue.Literal(""),
    val other: ScriptValue = ScriptValue.Literal(""),
    val skip: Int = 0
)

internal fun loadScripts(assets: File, path: String, fields: Set<String>): Map<String, List<ScriptStep>> {
    if (!validPackagePath(path) || !path.endsWith(".json", ignoreCase = true)) throw PackageError(message(R.string.error_script_path))
    val file = File(assets, path)
    if (!file.isFile || file.length() !in 1..131072) throw PackageError(message(R.string.error_script_size))
    val scripts = JSONObject(file.readText()).getJSONObject("scripts")
    if (scripts.length() !in 1..48) throw PackageError(message(R.string.error_script_count))
    return scripts.keys().asSequence().associateWith { id ->
        if (!localKey.matches(id)) throw PackageError(message(R.string.error_script_id))
        val steps = scripts.getJSONArray(id)
        if (steps.length() !in 1..64) throw PackageError(message(R.string.error_script_steps))
        List(steps.length()) { index ->
            val json = steps.getJSONObject(index)
            val op = ScriptOp.entries.find { it.wire == json.opt("op") }
                ?: throw PackageError(message(R.string.error_script_unknown_action))
            fun target(): String = json.textField("target", 40).also {
                if (it !in fields) throw PackageError(message(R.string.error_script_field))
            }
            fun key(): String = json.textField("key", 80).also {
                if (!localKey.matches(it)) throw PackageError(message(R.string.error_script_key_option))
            }
            fun value(key: String): ScriptValue = when (val raw = json.opt(key)) {
                is String -> if (raw.length <= INPUT_LIMIT) ScriptValue.Literal(raw)
                    else throw PackageError(message(R.string.error_script_text_length))
                is JSONObject -> {
                    val field = raw.textField("field", 40)
                    if (field !in fields || raw.length() != 1) throw PackageError(message(R.string.error_script_missing_field))
                    ScriptValue.Field(field)
                }
                else -> throw PackageError(message(R.string.error_script_value))
            }
            when (op) {
                ScriptOp.SetField -> ScriptStep(op, target = target(), value = value("value"))
                ScriptOp.ReadData, ScriptOp.ReadOption -> ScriptStep(op, key(), target())
                ScriptOp.WriteData -> ScriptStep(op, key(), value = value("value"))
                ScriptOp.RemoveData -> ScriptStep(op, key())
                ScriptOp.ReadAsset -> {
                    val asset = json.textField("path", 190)
                    if (!validPackagePath(asset)) throw PackageError(message(R.string.error_script_asset_path))
                    ScriptStep(op, asset, target())
                }
                ScriptOp.Status -> ScriptStep(op, value = value("value"))
                ScriptOp.IfEqual -> {
                    val skip = json.opt("skip") as? Int ?: 0
                    if (skip !in 1 until steps.length() - index) throw PackageError(message(R.string.error_script_skip))
                    ScriptStep(op, value = value("value"), other = value("other"), skip = skip)
                }
            }
        }
    }
}

internal data class ScriptResult(val fields: Map<String, String>, val status: String?)

internal fun executeScript(store: IntegStore, app: MiniApp, steps: List<ScriptStep>, initial: Map<String, String>): ScriptResult {
    val run = ScriptRun(store, app, steps, initial)
    store.editScriptData(app) { data ->
        while (run.hasNext) run.step(data)
    }
    return run.result()
}

internal class ScriptRun(
    private val store: IntegStore,
    private val app: MiniApp,
    private val steps: List<ScriptStep>,
    initial: Map<String, String>
) {
    private val fields = initial.toMutableMap()
    private var status: String? = null
    private var index = 0

    val hasNext: Boolean get() = index < steps.size
    val line: Int get() = index + 1

    fun paused(script: String) = ScriptPause(script, line, steps.size, steps[index], fields.toMap(), status)
    fun replaceFields(updates: Map<String, String>) { fields.putAll(updates) }

    fun result() = ScriptResult(fields.toMap(), status)

    fun step(data: JSONObject) {
        val step = steps[index++]
        when (step.op) {
            ScriptOp.SetField -> fields[step.target] = resolve(step.value)
            ScriptOp.ReadData -> fields[step.target] = (data.opt(step.name) as? String).orEmpty().takeUtf16(INPUT_LIMIT)
            ScriptOp.WriteData -> data.put(step.name, resolve(step.value))
            ScriptOp.RemoveData -> data.remove(step.name)
            ScriptOp.ReadOption -> fields[step.target] = store.option(app, step.name)
            ScriptOp.ReadAsset -> {
                val file = store.dataFile(app, step.name) ?: throw PackageError(message(R.string.error_script_missing_file, step.name))
                if (file.length() > 32 * 1024) throw PackageError(message(R.string.error_script_asset_size))
                fields[step.target] = file.readText().takeUtf16(INPUT_LIMIT)
            }
            ScriptOp.Status -> status = resolve(step.value).takeUtf16(400)
            ScriptOp.IfEqual -> if (resolve(step.value) != resolve(step.other)) index += step.skip
        }
    }

    private fun resolve(value: ScriptValue): String = when (value) {
        is ScriptValue.Literal -> value.text
        is ScriptValue.Field -> fields[value.id].orEmpty()
    }
}

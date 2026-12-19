package io.integapp.android

import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.charset.CharacterCodingException

internal enum class ScriptOp(val wire: String, val numeric: Boolean = false) {
    SetField("field.set"), ReadData("data.get"), WriteData("data.put"), RemoveData("data.remove"),
    ReadAsset("asset.text"), ReadOption("option.get"), Status("status"),
    Trim("text.trim"), Length("text.length"), Upper("text.upper"), Lower("text.lower"), Concat("text.concat"),
    Add("math.add", true), Subtract("math.subtract", true), Multiply("math.multiply", true), Divide("math.divide", true),
    IfEqual("if.equal"), IfBlank("if.blank"), IfContains("if.contains"), IfGreater("if.greater", true), IfLess("if.less", true)
}

// Bound both precision and scale before constructing a BigDecimal. In particular,
// exponent notation could otherwise expand a short literal into a huge field.
private const val DECIMAL_LIMIT = 128
private val decimalPattern = Regex("""[+-]?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)""")

private fun scriptNumber(raw: String, line: Int, divisor: Boolean = false): BigDecimal {
    val text = raw.trim(' ', '\t', '\r', '\n')
    if (text.length > DECIMAL_LIMIT || !decimalPattern.matches(text)) {
        throw PackageError(message(R.string.error_script_number, line))
    }
    val number = BigDecimal(text)
    if (divisor && number.signum() == 0) throw PackageError(message(R.string.error_script_divide_zero, line))
    return number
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
    return try {
        val source = JSONTokener(file.readText())
        val root = source.nextValue()
        if (root !is JSONObject || source.nextClean() != '\u0000') throw PackageError(message(R.string.error_script_format))
        parseScripts(root.getJSONObject("scripts"), fields)
    } catch (_: JSONException) {
        throw PackageError(message(R.string.error_script_format))
    }
}

private fun parseScripts(scripts: JSONObject, fields: Set<String>): Map<String, List<ScriptStep>> {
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
                is String -> {
                    if (raw.length > INPUT_LIMIT) throw PackageError(message(R.string.error_script_text_length))
                    if (op.numeric) scriptNumber(raw, index + 1, divisor = op == ScriptOp.Divide && key == "other")
                    ScriptValue.Literal(raw)
                }
                is JSONObject -> {
                    val field = raw.textField("field", 40)
                    if (field !in fields || raw.length() != 1) throw PackageError(message(R.string.error_script_missing_field))
                    ScriptValue.Field(field)
                }
                else -> throw PackageError(message(R.string.error_script_value))
            }
            when (op) {
                ScriptOp.SetField, ScriptOp.Trim, ScriptOp.Length, ScriptOp.Upper, ScriptOp.Lower ->
                    ScriptStep(op, target = target(), value = value("value"))
                ScriptOp.Concat, ScriptOp.Add, ScriptOp.Subtract, ScriptOp.Multiply, ScriptOp.Divide ->
                    ScriptStep(op, target = target(), value = value("value"), other = value("other"))
                ScriptOp.ReadData, ScriptOp.ReadOption -> ScriptStep(op, key(), target())
                ScriptOp.WriteData -> ScriptStep(op, key(), value = value("value"))
                ScriptOp.RemoveData -> ScriptStep(op, key())
                ScriptOp.ReadAsset -> {
                    val asset = json.textField("path", 190)
                    if (!validPackagePath(asset)) throw PackageError(message(R.string.error_script_asset_path))
                    ScriptStep(op, asset, target())
                }
                ScriptOp.Status -> ScriptStep(op, value = value("value"))
                ScriptOp.IfEqual, ScriptOp.IfBlank, ScriptOp.IfContains, ScriptOp.IfGreater, ScriptOp.IfLess -> {
                    val skip = json.opt("skip") as? Int ?: 0
                    if (skip !in 1 until steps.length() - index) throw PackageError(message(R.string.error_script_skip))
                    val other = if (op == ScriptOp.IfBlank) ScriptValue.Literal("") else value("other")
                    ScriptStep(op, value = value("value"), other = other, skip = skip)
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
    private val steps: List<ScriptStep>,
    initial: Map<String, String>,
    private val readOption: (String) -> String,
    private val dataFile: (String) -> File?
) {
    constructor(store: IntegStore, app: MiniApp, steps: List<ScriptStep>, initial: Map<String, String>) :
        this(steps, initial, { store.option(app, it) }, { store.dataFile(app, it) })

    private val fields = initial.mapValuesTo(mutableMapOf()) { it.value.takeUtf16(INPUT_LIMIT) }
    private var status: String? = null
    private var index = 0

    val hasNext: Boolean get() = index < steps.size
    val line: Int get() = index + 1

    fun paused(script: String) = ScriptPause(script, line, steps.size, steps[index], fields.toMap(), status)
    fun replaceFields(updates: Map<String, String>) {
        for ((id, value) in updates) if (id in fields) fields[id] = value.takeUtf16(INPUT_LIMIT)
    }

    fun result() = ScriptResult(fields.toMap(), status)

    fun step(data: JSONObject) {
        val step = steps[index++]
        // Resolve both operands before overwriting the target (which can itself be a source).
        val value = resolve(step.value)
        val other = resolve(step.other)
        fun write(text: String) { fields[step.target] = text.takeUtf16(INPUT_LIMIT) }
        fun writeNumber(result: BigDecimal) {
            val text = result.stripTrailingZeros().toPlainString()
            if (text.length > DECIMAL_LIMIT) throw PackageError(message(R.string.error_script_number_size, index))
            write(text)
        }
        fun left() = scriptNumber(value, index)
        fun right() = scriptNumber(other, index, divisor = step.op == ScriptOp.Divide)
        fun condition(matches: Boolean) { if (!matches) index += step.skip }
        when (step.op) {
            ScriptOp.SetField -> write(value)
            ScriptOp.Trim -> write(value.trim())
            ScriptOp.Length -> write(value.codePointCount(0, value.length).toString())
            ScriptOp.Upper -> write(value.uppercase())
            ScriptOp.Lower -> write(value.lowercase())
            ScriptOp.Concat -> write(value + other)
            ScriptOp.Add -> writeNumber(left() + right())
            ScriptOp.Subtract -> writeNumber(left() - right())
            ScriptOp.Multiply -> writeNumber(left() * right())
            ScriptOp.Divide -> writeNumber(left().divide(right(), 12, RoundingMode.HALF_UP))
            ScriptOp.ReadData -> write((data.opt(step.name) as? String).orEmpty())
            ScriptOp.WriteData -> data.put(step.name, value)
            ScriptOp.RemoveData -> data.remove(step.name)
            ScriptOp.ReadOption -> write(readOption(step.name))
            ScriptOp.ReadAsset -> {
                val file = dataFile(step.name) ?: throw PackageError(message(R.string.error_script_missing_file, step.name))
                if (file.length() > 32 * 1024) throw PackageError(message(R.string.error_script_asset_size))
                val text = try {
                    file.readBytes().decodeToString(throwOnInvalidSequence = true)
                } catch (_: CharacterCodingException) {
                    throw PackageError(message(R.string.error_file_encoding))
                }
                write(text)
            }
            ScriptOp.Status -> status = value.takeUtf16(400)
            ScriptOp.IfEqual -> condition(value == other)
            ScriptOp.IfBlank -> condition(value.isBlank())
            ScriptOp.IfContains -> condition(other in value)
            ScriptOp.IfGreater -> condition(left() > right())
            ScriptOp.IfLess -> condition(left() < right())
        }
    }

    private fun resolve(value: ScriptValue): String = when (value) {
        is ScriptValue.Literal -> value.text
        is ScriptValue.Field -> fields[value.id].orEmpty()
    }
}

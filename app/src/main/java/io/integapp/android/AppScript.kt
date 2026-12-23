package io.integapp.android

import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.math.BigDecimal
import java.math.RoundingMode
import java.nio.charset.CharacterCodingException
import java.util.Locale

private const val SCRIPT_BUDGET = 1024
private const val LOOP_LIMIT = 64

internal enum class ScriptOp(val wire: String, val numeric: Boolean = false) {
    SetField("field.set"), ReadData("data.get"), WriteData("data.put"), RemoveData("data.remove"),
    ReadAsset("asset.text"), ReadOption("option.get"), Status("status"),
    Trim("text.trim"), Length("text.length"), Upper("text.upper"), Lower("text.lower"), Concat("text.concat"),
    Add("math.add", true), Subtract("math.subtract", true), Multiply("math.multiply", true), Divide("math.divide", true),
    IfEqual("if.equal"), IfBlank("if.blank"), IfContains("if.contains"), IfGreater("if.greater", true), IfLess("if.less", true),
    JsonGet("json.get"), JsonSet("json.set"), JsonKeys("json.keys"),
    ArrayGet("array.get"), ArraySet("array.set"), ArrayAppend("array.append"), ArrayLength("array.length"),
    Repeat("loop.repeat"), HttpsGet("https.get"), HttpsPost("https.post")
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
    val skip: Int = 0,
    val arrayIndex: ScriptValue = ScriptValue.Literal("")
)

internal fun loadScripts(
    assets: File,
    path: String,
    fields: Set<String>,
    permissions: Set<Capability> = emptySet(),
    locale: Locale = Locale.getDefault()
): Map<String, List<ScriptStep>> {
    if (!validPackagePath(path) || !path.endsWith(".json", ignoreCase = true)) throw PackageError(message(R.string.error_script_path))
    val file = File(assets, path)
    if (!file.isFile || file.length() !in 1..131072) throw PackageError(message(R.string.error_script_size))
    return try {
        val source = file.readBytes().decodeToString(throwOnInvalidSequence = true)
        val root = readBoundedJson(source.removePrefix("\uFEFF")) as? JSONObject ?: throw PackageError(message(R.string.error_script_format))
        parseScripts(root.getJSONObject("scripts"), fields, permissions, locale)
    } catch (_: JSONException) {
        throw PackageError(message(R.string.error_script_format))
    } catch (_: CharacterCodingException) {
        throw PackageError(message(R.string.error_script_format))
    }
}

private fun boundedInteger(raw: String, maximum: Int, line: Int): Int {
    if (raw.length in 1..3 && raw.all { it in '0'..'9' }) {
        val value = raw.toInt()
        if (value <= maximum) return value
    }
    throw PackageError(message(R.string.error_script_integer, line, maximum))
}

private fun parseScripts(
    scripts: JSONObject, fields: Set<String>, permissions: Set<Capability>, locale: Locale
): Map<String, List<ScriptStep>> {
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
            fun value(key: String): ScriptValue {
                val raw = json.opt(key)
                if (raw is JSONObject && raw.has("field")) {
                    val field = raw.textField("field", 40)
                    if (field !in fields || raw.length() != 1) throw PackageError(message(R.string.error_script_missing_field))
                    return ScriptValue.Field(field)
                }
                val literal = if (raw is Int && (key == "count" || key == "index")) raw.toString()
                    else localizedText(raw, locale) ?: throw PackageError(message(R.string.error_script_value))
                // A package must remain valid when the user switches languages.
                fun validate(text: String) {
                    if (text.length > INPUT_LIMIT) throw PackageError(message(R.string.error_script_text_length))
                    when {
                        op.numeric -> scriptNumber(text, index + 1, divisor = op == ScriptOp.Divide && key == "other")
                        key == "count" -> boundedInteger(text, LOOP_LIMIT, index + 1)
                        key == "index" -> boundedInteger(text, SCRIPT_JSON_LIMIT - 1, index + 1)
                        key == "url" -> scriptUrl(text)
                        key == "body" -> scriptBody(text)
                    }
                }
                if (raw is JSONObject) raw.keys().forEach { validate(raw.getString(it)) } else validate(literal)
                return ScriptValue.Literal(literal)
            }
            when (op) {
                ScriptOp.SetField, ScriptOp.Trim, ScriptOp.Length, ScriptOp.Upper, ScriptOp.Lower,
                ScriptOp.JsonKeys, ScriptOp.ArrayLength -> ScriptStep(op, target = target(), value = value("value"))
                ScriptOp.Concat, ScriptOp.Add, ScriptOp.Subtract, ScriptOp.Multiply, ScriptOp.Divide,
                ScriptOp.ArrayAppend -> ScriptStep(op, target = target(), value = value("value"), other = value("other"))
                ScriptOp.JsonGet, ScriptOp.JsonSet -> ScriptStep(
                    op, json.textField("key", 80), target(), value("value"),
                    if (op == ScriptOp.JsonSet) value("other") else ScriptValue.Literal("")
                )
                ScriptOp.ArrayGet, ScriptOp.ArraySet -> ScriptStep(
                    op, target = target(), value = value("value"), arrayIndex = value("index"),
                    other = if (op == ScriptOp.ArraySet) value("other") else ScriptValue.Literal("")
                )
                ScriptOp.Repeat -> {
                    val count = json.opt("steps") as? Int ?: 0
                    if (count !in 1 until steps.length() - index) throw PackageError(message(R.string.error_script_loop))
                    ScriptStep(op, value = value("count"), skip = count)
                }
                ScriptOp.HttpsGet, ScriptOp.HttpsPost -> {
                    if (Capability.Https !in permissions) throw PackageError(message(R.string.error_layout_permissions))
                    if (op == ScriptOp.HttpsGet && json.has("body")) throw PackageError(message(R.string.error_script_format))
                    ScriptStep(op, target = target(), value = value("url"),
                        other = if (op == ScriptOp.HttpsPost) value("body") else ScriptValue.Literal(""))
                }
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
        }.also(::validateLoops)
    }
}

// Keep source line numbers stable. A branch may skip the whole loop or the
// rest of one iteration, but never enter a body or leave an active loop.
private fun validateLoops(steps: List<ScriptStep>) {
    for ((header, loop) in steps.withIndex()) {
        if (loop.op != ScriptOp.Repeat) continue
        val body = (header + 1)..(header + loop.skip)
        for ((line, step) in steps.withIndex()) {
            if (step.skip == 0) continue
            val invalid = if (line in body) step.op == ScriptOp.Repeat || line + step.skip > body.last
                else line + step.skip + 1 in body
            if (invalid) throw PackageError(message(R.string.error_script_loop))
        }
    }
}

internal data class ScriptLoop(val firstLine: Int, val lastLine: Int, val count: Int, val iteration: Int = 1)
internal data class ScriptResult(val fields: Map<String, String>, val status: String?)

internal fun executeScript(
    store: IntegStore, app: MiniApp, steps: List<ScriptStep>, initial: Map<String, String>,
    connect: ScriptConnection = ::openScriptConnection, checkRunning: () -> Unit = {}
): ScriptResult {
    // Use the same optimistic transaction as the debugger. Never perform a
    // network request inside editScriptData, which holds the store monitor.
    val original = store.readScriptData(app)
    val data = JSONObject(original)
    val run = ScriptRun(store, app, steps, initial, connect, checkRunning)
    while (run.hasNext) {
        checkRunning()
        run.step(data)
    }
    checkRunning()
    store.commitScriptData(app, original, data)
    return run.result()
}

internal class ScriptRun(
    private val steps: List<ScriptStep>,
    initial: Map<String, String>,
    private val readOption: (String) -> String,
    private val dataFile: (String) -> File?,
    private val https: ScriptHttps = ScriptHttps(granted = { false })
) {
    constructor(
        store: IntegStore, app: MiniApp, steps: List<ScriptStep>, initial: Map<String, String>,
        connect: ScriptConnection = ::openScriptConnection, checkRunning: () -> Unit = {}
    ) : this(steps, initial, { store.option(app, it) }, { store.dataFile(app, it) },
        ScriptHttps({ Capability.Https in app.permissions && Capability.Https in store.grants(app) }, connect, checkRunning))

    private val fields = initial.mapValuesTo(mutableMapOf()) { it.value.takeUtf16(INPUT_LIMIT) }
    private var status: String? = null
    private var index = 0
    private var executed = 0
    private var loop: ScriptLoop? = null

    val hasNext: Boolean get() = index < steps.size
    val line: Int get() = index + 1

    fun paused(script: String) = ScriptPause(script, line, steps.size, steps[index], fields.toMap(), status, loop)
    fun replaceFields(updates: Map<String, String>) {
        for ((id, value) in updates) if (id in fields) fields[id] = value.takeUtf16(INPUT_LIMIT)
    }

    fun result() = ScriptResult(fields.toMap(), status)

    fun step(data: JSONObject) {
        if (++executed > SCRIPT_BUDGET) throw PackageError(message(R.string.error_script_budget, SCRIPT_BUDGET))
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
            ScriptOp.JsonGet, ScriptOp.JsonSet, ScriptOp.JsonKeys, ScriptOp.ArrayLength,
            ScriptOp.ArrayGet, ScriptOp.ArraySet, ScriptOp.ArrayAppend -> {
                val position = if (step.op == ScriptOp.ArrayGet || step.op == ScriptOp.ArraySet)
                    boundedInteger(resolve(step.arrayIndex), SCRIPT_JSON_LIMIT - 1, index) else 0
                write(scriptJsonResult(step, value, other, position, index))
            }
            ScriptOp.Repeat -> {
                val count = boundedInteger(value, LOOP_LIMIT, index)
                if (count == 0) index += step.skip
                else loop = ScriptLoop(index + 1, index + step.skip, count)
            }
            ScriptOp.HttpsGet -> write(https.request(value, null))
            ScriptOp.HttpsPost -> write(https.request(value, other))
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
        val active = loop
        if (active != null && index == active.lastLine) {
            if (active.iteration == active.count) loop = null
            else {
                index = active.firstLine - 1
                loop = active.copy(iteration = active.iteration + 1)
            }
        }
    }

    private fun resolve(value: ScriptValue): String = when (value) {
        is ScriptValue.Literal -> value.text
        is ScriptValue.Field -> fields[value.id].orEmpty()
    }
}

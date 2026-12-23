package io.integapp.android

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

internal const val SCRIPT_JSON_LIMIT = 512
private val jsonNumber = Regex("""-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?""")

// Android's nextValue() recurses without a depth limit, accepts comments and
// overwrites duplicate keys. Use the tokenizer only to decode quoted strings.
internal fun readBoundedJson(text: String, limit: Int = SCRIPT_JSON_LIMIT): Any = BoundedJsonReader(text, limit).read()

private class BoundedJsonReader(private val text: String, private val limit: Int) {
    private var pos = 0
    private fun invalid(): Nothing = throw JSONException("Invalid or oversized JSON")

    private fun peek(): Char {
        while (pos < text.length && text[pos] in " \t\r\n") pos++
        return text.getOrNull(pos) ?: '\u0000'
    }

    private fun consume(char: Char): Boolean {
        if (peek() != char) return false
        pos++
        return true
    }

    fun read(): Any {
        val result = value(0)
        peek()
        if (pos != text.length) invalid()
        return result
    }

    private fun string(): String {
        if (!consume('"')) invalid()
        val start = pos
        while (pos < text.length) {
            when (val c = text[pos++]) {
                '"' -> {
                    // Include the opening quote so a leading U+FEFF inside a string
                    // is not treated as a document BOM by Android's tokenizer.
                    val token = JSONTokener(text.substring(start - 1, pos))
                    token.next()
                    return token.nextString('"')
                }
                '\\' -> {
                    if (pos == text.length || text[pos++] !in "\"\\/bfnrtu") invalid()
                    if (text[pos - 1] == 'u') repeat(4) {
                        if (pos == text.length || text[pos++] !in "0123456789abcdefABCDEF") invalid()
                    }
                }
                else -> if (c < ' ') invalid()
            }
        }
        invalid()
    }

    private fun value(depth: Int): Any {
        if (depth >= 16 && peek() in "[{") invalid()
        if (consume('{')) {
            val obj = JSONObject()
            if (consume('}')) return obj
            do {
                val key = string()
                if (obj.length() >= limit || obj.has(key) || !consume(':')) invalid()
                obj.put(key, value(depth + 1))
            } while (consume(','))
            if (!consume('}')) invalid()
            return obj
        }
        if (consume('[')) {
            val array = JSONArray()
            if (consume(']')) return array
            do {
                if (array.length() >= limit) invalid()
                array.put(value(depth + 1))
            } while (consume(','))
            if (!consume(']')) invalid()
            return array
        }
        if (peek() == '"') return string()
        val start = pos
        while (pos < text.length && text[pos] !in " \t\r\n,]}") pos++
        return when (val token = text.substring(start, pos)) {
            "true" -> true
            "false" -> false
            "null" -> JSONObject.NULL
            else -> {
                if (token.length > 128 || !jsonNumber.matches(token)) invalid()
                token.toIntOrNull() ?: token.toLongOrNull()
                    ?: token.toBigDecimalOrNull()?.takeIf { it.scale() in -128..128 } ?: invalid()
            }
        }
    }
}

internal fun scriptJsonResult(step: ScriptStep, text: String, other: String, index: Int, line: Int): String {
    fun invalid(): Nothing = throw PackageError(message(R.string.error_script_json, line))
    fun display(value: Any?): String = if (value == null || value === JSONObject.NULL) "" else value.toString()
    val source = try { readBoundedJson(text) } catch (_: JSONException) { invalid() }
    val result = when (step.op) {
        ScriptOp.JsonGet, ScriptOp.JsonSet, ScriptOp.JsonKeys -> {
            val obj = source as? JSONObject ?: invalid()
            when (step.op) {
                ScriptOp.JsonGet -> display(obj.opt(step.name))
                ScriptOp.JsonKeys -> JSONArray(obj.keys().asSequence().sorted().toList()).toString()
                else -> {
                    if (!obj.has(step.name) && obj.length() == SCRIPT_JSON_LIMIT) invalid()
                    obj.put(step.name, other).toString()
                }
            }
        }
        else -> {
            val array = source as? JSONArray ?: invalid()
            when (step.op) {
                ScriptOp.ArrayLength -> array.length().toString()
                ScriptOp.ArrayAppend -> {
                    if (array.length() == SCRIPT_JSON_LIMIT) invalid()
                    array.put(other).toString()
                }
                else -> {
                    if (index !in 0 until array.length()) throw PackageError(message(R.string.error_script_index, line))
                    if (step.op == ScriptOp.ArrayGet) display(array.get(index)) else array.put(index, other).toString()
                }
            }
        }
    }
    // Truncating JSON would store an unusable document.
    if (result.length > INPUT_LIMIT) throw PackageError(message(R.string.error_script_text_length))
    return result
}

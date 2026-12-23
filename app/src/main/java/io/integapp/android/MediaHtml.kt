package io.integapp.android

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em

private val htmlStyles = mapOf(
    "b" to SpanStyle(fontWeight = FontWeight.Bold), "strong" to SpanStyle(fontWeight = FontWeight.Bold),
    "i" to SpanStyle(fontStyle = FontStyle.Italic), "em" to SpanStyle(fontStyle = FontStyle.Italic),
    "u" to SpanStyle(textDecoration = TextDecoration.Underline),
    "s" to SpanStyle(textDecoration = TextDecoration.LineThrough),
    "del" to SpanStyle(textDecoration = TextDecoration.LineThrough),
    "code" to SpanStyle(fontFamily = FontFamily.Monospace),
    "h1" to SpanStyle(fontWeight = FontWeight.Bold, fontSize = 1.5f.em),
    "h2" to SpanStyle(fontWeight = FontWeight.Bold, fontSize = 1.3f.em),
    "h3" to SpanStyle(fontWeight = FontWeight.Bold, fontSize = 1.15f.em)
)
private val blocks = setOf("p", "div", "li", "h1", "h2", "h3")
private val hidden = setOf("script", "style", "head", "iframe", "object", "svg")
private val entity = Regex("&(?:amp|lt|gt|quot|apos|nbsp|#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6});")

private fun decodeEntity(value: String): String = when (value) {
    "&amp;" -> "&"
    "&lt;" -> "<"
    "&gt;" -> ">"
    "&quot;" -> "\""
    "&apos;" -> "'"
    "&nbsp;" -> "\u00a0"
    else -> {
        val code = if (value[2] == 'x' || value[2] == 'X') value.substring(3, value.lastIndex).toInt(16)
        else value.substring(2, value.lastIndex).toInt()
        if (code !in 32..0x10ffff || code in 0x7f..0x9f || code in 0xd800..0xdfff ||
            code in 0x202a..0x202e || code in 0x2066..0x2069
        ) "\ufffd" else String(Character.toChars(code))
    }
}

// Ignore attributes, even if their quoted values contain '>'. Never interpret them as resources.
private fun tagEnd(text: String, start: Int): Int {
    var quote: Char? = null
    for (index in start until text.length) {
        val c = text[index]
        if (quote != null) {
            if (c == quote) quote = null
        } else if (c == '\'' || c == '"') quote = c
        else if (c == '>') return index
    }
    return -1
}

/** A small, nonrecursive formatting language. Only text and native span styles reach Compose. */
internal fun mediaHtml(raw: String): AnnotatedString = buildAnnotatedString {
    val text = raw.takeUtf16(INPUT_LIMIT)
    val opened = ArrayDeque<String>()
    var styles = 0
    var lineStart = true
    var i = 0
    while (i < text.length) {
        val c = text[i]
        if (c == '&') {
            val match = entity.matchAt(text, i)
            if (match != null) {
                append(decodeEntity(match.value))
                lineStart = false
                i += match.value.length
                continue
            }
        }
        if (c != '<' || i == text.lastIndex || !(text[i + 1].isLetter() || text[i + 1] in "/!?")) {
            append(c)
            lineStart = c == '\n' || c == '\r'
            i++
            continue
        }
        if (text.startsWith("<!--", i)) {
            val end = text.indexOf("-->", i + 4)
            if (end < 0) break
            i = end + 3
            continue
        }
        val end = tagEnd(text, i + 1)
        if (end < 0) break
        val closing = text[i + 1] == '/'
        val nameStart = i + if (closing) 2 else 1
        var nameEnd = nameStart
        while (nameEnd < end && !text[nameEnd].isWhitespace() && text[nameEnd] != '/') nameEnd++
        val tag = text.substring(nameStart, nameEnd).lowercase()
        val single = text[end - 1] == '/'
        i = end + 1
        if (!closing && !single && tag in hidden) {
            val close = text.indexOf("</$tag>", i, ignoreCase = true)
            if (close < 0) break
            i = close + tag.length + 3
            continue
        }
        if (closing && opened.lastOrNull() == tag) {
            opened.removeLast()
            pop()
        }
        if ((!closing && tag == "br") || (!lineStart && tag in blocks)) {
            append('\n')
            lineStart = true
        }
        if (closing || single) continue
        if (tag == "li") {
            append("• ")
            lineStart = false
        }
        val style = htmlStyles[tag]
        if (style != null && opened.size < 16 && styles < 256) {
            pushStyle(style)
            opened.addLast(tag)
            styles++
        }
    }
}

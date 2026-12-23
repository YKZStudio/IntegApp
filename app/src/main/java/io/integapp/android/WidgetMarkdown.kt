package io.integapp.android

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em

private val inlineMarkdown = Regex("""`([^`]+)`|\*\*([^*]+)\*\*|\*([^*]+)\*""")

/** Deliberately text only: no HTML, resource loading, URI handlers or recursive markup. */
internal fun widgetMarkdown(raw: String): AnnotatedString = buildAnnotatedString {
    raw.takeUtf16(INPUT_LIMIT).lineSequence().forEachIndexed { index, line ->
        if (index > 0) append('\n')
        val level = when {
            line.startsWith("# ") -> 1
            line.startsWith("## ") -> 2
            line.startsWith("### ") -> 3
            else -> 0
        }
        val body = when {
            level != 0 -> line.drop(level + 1)
            line.startsWith("- ") || line.startsWith("* ") -> "• " + line.drop(2)
            else -> line
        }
        if (level > 0) pushStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = (1.7f - level * 0.16f).em))
        var end = 0
        for (match in inlineMarkdown.findAll(body)) {
            append(body.substring(end, match.range.first))
            val style = when {
                match.groups[1] != null -> SpanStyle(fontFamily = FontFamily.Monospace)
                match.groups[2] != null -> SpanStyle(fontWeight = FontWeight.Bold)
                else -> SpanStyle(fontStyle = FontStyle.Italic)
            }
            withStyle(style) { append(match.groupValues.drop(1).first { it.isNotEmpty() }) }
            end = match.range.last + 1
        }
        append(body.substring(end))
        if (level > 0) pop()
    }
}

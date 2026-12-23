package io.integapp.android

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.util.Locale

private val hexPattern = Regex("#[a-fA-F0-9]{6}")

internal fun parseHex(input: String): Color? =
    input.trim().takeIf(hexPattern::matches)?.let { Color(it.substring(1).toLong(16) or 0xFF000000L) }

private fun Color.hex(): String = String.format(Locale.ROOT, "#%06X", toArgb() and 0xFFFFFF)

private fun Color.hsv(): FloatArray = FloatArray(3).also { android.graphics.Color.colorToHSV(toArgb(), it) }

internal fun colorSchemeFor(accent: Color, dark: Boolean): ColorScheme {
    val hsv = accent.hsv()
    val hue = hsv[0]
    val saturation = hsv[1]
    fun tone(lightness: Float, strength: Float) = Color.hsl(hue, saturation * strength, lightness)
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = accent,
        onPrimary = if (accent.luminance() > 0.179f) Color.Black else Color.White,
        primaryContainer = tone(if (dark) .28f else .89f, .72f),
        onPrimaryContainer = tone(if (dark) .96f else .12f, .4f),
        secondary = tone(if (dark) .77f else .32f, .38f),
        onSecondary = tone(if (dark) .13f else .98f, .2f),
        secondaryContainer = tone(if (dark) .24f else .9f, .43f),
        onSecondaryContainer = tone(if (dark) .94f else .13f, .26f),
        tertiary = Color.hsl((hue + 48f) % 360f, saturation * .48f, if (dark) .76f else .33f),
        tertiaryContainer = Color.hsl((hue + 48f) % 360f, saturation * .44f, if (dark) .26f else .89f),
        onTertiaryContainer = tone(if (dark) .94f else .13f, .25f),
        background = tone(if (dark) .085f else .977f, .18f),
        onBackground = tone(if (dark) .94f else .13f, .23f),
        surface = tone(if (dark) .085f else .977f, .18f),
        onSurface = tone(if (dark) .94f else .13f, .23f),
        surfaceContainerLow = tone(if (dark) .115f else .966f, .18f),
        surfaceContainer = tone(if (dark) .145f else .945f, .2f),
        surfaceContainerHigh = tone(if (dark) .19f else .915f, .22f),
        surfaceVariant = tone(if (dark) .25f else .89f, .22f),
        onSurfaceVariant = tone(if (dark) .81f else .28f, .18f),
        outline = tone(if (dark) .62f else .44f, .15f),
        outlineVariant = tone(if (dark) .34f else .76f, .15f)
    )
}

@Composable
internal fun CustomColorDialog(initial: Color, onDismiss: () -> Unit, onSave: (Color) -> Unit) {
    var hue by remember { mutableStateOf(initial.hsv()[0]) }
    var saturation by remember { mutableStateOf(initial.hsv()[1]) }
    var value by remember { mutableStateOf(initial.hsv()[2]) }
    var hex by remember { mutableStateOf(initial.hex()) }
    val parsed = parseHex(hex)
    fun update(h: Float, s: Float, v: Float) {
        hue = h
        saturation = s
        value = v
        hex = Color.hsv(hue, saturation, value).hex()
    }
    val spectrumLabel = stringResource(R.string.color_saturation_value)
    val hueLabel = stringResource(R.string.color_hue)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.color_custom_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Canvas(
                    Modifier.fillMaxWidth().height(108.dp).clip(RoundedCornerShape(12.dp))
                        .semantics { contentDescription = spectrumLabel }
                        .pickColor { x, y -> update(hue, x, 1f - y) }
                ) {
                    drawRect(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hue, 1f, 1f))))
                    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
                    val point = Offset(saturation * size.width, (1f - value) * size.height)
                    drawCircle(Color.Black, 7.dp.toPx(), point, style = Stroke(3.dp.toPx()))
                    drawCircle(Color.White, 7.dp.toPx(), point, style = Stroke(1.dp.toPx()))
                }
                Canvas(
                    Modifier.fillMaxWidth().height(32.dp).clip(RoundedCornerShape(12.dp))
                        .semantics { contentDescription = hueLabel }
                        .pickColor { x, _ -> update(x * 359.99f, saturation, value) }
                ) {
                    drawRect(Brush.horizontalGradient((0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) }))
                    val x = hue / 360f * size.width
                    drawLine(Color.Black, Offset(x, 0f), Offset(x, size.height), 4.dp.toPx())
                    drawLine(Color.White, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = hex,
                        onValueChange = { text ->
                            hex = text.take(7)
                            parseHex(hex)?.hsv()?.let { (h, s, v) ->
                                if (s > 0f) hue = h
                                saturation = s
                                value = v
                            }
                        },
                        modifier = Modifier.weight(1f), singleLine = true,
                        label = { Text(stringResource(R.string.color_hex)) }, placeholder = { Text("#123456") },
                        isError = hex.isNotEmpty() && parsed == null
                    )
                    Spacer(Modifier.size(36.dp).background(parsed ?: Color.hsv(hue, saturation, value), RoundedCornerShape(9.dp)))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = parsed != null, onClick = { parsed?.let(onSave) }) { Text(stringResource(R.string.color_apply)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun Modifier.pickColor(update: (Float, Float) -> Unit): Modifier {
    val onPick by androidx.compose.runtime.rememberUpdatedState(update)
    return pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            fun pick(at: Offset) = onPick(
                (at.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                (at.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
            )
            pick(down.position)
            down.consume()
            drag(down.id) {
                pick(it.position)
                it.consume()
            }
        }
    }
}

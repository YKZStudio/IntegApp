package io.integapp.android

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2

/** A normalized height above the bottom edge, or a fraction of a pie. Keep the original number for the legend. */
internal data class DisplayPoint(val name: String, val value: String, val fraction: Float)
internal data class DisplaySeries(val points: List<DisplayPoint>, val zero: Float)

internal fun displaySeries(raw: String, pie: Boolean): DisplaySeries? {
    val entries = raw.takeUtf16(INPUT_LIMIT).lineSequence().mapNotNull { line ->
        val colon = line.lastIndexOfAny(charArrayOf(':', '：'))
        if (colon < 1) return@mapNotNull null
        val name = line.substring(0, colon).trim()
        val value = line.substring(colon + 1).trim()
        val number = value.toDoubleOrNull() ?: return@mapNotNull null
        if (name.isEmpty() || !number.isFinite() || pie && number < 0) return@mapNotNull null
        Triple(name, value, number)
    }.take(24).toList()
    if (entries.isEmpty()) return null

    // Normalize before adding or subtracting: even two finite Double.MAX_VALUE inputs can overflow.
    val scale = entries.maxOf { abs(it.third) }.takeIf { it > 0.0 } ?: 1.0
    val values = entries.map { it.third / scale }
    val low = minOf(0.0, values.min())
    val span = if (pie) values.sum() else maxOf(0.0, values.max()) - low
    if (pie && span == 0.0) return null
    val divisor = if (span == 0.0) 1.0 else span
    val points = entries.mapIndexed { index, (label, text, _) ->
        DisplayPoint(label, text, ((values[index] - low) / divisor).toFloat())
    }
    return DisplaySeries(points, (-low / divisor).toFloat())
}

@Composable
internal fun DisplayChart(kind: String, text: String, enabled: Boolean) {
    val pie = kind == "pieChart"
    val series = remember(pie, text) { displaySeries(text, pie) }
    if (series == null) {
        Text(stringResource(R.string.display_no_chart), style = MaterialTheme.typography.bodyMedium)
        return
    }
    val points = series.points
    val colors = MaterialTheme.colorScheme
    val palette = listOf(colors.primary, colors.tertiary, colors.secondary, colors.error, colors.inversePrimary)
    var selected by remember(kind, series) { mutableIntStateOf(0) }
    val legend = rememberLazyListState()
    val current = points[selected]
    LaunchedEffect(series, selected) { legend.scrollToItem(selected) }
    Surface(Modifier.fillMaxWidth(), color = colors.surfaceContainerLow, shape = MaterialTheme.shapes.large) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${current.name}: ${current.value}", Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                maxLines = 3, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
            Box(Modifier.fillMaxWidth().height(166.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.matchParentSize().padding(9.dp).pointerInput(series, kind, enabled) {
                    if (!enabled) return@pointerInput
                    detectTapGestures { tap ->
                        if (pie) {
                            val x = tap.x - size.width / 2f
                            val y = tap.y - size.height / 2f
                            val radius = minOf(size.width, size.height) / 2f
                            if (x * x + y * y > radius * radius) return@detectTapGestures
                            val turn = (atan2(x.toDouble(), -y.toDouble()) / (2 * PI) + 1) % 1
                            var sum = 0.0
                            val slice = points.indexOfFirst { sum += it.fraction; turn < sum }
                            if (slice >= 0) selected = slice
                        } else if (size.width > 0) {
                            selected = (tap.x / size.width * points.size).toInt().coerceIn(points.indices)
                        }
                    }
                }) {
                    if (pie) drawDonut(points, selected, palette)
                    else drawPlot(series, selected, kind == "lineChart", colors.primary, colors.outlineVariant)
                }
                if (pie) Text(displayPercent(current.fraction), style = MaterialTheme.typography.titleLarge)
            }
            // All values are reachable with a keyboard or screen reader, without targeting small marks.
            LazyRow(state = legend, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(points.size) { index ->
                    val item = points[index]
                    Surface(
                        selected = selected == index, enabled = enabled, onClick = { selected = index },
                        shape = MaterialTheme.shapes.medium,
                        color = if (selected == index) colors.secondaryContainer else colors.surfaceContainerHigh
                    ) {
                        Row(
                            Modifier.heightIn(min = 48.dp).widthIn(max = 220.dp).padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            if (pie) Spacer(Modifier.size(10.dp).background(palette[index % palette.size], CircleShape))
                            Text("${item.name}: ${item.value}", maxLines = 2, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawDonut(points: List<DisplayPoint>, selected: Int, palette: List<Color>) {
    val diameter = size.minDimension * .76f
    val corner = center - Offset(diameter / 2, diameter / 2)
    var start = -90f
    points.forEachIndexed { index, point ->
        val sweep = 360f * point.fraction
        val width = if (index == selected) .29f else .20f
        drawArc(palette[index % palette.size], start, sweep, false, corner, Size(diameter, diameter),
            style = Stroke(width * diameter))
        start += sweep
    }
}

private fun DrawScope.drawPlot(series: DisplaySeries, selected: Int, line: Boolean, ink: Color, grid: Color) {
    val step = size.width / series.points.size
    val zero = size.height * (1 - series.zero)
    repeat(5) { tick ->
        val y = size.height * tick / 4
        drawLine(grid, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
    }
    drawLine(ink.copy(alpha = .6f), Offset(0f, zero), Offset(size.width, zero), 1.dp.toPx())
    var previous: Offset? = null
    series.points.forEachIndexed { index, point ->
        val x = (index + .5f) * step
        val y = size.height * (1 - point.fraction)
        val position = Offset(x, y)
        val focused = index == selected
        if (line) {
            previous?.let { drawLine(ink, it, position, 2.dp.toPx()) }
            previous = position
            drawCircle(ink, (if (focused) 5.dp else 3.dp).toPx(), position)
        } else {
            val width = step * .66f
            drawRect(if (focused) ink else ink.copy(alpha = .58f), Offset(x - width / 2, minOf(y, zero)),
                Size(width, abs(y - zero)))
        }
        if (focused) drawCircle(ink, 8.dp.toPx(), position, style = Stroke(1.5.dp.toPx()))
    }
}

package io.integapp.android

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Two normalized 15-bit coordinates plus a stroke-start flag. At most 8 KiB per saved pad. */
internal class MediaDrawing(saved: IntArray = intArrayOf()) {
    private val points = saved.copyOf(2048)
    var size by mutableIntStateOf(saved.size.coerceAtMost(points.size))
        private set
    val full get() = size == points.size

    fun save() = points.copyOf(size)
    fun first(index: Int) = points[index] < 0
    fun point(index: Int): Offset {
        val packed = points[index]
        return Offset((packed ushr 15 and 32767) / 32767f, (packed and 32767) / 32767f)
    }

    fun add(x: Float, y: Float, start: Boolean) {
        if (full || !x.isFinite() || !y.isFinite() || (!start && size == 0)) return
        fun unit(value: Float) = (value.coerceIn(0f, 1f) * 32767).roundToInt()
        val packed = (unit(x) shl 15) or unit(y)
        if (!start && (points[size - 1] and Int.MAX_VALUE) == packed) return
        points[size] = if (start) packed or Int.MIN_VALUE else packed
        size++
    }

    fun undo() {
        if (size == 0) return
        var index = size - 1
        while (index > 0 && !first(index)) index--
        size = index
    }

    fun clear() { size = 0 }
}

private val drawingSaver = Saver<MediaDrawing, IntArray>(save = { it.save() }, restore = { MediaDrawing(it) })

@Composable
internal fun MediaDrawingPad(label: String, enabled: Boolean) {
    val drawing = rememberSaveable(saver = drawingSaver) { MediaDrawing() }
    val shape = MaterialTheme.shapes.medium
    val color = MaterialTheme.colorScheme.onSurface
    Canvas(
        Modifier.fillMaxWidth().widthIn(min = 220.dp).height(220.dp).clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline, shape)
            .semantics { contentDescription = label }
            .pointerInput(drawing, enabled) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown()
                    if (drawing.full) return@awaitEachGesture
                    down.consume()
                    drawing.add(down.position.x / size.width, down.position.y / size.height, start = true)
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed) break
                        change.consume()
                        drawing.add(change.position.x / size.width, change.position.y / size.height, start = false)
                        if (!change.pressed) break
                    }
                }
            }
    ) {
        val width = 3.dp.toPx()
        var previous = Offset.Zero
        repeat(drawing.size) { index ->
            val point = drawing.point(index)
            val position = Offset(point.x * size.width, point.y * size.height)
            if (drawing.first(index)) drawCircle(color, width / 2, position)
            else drawLine(color, previous, position, strokeWidth = width, cap = StrokeCap.Round)
            previous = position
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val active = enabled && drawing.size > 0
        OutlinedButton(onClick = drawing::undo, enabled = active) { Text(stringResource(R.string.media_undo)) }
        OutlinedButton(onClick = drawing::clear, enabled = active) { Text(stringResource(R.string.media_clear)) }
    }
    if (drawing.full) Text(stringResource(R.string.media_pad_full), style = MaterialTheme.typography.bodyMedium)
}

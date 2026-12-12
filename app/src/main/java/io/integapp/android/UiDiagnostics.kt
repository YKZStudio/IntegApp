package io.integapp.android

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlin.math.roundToInt

internal val LocalDeveloperTools = staticCompositionLocalOf { DeveloperTools() }
internal fun Int.scaled(scale: Float): Int = (this * scale).roundToInt()

@Composable
internal fun Modifier.layoutOutline(horizontalPadding: Dp = 0.dp, verticalPadding: Dp = 0.dp, guides: Boolean = false): Modifier {
    if (!LocalDeveloperTools.current.layoutBorders) return this
    return drawWithContent {
        drawContent()
        val w = size.width
        val h = size.height
        if (w < 1f || h < 1f) return@drawWithContent
        val px = horizontalPadding.toPx().coerceAtMost(w / 2)
        val py = verticalPadding.toPx().coerceAtMost(h / 2)
        val pink = Color(0x55DF32DF)
        if (px > 0) {
            drawRect(pink, size = Size(px, h))
            drawRect(pink, Offset(w - px, 0f), Size(px, h))
        }
        if (py > 0) {
            drawRect(pink, size = Size(w, py))
            drawRect(pink, Offset(0f, h - py), Size(w, py))
        }
        val width = 1.dp.toPx()
        val blue = Color(0xD12765DD)
        drawRect(blue, Offset(width / 2, width / 2),
            Size((w - width).coerceAtLeast(0f), (h - width).coerceAtLeast(0f)), style = Stroke(width))
        val corner = minOf(5.dp.toPx(), w / 2)
        for (y in listOf(0f, h)) {
            drawLine(blue, Offset(0f, y), Offset(corner, y), width * 2)
            drawLine(blue, Offset(w - corner, y), Offset(w, y), width * 2)
            if (guides) drawLine(Color(0xBFEE392A), Offset(0f, y), Offset(w, y), width)
        }
        if (guides) {
            val dashed = PathEffect.dashPathEffect(floatArrayOf(8f, 7f))
            drawLine(blue.copy(alpha = .35f), Offset.Zero, Offset(w, h), width, pathEffect = dashed)
            drawLine(blue.copy(alpha = .35f), Offset(w, 0f), Offset(0f, h), width, pathEffect = dashed)
        }
    }
}

@Composable
internal fun DiagnosticSurface(tools: DeveloperTools, content: @Composable () -> Unit) {
    var points by remember { mutableStateOf(emptyList<Offset>()) }
    var trail by remember { mutableStateOf(emptyList<Offset>()) }
    var flash by remember { mutableStateOf(false) }
    val redraws = remember { Channel<Unit>(Channel.CONFLATED) }
    LaunchedEffect(tools.showDraws) {
        flash = false
        if (tools.showDraws) redraws.receiveAsFlow().collectLatest {
            flash = true
            delay(130)
            flash = false
        }
    }
    LaunchedEffect(tools.showTouches, tools.pointerLocation) {
        if (!tools.pointerLocation) trail = emptyList()
        if (!tools.showTouches && !tools.pointerLocation) points = emptyList()
    }
    val pointerMonitor = if (tools.showTouches || tools.pointerLocation) Modifier.pointerInput(tools.pointerLocation) {
        awaitPointerEventScope {
            while (true) {
                val updates = awaitPointerEvent(PointerEventPass.Initial).changes
                val pressed = updates.filter { it.pressed }.map { it.position }
                val start = points.isEmpty()
                points = pressed
                if (tools.pointerLocation && pressed.isNotEmpty()) {
                    trail = if (start) listOf(pressed.first()) else (trail + pressed.first()).takeLast(72)
                }
            }
        }
    } else Modifier

    Box(Modifier.fillMaxSize().then(pointerMonitor)) {
        // Keep content at the same composition location when diagnostics are toggled.
        Box(if (tools.showDraws) Modifier.graphicsLayer().drawWithContent {
            drawContent()
            redraws.trySend(Unit)
        } else Modifier) { content() }
        if (!tools.showTouches && !tools.pointerLocation && !tools.showDraws) return@Box
        Canvas(Modifier.matchParentSize().graphicsLayer()) {
            if (tools.showDraws && flash) drawRect(Color(0x36E400D7))
            if (tools.pointerLocation) {
                val color = Color(0xD4006CDE)
                trail.zipWithNext().forEach { (a, b) -> drawLine(color, a, b, 2.dp.toPx()) }
                points.firstOrNull()?.let { point ->
                    drawLine(color, Offset(point.x, 0f), Offset(point.x, size.height), 1.dp.toPx())
                    drawLine(color, Offset(0f, point.y), Offset(size.width, point.y), 1.dp.toPx())
                }
            }
            if (tools.showTouches) for (point in points) {
                drawCircle(Color.White.copy(alpha = .8f), 10.dp.toPx(), point)
                drawCircle(Color(0xFF2169C5), 10.dp.toPx(), point, style = Stroke(1.5.dp.toPx()))
            }
        }
        if (tools.pointerLocation && trail.isNotEmpty()) {
            val point = trail.last()
            Text(
                stringResource(R.string.dev_pointer_position, point.x.roundToInt(), point.y.roundToInt(), points.size),
                Modifier.align(Alignment.TopStart).safeDrawingPadding().background(Color(0xDD172337)).padding(4.dp),
                color = Color.White, style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

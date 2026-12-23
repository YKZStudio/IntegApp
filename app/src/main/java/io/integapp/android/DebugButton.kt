package io.integapp.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** Fractions of the available travel, not screen pixels. Zero is always physical left/top. */
internal data class DebugPosition(val x: Float = 0f, val y: Float = 1f) : Alignment {
    override fun align(size: IntSize, space: IntSize, layoutDirection: LayoutDirection) = IntOffset(
        ((space.width - size.width).coerceAtLeast(0) * x).roundToInt(),
        ((space.height - size.height).coerceAtLeast(0) * y).roundToInt()
    )

    fun moved(dx: Float, dy: Float, space: IntSize, button: IntSize) = normalized(
        if (space.width > button.width) x + dx / (space.width - button.width) else x,
        if (space.height > button.height) y + dy / (space.height - button.height) else y
    )

    companion object {
        fun normalized(x: Float, y: Float) = DebugPosition(
            if (x.isFinite()) x.coerceIn(0f, 1f) else 0f,
            if (y.isFinite()) y.coerceIn(0f, 1f) else 1f
        )
    }
}

internal data class DebugButtonStyle(
    val position: DebugPosition = DebugPosition(),
    val active: Int = 0x00582F,
    val inactive: Int = 0x980F21
) {
    fun rgb(allowed: Boolean): Int = (if (allowed) active else inactive) and 0xFFFFFF
}

@Composable
internal fun DebugBadge(rgb: Int) {
    val color = Color(rgb or 0xFF000000.toInt())
    Text("debug", Modifier.background(color.copy(alpha = 0.8f), RoundedCornerShape(50))
        .padding(horizontal = 12.dp, vertical = 5.dp), maxLines = 1,
        color = if (color.luminance() > 0.179f) Color.Black else Color.White,
        style = MaterialTheme.typography.labelLarge)
}

internal fun overlayInset(height: Dp, console: Dp, bars: Dp): Dp =
    maxOf(console, bars).coerceAtMost((height - 48.dp).coerceAtLeast(0.dp))

/** Use the bottom edge, moving alongside the button when possible, otherwise just above it. */
internal data class FeedbackAlignment(val position: DebugPosition, val button: IntSize) : Alignment {
    override fun align(size: IntSize, space: IntSize, layoutDirection: LayoutDirection): IntOffset {
        val bottom = Alignment.BottomCenter.align(size, space, layoutDirection)
        if (button == IntSize.Zero) return bottom
        val anchor = position.align(button, space, layoutDirection)
        val right = anchor.x + button.width
        if (bottom.y >= anchor.y + button.height || bottom.x >= right || bottom.x + size.width <= anchor.x) return bottom
        return when {
            space.width - right >= size.width -> IntOffset(right, bottom.y)
            anchor.x >= size.width -> IntOffset(anchor.x - size.width, bottom.y)
            else -> IntOffset(bottom.x, (anchor.y - size.height).coerceAtLeast(0))
        }
    }
}

/** Overlay bounds exclude fixed bottom controls, but never shrink or push app content. */
@Composable
internal fun RunnerOverlay(
    style: DebugButtonStyle, policy: ConsolePolicy, expanded: Boolean, status: String,
    onToggle: () -> Unit, onMove: (DebugPosition) -> Unit, modifier: Modifier,
    feedback: @Composable () -> Unit
) {
    val allowed = policy == ConsolePolicy.Available
    val action = stringResource(if (expanded) R.string.console_hide else R.string.console_show)
    val save by rememberUpdatedState(onMove)
    BoxWithConstraints(modifier.padding(horizontal = 6.dp)) {
        val space = IntSize(constraints.maxWidth, constraints.maxHeight)
        var size by remember { mutableStateOf(IntSize.Zero) }
        var drag by remember(space, size, style.position, expanded, allowed) { mutableStateOf<DebugPosition?>(null) }
        val position = drag ?: style.position
        val visible = policy != ConsolePolicy.Hidden
        Box(Modifier.align(FeedbackAlignment(position, if (visible) size else IntSize.Zero))) { feedback() }
        if (!visible) return@BoxWithConstraints
        val input = if (!allowed) {
            // Never activate an app action directly under an inert badge.
            Modifier.pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
            }.semantics(mergeDescendants = true) {
                role = Role.Button
                stateDescription = status
                disabled()
            }
        } else {
            Modifier.pointerInput(space, size, style.position, expanded) {
                if (!expanded) detectDragGestures(
                    onDragEnd = { drag?.let(save); drag = null },
                    onDragCancel = { drag = null }
                ) { change, amount ->
                    change.consume()
                    drag = (drag ?: style.position).moved(amount.x, amount.y, space, size)
                }
            }.clickable(role = Role.Button, onClickLabel = action, onClick = onToggle).semantics {
                stateDescription = status
                liveRegion = LiveRegionMode.Polite
            }
        }
        Box(Modifier.align(position).onSizeChanged { size = it }.then(input)
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp), contentAlignment = Alignment.Center) {
            DebugBadge(style.rgb(allowed))
        }
    }
}

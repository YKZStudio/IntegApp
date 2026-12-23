package io.integapp.android

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.util.Locale

internal val displayActions: Set<String> = setOf("assistChip", "listItem", "topAppBar", "banner")
internal val displayContentRequired: Set<String> = setOf(
    "circularProgress", "table", "barChart", "lineChart", "pieChart", "carousel",
    "tooltip", "toast", "snackbar", "marquee", "selectableText"
)
internal val displayKinds: Set<String> = displayActions + displayContentRequired + setOf(
    "badge", "avatar", "icon", "loading", "skeleton", "analogClock", "digitalClock", "chronometer"
)

internal data class DisplayWidget(
    val kind: String, val label: String, val text: String?, val source: String?, val range: IntRange, val script: String?
) : NativeWidget

@Composable
internal fun WidgetHost.Display(widget: DisplayWidget) {
    val text = widget.source?.let { value(it) } ?: widget.text.orEmpty()
    val label = widget.label
    when (widget.kind) {
        in displayActions -> DisplayAction(widget, text, enabled) { event(widget.script) }
        "badge", "avatar", "icon" -> DisplayMark(widget.kind, label, text)
        "loading", "skeleton" -> LoadingStatus(widget.kind, label, text)
        "circularProgress" -> ProgressRing(label, displayProgress(text, widget.range))
        "analogClock", "digitalClock", "chronometer" -> DisplayClock(widget.kind, label, text, enabled)
        "toast", "snackbar", "tooltip", "selectableText", "marquee" -> DisplayFeedback(widget.kind, label, text, enabled)
        // A pager or lazy row must also get a finite viewport inside horizontal containers.
        else -> Column(Modifier.widthIn(max = 1024.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            when (widget.kind) {
                "table" -> DisplayTable(text, enabled)
                "carousel" -> DisplayCarousel(text, enabled)
                "barChart", "lineChart", "pieChart" -> DisplayChart(widget.kind, text, enabled)
            }
        }
    }
}

@Composable
internal fun DisplayCaption(label: String, text: String, large: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium)
        if (text.isNotBlank()) {
            Text(text, style = MaterialTheme.typography.bodyMedium, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun DisplayAction(widget: DisplayWidget, text: String, enabled: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val chip = widget.kind == "assistChip"
    val bar = widget.kind == "topAppBar"
    val action = widget.script != null
    val shape = when {
        chip -> MaterialTheme.shapes.small
        bar -> MaterialTheme.shapes.medium
        else -> MaterialTheme.shapes.large
    }
    val container = when (widget.kind) {
        "banner" -> colors.tertiaryContainer
        "assistChip" -> colors.secondaryContainer
        "topAppBar" -> colors.primaryContainer
        else -> colors.surfaceContainerLow
    }
    // Omit click semantics altogether on an informational row, not just a no-op callback.
    Surface(shape = shape, color = container) {
        val clickable = if (action) Modifier.clickable(enabled, role = Role.Button, onClick = onClick) else Modifier
        Row(
            (if (chip) Modifier else Modifier.fillMaxWidth()).then(clickable)
                .semantics(mergeDescendants = true) { if (bar) heading() }
                .heightIn(min = if (bar) 64.dp else 48.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (widget.kind == "banner") Icon(Icons.Filled.Info, contentDescription = null)
            Box(Modifier.weight(1f, fill = !chip)) { DisplayCaption(widget.label, text, large = bar) }
            if (action) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}

@Composable
private fun DisplayMark(kind: String, label: String, text: String) {
    val colors = MaterialTheme.colorScheme
    val detail = text.trim()
    Row(
        Modifier.semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        when (kind) {
            "badge" -> {
                if (detail.isNotEmpty()) Text(label, Modifier.weight(1f, fill = false))
                Surface(
                    Modifier.widthIn(max = 180.dp), shape = CircleShape, color = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer
                ) {
                    Text(detail.ifEmpty { label }, Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                return@Row
            }
            "avatar" -> Box(Modifier.clearAndSetSemantics {}) { MonogramBadge(detail.ifEmpty { label }, 46) }
            else -> {
                val icon = when (detail.lowercase(Locale.ROOT)) {
                    "star" -> Icons.Filled.Star
                    "favorite" -> Icons.Filled.Favorite
                    "warning" -> Icons.Filled.Warning
                    "check" -> Icons.Filled.CheckCircle
                    "home" -> Icons.Filled.Home
                    "person" -> Icons.Filled.Person
                    "settings" -> Icons.Filled.Settings
                    "search" -> Icons.Filled.Search
                    "notifications" -> Icons.Filled.Notifications
                    "lock" -> Icons.Filled.Lock
                    else -> Icons.Filled.Info
                }
                Icon(icon, null, Modifier.size(30.dp), tint = colors.primary)
            }
        }
        Text(label, style = MaterialTheme.typography.titleMedium)
    }
}

internal fun displayProgress(text: String, range: IntRange): Float {
    val value = text.trim().toDoubleOrNull()?.takeIf { it.isFinite() } ?: return 0f
    return ((value - range.first) / (range.last - range.first)).coerceIn(0.0, 1.0).toFloat()
}

@Composable
internal fun displayPercent(fraction: Float): String {
    val locale = LocalConfiguration.current.locales[0]
    return remember(locale) { NumberFormat.getPercentInstance(locale) }.format(fraction.toDouble())
}

@Composable
private fun ProgressRing(label: String, fraction: Float) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        CircularProgressIndicator(progress = { fraction }, modifier = Modifier.size(52.dp))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text(displayPercent(fraction), Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun LoadingStatus(kind: String, label: String, text: String) {
    val colors = MaterialTheme.colorScheme
    val track = colors.surfaceContainerHighest
    val primary = colors.primary
    val skeleton = kind == "skeleton"
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.progressSemantics(),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (skeleton) {
            Spacer(Modifier.size(48.dp).background(track, CircleShape))
        } else {
            // These are package-authored statuses, not a host operation with a guaranteed end.
            val angle = remember { Animatable(0f) }
            LaunchedEffect(Unit) {
                if (ValueAnimator.areAnimatorsEnabled()) angle.animateTo(720f, tween(1500, easing = LinearEasing))
            }
            Canvas(Modifier.size(40.dp).padding(3.dp)) {
                val stroke = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(track, style = stroke)
                drawArc(primary, angle.value - 90f, 235f, false, style = stroke)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            DisplayCaption(label, text.ifBlank { stringResource(R.string.display_loading) })
            if (skeleton) for (width in listOf(.95f, .64f)) {
                Spacer(Modifier.fillMaxWidth(width).height(10.dp).background(track, CircleShape))
            }
        }
    }
}

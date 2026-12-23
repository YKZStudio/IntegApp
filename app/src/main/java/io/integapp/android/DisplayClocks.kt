package io.integapp.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.util.TypedValue
import android.widget.Chronometer
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import java.util.Calendar
import java.util.Date
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun DisplayClock(kind: String, label: String, text: String, enabled: Boolean) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        if (kind == "chronometer") {
            Stopwatch(label, text, enabled)
        } else {
            val context = LocalContext.current
            var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
            // Share Android's minute broadcasts; never schedule a per-clock polling loop.
            LifecycleStartEffect(context) {
                now = System.currentTimeMillis()
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) { now = System.currentTimeMillis() }
                }
                val times = IntentFilter(Intent.ACTION_TIME_TICK).apply {
                    addAction(Intent.ACTION_TIME_CHANGED)
                    addAction(Intent.ACTION_TIMEZONE_CHANGED)
                }
                ContextCompat.registerReceiver(context, receiver, times, ContextCompat.RECEIVER_NOT_EXPORTED)
                onStopOrDispose { context.unregisterReceiver(receiver) }
            }
            Row(
                Modifier.padding(14.dp).semantics(mergeDescendants = true) {},
                horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                if (kind == "analogClock") Dial(now)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    DisplayCaption(label, text)
                    Text(DateFormat.getTimeFormat(context).format(Date(now)), style = MaterialTheme.typography.headlineMedium)
                }
            }
        }
    }
}

@Composable
private fun Dial(now: Long) {
    val colors = MaterialTheme.colorScheme
    val time = remember(now) { Calendar.getInstance().apply { timeInMillis = now } }
    val minute = time.get(Calendar.MINUTE)
    val hour = time.get(Calendar.HOUR) + minute / 60f
    Canvas(Modifier.size(96.dp)) {
        val radius = size.minDimension / 2f
        fun point(turns: Float, distance: Float): Offset {
            val angle = 2 * PI * turns
            return center + Offset(sin(angle).toFloat(), -cos(angle).toFloat()) * (radius * distance)
        }
        drawCircle(colors.secondaryContainer)
        repeat(12) { index ->
            drawCircle(colors.onSecondaryContainer, (if (index % 3 == 0) 2.dp else 1.dp).toPx(), point(index / 12f, .85f))
        }
        drawLine(colors.onSecondaryContainer, center, point(hour / 12f, .48f), 4.dp.toPx(), StrokeCap.Round)
        drawLine(colors.primary, center, point(minute / 60f, .72f), 2.dp.toPx(), StrokeCap.Round)
        drawCircle(colors.onSecondaryContainer, 3.dp.toPx())
    }
}

@Composable
private fun Stopwatch(label: String, text: String, enabled: Boolean) {
    var elapsed by rememberSaveable { mutableLongStateOf(0L) }
    var started by rememberSaveable { mutableStateOf<Long?>(null) }
    val since = started
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val color = MaterialTheme.colorScheme.onSurface.toArgb()
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        DisplayCaption(label, text)
        // The base survives scrolling/rotation; only a started, visible view needs to tick.
        if (since != null && lifecycle.isAtLeast(Lifecycle.State.STARTED)) {
            AndroidView(
                factory = { context -> Chronometer(context).apply { setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f) } },
                onReset = null,
                onRelease = { it.stop() },
                update = { view ->
                    view.setTextColor(color)
                    view.base = since - elapsed
                    view.start()
                }
            )
        } else {
            Text(DateUtils.formatElapsedTime(elapsed / 1000), style = MaterialTheme.typography.headlineMedium)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = enabled, onClick = {
                val now = SystemClock.elapsedRealtime()
                if (since == null) started = now else {
                    elapsed += (now - since).coerceAtLeast(0L)
                    started = null
                }
            }) {
                Text(stringResource(when {
                    since != null -> R.string.display_pause
                    elapsed > 0 -> R.string.display_resume
                    else -> R.string.display_start
                }))
            }
            TextButton(enabled = enabled && (elapsed > 0 || since != null), onClick = { started = null; elapsed = 0L }) {
                Text(stringResource(R.string.display_reset))
            }
        }
    }
}

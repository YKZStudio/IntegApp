package io.integapp.android

import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt

internal fun SharedPreferences.readDebugButton(): DebugButtonStyle {
    val defaults = DebugButtonStyle()
    return DebugButtonStyle(
        DebugPosition.normalized(getFloat("debugButtonX", defaults.position.x), getFloat("debugButtonY", defaults.position.y)),
        getInt("debugButtonActive", defaults.active) and 0xFFFFFF,
        getInt("debugButtonInactive", defaults.inactive) and 0xFFFFFF
    )
}

internal fun SharedPreferences.Editor.writeDebugButton(style: DebugButtonStyle) {
    putFloat("debugButtonX", style.position.x)
    putFloat("debugButtonY", style.position.y)
    putInt("debugButtonActive", style.rgb(true))
    putInt("debugButtonInactive", style.rgb(false))
}

@Composable
internal fun DebugButtonSettings(host: HostState) {
    val current by host.debugButton.collectAsState()
    var show by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(R.string.debug_button_settings)
    OutlinedButton(onClick = { show = true }, modifier = Modifier.fillMaxWidth()) { Text(title) }
    if (!show) return

    var x by rememberSaveable { mutableFloatStateOf(current.position.x) }
    var y by rememberSaveable { mutableFloatStateOf(current.position.y) }
    var active by rememberSaveable { mutableIntStateOf(current.active) }
    var inactive by rememberSaveable { mutableIntStateOf(current.inactive) }
    var picking by rememberSaveable { mutableStateOf<Boolean?>(null) }
    val draft = DebugButtonStyle(DebugPosition.normalized(x, y), active, inactive)
    AlertDialog(
        onDismissRequest = { show = false }, title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Box(Modifier.fillMaxWidth().height(106.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.medium)
                    .padding(6.dp), contentAlignment = draft.position) { DebugBadge(active) }
                Spacer(Modifier.height(12.dp))
                AxisSlider(stringResource(R.string.debug_button_x, (x * 100).roundToInt()), x) { x = it }
                AxisSlider(stringResource(R.string.debug_button_y, (y * 100).roundToInt()), y) { y = it }
                for (allowed in listOf(true, false)) {
                    val rgb = draft.rgb(allowed)
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        .clickable(role = Role.Button) { picking = allowed },
                        verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(if (allowed) R.string.debug_button_active else R.string.debug_button_inactive))
                            Text(String.format(Locale.ROOT, "#%06X", rgb), style = MaterialTheme.typography.bodySmall)
                        }
                        DebugBadge(rgb)
                    }
                }
                TextButton(onClick = {
                    val defaults = DebugButtonStyle()
                    x = defaults.position.x
                    y = defaults.position.y
                    active = defaults.active
                    inactive = defaults.inactive
                }) { Text(stringResource(R.string.debug_button_reset)) }
            }
        },
        confirmButton = {
            TextButton(onClick = { host.setDebugButton(draft); show = false }) { Text(stringResource(R.string.debug_button_apply)) }
        },
        dismissButton = { TextButton(onClick = { show = false }) { Text(stringResource(R.string.cancel)) } }
    )
    picking?.let { allowed ->
        CustomColorDialog(Color(draft.rgb(allowed) or 0xFF000000.toInt()), onDismiss = { picking = null }) {
            val rgb = it.toArgb() and 0xFFFFFF
            if (allowed) active = rgb else inactive = rgb
            picking = null
        }
    }
}

@Composable
private fun AxisSlider(label: String, value: Float, change: (Float) -> Unit) {
    Text(label, style = MaterialTheme.typography.bodyMedium)
    Slider(value = value, onValueChange = { change((it * 100).roundToInt() / 100f) },
        modifier = Modifier.semantics { contentDescription = label })
}

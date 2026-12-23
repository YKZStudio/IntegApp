package io.integapp.android

import android.animation.ValueAnimator
import android.widget.Toast
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private fun String.preview(limit: Int): String {
    val line = trim().replace('\n', ' ').replace('\r', ' ').replace('\t', ' ')
    return if (line.length <= limit) line else line.takeUtf16(limit - 1) + "…"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DisplayFeedback(kind: String, label: String, text: String, enabled: Boolean) {
    val content = text.ifBlank { stringResource(R.string.widget_empty) }
    val message = remember(content) { content.preview(240) }
    when (kind) {
        "toast" -> {
            val context = LocalContext.current
            var toast by remember(context) { mutableStateOf<Toast?>(null) }
            DisposableEffect(context) { onDispose { toast?.cancel() } }
            OutlinedButton(enabled = enabled, onClick = {
                toast?.cancel()
                toast = Toast.makeText(context, message, Toast.LENGTH_SHORT).also { it.show() }
            }) { Text(label) }
        }
        "snackbar" -> {
            val host = remember { SnackbarHostState() }
            val scope = rememberCoroutineScope()
            val close = stringResource(R.string.close)
            OutlinedButton(enabled = enabled, onClick = {
                host.currentSnackbarData?.dismiss()
                scope.launch { host.showSnackbar(message, actionLabel = close, duration = SnackbarDuration.Short) }
            }) { Text(label) }
            SnackbarHost(host)
        }
        "tooltip" -> {
            val state = rememberTooltipState()
            val scope = rememberCoroutineScope()
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = { PlainTooltip { Text(message, maxLines = 8, overflow = TextOverflow.Ellipsis) } },
                state = state, enableUserInput = enabled
            ) {
                OutlinedButton(enabled = enabled, onClick = { scope.launch { state.show() } }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Info, null)
                        Text(label)
                    }
                }
            }
        }
        "selectableText" -> {
            Text(label, style = MaterialTheme.typography.titleMedium)
            SelectableBody(content, enabled)
        }
        "marquee" -> {
            var expanded by remember { mutableStateOf(false) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                IconButton(enabled = enabled, onClick = { expanded = !expanded }) {
                    Icon(
                        if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                        stringResource(if (expanded) R.string.display_collapse else R.string.display_expand)
                    )
                }
            }
            if (expanded) {
                SelectableBody(content, enabled)
            } else {
                val motion = if (ValueAnimator.areAnimatorsEnabled()) Modifier.basicMarquee(iterations = 1, velocity = 80.dp)
                    else Modifier
                Text(remember(content) { content.preview(120) }, motion, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun SelectableBody(text: String, enabled: Boolean) {
    val modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp).verticalScroll(rememberScrollState())
    if (enabled) SelectionContainer { Text(text, modifier) } else Text(text, modifier)
}

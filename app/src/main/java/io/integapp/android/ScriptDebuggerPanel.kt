package io.integapp.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal const val ConsoleDenied = "Permission denied: this app disallows debugging."
private val ConsoleWhite = Color(0xFFDCE5EB)
private val ConsoleGreen = Color(0xFF83E3AC)
private val ConsoleCyan = Color(0xFF71D9FF)
private val ConsoleWarning = Color(0xFFFF9FA8)
private val ConsoleNumber = Color(0xFFF7BE82)
private val ConsoleSurface = Color(0xFF0B0D10)
private val ConsoleInput = Color(0xFF15191E)
private val consoleStyle = TextStyle(
    color = ConsoleWhite, fontFamily = FontFamily(Font(R.font.maple_mono_regular)),
    fontSize = 11.sp, lineHeight = 14.sp
)

private data class TerminalLine(val text: String, val color: Color = ConsoleWhite, val command: Boolean = false)

/**
 * Console for integrated apps.
 *
 * The pane is mounted by the runner as a *weighted* column child, so it always keeps a
 * measurable height no matter how tall the integrated app layout is. It used to be an
 * unweighted `fillMaxHeight` sibling, which collapsed to nothing whenever the host
 * column was measured with fixed height constraints - that is why enabling interactive
 * debugging produced no visible console.
 */
@Composable
internal fun ScriptDebuggerPanel(
    allowed: Boolean,
    state: DebuggerState,
    lan: LanDebugState,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    execute: (String) -> String,
    modifier: Modifier = Modifier
) {
    val denied = stringResource(R.string.console_denied)
    val hint = stringResource(R.string.console_help_hint)
    val lanFailed = (lan as? LanDebugState.Failed)?.reason?.resolve()
    var entries by remember(allowed) {
        mutableStateOf(
            if (allowed) listOf(TerminalLine("IntegApp console · $hint", ConsoleCyan))
            else listOf(TerminalLine(denied, ConsoleWarning))
        )
    }
    var history by remember { mutableStateOf(emptyList<String>()) }
    var historyIndex by remember { mutableStateOf(0) }
    var input by remember { mutableStateOf("") }
    val scroll = rememberLazyListState()
    fun add(vararg lines: TerminalLine) { entries = (entries + lines).takeLast(96) }
    fun submit() {
        val command = input.trim()
        if (command.isEmpty()) return
        history = (history + command).takeLast(40)
        historyIndex = history.size
        input = ""
        if (allowed && command.equals("clear", ignoreCase = true)) {
            entries = emptyList()
            return
        }
        val reply = if (allowed) execute(command) else denied
        add(TerminalLine("> $command", ConsoleCyan, true))
        if (reply.isNotBlank()) {
            add(
                TerminalLine(
                    reply.limitDebugOutput(),
                    if (reply.startsWith("Error") || reply.startsWith("Permission denied") || reply.startsWith("Unknown"))
                        ConsoleWarning else ConsoleWhite
                )
            )
        }
    }
    val pause = state.pause
    LaunchedEffect(expanded, pause?.script, pause?.line) {
        if (allowed && expanded && pause != null) {
            add(TerminalLine("Paused · ${pause.script}:${pause.line}/${pause.totalLines}  ${pause.instruction.op.wire}", ConsoleGreen))
        }
    }
    LaunchedEffect(lan, allowed) {
        if (!allowed) return@LaunchedEffect
        when (lan) {
            is LanDebugState.Ready -> add(
                TerminalLine("LAN ${lan.address}:${lan.port}\nToken: ${lan.token}\nTLS fingerprint: ${lan.fingerprint}", ConsoleGreen)
            )
            is LanDebugState.Failed -> lanFailed?.let { add(TerminalLine(it, ConsoleWarning)) }
            else -> Unit
        }
    }
    LaunchedEffect(entries, expanded) {
        if (expanded && entries.isNotEmpty()) scroll.scrollToItem(entries.lastIndex)
    }

    val colors = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth()) {
        Surface(
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = if (expanded) 0.dp else 20.dp, bottomEnd = if (expanded) 0.dp else 20.dp),
            color = colors.surfaceContainerHigh,
            contentColor = colors.onSurface
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Kicker(stringResource(R.string.console_name), Modifier.weight(1f))
                MetaChip(
                    consoleStatus(state, allowed),
                    container = when {
                        !allowed -> colors.errorContainer
                        pause != null -> colors.tertiaryContainer
                        else -> colors.surfaceVariant
                    },
                    content = when {
                        !allowed -> colors.onErrorContainer
                        pause != null -> colors.onTertiaryContainer
                        else -> colors.onSurfaceVariant
                    }
                )
                IconButton(onClick = { onExpandedChange(!expanded) }) {
                    Icon(
                        if (expanded) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                        contentDescription = stringResource(if (expanded) R.string.console_hide else R.string.console_show),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        if (!expanded) return@Column
        Column(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp)).background(ConsoleSurface)) {
            SelectionContainer(Modifier.fillMaxWidth().weight(1f)) {
                LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), state = scroll) {
                    items(entries) { line ->
                        if (line.command) BasicText(highlight(line.text), style = consoleStyle)
                        else BasicText(line.text, style = consoleStyle.copy(color = line.color))
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().background(ConsoleInput).padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BasicText("> ", style = consoleStyle.copy(color = ConsoleGreen))
                BasicTextField(
                    value = input,
                    onValueChange = { input = it.takeUtf16(512) },
                    singleLine = true,
                    textStyle = consoleStyle,
                    cursorBrush = SolidColor(ConsoleGreen),
                    visualTransformation = VisualTransformation { TransformedText(highlight(it.text), OffsetMapping.Identity) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { submit() }),
                    modifier = Modifier.weight(1f).onPreviewKeyEvent {
                        if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (it.key) {
                            Key.Enter, Key.NumPadEnter -> { submit(); true }
                            Key.DirectionUp, Key.DirectionDown -> {
                                if (history.isEmpty()) return@onPreviewKeyEvent false
                                val delta = if (it.key == Key.DirectionUp) -1 else 1
                                historyIndex = (historyIndex + delta).coerceIn(0, history.size)
                                input = history.getOrNull(historyIndex).orEmpty()
                                true
                            }
                            else -> false
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun consoleStatus(state: DebuggerState, allowed: Boolean): String = when {
    !allowed -> stringResource(R.string.app_debuggable_denied)
    state.pause != null -> stringResource(R.string.console_paused, state.pause.script)
    state.script != null -> stringResource(R.string.console_running, state.script ?: "")
    else -> stringResource(R.string.console_idle)
}

private val terminalTokens = Regex(""""(?:[^"\\]|\\.)*"|'[^']*'|\b\d+\b|\b[\w.:-]+\b""")

private fun highlight(text: String): AnnotatedString = buildAnnotatedString {
    append(text)
    terminalTokens.findAll(text).forEachIndexed { index, match ->
        val color = when {
            match.value.first().isDigit() -> ConsoleNumber
            match.value.startsWith('"') || match.value.startsWith('\'') -> ConsoleGreen
            index == 0 -> ConsoleCyan
            else -> ConsoleWhite
        }
        addStyle(SpanStyle(color), match.range.first, match.range.last + 1)
    }
}

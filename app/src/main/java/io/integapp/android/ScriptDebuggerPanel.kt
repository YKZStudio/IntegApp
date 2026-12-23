package io.integapp.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.ui.text.style.TextOverflow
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

/** Keep terminal state in memory while collapsed, never in saved instance state. */
@Composable
internal fun ScriptDebuggerPanel(
    state: DebuggerState,
    lan: LanDebugState,
    expanded: Boolean,
    execute: (String) -> String,
    modifier: Modifier = Modifier
) {
    val hint = stringResource(R.string.console_help_hint)
    val lanFailed = (lan as? LanDebugState.Failed)?.reason?.resolve()
    var entries by remember { mutableStateOf(listOf(TerminalLine("IntegApp console · $hint", ConsoleCyan))) }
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
        if (command.equals("clear", ignoreCase = true)) {
            entries = emptyList()
            return
        }
        val reply = execute(command)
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
    // Record a pause once, including one reached while the panel is closed.
    LaunchedEffect(pause?.script, pause?.line, pause?.loop) {
        if (pause != null) {
            add(TerminalLine("Paused · ${pause.script}:${pause.line}/${pause.totalLines}  ${pause.operation}", ConsoleGreen))
        }
    }
    LaunchedEffect(lan) {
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

    if (!expanded) return
    val status = consoleStatus(state)
    // Keep touches in blank console areas from falling through to the app below.
    Column(modifier.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }) {
        // The unweighted command bar gets measured first, even with a landscape IME.
        BoxWithConstraints(
            Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                .background(ConsoleSurface)
        ) {
            val compact = maxHeight < 80.dp
            Column(Modifier.fillMaxSize()) {
                if (!compact) Text(
                    "${stringResource(R.string.console_name)} · $status",
                    modifier = Modifier.fillMaxWidth().background(ConsoleInput).padding(horizontal = 12.dp, vertical = 6.dp),
                    color = if (pause == null) ConsoleWhite else ConsoleGreen,
                    style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                SelectionContainer(Modifier.fillMaxWidth().weight(1f)) {
                    LazyColumn(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = if (compact) 0.dp else 6.dp),
                        state = scroll
                    ) {
                        items(entries) { line ->
                            if (line.command) BasicText(highlight(line.text), style = consoleStyle)
                            else BasicText(line.text, style = consoleStyle.copy(color = line.color))
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().background(ConsoleInput).padding(start = 12.dp)) {
            val commandLabel = stringResource(R.string.console_command)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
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
                    decorationBox = { field ->
                        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(end = 8.dp), contentAlignment = Alignment.CenterStart) {
                            field()
                        }
                    },
                    modifier = Modifier.weight(1f).semantics { contentDescription = commandLabel }.onPreviewKeyEvent {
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
internal fun consoleStatus(state: DebuggerState): String = when {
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

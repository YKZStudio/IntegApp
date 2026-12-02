package io.integapp.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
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
private val consoleStyle = TextStyle(
    color = ConsoleWhite, fontFamily = FontFamily(Font(R.font.maple_mono_regular)),
    fontSize = 11.sp, lineHeight = 14.sp
)

private data class TerminalLine(val text: String, val color: Color = ConsoleWhite, val command: Boolean = false)

@Composable
internal fun ScriptDebuggerPanel(
    allowed: Boolean,
    state: DebuggerState,
    lan: LanDebugState,
    execute: (String) -> String,
    modifier: Modifier = Modifier
) {
    var entries by remember(allowed) {
        mutableStateOf(listOf(TerminalLine(if (allowed) "IntegApp console · type help" else ConsoleDenied,
            if (allowed) ConsoleCyan else ConsoleWarning)))
    }
    var history by remember { mutableStateOf(emptyList<String>()) }
    var historyIndex by remember { mutableStateOf(0) }
    var input by remember { mutableStateOf("") }
    val scroll = rememberLazyListState()
    fun add(vararg lines: TerminalLine) { entries = (entries + lines).takeLast(64) }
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
        val reply = if (allowed) execute(command) else ConsoleDenied
        add(TerminalLine("> $command", ConsoleCyan, true))
        if (reply.isNotBlank()) add(TerminalLine(reply.take(16_000),
            if (reply.startsWith("Error") || reply.startsWith("Permission denied") || reply.startsWith("Unknown"))
                ConsoleWarning else ConsoleWhite))
    }
    val pause = state.pause
    LaunchedEffect(pause?.script, pause?.line) {
        if (allowed && pause != null) {
            add(TerminalLine("Paused · ${pause.script}:${pause.line}/${pause.totalLines}  ${pause.instruction.op.wire}", ConsoleGreen))
        }
    }
    LaunchedEffect(lan, allowed) {
        if (!allowed) return@LaunchedEffect
        when (lan) {
            is LanDebugState.Ready -> add(TerminalLine(
                "LAN ${lan.address}:${lan.port}\nToken: ${lan.token}\nTLS fingerprint: ${lan.fingerprint}", ConsoleGreen))
            is LanDebugState.Failed -> add(TerminalLine("Error: could not start LAN debugging on this network.", ConsoleWarning))
            else -> Unit
        }
    }
    LaunchedEffect(entries) { if (entries.isNotEmpty()) scroll.scrollToItem(entries.lastIndex) }
    Column(modifier.fillMaxWidth().background(Color.Black)) {
        SelectionContainer(Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 3.dp), state = scroll) {
                items(entries) { line ->
                    if (line.command) BasicText(highlight(line.text), style = consoleStyle)
                    else BasicText(line.text, style = consoleStyle.copy(color = line.color))
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().background(Color(0xFF13181B)).padding(horizontal = 7.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BasicText("> ", style = consoleStyle.copy(color = ConsoleGreen))
            BasicTextField(
                value = input,
                onValueChange = { input = it.take(512) },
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

package io.integapp.android

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import kotlin.coroutines.coroutineContext
import java.util.Locale

private const val DEBUG_OUTPUT_LIMIT = 16_000

internal fun String.limitDebugOutput(notice: String = "\n… [output truncated]"): String =
    if (length <= DEBUG_OUTPUT_LIMIT) this else takeUtf16(DEBUG_OUTPUT_LIMIT - notice.length) + notice

internal data class ScriptPause(
    val script: String,
    val line: Int,
    val totalLines: Int,
    val instruction: ScriptStep,
    val fields: Map<String, String>,
    val status: String?,
    val loop: ScriptLoop? = null
) {
    val operation: String get() = instruction.op.wire + (loop?.let { " · loop ${it.iteration}/${it.count}" } ?: "")
}

internal data class DebuggerState(
    val script: String? = null,
    val pause: ScriptPause? = null,
    val pauseEachStep: Boolean = true
)

internal class ScriptDebugStopped : CancellationException()

internal class ScriptDebugger(private val pauseInitially: Boolean = true) {
    private val current = MutableStateFlow(DebuggerState(pauseEachStep = pauseInitially))
    val state = current.asStateFlow()

    private var edits = mutableMapOf<String, String>()
    private var gate: CompletableDeferred<Map<String, String>>? = null
    private var breakpoint: Int? = null
    private var stopping = false

    @Synchronized
    fun begin(script: String) {
        check(current.value.script == null)
        stopping = false
        current.value = current.value.copy(script = script)
    }

    @Synchronized
    fun end() {
        gate?.cancel()
        gate = null
        edits.clear()
        // A branch can skip the requested breakpoint. Running to it was a one-shot
        // command, not a request to disable stepping for subsequent scripts.
        val state = current.value
        current.value = state.copy(script = null, pause = null, pauseEachStep = state.pauseEachStep || breakpoint != null)
        breakpoint = null
    }

    suspend fun beforeInstruction(frame: ScriptPause) = beforeInstruction(frame.line) { frame }

    // Copy the fields only when stopping, not at every instruction in continuous mode.
    suspend fun beforeInstruction(line: Int, frame: () -> ScriptPause): Map<String, String> {
        val wait = synchronized(this) {
            ensureRunning()
            val state = current.value
            if (state.pauseEachStep || breakpoint == line) {
                breakpoint = null
                edits.clear()
                CompletableDeferred<Map<String, String>>().also {
                    gate = it
                    current.value = state.copy(pause = frame(), pauseEachStep = true)
                }
            } else null
        }
        val changes = wait?.await().orEmpty()
        ensureRunning()
        return changes
    }

    @Synchronized
    fun ensureRunning() {
        if (stopping) throw ScriptDebugStopped()
    }

    @Synchronized
    fun stop(resetSession: Boolean = false) {
        stopping = true
        // The master switch ends the session. A local `stop` only ends the run.
        if (resetSession) breakpoint = null
        resume(if (resetSession) pauseInitially else current.value.pauseEachStep)
    }

    @Synchronized
    fun command(line: String): String {
        if (line.length > 512) return "Command is too long."
        val parts = line.trim().split(Regex("\\s+"), limit = 2)
        val verb = parts.first().lowercase(Locale.ROOT)
        if (parts.size > 1 && verb !in setOf("break", "get", "set")) return "Unexpected arguments. Type help."
        val state = current.value
        return when (verb) {
            "help" -> "help · status · vars · get FIELD · set FIELD VALUE · next · continue · pause · break N · stop"
            "status" -> state.pause?.let { "${it.script} paused at ${it.line}/${it.totalLines}: ${it.operation}" }
                ?: state.script?.let { "$it running" }
                ?: if (state.pauseEachStep) "Idle. Pause on each instruction is armed." else "Idle. Continuous mode."
            "vars" -> state.pause?.let { frame ->
                buildString {
                    for ((key, value) in frame.fields) {
                        if (isNotEmpty()) append('\n')
                        append(key).append(" = ").append(JSONObject.quote(value))
                        if (length > DEBUG_OUTPUT_LIMIT) break
                    }
                }.limitDebugOutput("\n… [output truncated; use get FIELD]").ifEmpty { "No input variables." }
            } ?: "No paused script."
            "get" -> {
                val field = parts.getOrNull(1)
                val frame = state.pause
                if (frame == null) "No paused script."
                else if (field == null || field !in frame.fields) "Unknown field. Use vars."
                else "$field = ${JSONObject.quote(frame.fields.getValue(field))}"
            }
            "set" -> {
                val args = parts.getOrNull(1)?.split(Regex("\\s+"), limit = 2).orEmpty()
                val frame = state.pause
                val key = args.firstOrNull()
                if (frame == null) "No paused script."
                else if (args.size != 2 || key == null || key !in frame.fields) "Usage: set FIELD VALUE"
                else {
                    val value = args[1].takeUtf16(INPUT_LIMIT)
                    edits[key] = value
                    current.value = state.copy(pause = frame.copy(fields = frame.fields + (key to value)))
                    "$key = ${JSONObject.quote(value)}"
                }
            }
            "next" -> if (state.pause == null) "No paused script." else {
                resume(pauseEachStep = true)
                "Executing one instruction."
            }
            "continue" -> {
                breakpoint = null
                resume(pauseEachStep = false)
                "Continuous mode."
            }
            "pause" -> {
                breakpoint = null
                current.value = state.copy(pauseEachStep = true)
                "Pause armed for the next instruction."
            }
            "break" -> {
                val n = parts.getOrNull(1)?.toIntOrNull()
                val frame = state.pause
                val repeats = frame?.loop?.let { n != null && n in it.firstLine..it.lastLine && it.iteration < it.count } == true
                if (frame == null || n == null || (!repeats && n !in (frame.line + 1)..frame.totalLines)) {
                    "While paused, use break N with a later instruction number."
                } else {
                    breakpoint = n
                    resume(pauseEachStep = false)
                    "Running to instruction $n."
                }
            }
            "stop" -> if (state.script == null) "No script running." else {
                stop()
                "Stopping script."
            }
            else -> "Unknown command. Type help."
        }
    }

    private fun resume(pauseEachStep: Boolean) {
        current.value = current.value.copy(pause = null, pauseEachStep = pauseEachStep)
        gate?.complete(edits.toMap())
        edits.clear()
        gate = null
    }
}

internal suspend fun debugScript(
    store: IntegStore,
    app: MiniApp,
    script: String,
    steps: List<ScriptStep>,
    initial: Map<String, String>,
    debugger: ScriptDebugger,
    connect: ScriptConnection = ::openScriptConnection
): ScriptResult {
    debugger.begin(script)
    try {
        val original = store.readScriptData(app)
        val data = JSONObject(original)
        val context = coroutineContext
        val run = ScriptRun(store, app, steps, initial, connect) {
            context.ensureActive()
            debugger.ensureRunning()
        }
        while (run.hasNext) {
            coroutineContext.ensureActive()
            run.replaceFields(debugger.beforeInstruction(run.line) { run.paused(script) })
            run.step(data)
        }
        coroutineContext.ensureActive()
        synchronized(debugger) {
            debugger.ensureRunning()
            store.commitScriptData(app, original, data)
        }
        return run.result()
    } finally {
        debugger.end()
    }
}

/** Expansion is presentation only: it never grants or revokes command or LAN access. */
internal enum class ConsolePolicy {
    Hidden, Disabled, Available;

    fun expanded(requested: Boolean): Boolean = this == Available && requested
    fun canManageLan(remote: Boolean): Boolean = this == Available && !remote

    companion object {
        fun resolve(interactiveDebugging: Boolean, appDebuggable: Boolean, layoutReady: Boolean): ConsolePolicy = when {
            !interactiveDebugging -> Hidden
            !appDebuggable || !layoutReady -> Disabled
            else -> Available
        }
    }
}

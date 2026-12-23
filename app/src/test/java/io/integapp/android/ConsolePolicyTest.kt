package io.integapp.android

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConsolePolicyTest {
    @Test fun switchAndAppReadinessGateEvenARestoredOpenPanel() {
        for (debuggable in listOf(false, true)) for (loaded in listOf(false, true)) {
            val off = ConsolePolicy.resolve(false, debuggable, loaded)
            assertEquals(ConsolePolicy.Hidden, off)
            assertFalse(off.expanded(requested = true))
            assertFalse(off.canManageLan(remote = false))

            val on = ConsolePolicy.resolve(true, debuggable, loaded)
            val allowed = debuggable && loaded
            assertEquals(if (allowed) ConsolePolicy.Available else ConsolePolicy.Disabled, on)
            assertFalse(on.expanded(requested = false))
            assertEquals(allowed, on.expanded(requested = true))
            assertEquals(allowed, on.canManageLan(remote = false))
            assertFalse(on.canManageLan(remote = true))
        }
    }

    @Test fun runnerRunsUntilExplicitPauseAndCollapseDoesNotResumeOrGrantLanControl() = runBlocking {
        val policy = ConsolePolicy.resolve(true, true, true)
        val debugger = ScriptDebugger(pauseInitially = false)
        debugger.begin("sample")
        debugger.beforeInstruction(1) { error("The first instruction must run without a console") }
        debugger.command("pause")
        val frame = ScriptPause("sample", 2, 3, ScriptStep(ScriptOp.Status), emptyMap(), null)
        val waiting = async(start = CoroutineStart.UNDISPATCHED) { debugger.beforeInstruction(frame) }
        for (open in listOf(true, false, true)) {
            assertEquals(open, policy.expanded(open))
            assertFalse(policy.canManageLan(remote = true))
            assertEquals(frame, debugger.state.value.pause)
            assertFalse(waiting.isCompleted)
        }
        debugger.command("continue")
        waiting.await()
        debugger.end()
    }

    @Test fun disablingDebuggingClearsPendingBreakpointBeforeNextSession() = runBlocking {
        val debugger = ScriptDebugger(pauseInitially = false)
        debugger.command("pause")
        debugger.begin("first")
        val frame = ScriptPause("first", 1, 3, ScriptStep(ScriptOp.Status), emptyMap(), null)
        val waiting = async(start = CoroutineStart.UNDISPATCHED) { debugger.beforeInstruction(frame) }
        debugger.command("break 3")
        waiting.await()
        debugger.stop(resetSession = true)
        debugger.end()
        debugger.begin("second")
        debugger.beforeInstruction(1) { error("Stepping must not leak across sessions") }
        debugger.end()
    }
}

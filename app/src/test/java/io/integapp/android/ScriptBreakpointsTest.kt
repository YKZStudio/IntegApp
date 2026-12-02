package io.integapp.android

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.Inet4Address
import java.net.InetAddress

class ScriptBreakpointsTest {
    private fun frame(line: Int) = ScriptPause("sample", line, 5, ScriptStep(ScriptOp.Status), emptyMap(), null)

    @Test fun stepsPausesAndContinuesToChosenInstruction() = runBlocking {
        val debugger = ScriptDebugger()
        debugger.begin("sample")

        val first = async(start = CoroutineStart.UNDISPATCHED) { debugger.beforeInstruction(frame(1)) }
        assertEquals(1, debugger.state.value.pause?.line)
        assertFalse(first.isCompleted)
        debugger.command("next")
        first.await()

        val second = async(start = CoroutineStart.UNDISPATCHED) { debugger.beforeInstruction(frame(2)) }
        debugger.command("break 5")
        second.await()
        debugger.beforeInstruction(frame(3))
        assertNull(debugger.state.value.pause)

        val fifth = async(start = CoroutineStart.UNDISPATCHED) { debugger.beforeInstruction(frame(5)) }
        assertEquals(5, debugger.state.value.pause?.line)
        debugger.command("continue")
        fifth.await()
        assertFalse(debugger.state.value.pauseEachStep)
        debugger.command("pause")
        assertTrue(debugger.state.value.pauseEachStep)
        debugger.end()
        assertNull(debugger.state.value.script)
    }

    @Test(expected = ScriptDebugStopped::class)
    fun stopPreventsExecution() {
        val debugger = ScriptDebugger()
        debugger.begin("sample")
        debugger.command("stop")
        debugger.ensureRunning()
    }

    @Test fun debugLanIsLimitedToTheSamePrivateIpv4Subnet() {
        val local = InetAddress.getByName("192.168.1.75") as Inet4Address
        assertTrue(sameDebugSubnet(local, InetAddress.getByName("192.168.1.67"), 26))
        assertFalse(sameDebugSubnet(local, InetAddress.getByName("192.168.1.130"), 26))
        assertFalse(sameDebugSubnet(local, InetAddress.getByName("192.168.2.75"), 24))
        assertFalse(sameDebugSubnet(local, InetAddress.getByName("8.8.8.8"), 8))
    }
}

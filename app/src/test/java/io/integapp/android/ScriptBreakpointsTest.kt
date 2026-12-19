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

    @Test fun variablesReportOmittedFieldsEvenWhenThePreviousLineExactlyFits() = runBlocking {
        val debugger = ScriptDebugger()
        val fields = linkedMapOf("a" to "a".repeat(8_000), "b" to "b".repeat(7_987))
        debugger.begin("sample")
        val first = async(start = CoroutineStart.UNDISPATCHED) {
            debugger.beforeInstruction(frame(1).copy(fields = fields.toMap()))
        }
        val complete = "a = \"${fields["a"]}\"\nb = \"${fields["b"]}\""
        assertEquals(16_000, complete.length)
        assertEquals(complete, debugger.command("vars"))
        debugger.command("next")
        first.await()

        val second = async(start = CoroutineStart.UNDISPATCHED) {
            debugger.beforeInstruction(frame(2).copy(fields = fields + ("later" to "tail")))
        }
        val preview = debugger.command("vars")
        assertTrue(preview.length <= 16_000)
        assertTrue(preview.endsWith("… [output truncated; use get FIELD]"))
        assertEquals(preview, preview.limitDebugOutput())
        assertEquals("later = \"tail\"", debugger.command("get later"))
        debugger.command("continue")
        second.await()
        debugger.end()
    }

    @Test fun consoleTruncationReservesTheNoticeWithoutSplittingSurrogatePairs() {
        val notice = "\n… [output truncated]"
        val prefix = "x".repeat(16_000 - notice.length - 1)
        assertEquals(prefix + notice, (prefix + "😀" + "x".repeat(100)).limitDebugOutput())
        val exact = "x".repeat(16_000)
        assertEquals(exact, exact.limitDebugOutput())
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

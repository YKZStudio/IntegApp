package io.integapp.android

import org.junit.Assert.*
import org.junit.Test

class FrameClockTest {
    @Test fun warmupAndFirstFrameAreExcludedAndFinalReportIsEmittedOnce() {
        val clock = FrameClock()
        assertNull(clock.frame(0))
        assertNull(clock.frame(990_000_000))
        assertNull(clock.frame(1_000_000_000))
        for (i in 1..499) clock.frame(1_000_000_000L + i * 20_000_000L)
        val report = requireNotNull(clock.frame(11_000_000_000L))
        assertTrue(report.finished)
        assertEquals(500, report.frames)
        assertEquals(50.0, report.fps, .0001)
        assertEquals(20.0, report.meanMs, .0001)
        assertEquals(20_000_000L, report.worstNanos)
        assertNull(clock.frame(12_000_000_000L))
    }
}

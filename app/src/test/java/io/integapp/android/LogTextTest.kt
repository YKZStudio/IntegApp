package io.integapp.android

import org.junit.Assert.assertEquals
import org.junit.Test

class LogTextTest {
    private val events = listOf(
        DebugEvent("13:02", "文件", "io.example.note · file.read", "first"),
        DebugEvent("13:01", "授权", "io.example.note · fileRead", "first"),
        DebugEvent("13:00", "文件", "io.example.other · file.write", "second")
    )

    @Test fun displaysAndExportsOneLinePerEventInOriginalOrder() {
        assertEquals("13:02  [文件]  io.example.note · file.read\n13:01  [授权]  io.example.note · fileRead\n13:00  [文件]  io.example.other · file.write",
            logText(events, null, ""))
    }

    @Test fun categoryAndSearchApplyTogetherToCurrentApp() {
        val appEvents = events.filter { it.instance == "first" }
        assertEquals("13:02  [文件]  io.example.note · file.read", logText(appEvents, "文件", "  READ "))
        assertEquals("", logText(appEvents, "文件", "other"))
    }

    @Test fun combinesInstallationAndDebugEventsInDescendingTimeOrder() {
        val second = "2026-12-01T05:49:54"
        val debug = listOf(DebugEvent("${second}Z", "运行", "打开应用", "first"))
        val installs = listOf(InstallLogEntry("${second}.123Z", "安装完成"))

        val merged = mergeLogEvents(debug, installs)

        assertEquals(listOf("安装完成", "打开应用"), merged.map { it.detail })
        assertEquals("${second}.123Z  [Installation]  安装完成", logText(merged, "Installation", "完成"))
        assertEquals("${second}Z  [Runtime]  打开应用", logText(merged, "Runtime", ""))
    }
}

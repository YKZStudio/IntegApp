package io.integapp.android

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RunnerUiRegressionTest {
    @Test fun dockNamesSurviveSelectionAndLanguageChanges() {
        for (name in listOf("应用", "软件库", "开发者", "设置", "Apps", "Library", "Developer", "Settings")) {
            for (selected in listOf(true, false)) {
                val semantics = SemanticsConfiguration().apply { navigationDestination(name, selected) }
                assertEquals(listOf(name), semantics[SemanticsProperties.ContentDescription])
                assertEquals(selected, semantics[SemanticsProperties.Selected])
            }
        }
    }

    @Test fun trailbookLabelsHaveReadableContrastInBothThemes() {
        val green = Color(0xFF16493F)
        for (theme in listOf(Color(0xFF17171C), Color(0xFFE3E2E8))) {
            val label = readableForeground(green, theme)
            assertTrue((label.luminance() + 0.05f) / (green.luminance() + 0.05f) >= 4.5f)
        }
        assertEquals(Color.Black, readableForeground(Color.White, Color.White))
        assertEquals(Color.Yellow, readableForeground(Color.Black, Color.Yellow))
    }

    @Test fun defaultBadgeEndsAboveMeasuredBarsWithoutDoubleCountingConsole() {
        assertEquals(0.dp, overlayInset(640.dp, 0.dp, 0.dp))
        assertEquals(80.dp, overlayInset(640.dp, 0.dp, 80.dp))
        assertEquals(164.dp, overlayInset(640.dp, 144.dp, 164.dp))
        assertEquals(210.dp, overlayInset(640.dp, 210.dp, 80.dp))
        assertEquals(12.dp, overlayInset(60.dp, 0.dp, 80.dp))
        val safeHeight = 640 - overlayInset(640.dp, 0.dp, 80.dp).value.toInt()
        val badge = IntSize(74, 48)
        val anchor = DebugPosition().align(badge, IntSize(380, safeHeight), LayoutDirection.Ltr)
        assertEquals(560, anchor.y + badge.height)
    }

    @Test fun progressAndLongNoticesStayAtLowestFreeEdge() {
        val space = IntSize(360, 500)
        val badge = IntSize(80, 48)
        val bottom = FeedbackAlignment(DebugPosition(), badge)
        val long = IntSize(360, 60)
        for (dir in LayoutDirection.entries) {
            assertEquals(IntOffset(0, 448), bottom.align(IntSize(360, 4), space, dir))
            assertEquals(IntOffset(0, 392), bottom.align(long, space, dir))
            assertEquals(IntOffset(80, 440), bottom.align(IntSize(260, 60), space, dir))
            assertEquals(IntOffset(0, 440), FeedbackAlignment(DebugPosition(1f, 0f), badge).align(long, space, dir))
            assertEquals(IntOffset(0, 440), FeedbackAlignment(DebugPosition(), IntSize.Zero).align(long, space, dir))
        }
    }
}

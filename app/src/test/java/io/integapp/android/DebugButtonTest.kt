package io.integapp.android

import android.content.SharedPreferences
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.*
import org.junit.Test
import org.mockito.Mockito

class DebugButtonTest {
    private val viewport = IntSize(384, 648)
    private val badge = IntSize(84, 48)

    @Test fun defaultsArePhysicalLowerLeftAndKeepOriginalColors() {
        val style = DebugButtonStyle()
        LayoutDirection.entries.forEach { dir ->
            assertEquals(IntOffset(0, 600), style.position.align(badge, viewport, dir))
        }
        assertEquals(0x00582F, style.rgb(true))
        assertEquals(0x980F21, style.rgb(false))
    }

    @Test fun movingUsesOnlyActualTravelAndClampsOutsideTheWindow() {
        val center = DebugPosition().moved(150f, -300f, viewport, badge)
        assertEquals(DebugPosition(.5f, .5f), center)
        assertEquals(IntOffset(150, 300), center.align(badge, viewport, LayoutDirection.Ltr))
        val corner = center.moved(900f, -900f, viewport, badge)
        assertEquals(IntOffset(300, 0), corner.align(badge, viewport, LayoutDirection.Rtl))
        assertEquals(DebugPosition(), corner.moved(-999f, 999f, viewport, badge))
    }

    @Test fun rotationKeyboardAndConsoleDoNotChangeSavedFractions() {
        val position = DebugPosition(.75f, 1f)
        assertEquals(IntOffset(450, 100), position.align(badge, IntSize(684, 148), LayoutDirection.Ltr))
        assertEquals(IntOffset(225, 600), position.align(badge, viewport, LayoutDirection.Ltr))
        assertEquals(IntOffset.Zero, position.align(badge, IntSize(38, 24), LayoutDirection.Ltr))
        assertEquals(position, position.moved(100f, 300f, badge, badge))
    }

    @Test fun malformedSavedCoordinatesAreRecovered() {
        assertEquals(DebugPosition(), DebugPosition.normalized(Float.NaN, Float.POSITIVE_INFINITY))
        assertEquals(DebugPosition(1f, 0f), DebugPosition.normalized(1.01f, -0.5f))
    }

    @Test fun preferencesRoundTripWithoutChangingDeveloperPermissions() {
        val values = mutableMapOf<String, Any>()
        val editor = Mockito.mock(SharedPreferences.Editor::class.java) { call ->
            assertTrue(call.method.name in setOf("putFloat", "putInt"))
            values[call.arguments[0] as String] = call.arguments[1]
            null
        }
        val prefs = Mockito.mock(SharedPreferences::class.java) { call ->
            values[call.arguments[0] as String] ?: call.arguments[1]
        }
        assertEquals(DebugButtonStyle(), prefs.readDebugButton())
        val custom = DebugButtonStyle(DebugPosition(.32f, .87f), 0xEEAA88, 0x0077FF)
        editor.writeDebugButton(custom)
        assertEquals(custom, prefs.readDebugButton())
        assertEquals(setOf("debugButtonX", "debugButtonY", "debugButtonActive", "debugButtonInactive"), values.keys)
        editor.writeDebugButton(DebugButtonStyle())
        assertEquals(DebugButtonStyle(), prefs.readDebugButton())
    }
}

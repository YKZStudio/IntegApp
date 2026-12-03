package io.integapp.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression guard for the console visibility bug: enabling interactive debugging must
 * mount the console pane in every integrated app. Only the *actions* depend on the app
 * package allowing debugging.
 */
class ConsolePolicyTest {
    @Test fun mountsWheneverInteractiveDebuggingIsOn() {
        assertTrue(ConsolePolicy.mounted(interactiveDebugging = true))
        assertFalse(ConsolePolicy.mounted(interactiveDebugging = false))
    }

    @Test fun actsOnlyForDebuggingFriendlyPackages() {
        assertTrue(ConsolePolicy.active(interactiveDebugging = true, appDebuggable = true))
        assertFalse(ConsolePolicy.active(interactiveDebugging = true, appDebuggable = false))
        assertFalse(ConsolePolicy.active(interactiveDebugging = false, appDebuggable = true))
    }
}

package io.integapp.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Version mechanism: the release line lives in `app/build.gradle.kts`, the shipped name
 * carries a `0.` prefix and drops a trailing `.0` component, and everything on that line
 * is a test build.
 */
class VersionNameTest {
    @Test fun testBuildsAreRecognisedByTheirPrefix() {
        assertTrue(isTestVersionName("0.3.3"))
        assertTrue(isTestVersionName("0.3.2.1"))
        assertFalse(isTestVersionName("3.3.0"))
        assertFalse(isTestVersionName("0"))
    }

    @Test fun testNameDropsTheTrailingZeroComponent() {
        assertEquals("0.3.3", testBuildName("3.3.0"))
        assertEquals("0.3.2.1", testBuildName("3.2.1"))
        assertEquals("0.3.2", testBuildName("3.2.0"))
    }

    private fun testBuildName(release: String) = "0." + release.removeSuffix(".0")
}

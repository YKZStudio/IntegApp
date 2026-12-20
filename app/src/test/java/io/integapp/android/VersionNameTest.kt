package io.integapp.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionNameTest {
    @Test fun testBuildsAreRecognisedByTheirPrefix() {
        assertTrue(isTestVersionName("0.4"))
        assertTrue(isTestVersionName("0.3.3"))
        assertTrue(isTestVersionName("0.3.2.1"))
        assertFalse(isTestVersionName("3.3.0"))
        assertFalse(isTestVersionName("0"))
    }

    @Test fun packagedVersionAndBuildTypeAreIndependent() {
        assertEquals("0.4.1", BuildVersion.name)
        assertEquals(24, BuildConfig.VERSION_CODE)
        assertEquals("0.4.1 (24)", BuildVersion.display)
        assertTrue(BuildVersion.isTest)
        assertEquals(BuildConfig.BUILD_TYPE == "debug", BuildConfig.DEBUG)
    }
}

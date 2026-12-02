package io.integapp.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppLanguageTest {
    @Test fun noPreferenceOrUnknownPreferenceFollowsDevice() {
        assertEquals(AppLanguage.System, AppLanguage.fromPreference(null))
        assertEquals(AppLanguage.System, AppLanguage.fromPreference("invalid preference"))
        assertNull(AppLanguage.System.tag)
    }

    @Test fun explicitLanguagePreferencesRestoreTheirLocaleTags() {
        assertEquals("zh-CN", AppLanguage.fromPreference(AppLanguage.Chinese.name).tag)
        assertEquals("en", AppLanguage.fromPreference(AppLanguage.English.name).tag)
    }
}

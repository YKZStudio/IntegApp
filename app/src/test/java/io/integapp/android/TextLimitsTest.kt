package io.integapp.android

import org.junit.Assert.assertEquals
import org.junit.Test

class TextLimitsTest {
    @Test fun leavesCompleteCharactersAtTheBoundary() {
        assertEquals("", "😀".takeUtf16(0))
        assertEquals("笔记", "笔记😀".takeUtf16(3))
        assertEquals("笔记😀", "笔记😀!".takeUtf16(4))
        assertEquals("笔记😀", "笔记😀".takeUtf16(4))
    }

    @Test fun scriptAndEditorLimitCountsUtf16Units() {
        val prefix = "a".repeat(INPUT_LIMIT - 1)
        assertEquals(prefix, (prefix + "😀").takeUtf16(INPUT_LIMIT))
        assertEquals(prefix + "b", (prefix + "bc").takeUtf16(INPUT_LIMIT))
    }
}

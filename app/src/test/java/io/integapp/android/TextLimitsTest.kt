package io.integapp.android

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextLimitsTest {
    private val full = "a".repeat(INPUT_LIMIT - 1) + "尾"

    private fun replaceSelection(previous: TextFieldValue, insertion: String): InputEdit {
        val range = previous.selection
        val next = previous.text.replaceRange(range.min, range.max, insertion)
        return inputEdit(previous, TextFieldValue(next, TextRange(range.min + insertion.length)))
    }

    @Test fun fullFieldRejectsInsertionAtStartOrMiddleWithoutLosingTail() {
        for (offset in listOf(0, INPUT_LIMIT / 2)) {
            val previous = TextFieldValue(full, TextRange(offset))
            val edit = replaceSelection(previous, "B")
            assertTrue(edit.rejected)
            assertEquals(previous, edit.value)
        }
    }

    @Test fun oversizedReplacementKeepsOriginalSelectionAndComposition() {
        val previous = TextFieldValue(full, TextRange(5, 3), composition = TextRange(3, 5))
        val edit = replaceSelection(previous, "xyz")
        assertTrue(edit.rejected)
        assertEquals(previous, edit.value)
    }

    @Test fun pasteOverRemainingBudgetIsRejectedAsAWhole() {
        val previous = TextFieldValue("开头和结尾", TextRange(2))
        val edit = replaceSelection(previous, "x".repeat(INPUT_LIMIT))
        assertTrue(edit.rejected)
        assertEquals(previous, edit.value)
    }

    @Test fun emojiNeedsTwoUnitsButCanReplaceTwoSelectedCharacters() {
        val previous = TextFieldValue(full, TextRange(0, 1))
        val rejected = replaceSelection(previous, "😀")
        assertTrue(rejected.rejected)
        assertEquals(previous, rejected.value)

        val accepted = replaceSelection(previous.copy(selection = TextRange(0, 2)), "😀")
        assertFalse(accepted.rejected)
        assertEquals(TextFieldValue("😀" + full.drop(2), TextRange(2)), accepted.value)
    }

    @Test fun deletionAndCursorMovementRemainAvailableAtLimit() {
        val previous = TextFieldValue(full, TextRange(3, 4))
        val moved = previous.copy(selection = TextRange(7))
        assertEquals(moved, inputEdit(previous, moved).value)
        val edit = replaceSelection(previous, "")
        assertFalse(edit.rejected)
        assertEquals(TextFieldValue(full.removeRange(3, 4), TextRange(3)), edit.value)
    }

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

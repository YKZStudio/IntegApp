package io.integapp.android

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class RunnerStatusTest {
    private val old = TextFieldValue("OLD")
    private val saved = SavedInput("note", old.text)
    private val fields = mapOf("note" to old)
    private val status = checkNotNull(RunnerStatus.success("Saved", saved, fields))
    private val edit = inputEdit(old, TextFieldValue("NEW"))

    @Test fun changingSavedTextClearsConfirmationUntilNextSave() {
        assertEquals("Saved", status.text)
        assertNull(status.afterEdit("note", old, edit))
        val next = RunnerStatus.success("已保存到本地。", SavedInput("note", "NEW"), mapOf("note" to edit.value))
        assertEquals("已保存到本地。", next?.text)
    }

    @Test fun cursorCompositionAndRejectedEditsDoNotInvalidateSavedText() {
        for (proposal in listOf(old.copy(selection = TextRange(2)), old.copy(composition = TextRange(0, 2)),
            TextFieldValue("x".repeat(INPUT_LIMIT + 1)))) {
            assertSame(status, status.afterEdit("note", old, inputEdit(old, proposal)))
        }
    }

    @Test fun unrelatedFieldsAndNonSaveMessagesAreUnaffected() {
        assertSame(status, status.afterEdit("other", old, edit))
        val script = checkNotNull(RunnerStatus.success("Saved", null, fields))
        assertSame(script, script.afterEdit("note", old, edit))
        val error = RunnerStatus("Save failed")
        assertSame(error, error.afterEdit("note", old, edit))
    }

    @Test fun lateSaveCannotConfirmANewerDraft() {
        assertNull(RunnerStatus.success("Saved", saved, mapOf("note" to edit.value)))
        assertNull(RunnerStatus.success("Saved", saved, emptyMap()))
    }
}

package io.integapp.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeveloperModeUnlockTest {
    @Test fun activatesOnSeventhTapAndClearsSequence() {
        val sequence = DeveloperModeUnlock()

        repeat(6) { assertFalse(sequence.tap(300L * it)) }
        assertTrue(sequence.tap(1_800))
        assertFalse(sequence.tap(2_100))
    }

    @Test fun startsASecondSequenceAfterPause() {
        val sequence = DeveloperModeUnlock()

        repeat(6) { assertFalse(sequence.tap(100L * it)) }
        repeat(6) { assertFalse(sequence.tap(3_000L + 100L * it)) }
        assertTrue(sequence.tap(3_600))
    }
}

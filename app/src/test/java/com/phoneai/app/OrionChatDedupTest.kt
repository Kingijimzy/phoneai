package com.phoneai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionChatDedupTest {
    private val answer = "Done. The full GameVerse site is now in your phone's shared storage at Downloads, Orion, orion-gameverse."

    @Test fun identicalAndWhitespaceDifferencesAreTheSameAnswer() {
        assertTrue(OrionChatDedup.sameAnswer(answer, answer))
        assertTrue(OrionChatDedup.sameAnswer(answer, "  " + answer.replace(" ", "  ") + "\n"))
    }

    @Test fun appendedOrTrimmedFinalIsTheSameAnswer() {
        assertTrue(OrionChatDedup.sameAnswer(answer, answer + "\n\nNote: verified."))
        assertTrue(OrionChatDedup.sameAnswer(answer + " extra", answer))
    }

    @Test fun lightlyRewordedTailIsTheSameAnswer() =
        assertTrue(OrionChatDedup.sameAnswer(answer, answer.dropLast(15) + " in Downloads/Orion."))

    @Test fun differentAnswersStayApart() {
        assertFalse(OrionChatDedup.sameAnswer(answer, "The folder is at /workspace/orion-gameverse inside Orion's coding workspace."))
        assertFalse(OrionChatDedup.sameAnswer("Yes.", "No."))
        assertFalse(OrionChatDedup.sameAnswer("", answer))
    }
}

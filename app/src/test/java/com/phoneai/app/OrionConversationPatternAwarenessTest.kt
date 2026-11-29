package com.phoneai.app

import org.junit.Assert.*
import org.junit.Test

class OrionConversationPatternAwarenessTest {
    private fun turn(role: String, text: String) = role to text

    @Test fun silentWhenConversationIsntRepeating() {
        val turns = listOf(
            turn("user", "what's up"),
            turn("assistant", "Nothing urgent, Kingi."),
            turn("user", "check the repo"),
            turn("assistant", "PR #3 is still open.")
        )
        assertEquals("", OrionConversationPatternAwareness.summary(turns))
    }

    @Test fun flagsTheExactLoopSeenInRealUse() {
        // The real bug this guards against: "Hey" / "Nothing" sent on repeat got the exact same two
        // assistant lines back, verbatim, every time, with nothing telling the model it was looping.
        val turns = listOf(
            turn("user", "Hey"), turn("assistant", "Kingi, I'm here. What's the move?"),
            turn("user", "Nothing"), turn("assistant", "Then we coast, Kingi. Quiet morning; I'll stay out of your way."),
            turn("user", "Hey"), turn("assistant", "Kingi, I'm here. What's the move?"),
            turn("user", "Nothing"), turn("assistant", "Then we coast, Kingi. Quiet morning; I'll stay out of your way."),
            turn("user", "Hey"), turn("assistant", "Kingi, I'm here. What's the move?")
        )
        val s = OrionConversationPatternAwareness.summary(turns)
        assertTrue(s.contains("CONVERSATION PATTERN"))
        assertTrue(s.contains("Kingi, I'm here. What's the move?"))
        assertTrue(s.contains("3 times"))
    }

    @Test fun twoRepeatsIsNotYetALoop() {
        val turns = listOf(
            turn("user", "Hey"), turn("assistant", "Kingi, I'm here. What's the move?"),
            turn("user", "Hey"), turn("assistant", "Kingi, I'm here. What's the move?")
        )
        assertEquals("", OrionConversationPatternAwareness.summary(turns))
    }

    @Test fun onlyLooksAtAssistantTextNotWhoSaidWhat() {
        val turns = listOf(
            turn("user", "same thing"), turn("user", "same thing"), turn("user", "same thing"),
            turn("assistant", "one"), turn("assistant", "two")
        )
        assertEquals("", OrionConversationPatternAwareness.summary(turns))
    }
}

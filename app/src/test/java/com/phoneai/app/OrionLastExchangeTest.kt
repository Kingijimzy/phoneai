package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionLastExchangeTest {
    private val turns = listOf(
        "user" to "make me a gameverse site",
        "assistant" to "Done. 7 files are in Downloads/Orion/orion-gameverse. Want it served?",
        "user" to "yes do that"
    )

    @Test fun shortFollowUpSeesWhatOrionJustSaid() {
        val b = OrionLastExchange.block(turns, "yes do that")
        assertTrue(b.contains("Want it served?"))
        assertTrue(b.contains("make me a gameverse site"))
        assertTrue(b.startsWith(OrionLastExchange.HEADER))
    }

    @Test fun nothingToShowOnAFirstMessage() =
        assertEquals("", OrionLastExchange.block(listOf("user" to "hi"), "hi"))

    @Test fun longRepliesKeepBothEnds() {
        val long = "START " + "x".repeat(2000) + " END?"
        val b = OrionLastExchange.block(listOf("user" to "q", "assistant" to long, "user" to "ok"), "ok")
        assertTrue(b.contains("START") && b.contains("END?"))
        assertTrue(b.length < 1000)
    }

    @Test fun priorityKeepsItInContext() =
        assertTrue(ContextWindowBudget.priority(OrionLastExchange.HEADER + "\n- you: x") >= 100)
}

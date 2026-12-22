package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionRollingWindowTest {
    @Test fun shortChatsAreUntouched() {
        assertEquals(0, OrionRollingWindow.cutIndex(List(10) { "user" }))
    }

    @Test fun theCutLandsOnAUserMessage() {
        val roles = List(60) { if (it % 3 == 0) "user" else if (it % 3 == 1) "assistant" else "tool" }
        val i = OrionRollingWindow.cutIndex(roles, 40)
        assertEquals("user", roles[i])
        assertTrue(i >= 20)
    }

    @Test fun olderTurnsFoldIntoShortLines() {
        val s = OrionRollingWindow.summary(listOf("user" to "fix the login bug", "assistant" to "Done, patched the null check", "user" to "now the tests"))
        assertTrue(s.contains("fix the login bug -> I: Done"))
        assertTrue(s.contains("asked: now the tests"))
        assertTrue(s.contains("chat_read"))
    }

    @Test fun theSummaryStaysBounded() {
        val rows = (1..400).flatMap { listOf("user" to "request number $it " + "x".repeat(80), "assistant" to "answer $it " + "y".repeat(80)) }
        assertTrue(OrionRollingWindow.summary(rows).length < 2200)
    }

    @Test fun theLastChatBriefNamesHowItEnded() {
        val b = OrionHistory.lastChatBrief("Login fix", "3h ago", listOf("me" to "ship the patch", "ai" to "Shipped, CI pending"))
        assertTrue(b.contains("ship the patch") && b.contains("Shipped") && b.contains("3h ago"))
        assertEquals("", OrionHistory.lastChatBrief("x", "1h ago", listOf("ai" to "hello")))
    }
}

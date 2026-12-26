package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionChatAuditTest {
    @Test fun aRecordLineNamesTheReasonAndKeepsOneShortLine() {
        val l = OrionChatAudit.line("repeats-cut", "ai", "first line\nsecond line " + "x".repeat(200), 5L)
        val parts = l.split("|")
        assertEquals("5", parts[0]); assertEquals("repeats-cut", parts[1]); assertEquals("ai", parts[2])
        assertTrue(parts[3].length <= 80 && !parts[3].contains("\n"))
    }
}

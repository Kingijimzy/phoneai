package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionThoughtsTest {
    @Test fun foldKeepsRecentTextWithinCap() {
        val big = "x".repeat(50) + "\n" + "y".repeat(50)
        val out = OrionThoughts.fold("", big, 60)
        assertTrue(out.length <= 60)
        assertTrue(out.endsWith("y".repeat(50)))
    }

    @Test fun foldAppendsWhenSmall() = assertEquals("ab", OrionThoughts.fold("a", "b", 10))

    @Test fun lastLinesSkipsBlanks() = assertEquals("b\nc", OrionThoughts.lastLines("a\n\nb\n\nc\n", 2))

    @Test fun toolCallJsonReadsAsAShortHumanHint() {
        val glued = "Let me batch: check storage hogs.\u25C6 USING: shell {\"command\":\"du -a \\/sdcard\\/Download 2>\\/dev\\/null | sort -rn\",\"where\":\"shizuku\""
        val out = OrionThoughts.tidy(glued)
        assertTrue(out.contains("Let me batch: check storage hogs."))
        assertTrue(out.contains("Using shell \u00b7 du -a /sdcard/Download"))
        assertFalse(out.contains("{")); assertFalse(out.contains("\u25C6"))
        assertEquals("Using live_web_search \u00b7 Winlator 11.2", OrionThoughts.tidy("Using \u00b7 live_web_search {\"query\":\"Winlator 11.2\"}"))
    }
}

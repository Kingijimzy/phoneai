package com.phoneai.app

import org.junit.Assert.assertEquals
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
}

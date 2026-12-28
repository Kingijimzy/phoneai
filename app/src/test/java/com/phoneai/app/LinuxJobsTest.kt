package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinuxJobsTest {
    @Test fun tailKeepsTheLastLines() {
        val text = (1..100).joinToString("\n") { "line $it" }
        assertEquals("line 99\nline 100", LinuxJobs.tail(text, 2))
    }

    @Test fun tailIsCappedSoAChattyJobCannotFloodAReply() {
        val text = "x".repeat(50_000)
        assertTrue(LinuxJobs.tail(text, 50).length <= 6_000)
    }

    @Test fun idsAreShortAndStable() {
        assertEquals("j3", LinuxJobs.idFor(3))
    }
}

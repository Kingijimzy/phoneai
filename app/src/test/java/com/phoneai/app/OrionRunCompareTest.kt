package com.phoneai.app

import org.junit.Assert.*
import org.junit.Test

class OrionRunCompareTest {
    private fun run(ms: Long, tools: List<String>, failed: Int = 0) = OrionRunCompare.Run(emptyList(), ms, tools, failed, 0L)

    @Test fun similarTasksMatch() {
        val a = OrionRunCompare.signature("Build the Orion wallet app and install it on my phone")
        val b = OrionRunCompare.signature("please build wallet app and install on phone")
        assertTrue(OrionRunCompare.similarity(a, b) >= 0.5)
        assertTrue(OrionRunCompare.similarity(a, OrionRunCompare.signature("what is the weather in Lagos")) < 0.2)
    }
    @Test fun fasterRunIsNoticed() {
        val note = OrionRunCompare.compare(run(300_000, listOf("shell", "shell", "screenshot"), 2), run(180_000, listOf("shell", "vps"), 0))!!
        assertTrue(note.contains("3m 0s")); assertTrue(note.contains("5m 0s")); assertTrue(note.contains("vps")); assertTrue(note.contains("0 failed calls now, 2 before"))
    }
    @Test fun similarTimingSaysNothing() {
        assertNull(OrionRunCompare.compare(run(100_000, listOf("a")), run(110_000, listOf("a"))))
    }
    @Test fun picksMostRecentSimilar() {
        val sig = OrionRunCompare.signature("build wallet app")
        val old = OrionRunCompare.Run(sig, 1, emptyList(), 0, 1L); val newer = OrionRunCompare.Run(sig, 2, emptyList(), 0, 9L)
        assertEquals(9L, OrionRunCompare.mostSimilar(listOf(old, newer), sig)!!.at)
        assertNull(OrionRunCompare.mostSimilar(listOf(old), OrionRunCompare.signature("weather forecast lagos")))
    }
    @Test fun endNoteLeadsTheFlush() {
        val s = OrionCompletionFlush.summary(listOf("shell"), emptyList(), "I was stopped before I finished.")!!
        assertTrue(s.startsWith("I was stopped")); assertFalse(s.startsWith("Done."))
    }
}

class OrionSentFilesTest {
    @Test fun pullsFileLinesOutOfTheBody() {
        val (body, files) = OrionSentFiles.split("Summarise this\n\n▤ report.pdf\n▤ data.csv")
        assertEquals("Summarise this", body); assertEquals(listOf("report.pdf", "data.csv"), files)
        assertEquals("PDF", OrionSentFiles.extension("report.pdf")); assertEquals("2 KB", OrionSentFiles.size(2048))
        assertTrue(OrionSentFiles.split("▤ code · 40 lines — saved to your workspace").second.isEmpty())
    }
}

class OrionInboxTest {
    @Test fun chimeOnlyForQuietChannels() {
        assertTrue(OrionInbox.shouldChime(2, false, true))
        assertFalse(OrionInbox.shouldChime(3, false, true))
        assertFalse(OrionInbox.shouldChime(2, true, true))
        assertFalse(OrionInbox.shouldChime(2, false, false))
    }
    @Test fun duplicatesWithinAMinuteAreSkipped() {
        val last = OrionInbox.Entry(1_000L, "x", "T", "body")
        assertTrue(OrionInbox.isDuplicate(last, "T", "body", 30_000L))
        assertFalse(OrionInbox.isDuplicate(last, "T", "body", 90_000L))
        assertFalse(OrionInbox.isDuplicate(last, "T2", "body", 2_000L))
    }
    @Test fun changelogIdsAreUnique() {
        assertEquals(OrionChangelog.items.size, OrionChangelog.items.map { it.id }.toSet().size)
    }
}

class OrionEnterSeenTest {
    @Test fun entranceIsFirstTimeOnlyPerKey() {
        assertTrue(OrionEnterSeen.first("line-1")); assertFalse(OrionEnterSeen.first("line-1")); assertTrue(OrionEnterSeen.first("line-2"))
    }
}

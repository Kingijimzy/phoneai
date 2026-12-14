package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date
import java.util.TimeZone

class OrionMarkdownSegmentsTest {
    @Test fun tableAndImageBecomeTheirOwnSegments() {
        val segs = OrionMarkdownSegments.split("Intro\n\n| Version | Missions |\n|---|---|\n| 23GB | Yes |\n| 70GB | Full |\n\n![cover](https://x.test/a.png)\n\nBye")
        assertEquals(4, segs.size)
        val table = segs[1] as OrionMarkdownSegments.Seg.Table
        assertEquals(listOf("Version", "Missions"), table.header)
        assertEquals(2, table.rows.size)
        assertEquals("https://x.test/a.png", (segs[2] as OrionMarkdownSegments.Seg.Image).url)
    }

    @Test fun codeFencesAreLeftAlone() {
        val segs = OrionMarkdownSegments.split("```\n| a | b |\n|---|---|\n![x](https://x.test/a.png)\n```")
        assertEquals(1, segs.size)
        assertTrue(segs[0] is OrionMarkdownSegments.Seg.Text)
    }

    @Test fun clockSpellsOutTheZone() {
        val line = OrionClock.line(Date(1_797_200_000_000L), TimeZone.getTimeZone("Africa/Lagos"))
        assertTrue(line, line.contains("Africa/Lagos, UTC+01:00"))
        assertTrue(line, line.contains("2026"))
    }
}

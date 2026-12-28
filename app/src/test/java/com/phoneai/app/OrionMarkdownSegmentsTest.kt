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

class OrionStatSegmentTest {
    @Test fun aBoxWithoutDividerStillBecomesRowsNotAGiantHeadline() {
        val stat = OrionMarkdownSegments.split(":::stat\nLength of continuous play | 78 min 51 s, single process, no restart\nfence failed stalls | 0\ncaption: 19:59 to 21:18\n:::")[0] as OrionMarkdownSegments.Seg.Stat
        assertEquals(2, stat.rows.size)
        assertEquals("", stat.big)
        assertEquals("19:59 to 21:18", stat.caption)
    }

    @Test fun statBlockBecomesOneBoxedSegment() {
        val segs = OrionMarkdownSegments.split(":::stat\nBefore | {{red:19GB occupied}}\nAfter | {{green:19GB recovered}}\n---\n{{green:+19GB}}\nRecovered storage.\n:::\n\nDone.")
        val stat = segs[0] as OrionMarkdownSegments.Seg.Stat
        assertEquals(2, stat.rows.size)
        assertEquals("{{green:+19GB}}", stat.big)
        assertEquals("Recovered storage.", stat.caption)
        assertEquals("Done.", (segs[1] as OrionMarkdownSegments.Seg.Text).md)
    }
}

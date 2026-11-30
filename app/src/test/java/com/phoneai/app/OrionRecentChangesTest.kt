package com.phoneai.app

import org.junit.Assert.*
import org.junit.Test

class OrionRecentChangesTest {
    @Test fun blankLogProducesNoSection() {
        assertEquals("", OrionRecentChanges.format(""))
        assertEquals("", OrionRecentChanges.format("   \n  "))
    }

    @Test fun unavailableMarkerProducesNoSection() {
        // Keeps a non-git build (or a failed `git log`) silent instead of asserting it knows nothing was ever changed.
        assertEquals("", OrionRecentChanges.format("unavailable: this build was not made from a git checkout, or git log failed."))
    }

    @Test fun realCommitLogBecomesGroundTruthOrionCanActuallyCite() {
        // The real complaint this answers: Kingi asked where a filter Orion coded last week ended up,
        // and there was nothing to answer from. This is what lets that question have a real answer.
        val log = "2026-11-29|Give Orion a sense of its own repeated replies\n" +
            "2026-11-29|Stop showing the raw internal event title on the WAITING status badge\n" +
            "2026-11-22|Teach ContextRelevance to tell a short reference from a greeting"
        val s = OrionRecentChanges.format(log)
        assertTrue(s.contains("RECENT SOURCE CHANGES"))
        assertTrue(s.contains("Give Orion a sense of its own repeated replies"))
        assertTrue(s.contains("Teach ContextRelevance to tell a short reference from a greeting"))
    }

    @Test fun capsAtTwentyFiveLinesSoOneBuildCantDumpTheWholeHistory() {
        val log = (1..40).joinToString("\n") { "2026-11-0$it|change number $it" }
        val s = OrionRecentChanges.format(log)
        assertEquals(25, s.lineSequence().count { it.startsWith("- ") })
    }
}

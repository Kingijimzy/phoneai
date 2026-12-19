package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionDecisionsTest {
    private val now = 10 * 86_400_000L
    private fun loop(o: String, src: String, due: Long = 0L, created: Long = now, status: String = "open") =
        OrionOpenLoops.Loop(o, o, src, created, due, status, 0L)

    @Test fun overduePromisesComeBeforeIdeas() {
        val r = OrionPriority.rank(listOf(loop("tidy notes", "idea"), loop("send invoice", "promise", due = now - 1000), loop("study guitar", "idea", created = now - 3 * 86_400_000L)), now)
        assertEquals("send invoice", r[0].loop.objective)
        assertEquals("study guitar", r[1].loop.objective)
        assertTrue(r[0].why.contains("overdue") && r[0].why.contains("promised"))
    }

    @Test fun oneObjectiveNeedsNoRanking() = assertEquals("", OrionPriority.describe(OrionPriority.rank(listOf(loop("a", "idea")), now)))

    @Test fun rankingIsShownWithReasons() {
        val d = OrionPriority.describe(OrionPriority.rank(listOf(loop("a", "idea"), loop("b", "promise")), now))
        assertTrue(d, d.startsWith("OBJECTIVES") && d.contains("1) b") && d.contains("promised to Kingi"))
    }

    @Test fun decisionLinesAreShortAndLabelled() {
        val l = OrionDecisions.line("recovered", "click failed, used click_text instead\nand verified")
        assertEquals("◆ RECOVERED: click failed, used click_text instead and verified\n", l)
    }
}

package com.phoneai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionWatcherEvidenceTest {
    private val now = 10_000_000_000L
    private fun build(
        core: Boolean = true, proactive: Boolean = true, tick: Long = now - 120_000, pending: Int = 0,
        degraded: List<String> = emptyList(), failures: List<String> = emptyList()
    ) = OrionWatcherEvidence.build(core, proactive, "ready", "local_capability_audit", tick, now, pending, degraded, emptyList(), emptyList(), failures)

    @Test fun saysPlainlyWhenNothingIsWatching() {
        val t = build(proactive = false)
        assertTrue(t.contains("NOT watching"))
        assertTrue(t.contains("proactive pack is off"))
    }

    @Test fun reportsLastTickAndReadiness() {
        val t = build()
        assertTrue(t.contains("last tick 2m ago"))
        assertTrue(t.contains("readiness=ready"))
        assertFalse(t.contains("stale"))
    }

    @Test fun flagsStaleTicks() = assertTrue(build(tick = now - 8 * 3_600_000L).contains("stale"))

    @Test fun neverTickedIsStated() = assertTrue(build(tick = 0L).contains("has not completed a tick"))

    @Test fun surfacesFindings() {
        val t = build(pending = 2, degraded = listOf("dev_shell"), failures = listOf("open_url x3"))
        assertTrue(t.contains("degraded tools: dev_shell"))
        assertTrue(t.contains("failing repeatedly: open_url x3"))
        assertTrue(t.contains("2 learning proposal(s)"))
    }

    @Test fun staysEvidenceNotInstructions() {
        val t = build(degraded = listOf("a")).lowercase()
        assertFalse(t.contains("you must"))
        assertFalse(t.contains("always"))
    }

    @Test fun headerGetsHighContextPriority() =
        assertTrue(ContextWindowBudget.priority(OrionWatcherEvidence.HEADER + "\n- x") >= 95)
}

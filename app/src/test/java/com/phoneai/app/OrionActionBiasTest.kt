package com.phoneai.app

import org.junit.Assert.*
import org.junit.Test

class OrionActionBiasTest {
    private fun st(i: Long, tool: String, title: String = "", t: Long = i * 60_000L) =
        OrionRunLog.Step(i, tool, title, "", null, t, t + 1000, OrionRunLog.Status.DONE, "")

    @Test fun longReadOnlyStretchGetsANudgeThatKeepsConfirmation() {
        val steps = (1L..11L).map { st(it, "shell", "grep strings") }
        val n = OrionActionBias.nudge(steps, 12 * 60_000L)
        assertNotNull(n); assertTrue(n!!.contains("Confirmation stays"))
    }

    @Test fun anActionResetsTheStreak() {
        val steps = (1L..11L).map { st(it, "shell", "grep strings") } + st(12, "write_file", "patch")
        assertNull(OrionActionBias.nudge(steps, 13 * 60_000L))
    }

    @Test fun shortStretchIsLeftAlone() = assertNull(OrionActionBias.nudge((1L..4L).map { st(it, "shell", "ls") }, 5 * 60_000L))

    @Test fun slowStretchOfSixAfterTwelveMinutesIsNudged() {
        val steps = (1L..6L).map { st(it, "read_file", "read", it * 3 * 60_000L) }
        assertNotNull(OrionActionBias.nudge(steps, 20 * 60_000L))
    }
}

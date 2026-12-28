package com.phoneai.app

import org.junit.Assert.*
import org.junit.Test

class OrionCurrentJobTest {
    private fun step(title: String, status: OrionRunLog.Status, out: String = "") = OrionRunLog.Step(1, "shell", title, "", null, 10L, 20L, status, out)

    @Test fun aNewRequestStartsANewJobAndAContinueKeepsTheOldOne() {
        val first = OrionCurrentJob.after(null, "Fix the Witcher port freeze", listOf(step("Read log", OrionRunLog.Status.DONE, "ok")), false, null, null, 1000L)!!
        assertEquals("Fix the Witcher port freeze", first.objective)
        val again = OrionCurrentJob.after(first, "Contune use vps", listOf(step("Search dex", OrionRunLog.Status.DONE, "found env")), true, null, null, 2000L)!!
        assertEquals("Fix the Witcher port freeze", again.objective)
        assertEquals("stopped", again.status)
        assertEquals(1000L, again.startedAt)
    }

    @Test fun aTurnWithoutToolsChangesNothing() {
        assertNull(OrionCurrentJob.after(null, "hello", emptyList(), false, null, null, 1L))
    }

    @Test fun resumeCardOnlyForUnfinishedRecentJobs() {
        val ended = OrionCurrentJob.Record("job", "ended", "s", "", true, "", 1000L)
        assertFalse(OrionCurrentJob.resumable(ended, false, 2000L))
        assertTrue(OrionCurrentJob.resumable(ended, true, 2000L))
        assertTrue(OrionCurrentJob.resumable(ended.copy(status = "stopped"), false, 2000L))
        assertTrue(OrionCurrentJob.resumable(ended.copy(lastOk = false), false, 2000L))
        assertFalse(OrionCurrentJob.resumable(ended.copy(status = "closed"), true, 2000L))
        assertFalse(OrionCurrentJob.resumable(ended.copy(status = "stopped"), true, 5L * 24 * 3600 * 1000))
    }

    @Test fun blockNamesJobLastStepAndNext() {
        val r = OrionCurrentJob.Record("Fix freeze", "stopped", "Search dex", "found env", false, "stage \"patch\"", 0L)
        val t = OrionCurrentJob.format(r, "", 60_000L)
        assertTrue(t.contains("Fix freeze")); assertTrue(t.contains("FAILED")); assertTrue(t.contains("stage \"patch\"")); assertTrue(t.length <= 1100)
    }
}

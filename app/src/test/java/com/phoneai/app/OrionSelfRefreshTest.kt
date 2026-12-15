package com.phoneai.app

import org.junit.Assert.*
import org.junit.Test

class OrionSelfRefreshTest {
    @Test fun dueWhenNeverRunOrElapsed() {
        assertTrue(OrionSelfRefresh.due(0L, 1000L))
        assertFalse(OrionSelfRefresh.due(1000L, 2000L))
        assertTrue(OrionSelfRefresh.due(1000L, 1000L + OrionSelfRefresh.EVERY_MS))
        assertTrue(OrionSelfRefresh.due(5000L, 1000L))
    }
    @Test fun summaryListsWhatChanged() {
        val s = OrionSelfRefresh.summary("Orion is up to date (v1).", 2, true)
        assertTrue(s.contains("up to date")); assertTrue(s.contains("merged 2 repeated proposals")); assertTrue(s.contains("old goal"))
        assertEquals("update check skipped", OrionSelfRefresh.summary("", 0, false))
    }
    @Test fun staleGoal() {
        val day = 24 * 3_600_000L
        assertTrue(SoulEngineState.goalIsStale("x", 0L, day * 5, day))
        assertFalse(SoulEngineState.goalIsStale("x", day * 4, day * 4 + 1000, day))
        assertFalse(SoulEngineState.goalIsStale("", 0L, day * 5, day))
    }
}

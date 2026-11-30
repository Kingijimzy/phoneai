package com.phoneai.app

import org.junit.Assert.*
import org.junit.Test

class OrionWorldStateRunTest {
    private fun step(id: Long, tool: String, st: OrionRunLog.Status, out: String = "") =
        OrionRunLog.Step(id, tool, tool, "", null, 0L, 0L, st, out)

    @Test fun runStateReportsCountsAndLatestOutcomes() {
        val j = OrionWorldState.runState(listOf(
            step(1, "dev_write", OrionRunLog.Status.DONE, "ok"),
            step(2, "dev_shell", OrionRunLog.Status.FAILED, "exit=1\n  boom")
        ))
        assertEquals(2, j.getInt("steps"))
        assertEquals(1, j.getInt("failed"))
        assertEquals("exit=1 boom", j.getJSONArray("latest").getJSONObject(1).getString("note"))
    }

    @Test fun emptyRunIsZeroNotMissing() {
        assertEquals(0, OrionWorldState.runState(emptyList()).getInt("steps"))
    }
}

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

    @Test fun proofIsKeptAndGoesStaleWhenFilesChangeAfterIt() {
        fun st(i: Long, tool: String, title: String, out: String) = OrionRunLog.Step(i, tool, title, "", null, i, i + 1, OrionRunLog.Status.DONE, out)
        val steps = listOf(
            st(1, "shell", "Run unit tests", "12 passed in 3s"),
            st(2, "shell", "Gradle build", "BUILD FAILED in 40s"),
            st(3, "write_file", "Write patch", "ok")
        )
        val p = OrionCurrentJob.proofs(steps)
        assertEquals(2, p.size)
        assertTrue(p[0].contains("passed") && p[0].contains("files changed since"))
        assertTrue(p[1].contains("FAILED"))
        val rec = OrionCurrentJob.Record("job", "stopped", "s", "", true, "", 0L)
        assertTrue(OrionCurrentJob.format(rec, "", 1000L, p).contains("Proof already collected"))
    }

    @Test fun complaintsAndQuestionsDoNotReplaceTheJob() {
        val st = listOf(OrionRunLog.Step(1, "shell", "Run", "", null, 1L, 2L, OrionRunLog.Status.DONE, "ok"))
        val job = OrionCurrentJob.after(null, "It still freezes after playing, fix the APK so it stops freezing", st, false, null, null, 1L)!!
        val after = OrionCurrentJob.after(job, "What going on i am getting tired where fix you too much time thinking without action fix this now", st, true, null, null, 2L)!!
        assertEquals(job.objective, after.objective)
        assertNull(OrionCurrentJob.after(null, "What have report so far ?", st, false, null, null, 3L))
    }

    @Test fun conclusionsAreKeptAndPlansAreNot() {
        assertNull(OrionCurrentJob.asFinding("Now checking how the app reads LARECOMP_NATIVE_LIB_DIR before I patch code."))
        val f = OrionCurrentJob.asFinding("Found the bug in the binary. The timeline thread waits on a fence with an infinite timeout and dies on any non-zero return. Checking the APK structure so I can patch.")
        assertNotNull(f); assertTrue(f!!.contains("timeline thread"))
    }

    @Test fun theSameConclusionSaidAgainReplacesTheOldOne() {
        var l = OrionCurrentJob.withFinding(emptyList(), "The timeline thread dies on a spurious fence timeout return of 2", 1L)
        l = OrionCurrentJob.withFinding(l, "Found: the timeline thread dies on a spurious fence timeout (return 2)", 2L)
        assertEquals(1, l.size); assertEquals(2L, l[0].at)
        l = OrionCurrentJob.withFinding(l, "Extracted lib matches the installed APK exactly byte for byte", 3L)
        assertEquals(2, l.size)
    }
}

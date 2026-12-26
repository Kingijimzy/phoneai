package com.phoneai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionScaleContinueTest {
    private val job = "Build the whole game kit with all stages: terrain, combat, quests and UI"

    @Test fun progressReportOnBigJobKeepsGoing() {
        assertTrue(OrionAutoContinue.stoppedBeforeWholeJob(job, "", "Terrain and combat are done so far. Remaining: quests and UI.", 8, 0))
    }

    @Test fun finishedOrBlockedOrSmallStops() {
        assertFalse(OrionAutoContinue.stoppedBeforeWholeJob(job, "", "All stages are done and checked.", 8, 0))
        assertFalse(OrionAutoContinue.stoppedBeforeWholeJob(job, "", "Remaining: quests. Which one do you want first?", 8, 0))
        assertFalse(OrionAutoContinue.stoppedBeforeWholeJob("fix typo", "", "Fixed so far.", 8, 0))
        assertFalse(OrionAutoContinue.stoppedBeforeWholeJob(job, "", "Remaining: UI.", 1, 0))
        assertFalse(OrionAutoContinue.stoppedBeforeWholeJob(job, "", "Remaining: UI.", 8, OrionAutoContinue.MAX_SCALE_NUDGES))
    }
}

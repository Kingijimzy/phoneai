package com.phoneai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionProjectBarTest {
    private val day = 24 * 3_600_000L
    private val spine = OrionProjectSpine.create("Game engine", listOf("Launch one game", "Import folders"), emptyList(), emptyList(), 0L)

    @Test fun anOpenProjectShowsForAWeekAndAFinishedOneForAFewHours() {
        assertTrue(OrionProjectSpine.visible(spine, 6 * day, ""))
        assertFalse(OrionProjectSpine.visible(spine, 8 * day, ""))
        val done = spine.copy(stages = spine.stages.map { it.copy(done = true) })
        assertTrue(OrionProjectSpine.visible(done, 3_600_000L, ""))
        assertFalse(OrionProjectSpine.visible(done, day, ""))
    }

    @Test fun aHiddenBarStaysHiddenUntilThePlanChanges() {
        val hidden = OrionProjectSpine.key(spine)
        assertFalse(OrionProjectSpine.visible(spine, 0L, hidden))
        val changed = spine.copy(stages = spine.stages + OrionProjectSpine.Stage("Drivers", false, ""))
        assertTrue(OrionProjectSpine.visible(changed, 0L, hidden))
    }

    @Test fun aLongBuildWithoutAPlanIsAskedForOne() {
        val writes = (1..5).map { OrionRunLog.Step(it.toLong(), "dev_write", "", "", null, 0L, 1L, OrionRunLog.Status.DONE) }
        assertNotNull(OrionProjectSpine.missingPlanNudge(writes, false))
        assertNull(OrionProjectSpine.missingPlanNudge(writes, true))
        assertNull(OrionProjectSpine.missingPlanNudge(writes.take(4), false))
    }
}

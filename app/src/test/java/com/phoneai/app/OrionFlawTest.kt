package com.phoneai.app

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionFlawTest {
    @Test fun successSaysNothing() {
        val f = OrionFlawDetector()
        val o = f.observe("click", "clicked ok")
        assertNull(o.hint); assertNull(o.lesson)
    }

    @Test fun firstFailureAsksForAFixInTheSameTurn() {
        val o = OrionFlawDetector().observe("click", "error: node not found")
        assertTrue(o.hint!!, o.hint!!.contains("fix it in this same turn"))
    }

    @Test fun sameFailureTwiceDemandsAnotherRoute() {
        val f = OrionFlawDetector()
        f.observe("click", "error: node 12 not found")
        val o = f.observe("click", "error: node 15 not found")
        assertTrue(o.hint!!, o.hint!!.contains("same failure again"))
    }

    @Test fun threeDifferentFailuresInARowEscalate() {
        val f = OrionFlawDetector()
        f.observe("a", "error: x"); f.observe("b", "error: y")
        assertTrue(f.observe("c", "error: z").hint!!.contains("3 in a row"))
    }

    @Test fun recoveryLeavesALesson() {
        val f = OrionFlawDetector()
        f.observe("type", "error: no editable field")
        val o = f.observe("type", "typed 12 chars")
        assertNotNull(o.lesson); assertTrue(o.lesson!!.contains("type failed"))
        assertNull(f.observe("type", "typed again").lesson)
    }

    @Test fun tracebackCountsAsFailure() = assertTrue(OrionFlawDetector.isFailure("ok\nTraceback (most recent call last):\n x"))
}

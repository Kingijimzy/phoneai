package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionSpontaneityTest {
    private val base = OrionSpontaneity.Inputs(
        hour = 10, minutesSinceOwnerActive = 30.0, minutesSinceLastSpoken = 600.0, spokenToday = 0, strained = false, stuckCause = "",
        batteryPct = 80, charging = false, dnd = false, screenOn = true, situation = "", morningSentToday = true,
        usualStartHour = 8, worldHeadline = null
    )

    @Test fun stuckOrionSpeaksFirstAndSaysItIsChangingApproach() {
        val r = OrionSpontaneity.decide(base.copy(strained = true, stuckCause = "the same click failing"))!!
        assertEquals(OrionSpontaneity.Kind.STUCK, r.kind); assertTrue(r.text.contains("changing approach"))
    }

    @Test fun lowBatteryOutranksOtherThings() {
        val r = OrionSpontaneity.decide(base.copy(batteryPct = 9, strained = true, stuckCause = "x"))!!
        assertEquals(OrionSpontaneity.Kind.BATTERY, r.kind)
    }

    @Test fun morningNeedsHisHourAndANewsLine() {
        val m = base.copy(hour = 8, morningSentToday = false, worldHeadline = "Markets rally")
        assertEquals(OrionSpontaneity.Kind.MORNING, OrionSpontaneity.decide(m)!!.kind)
        assertNull(OrionSpontaneity.decide(m.copy(hour = 15)))
        assertNull(OrionSpontaneity.decide(m.copy(morningSentToday = true)))
    }

    @Test fun staysQuietWhenItShould() {
        val stuck = base.copy(strained = true, stuckCause = "x")
        assertNotNull(OrionSpontaneity.decide(stuck))
        assertNull(OrionSpontaneity.decide(stuck.copy(dnd = true)))
        assertNull(OrionSpontaneity.decide(stuck.copy(hour = 3)))
        assertNull(OrionSpontaneity.decide(stuck.copy(minutesSinceOwnerActive = 1.0)))
        assertNull(OrionSpontaneity.decide(stuck.copy(minutesSinceLastSpoken = 30.0)))
        assertNull(OrionSpontaneity.decide(stuck.copy(spokenToday = 4)))
        assertNull(OrionSpontaneity.decide(stuck.copy(situation = "He is probably in bed or asleep: stay silent")))
    }
}

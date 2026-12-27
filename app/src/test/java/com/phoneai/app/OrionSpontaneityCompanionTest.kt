package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionSpontaneityCompanionTest {
    private val base = OrionSpontaneity.Inputs(
        hour = 11, minutesSinceOwnerActive = 30.0, minutesSinceLastSpoken = 600.0, spokenToday = 0, strained = false, stuckCause = "",
        batteryPct = 80, charging = false, dnd = false, screenOn = true, situation = "", morningSentToday = true,
        usualStartHour = 8, worldHeadline = null
    )

    @Test fun asksHowTheThingWeBuiltIsGoingOnceADay() {
        val r = OrionSpontaneity.decide(base.copy(checkIn = "build the tracker app"))!!
        assertEquals(OrionSpontaneity.Kind.CHECKIN, r.kind); assertTrue(r.text.contains("tracker app"))
        assertNull(OrionSpontaneity.decide(base.copy(checkIn = "build the tracker app", checkInSentToday = true)))
        assertNull(OrionSpontaneity.decide(base.copy(checkIn = "build the tracker app", hour = 23)))
    }

    @Test fun morningCarriesYesterdayAndWhatIsNext() {
        val r = OrionSpontaneity.decide(base.copy(hour = 8, morningSentToday = false, yesterday = "ported the kit", nextUp = "the UI stage"))!!
        assertEquals(OrionSpontaneity.Kind.MORNING, r.kind)
        assertTrue(r.text.contains("Yesterday we ported the kit")); assertTrue(r.text.contains("UI stage"))
    }
}

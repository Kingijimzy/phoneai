package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar

class OrionHistoryGroupsTest {
    private fun at(day: Int, hour: Int) = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, day, hour, 0) }.timeInMillis

    @Test fun headingsFollowCalendarDays() {
        val now = at(31, 1)
        assertEquals("Today", OrionHistoryGroups.label(at(31, 0), now))
        assertEquals("Yesterday", OrionHistoryGroups.label(at(30, 23), now))
        assertEquals("Previous 7 days", OrionHistoryGroups.label(at(25, 12), now))
        assertEquals("Previous 30 days", OrionHistoryGroups.label(at(10, 12), now))
    }
}

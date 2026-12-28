package com.phoneai.app

import org.junit.Assert.*
import org.junit.Test

class OrionMomentsTest {
    private val day = 24L * 60 * 60 * 1000

    @Test fun aSaidWinIsAMomentAndAComplaintOrQuestionIsNot() {
        assertTrue(OrionMoments.isWin("It worked bro I play the game today without it crashing"))
        assertFalse(OrionMoments.isWin("It still not working"))
        assertFalse(OrionMoments.isWin("Did it work, no more freezing?"))
    }

    @Test fun recallNeedsATouchOrAnAnniversaryAndThenRests() {
        val list = OrionMoments.with(emptyList(), "The Witcher freeze patch finally held all night", 0L)
        assertNull(OrionMoments.pick(list, "the witcher freeze", day / 2))
        assertNotNull(OrionMoments.pick(list, "playing witcher again, no freeze", 2 * day))
        assertNull(OrionMoments.pick(list, "good morning", 2 * day))
        assertNotNull(OrionMoments.pick(list, "good morning", 7 * day))
        assertNull(OrionMoments.pick(list.map { it.copy(recalledAt = 7 * day) }, "witcher freeze", 8 * day))
    }

    @Test fun theSameMomentIsKeptOnce() {
        var l = OrionMoments.with(emptyList(), "The Witcher patch finally held all night", 1L)
        l = OrionMoments.with(l, "The Witcher patch finally held all night bro", 2L)
        assertEquals(1, l.size)
    }
}

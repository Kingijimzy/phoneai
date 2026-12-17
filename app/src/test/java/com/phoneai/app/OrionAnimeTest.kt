package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionAnimeTest {
    @Test fun eyesStayOpenBetweenBlinksAndCloseDuringOne() {
        assertEquals(1f, OrionAppearance.blink(2.0f), 0.0001f)
        assertTrue(OrionAppearance.blink(4.3f + 0.065f) < 0.2f)
    }
    @Test fun everyStateHasItsOwnEyeColourAndErrorIsNotCalm() {
        val colours = OrbView.Mode.values().map { OrionAppearance.accent(it) }
        assertTrue(colours.toSet().size >= 5)
        assertNotEquals(OrionAppearance.accent(OrbView.Mode.IDLE), OrionAppearance.accent(OrbView.Mode.ERROR))
    }
}

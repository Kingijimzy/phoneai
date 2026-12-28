package com.phoneai.app

import org.junit.Assert.*
import org.junit.Test

class OrionPortraitTest {
    @Test fun plainStatementsAboutHimselfAreCaught() {
        assertEquals("annoys", OrionPortrait.capture("I hate when you waste time thinking.")!!.first)
        assertEquals("likes", OrionPortrait.capture("That was great. I love The Witcher so much")!!.first)
        assertNull(OrionPortrait.capture("Fix the freeze in the APK"))
        assertNull(OrionPortrait.capture("I hate that my password is wrong"))
    }

    @Test fun sayingItAgainReplacesAndEachKindIsBounded() {
        var l = OrionPortrait.with(emptyList(), "annoys", "I hate slow replies from you", 1L)
        l = OrionPortrait.with(l, "annoys", "I hate slow replies from you bro", 2L)
        assertEquals(1, l.size)
        for (i in 3L..12L) l = OrionPortrait.with(l, "annoys", "thing$i number$i other$i", i)
        assertEquals(6, l.size)
        assertEquals(l, OrionPortrait.with(l, "nonsense", "text here", 20L))
    }

    @Test fun blockSeparatesHimFromOrionAndStaysBounded() {
        var l = OrionPortrait.with(emptyList(), "likes", "long Witcher sessions", 1L)
        l = OrionPortrait.with(l, "view", "Jarvis beats Ultron", 2L)
        val t = OrionPortrait.format(l)
        assertTrue(t.contains("WHO KINGI IS")); assertTrue(t.contains("YOUR OWN SIDE")); assertTrue(t.length <= OrionPortrait.MAX_BLOCK)
        assertTrue(OrionPortrait.format(emptyList()).contains("op=portrait"))
    }
}

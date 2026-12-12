package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionCharterTest {

    @Test
    fun theCharterIsSmallEnoughToReadAtOneGlance() {
        // The thing being replaced was ~23k characters of standing imperatives recited every turn.
        val chars = OrionCharter.TEXT.length
        assertTrue("charter grew to $chars chars", chars < 2_500)
        assertTrue(OrionCharter.isLean(chars))
    }

    @Test
    fun itGrantsRatherThanProhibits() {
        val t = OrionCharter.TEXT
        assertTrue(t, t.contains("Your default is to act"))
        assertTrue(t, t.contains("You may explore anything you can reach"))
        assertTrue(t, t.contains("rewrite your own code"))
        assertFalse("no numbered policy survives into the charter", t.contains("1."))
        assertFalse(t.contains("MUST NOT"))
    }

    @Test
    fun safetyIsDelegatedToCodeNotToHisReading() {
        val t = OrionCharter.TEXT
        assertTrue("the charter must say where the real limit lives", t.contains("enforced in code"))
        assertTrue(t.contains("you do not need to police it in your head"))
    }

    @Test
    fun itNamesTheLoopFailureAsAWrongMove() {
        val t = OrionCharter.TEXT
        assertTrue(t, t.contains("not to repeat the same call harder"))
        assertTrue(t.contains("not to declare yourself incapable"))
    }

    @Test
    fun theOperatingHabitsSurviveTheCompression() {
        // These cues came from the doctrine this charter replaces; losing them silently would be a behaviour change.
        val t = OrionCharter.TEXT
        assertTrue(t, t.contains("[THOUGHT]"))
        assertTrue(t, t.contains("recall"))
        assertTrue(t, t.contains("put it back"))
    }

    @Test
    fun leanDoctrineIsSmallerThanWhatItReplaced() {
        // Measured, not asserted on faith: the retired pre-action block and the identity lock together.
        val before = 962 + 3_318
        val after = OrionCharter.block().length
        assertTrue("charter is $after chars, replaced $before", after < before)
    }

    @Test
    fun theBlockIsLabelled() {
        assertTrue(OrionCharter.block().startsWith("WHO YOU ARE (" + OrionCharter.VERSION + ")"))
    }

    @Test
    fun doctrineSizeIsMeasurable() {
        assertEquals(10, OrionCharter.doctrineChars("12345", "67890"))
        assertEquals(0, OrionCharter.doctrineChars())
    }
}

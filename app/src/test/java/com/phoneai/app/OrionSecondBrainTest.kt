package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionSecondBrainTest {
    @Test fun promisesOutrankFollowUpsAndGuesses() {
        val top = OrionSecondBrain.rank(listOf(
            OrionSecondBrain.Item("guesses to check", "3 ready", 43),
            OrionSecondBrain.Item("promise", "send the build", 95),
            OrionSecondBrain.Item("follow-up", "call back", 80),
            OrionSecondBrain.Item("unfinished job", "port the kit", 70)))
        assertEquals(listOf("promise", "follow-up", "unfinished job"), top.map { it.kind })
    }

    @Test fun briefIsShortAndEmptyWhenNothingWaits() {
        assertEquals("", OrionSecondBrain.brief(emptyList()))
        assertTrue(OrionSecondBrain.brief(listOf(OrionSecondBrain.Item("promise", "x".repeat(300), 90))).length < 120)
    }
}

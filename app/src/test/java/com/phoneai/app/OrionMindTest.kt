package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionMindTest {
    private val now = 10L * 86_400_000L

    @Test fun anUnfinishedReplyKeepsItsLoopAndAFinishedOneClosesIt() {
        val open = OrionSelfState.fold(emptyList(), "port the game to android", "I got the build running but I still need to fix the crash.", now)
        assertEquals(1, open.size)
        val closed = OrionSelfState.fold(open, "port the game to android", "Done, the port is installed and it works.", now + 1000)
        assertTrue(closed.isEmpty())
    }

    @Test fun oldLoopsAgeOutAndTheListIsBounded() {
        val stale = listOf(OrionSelfState.Loop("old thing to do", 0L))
        assertTrue(OrionSelfState.fold(stale, "hello there friend", "Hi.", now).isEmpty())
        var l = emptyList<OrionSelfState.Loop>()
        for (i in 1..12) l = OrionSelfState.fold(l, "task number $i goes here", "I still need to finish this.", now + i)
        assertEquals(OrionSelfState.MAX_LOOPS, l.size)
    }

    @Test fun attentionKeepsTheRelevantBlockWithinBudget() {
        val blocks = listOf(
            OrionMindBrief.Block("always", "ALWAYS block", 100),
            OrionMindBrief.Block("apk", "apk port android build notes " + "a".repeat(100), 10),
            OrionMindBrief.Block("cooking", "recipes and cooking ideas " + "b".repeat(100), 10)
        )
        val kept = OrionMindBrief.fit(blocks, "fix the apk port build", budget = 200).map { it.name }
        assertTrue("always" in kept)
        assertTrue("apk" in kept)
        assertFalse("cooking" in kept)
    }

    @Test fun repeatedCorrectionsAreFoundAndOneOffsAreNot() {
        val r = OrionConsolidation.repeatedCorrections(listOf(
            "stop asking questions at the end of every reply",
            "stop asking questions at the end of your reply",
            "use blue colour for the logo"
        ))
        assertTrue(r.any { it.contains("questions") })
        assertFalse(r.any { it.contains("logo") })
    }
}

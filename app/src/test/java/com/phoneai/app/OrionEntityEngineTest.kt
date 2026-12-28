package com.phoneai.app

import com.phoneai.app.OrionEntityEngine.Percept
import com.phoneai.app.OrionEntityEngine.Situation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OrionEntityEngineTest {
    @Before fun fresh() = OrionMindState.resetForTest()

    private fun p(hour: Int = 14, idle: Long = 10 * 60_000L, chat: Boolean = false, full: Boolean = false, call: Boolean = false, work: Boolean = false) =
        Percept(hour, idle, chat, full, call, work)

    private val calm get() = OrionMindState.snapshot(OrionMindState.Body(80, false, 0, 0L), 0, false)

    @Test fun beingSpokenToBeatsEverythingElse() =
        assertEquals(Situation.WITH_ME, OrionEntityEngine.situationOf(p(idle = 1000, chat = true, call = true, full = true)))

    @Test fun theSituationFollowsTheSignals() {
        assertEquals(Situation.OCCUPIED, OrionEntityEngine.situationOf(p(full = true)))
        assertEquals(Situation.ME_WORKING, OrionEntityEngine.situationOf(p(work = true)))
        assertEquals(Situation.RESTING, OrionEntityEngine.situationOf(p(hour = 2, idle = 30 * 60_000L)))
        assertEquals(Situation.AWAY, OrionEntityEngine.situationOf(p(idle = 3 * 3_600_000L)))
        assertEquals(Situation.ELSEWHERE, OrionEntityEngine.situationOf(p()))
    }

    @Test fun onlyBeingWithHimLetsHimSpeakUnprompted() {
        assertTrue(OrionEntityEngine.stanceOf(p(idle = 1000, chat = true), calm).mayVolunteerSpeech)
        assertFalse(OrionEntityEngine.stanceOf(p(full = true), calm).mayVolunteerSpeech)
        assertEquals("none", OrionEntityEngine.stanceOf(p(work = true), calm).initiative)
    }

    @Test fun aStrainedMindFeelsFocusedAndATiredOneCalm() {
        repeat(6) { OrionMindState.onToolOutcome("t$it", true) }
        val strained = OrionMindState.snapshot(OrionMindState.Body(80, false, 0, 0L), 0, false)
        assertEquals("focused", OrionEntityEngine.moodOf(strained, Situation.ELSEWHERE))
        OrionMindState.resetForTest()
        val low = OrionMindState.snapshot(OrionMindState.Body(10, false, 0, 0L), 0, false)
        assertEquals("calm", OrionEntityEngine.moodOf(low, Situation.ELSEWHERE))
    }

    @Test fun aTenseOwnerGetsPlainWordsAndWhatWasUnderstoodFirst() {
        val st = OrionEntityEngine.stanceOf(p(idle = 1000, chat = true), calm)
        val tense = OrionOwnerRead.Read(OrionOwnerRead.Kind.CHAT, 0.8, false)
        assertTrue(OrionEntityEngine.registerFor(st, tense).contains("understood"))
        assertEquals(st.verbosity, OrionEntityEngine.registerFor(st, null))
    }
}

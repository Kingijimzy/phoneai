package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Test

class OrionWatcherMemoryTest {
    private fun n(at: Long, kind: String, text: String) = OrionWatcherMemory.Note(at, kind, text)

    @Test fun recallRanksByWordsSharedThenNewest() {
        val notes = listOf(n(1, "ci", "gradle cache corrupted, cleared it"), n(2, "fault", "termux timeout on long builds"), n(3, "ci", "gradle test failed in belief store"))
        assertEquals(listOf(3L, 1L), OrionWatcherMemory.rank(notes, "why did gradle fail").map { it.at })
    }

    @Test fun emptyQuestionGivesNewestNotes() {
        val notes = listOf(n(1, "a", "first note here"), n(2, "b", "second note here"))
        assertEquals(listOf(2L, 1L), OrionWatcherMemory.rank(notes, "").map { it.at })
    }
}

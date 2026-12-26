package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Test

class OrionBeliefSupersedeTest {
    private fun b(id: String, scope: String, text: String) = OrionBeliefs.Belief(id, scope, text, 60, "", emptyList(), "auto", 0, 0, 0)

    @Test fun nearDuplicateIsFoundInSameScope() {
        val list = listOf(b("a", "self", "My checked guesses are right 62% of the time across 20 guesses"), b("b", "us", "Kingi likes short answers"))
        assertEquals(0, OrionBeliefs.supersededIndex(list, "self", "My checked guesses are right 71% of the time across 24 guesses"))
    }

    @Test fun differentTopicOrScopeIsNotMerged() {
        val list = listOf(b("a", "self", "My checked guesses are right 62% of the time across 20 guesses"))
        assertEquals(-1, OrionBeliefs.supersededIndex(list, "world", "My checked guesses are right 71% of the time across 24 guesses"))
        assertEquals(-1, OrionBeliefs.supersededIndex(list, "self", "Kingi prefers dark themes everywhere"))
    }
}

package com.phoneai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionMemoryAutoReviewTest {
    @Test fun factsFromKingisOwnWordsAreKept() {
        assertTrue(OrionMemoryAutoReview.eligible("pending", "general", "user_observation", 0.55))
    }

    @Test fun everythingElseStillWaitsForHim() {
        assertFalse(OrionMemoryAutoReview.eligible("pending", "general", "agent", 0.9))
        assertFalse(OrionMemoryAutoReview.eligible("pending", "sensitive", "user_observation", 0.9))
        assertFalse(OrionMemoryAutoReview.eligible("pending", "general", "user_observation", 0.3))
        assertFalse(OrionMemoryAutoReview.eligible("rejected", "general", "user_observation", 0.9))
    }
}

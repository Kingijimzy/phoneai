package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionFeatureRecallTest {
    @Test fun multiPartBuildsPointAtWorkers() {
        val h = OrionFeatureRecall.hintFor("1. build the apk\n2. test it and then deploy to the vps")
        assertTrue(h.contains("spawn_worker"))
    }

    @Test fun pastReferencesPointAtHistory() {
        assertTrue(OrionFeatureRecall.hintFor("do it like you did last time with the login").contains("history"))
    }

    @Test fun preferencesPointAtBelief() {
        assertTrue(OrionFeatureRecall.hintFor("from now on keep answers short please").contains("belief"))
    }

    @Test fun smallTalkGetsNothing() {
        assertEquals("", OrionFeatureRecall.hintFor("hello there"))
    }
}

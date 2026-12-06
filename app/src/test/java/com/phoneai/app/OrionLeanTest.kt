package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionLeanTest {
    @Test fun primeObjectiveIsShortAndHasTheThoughtStep() {
        assertTrue(OrionLean.PRIME.length < 1300)
        assertTrue(OrionLean.PRIME.contains("[THOUGHT]"))
        assertTrue(OrionLean.PRIME.contains("recall"))
    }
}

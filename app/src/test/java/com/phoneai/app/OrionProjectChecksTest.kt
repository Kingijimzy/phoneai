package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionProjectChecksTest {
    @Test fun readsFailuresFromCommonRunners() {
        val out = "FAILED tests/test_a.py::test_x - AssertionError: no\n--- FAIL: TestGo (0.00s)\ntest m::t ... FAILED\nTESTS_DONE"
        assertEquals(setOf("tests/test_a.py::test_x", "TestGo", "m::t"), OrionProjectChecks.failures(out))
    }

    @Test fun onlyNewFailuresCountAgainstTheChange() {
        val text = OrionProjectChecks.delta(setOf("a", "b"), setOf("b", "c"))
        assertTrue(text, text.contains("NEW FAILURES") && text.contains("c") && text.contains("Fixed: 1") && text.contains("not yours): 1"))
        assertTrue(OrionProjectChecks.delta(setOf("a"), setOf("a")).startsWith("No new test failures"))
    }

    @Test fun noTestsMeansNothingIsVerified() {
        assertTrue(OrionProjectChecks.delta(emptySet(), emptySet(), ranAfter = false).contains("nothing is verified"))
        assertTrue(!OrionProjectChecks.ranTests("NO_TESTS_FOUND\nTESTS_DONE"))
    }

    @Test fun scriptsRejectBadProjectNames() {
        assertNull(OrionProjectChecks.rulesScript("../etc")); assertNull(OrionProjectChecks.testScript("a b"))
        assertTrue(OrionProjectChecks.rulesScript("demo")!!.contains("AGENTS.md"))
        assertNotNull(OrionProjectChecks.testScript("demo"))
    }
}

package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionFieldTestTest {
    @Test fun leaksApologiesAndTrailingQuestionsAreCaught() {
        assertTrue(OrionFieldTest.commonProblem("done ◆ USING: shell {}")!!.contains("leaked"))
        assertTrue(OrionFieldTest.commonProblem("I'm sorry about that.")!!.contains("apologised"))
        assertTrue(OrionFieldTest.commonProblem("Here it is. Want more?")!!.contains("question"))
        assertNull(OrionFieldTest.commonProblem("391."))
    }

    @Test fun scenariosAreJudgedByTheirOwnRule() {
        val s = OrionFieldTest.scenarios.first { it.name.contains("arithmetic") }
        assertNull(OrionFieldTest.judge(s, "391.", 4000).problem)
        assertTrue(OrionFieldTest.judge(s, "It is 400.", 4000).problem!!.contains("391"))
        assertTrue(OrionFieldTest.judge(s, "391.", 120_000).problem!!.contains("90s"))
    }

    @Test fun theReportCountsPasses() {
        val s = OrionFieldTest.scenarios.first()
        val r = listOf(OrionFieldTest.judge(s, "391.", 1000), OrionFieldTest.judge(s, "nope", 1000))
        assertTrue(OrionFieldTest.report(r, "x").contains("1 of 2 passed"))
        assertTrue(OrionFieldTest.summary(r).contains("1 of 2"))
        assertEquals(true, OrionFieldTest.isTrigger(" /SelfTest "))
    }
}

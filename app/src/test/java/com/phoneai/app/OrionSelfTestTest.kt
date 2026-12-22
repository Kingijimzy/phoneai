package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionSelfTestTest {
    @Test fun leaksApologiesAndTrailingQuestionsAreCaught() {
        assertTrue(OrionSelfTest.commonProblem("done ◆ USING: shell {}")!!.contains("leaked"))
        assertTrue(OrionSelfTest.commonProblem("I'm sorry about that.")!!.contains("apologised"))
        assertTrue(OrionSelfTest.commonProblem("Here it is. Want more?")!!.contains("question"))
        assertNull(OrionSelfTest.commonProblem("391."))
    }

    @Test fun scenariosAreJudgedByTheirOwnRule() {
        val s = OrionSelfTest.scenarios.first { it.name.contains("arithmetic") }
        assertNull(OrionSelfTest.judge(s, "391.", 4000).problem)
        assertTrue(OrionSelfTest.judge(s, "It is 400.", 4000).problem!!.contains("391"))
        assertTrue(OrionSelfTest.judge(s, "391.", 120_000).problem!!.contains("90s"))
    }

    @Test fun theReportCountsPasses() {
        val s = OrionSelfTest.scenarios.first()
        val r = listOf(OrionSelfTest.judge(s, "391.", 1000), OrionSelfTest.judge(s, "nope", 1000))
        assertTrue(OrionSelfTest.report(r, "x").contains("1 of 2 passed"))
        assertTrue(OrionSelfTest.summary(r).contains("1 of 2"))
        assertEquals(true, OrionSelfTest.isTrigger(" /SelfTest "))
    }
}

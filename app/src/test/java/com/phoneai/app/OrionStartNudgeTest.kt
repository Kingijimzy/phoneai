package com.phoneai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionStartNudgeTest {
    private val plan = "Here's the plan. Route A: port the engine natively. Route B: repack the existing build. " +
        "Step 1: check storage. Step 2: fetch the sources. Tell me which route you prefer and I will go."

    @Test fun aPlanOrMenuInsteadOfStartingATaskIsCaught() =
        assertTrue(OrionAutoContinue.plansInsteadOfStarting("Build the Witcher port for my phone", plan, 0))

    @Test fun onceAToolHasRunItIsNotCaught() =
        assertFalse(OrionAutoContinue.plansInsteadOfStarting("Build the Witcher port for my phone", plan, 2))

    @Test fun aShortQuestionOrAShortAnswerIsLeftAlone() {
        assertFalse(OrionAutoContinue.plansInsteadOfStarting("what is route A?", plan, 0))
        assertFalse(OrionAutoContinue.plansInsteadOfStarting("Build it", "Route A is fine.", 0))
    }

    @Test fun anAnswerWithoutAPlanShapeIsLeftAlone() =
        assertFalse(OrionAutoContinue.plansInsteadOfStarting("Create a note about the weather", "x".repeat(200), 0))
}

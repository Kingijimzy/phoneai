package com.phoneai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionThinkingBudgetTest {
    @Test fun shortThinkingIsFine() = assertFalse(OrionThinkingBudget.overrun(2_000, 10_000))

    @Test fun tooMuchReasoningTextTripsTheBudget() = assertTrue(OrionThinkingBudget.overrun(OrionThinkingBudget.MAX_REASONING_CHARS, 5_000))

    @Test fun tooLongWithoutAnActionTripsTheBudget() = assertTrue(OrionThinkingBudget.overrun(100, OrionThinkingBudget.MAX_REASONING_MS))

    @Test fun theMarkIsReadOnce() {
        OrionThinkingBudget.mark(true)
        assertTrue(OrionThinkingBudget.consumeReasoningOnly())
        assertFalse(OrionThinkingBudget.consumeReasoningOnly())
    }

    @Test fun theNudgeTellsTheModelToActNotThink() {
        assertTrue(OrionThinkingBudget.NUDGE.contains("Do not deliberate again"))
        assertTrue(OrionThinkingBudget.NUDGE.contains("call the tool"))
    }
}

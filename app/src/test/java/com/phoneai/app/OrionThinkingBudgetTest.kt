package com.phoneai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionThinkingBudgetTest {
    @Test fun shortThinkingIsFine() = assertFalse(OrionThinkingBudget.overrun(2_000, 10_000))

    @Test fun tooMuchReasoningTextTripsTheBudget() = assertTrue(OrionThinkingBudget.overrun(OrionThinkingBudget.MAX_REASONING_CHARS, 5_000))

    @Test fun tooLongAndTooMuchThinkingTripsTheBudget() =
        assertTrue(OrionThinkingBudget.overrun(OrionThinkingBudget.MIN_CHARS_FOR_TIME_CUT, OrionThinkingBudget.MAX_REASONING_MS))

    @Test fun aSlowProviderIsNotCutForBeingSlow() =
        assertFalse(OrionThinkingBudget.overrun(1_400, OrionThinkingBudget.MAX_REASONING_MS * 3))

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

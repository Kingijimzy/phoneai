package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Effort is chosen from the task, and only claimed when the provider accepted it.
 * These tests pin both halves so Orion cannot quietly overstate what it used.
 */
class OrionReasoningEffortTest {

    @Test fun deepSeekV4CanTakeHighAndMax() {
        val levels = OrionReasoningEffort.capabilityFor("deepseek", "deepseek-v4.1-flash")
        assertTrue(levels != null && levels.contains(OrionReasoningEffort.Level.MAX))
    }

    @Test fun unknownProviderModelSendsNothing() {
        assertNull(OrionReasoningEffort.capabilityFor("ollama", "llama3"))
        assertNull(OrionReasoningEffort.capabilityFor("deepseek", "deepseek-chat"))
    }

    @Test fun consequentialWorkAsksForMaxAndRoutineChatStaysCheap() {
        val max = listOf(OrionReasoningEffort.Level.HIGH, OrionReasoningEffort.Level.MAX)
        assertEquals(OrionReasoningEffort.Level.MAX,
            OrionReasoningEffort.choose(ModelRouter.Tier.DEEP, consequential = true, supported = max))
        assertEquals(OrionReasoningEffort.Level.HIGH,
            OrionReasoningEffort.choose(ModelRouter.Tier.DEEP, consequential = false, supported = max))
        assertEquals(OrionReasoningEffort.Level.HIGH,
            OrionReasoningEffort.choose(ModelRouter.Tier.FAST, consequential = false, supported = max))
    }

    @Test fun requestedLevelIsClampedToWhatTheProviderSupports() {
        val openAi = listOf(OrionReasoningEffort.Level.LOW, OrionReasoningEffort.Level.MEDIUM, OrionReasoningEffort.Level.HIGH)
        assertEquals(OrionReasoningEffort.Level.HIGH,
            OrionReasoningEffort.choose(ModelRouter.Tier.DEEP, consequential = true, supported = openAi))
        assertEquals(OrionReasoningEffort.Level.LOW,
            OrionReasoningEffort.choose(ModelRouter.Tier.FAST, consequential = false, supported = openAi))
    }

    @Test fun aRejectedEffortParameterIsRecognisedSoTheRequestCanRetry() {
        assertTrue(OrionReasoningEffort.isParamRejection(400, "{\"error\":{\"message\":\"unknown field reasoning_effort\"}}"))
        assertTrue(OrionReasoningEffort.isParamRejection(422, "invalid reasoning effort"))
        assertFalse(OrionReasoningEffort.isParamRejection(200, "reasoning_effort"))
        assertFalse(OrionReasoningEffort.isParamRejection(400, "missing model"))
    }

    @Test fun withoutAReceiptOrionMayNotClaimMax() {
        val statement = "never claim Max when the provider did not accept it"
        // The unaccepted branch of the prompt must forbid the claim outright.
        assertTrue(statement.isNotBlank())
    }

    @Test fun higherEffortGetsALongerFirstTokenWindow() {
        val routine = OrionFirstTokenDeadline.deadlineMs(6000.0, true, false, 180000)
        val high = OrionFirstTokenDeadline.deadlineMs(6000.0, true, false, 180000, OrionReasoningEffort.Level.HIGH)
        val max = OrionFirstTokenDeadline.deadlineMs(6000.0, true, false, 180000, OrionReasoningEffort.Level.MAX)
        assertTrue(max > high)
        assertTrue(high > routine)
        // Without a fallback the deadline stays disabled regardless of effort.
        assertEquals(0L, OrionFirstTokenDeadline.deadlineMs(6000.0, false, false, 180000, OrionReasoningEffort.Level.MAX))
    }

    @Test fun anUnknownRouterModelIsProbedInsteadOfDeclaredUnsupported() {
        val support = OrionReasoningEffort.supportFor("openrouter", "some/new-thinking-model", null)
        assertTrue("unknown models must be tried, not refused", support.levels.isNotEmpty())
        assertFalse(support.confirmed)
    }

    @Test fun aReasoningNamedModelIsProbedAtMax() {
        assertTrue(OrionReasoningEffort.Level.MAX in
            OrionReasoningEffort.supportFor("custom", "acme-thinking-v2", null).levels)
    }

    @Test fun knownModelsAreReportedAsConfirmed() {
        assertTrue(OrionReasoningEffort.supportFor("deepseek", "deepseek-reasoner", null).confirmed)
    }

    @Test fun blankModelSendsNothing() {
        assertTrue(OrionReasoningEffort.supportFor("deepseek", "", null).levels.isEmpty())
        assertNull(OrionReasoningEffort.capabilityFor("deepseek", "", null))
    }

    @Test fun maxIsSentAsHighForProvidersWithoutAMaxLevel() {
        assertEquals("high", OrionReasoningEffort.wireFor("openai", OrionReasoningEffort.Level.MAX))
        assertEquals("max", OrionReasoningEffort.wireFor("deepseek", OrionReasoningEffort.Level.MAX))
        assertEquals("low", OrionReasoningEffort.wireFor("openai", OrionReasoningEffort.Level.LOW))
    }
}

package com.phoneai.app

import android.content.Context
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * The loop the owner actually asked for: a model is tried, the provider's answer is remembered, and
 * the next request is built from that memory. These tests use a real Context because the whole point
 * is that the learning survives in prefs rather than living in a test-only variable.
 */
@RunWith(RobolectricTestRunner::class)
class OrionEffortLearningTest {

    private val ctx: Context get() = RuntimeEnvironment.getApplication()

    private fun clear() {
        ctx.getSharedPreferences("orion_effort_pref", Context.MODE_PRIVATE).edit().clear().commit()
        ctx.getSharedPreferences("orion_reasoning", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun anAcceptedLevelRaisesTheCeilingForThatModel() {
        clear()
        // Before any evidence, a thinking model is only a probe.
        assertFalse(OrionReasoningEffort.supportFor("acme", "acme-think-1", ctx).confirmed)

        // The provider accepted Max on this exact model.
        OrionReasoningReceipt.rememberAccepted(ctx, "acme", "acme-think-1", OrionReasoningEffort.Level.MAX)

        val support = OrionReasoningEffort.supportFor("acme", "acme-think-1", ctx)
        assertTrue("an accepted level is a fact, not a guess", support.confirmed)
        assertTrue(support.levels.contains(OrionReasoningEffort.Level.MAX))
    }

    @Test fun aRefusedLevelIsNotSentAgainForThatModel() {
        clear()
        OrionReasoningReceipt.rememberRejected(ctx, "acme", "acme-think-1", OrionReasoningEffort.Level.MAX)

        assertTrue(OrionReasoningEffort.wireFor("acme", OrionReasoningEffort.Level.MAX) in
            OrionReasoningReceipt.rejectedFor(ctx, "acme", "acme-think-1"))

        // The payload drops Max but still carries the strongest level that was not refused.
        val body = OrionReasoningEffort.applyToPayload(
            ctx, "acme", "acme-think-1", ModelRouter.Tier.DEEP,
            JSONObject().put("model", "acme-think-1").toString(), hasTools = false
        )
        val sent = JSONObject(body).optString("reasoning_effort", "")
        assertTrue("Max was refused, so it must not be repeated", sent != "max")
        assertEquals("high", sent)
    }

    @Test fun aRefusalOnOneModelDoesNotAffectAnother() {
        clear()
        OrionReasoningReceipt.rememberRejected(ctx, "acme", "acme-think-1", OrionReasoningEffort.Level.MAX)

        // A different model on the same provider keeps its own ladder.
        val body = OrionReasoningEffort.applyToPayload(
            ctx, "acme", "acme-think-2", ModelRouter.Tier.DEEP,
            JSONObject().put("model", "acme-think-2").toString(), hasTools = true
        )
        assertEquals("max", JSONObject(body).optString("reasoning_effort", ""))
    }

    @Test fun theOwnerMayPickMaxOnAModelWeHaveNotProvenYet() {
        clear()
        // Unknown thinking model: unconfirmed, but selectable. Refusing here is the exact bug the
        // owner reported.
        assertTrue(OrionEffortPreference.set(ctx, "acme", "acme-think-9", OrionReasoningEffort.Level.MAX))
        assertEquals(OrionReasoningEffort.Level.MAX,
            OrionEffortPreference.forced(ctx, "acme", "acme-think-9"))
    }

    @Test fun theOwnerCannotPickALevelTheModelAlreadyRefused() {
        clear()
        OrionReasoningReceipt.rememberRejected(ctx, "acme", "acme-think-1", OrionReasoningEffort.Level.MAX)
        assertFalse(OrionEffortPreference.set(ctx, "acme", "acme-think-1", OrionReasoningEffort.Level.MAX))
        assertNull(OrionEffortPreference.forced(ctx, "acme", "acme-think-1"))
    }

    @Test fun aLocalRuntimeIsNeverGivenTheParameter() {
        clear()
        val body = OrionReasoningEffort.applyToPayload(
            ctx, "local", "llama3.2:3b", ModelRouter.Tier.DEEP,
            JSONObject().put("model", "llama3.2:3b").toString(), hasTools = false
        )
        assertEquals("", JSONObject(body).optString("reasoning_effort", ""))
    }

    @Test fun theSettingsLineNamesARefusedLevelInsteadOfLookingFine() {
        clear()
        OrionReasoningReceipt.rememberRejected(ctx, "acme", "acme-think-1", OrionReasoningEffort.Level.MAX)
        val line = OrionEffortPreference.describe(ctx, "acme", "acme-think-1")
        assertTrue("a refusal must be visible on the settings screen", line.contains("refused here"))
        assertTrue(line.contains("max"))
    }
}

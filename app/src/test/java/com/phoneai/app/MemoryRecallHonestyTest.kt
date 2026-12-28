package com.phoneai.app

import android.content.Context
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Retrieval must not report an empty memory when the truth is "you wrote things down but never
 * approved them". The model reads whatever this returns as the state of the world, and has told the
 * owner it remembered nothing about facts it had recorded.
 */
@RunWith(RobolectricTestRunner::class)
class MemoryRecallHonestyTest {

    private lateinit var context: Context

    @Before fun setUp() {
        context = RuntimeEnvironment.getApplication()
        MemoryStore.clear(context)
    }

    @After fun tearDown() {
        MemoryStore.clear(context)
    }

    @Test
    fun anUnapprovedProposalIsCountedRatherThanReportedAsNoMemory() {
        MemoryStore.addObservedProposal(context, "preference", "prefers concise technical explanations", 0.7, "observed")

        val block = MemoryStore.promptBlock(context, "how should I explain this")
        assertTrue("must say something is waiting", block.contains("proposal"))
        assertTrue("must tell the model where to send the owner", block.contains("Memory screen"))
    }

    @Test
    fun thePendingTextItselfIsNeverQuotedIntoThePrompt() {
        val secretish = "prefers concise technical explanations"
        MemoryStore.addObservedProposal(context, "preference", secretish, 0.7, "observed")

        val block = MemoryStore.promptBlock(context, "concise explanations")
        assertFalse("an unapproved proposal must not leak its text", block.contains(secretish))
    }

    @Test
    fun anApprovedMemoryIsReturnedNormallyWithNoProposalNotice() {
        val saved = MemoryStore.addOwnerConfirmed(context, "preference", "prefers concise technical explanations")
        requireNotNull(saved)

        val block = MemoryStore.promptBlock(context, "concise explanations")
        assertTrue(block.contains("prefers concise technical explanations"))
        assertFalse(block.contains("waiting for your review"))
    }

    @Test
    fun aGenuinelyEmptyStoreSaysSoPlainly() {
        val block = MemoryStore.promptBlock(context, "anything")
        assertTrue(block.contains("no stored memories"))
        assertFalse(block.contains("proposal"))
    }

    @Test
    fun aSensitiveProposalIsNotEvenCountedBecauseItCanNeverBeApprovedIntoAPrompt() {
        MemoryStore.addObservedProposal(context, "credential", "my api_key is abc123", 0.7, "observed")

        val block = MemoryStore.promptBlock(context, "credential")
        assertTrue("sensitive text must not be hinted at", block.contains("no stored memories"))
    }
}

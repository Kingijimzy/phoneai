package com.phoneai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The registry advertises 246 tools; 126 of them had never had a successful run. Nothing in the prompt
 * distinguished "this exists" from "this has been shown to work", so the tool count read as capability.
 */
class OrionRouteLedgerRegistrationTest {

    private fun stat(ok: Int, fail: Int) = OrionToolHealth.Stat(ok = ok, fail = fail)

    @Test
    fun anUntriedRegistryIsHonestThatMostOfItHasNeverRun() {
        val block = OrionRouteLedger.promptBlock(mapOf("shell" to stat(5, 1)), registered = 246)
        assertTrue(block.contains("NEVER RUN HERE"))
        assertTrue("should count the tool that did run", block.contains("245"))
    }

    @Test
    fun aFullyExercisedRegistryGetsNoNeverRunLine() {
        val all = mapOf("a" to stat(3, 0), "b" to stat(3, 0))
        val block = OrionRouteLedger.promptBlock(all, registered = 2)
        assertFalse(block.contains("NEVER RUN HERE"))
    }

    @Test
    fun withoutARegistryCountTheLineIsOmittedRatherThanGuessing() {
        val block = OrionRouteLedger.promptBlock(mapOf("shell" to stat(5, 1)))
        assertFalse(block.contains("NEVER RUN HERE"))
    }

    @Test
    fun anEmptyLedgerWithALargeRegistryStillSaysNothingHasBeenRun() {
        val block = OrionRouteLedger.promptBlock(emptyMap(), registered = 246)
        assertTrue("silence was the bug", block.contains("NEVER RUN HERE"))
        assertTrue(block.contains("246"))
    }

    @Test
    fun aCompletelyEmptyPictureWithNoRegistryStaysSilent() {
        assertTrue(OrionRouteLedger.promptBlock(emptyMap(), registered = 0).isEmpty())
    }

    @Test
    fun theUnprovenLineShowsTheActualScoreRatherThanOnlyAName() {
        val block = OrionRouteLedger.promptBlock(mapOf("sketch_screen" to stat(0, 2)), registered = 10)
        assertTrue(block.contains("UNPROVEN"))
        assertTrue("a bare name hid that it had already failed twice", block.contains("0/2"))
    }
}

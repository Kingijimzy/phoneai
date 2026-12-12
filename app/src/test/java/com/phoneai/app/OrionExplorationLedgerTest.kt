package com.phoneai.app

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OrionExplorationLedgerTest {
    private lateinit var context: Context

    private val all = listOf("shell", "dev_write", "recall", "click_text", "spawn_worker")

    @Before fun setUp() {
        context = RuntimeEnvironment.getApplication()
        OrionExplorationLedger.clearForTest()
    }

    @Test
    fun unusedCapabilitiesAreNamedAndUsedOnesAreNot() {
        val used = mapOf("shell" to 3, "recall" to 1)
        val (touched, untouched) = OrionExplorationLedger.split(all, used)
        assertEquals(listOf("shell", "recall"), touched)
        assertEquals(listOf("dev_write", "click_text", "spawn_worker"), untouched)
    }

    @Test
    fun theLineReportsTheRealFraction() {
        val used = mapOf("shell" to 3, "recall" to 1)
        val text = OrionExplorationLedger.render(all, used)
        assertTrue(text, text.contains("40% of 5"))
        assertTrue(text, text.contains("3 never run"))
        assertTrue(text, text.contains("dev_write"))
    }

    @Test
    fun itInvitesAndDoesNotCommand() {
        val text = OrionExplorationLedger.render(all, mapOf("shell" to 1))
        assertTrue(text, text.contains("Nothing requires you to try these"))
        assertFalse("a rule would be the thing we are removing", text.contains("you must"))
    }

    @Test
    fun aFullyExploredSurfaceAddsNoNoise() {
        assertEquals("", OrionExplorationLedger.render(all, all.associateWith { 1 }))
    }

    @Test
    fun anEmptyRegistryIsSilent() {
        assertEquals("", OrionExplorationLedger.render(emptyList(), emptyMap()))
    }

    @Test
    fun theSampleIsBoundedButTheCountIsHonest() {
        val many = (1..30).map { "t$it" }
        val text = OrionExplorationLedger.render(many, emptyMap(), sample = 5)
        assertTrue(text, text.contains("30 never run"))
        assertTrue(text, text.contains("+25 more"))
    }

    @Test
    fun usingAToolMovesItOffTheUntouchedList() {
        assertTrue(getClass().name, OrionExplorationLedger.count(context, "definitely_never_run") == 0)
        val before = OrionExplorationLedger.count(context, "shell")
        OrionExplorationLedger.note(context, "shell")
        assertEquals(before + 1, OrionExplorationLedger.count(context, "shell"))
        assertTrue(OrionExplorationLedger.count(context, "shell") > 0)
    }

    @Test
    fun countingSurvivesAFlush() {
        OrionExplorationLedger.note(context, "flushed_tool")
        OrionExplorationLedger.flush(context)
        OrionExplorationLedger.clearForTest()
        // clearForTest drops the in-memory map; the persisted copy is what a fresh process would read.
        assertNotEquals(0, OrionExplorationLedger.count(context, "flushed_tool"))
    }
}

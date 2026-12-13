package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The prompt must describe Orion once. These tests pin the composer's guarantees so a future
 * feature cannot quietly reintroduce a second identity layer or a second approval policy.
 */
class OrionPromptComposerTest {

    private fun section(key: String, text: String) = OrionPromptComposer.Section(key, text)

    @Test fun keepsOneSectionPerKeyAndDropsBlanks() {
        val composed = OrionPromptComposer.compose(
            listOf(
                section("core", "first"),
                section("core", "second"),
                section("blank", "   "),
                section("lock", "last")
            )
        )
        assertEquals("first\n\nlast", composed)
        assertFalse(composed.contains("second"))
    }

    @Test fun reportsDuplicateKeys() {
        val duplicates = OrionPromptComposer.duplicateKeys(
            listOf(section("core", "a"), section("core", "b"), section("lock", "c"))
        )
        assertEquals(listOf("core"), duplicates)
        assertTrue(OrionPromptComposer.duplicateKeys(listOf(section("a", "x"), section("b", "y"))).isEmpty())
    }

    @Test fun identityOrdersTheLayersAndInjectsEachOnce() {
        val identity = OrionPromptComposer.identity(
            prime = "PRIME",
            core = "CORE",
            character = "CHARACTER",
            ownerRules = "RULES",
            operating = "OPERATING",
            entity = "ENTITY"
        )
        val order = listOf("PRIME", "CORE", "CHARACTER", "RULES", "OPERATING", "ENTITY")
        assertEquals(order, order.filter { identity.contains(it) })
        assertEquals(1, identity.windowed("PRIME".length).count { it == "PRIME" })
    }

    @Test fun removingThePrimeBlockLeavesTheRestOfTheExecutiveContext() {
        val prime = "PRIME DOCTRINE"
        val context = "devices: 2\n\nPRIME DOCTRINE\n\nmemory: 3 pinned"
        val stripped = OrionPromptComposer.withoutBlock(context, prime)
        assertFalse(stripped.contains(prime))
        assertTrue(stripped.contains("devices: 2"))
        assertTrue(stripped.contains("memory: 3 pinned"))
        assertEquals(context, OrionPromptComposer.withoutBlock(context, ""))
    }

    @Test fun thePrimeIdentityAndEntityProfileDoNotRepeatEachOther() {
        // The two builders used to both emit SHARED_IDENTITY_RULES.
        val entity = CharacterProfile.entityInstruction("orion")
        val prime = OrionPrimeDirective.contextBlock()
        val assembled = OrionPromptComposer.identity(
            prime = prime,
            core = OrionPersona.CORE,
            character = OrionPersona.CHARACTER,
            ownerRules = "",
            operating = OrionPersona.OPERATING,
            entity = entity
        )
        val occurrences = assembled.split(OrionPrimeDirective.SHARED_IDENTITY_RULES).size - 1
        assertEquals("the prime identity must appear exactly once", 1, occurrences)
    }
}
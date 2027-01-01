package com.phoneai.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionExperienceCardsTest {
    private fun card(title: String, same: String = "") =
        OrionExperienceCards.parse("""{"title":"$title","problem":"p","approach":["a $title"],"principles":["Read the log before patching"],"same_job_as":"$same"}""")!!

    @Test fun onlyRealWorkIsKept() {
        assertFalse(OrionExperienceCards.worthKeeping(2, 1))
        assertFalse(OrionExperienceCards.worthKeeping(5, 0))
        assertTrue(OrionExperienceCards.worthKeeping(3, 1))
        assertTrue(OrionExperienceCards.worthKeeping(6, 0))
    }

    @Test fun secretsNeverReachACard() {
        val line = OrionExperienceCards.step("shell", "curl -H 'Authorization: abc123' token=zzz9 k=abcdefghij0123456789abcdefghij0123456789", false, "")
        assertFalse(line, "abc123" in line || "zzz9" in line || "abcdefghij0123456789" in line)
    }

    @Test fun sameJobFoldsIntoOneCard() {
        var cards = OrionExperienceCards.merge(emptyList(), card("Port"), 1)
        cards = OrionExperienceCards.merge(cards, card("Port again", "x1"), 2)
        assertEquals(1, cards.size)
        assertEquals(2, cards[0].getJSONArray("approach").length())
        cards = OrionExperienceCards.merge(cards, card("Other game"), 3)
        assertEquals("x2", cards.last().getString("id"))
    }

    @Test fun indexCarriesThePrincipleAndStaysInBudget() {
        var cards = emptyList<JSONObject>()
        repeat(80) { cards = OrionExperienceCards.merge(cards, card("Job number $it"), it.toLong()) }
        val index = OrionExperienceCards.index(cards)
        assertTrue("Read the log before patching" in index)
        assertTrue(index.length < 4300)
        assertTrue("older" in index)
        assertEquals("", OrionExperienceCards.index(emptyList()))
    }

    @Test fun unusableReplyIsRejected() {
        assertNull(OrionExperienceCards.parse("sorry"))
        assertNull(OrionExperienceCards.parse("{\"problem\":\"x\"}"))
    }
}

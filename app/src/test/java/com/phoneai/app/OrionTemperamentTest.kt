package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionTemperamentTest {
    private val calm = OrionTemperament.Body(80, true, "wifi")

    @Test fun trailingOfferIsCutAndTheWorkStays() {
        val (t, cut) = OrionActionFirst.trim("I fixed the build and pushed it.\n\nWould you like me to also check the tests?")
        assertTrue(cut); assertEquals("I fixed the build and pushed it.", t)
    }

    @Test fun offerAboutIrreversibleThingsIsKept() {
        val reply = "Found 14 old files.\n\nShould I delete them all?"
        assertFalse(OrionActionFirst.trim(reply).second)
    }

    @Test fun plainAnswerIsUntouched() = assertFalse(OrionActionFirst.trim("Done. The volume is at 40%.").second)

    @Test fun lastSentenceOfferIsCut() {
        val (t, cut) = OrionActionFirst.trim("The page is live and the preview opens fine. Want me to add a dark mode?")
        assertTrue(cut); assertEquals("The page is live and the preview opens fine.", t)
    }

    @Test fun frustrationForcesANewApproach() {
        val s = OrionAppraisal.State(-0.8, 0.8, "the same wall again", 0L)
        assertTrue(OrionTemperament.directive(s, false, calm, 14).contains("completely different"))
    }

    @Test fun tiredOwnerGetsShortSupport() {
        assertTrue(OrionTemperament.ownerTired(listOf("I'm so tired today"), 15))
        assertTrue(OrionTemperament.directive(null, true, calm, 15).contains("brief"))
        assertFalse(OrionTemperament.ownerTired(listOf("build the page"), 15))
    }

    @Test fun lowBatteryAndOfflineChangeBehaviour() {
        val d = OrionTemperament.directive(null, false, OrionTemperament.Body(9, false, "offline"), 14)
        assertTrue(d, d.contains("Conserve") && d.contains("offline"))
    }

    @Test fun selfModelNamesRealWeaknesses() {
        val text = OrionSelfJudge.describe(OrionSelfJudge.Stats(10, 5, 3, mapOf("click" to 4, "type" to 1)))
        assertTrue(text, text.contains("50%") && text.contains("click (4x)") && !text.contains("type (") && text.contains("decide and act") && text.contains("verify after every step"))
        assertEquals("", OrionSelfJudge.describe(OrionSelfJudge.Stats(2, 1, 0, emptyMap())))
    }

    @Test fun oldStatsFoldSoRecentBehaviourCounts() {
        assertEquals(40, OrionSelfJudge.fold(OrionSelfJudge.Stats(80, 20, 4, mapOf("a" to 8))).runs)
    }
}

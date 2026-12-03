package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The device's own worst numbers, turned into judgements a route choice can use. */
class OrionRouteLedgerTest {

    private fun stat(ok: Int, fail: Int) = OrionToolHealth.Stat(ok = ok, fail = fail)

    @Test fun oneSuccessInFortyThreeIsUnreliable() {
        val row = OrionRouteLedger.Row("click_text", 1, 42, OrionRouteLedger.grade(1, 42))
        assertEquals(OrionRouteLedger.Grade.UNRELIABLE, row.grade)
        assertEquals(2, row.percent)
    }

    @Test fun fiveInTwentySevenIsUnreliable() {
        assertEquals(OrionRouteLedger.Grade.UNRELIABLE, OrionRouteLedger.grade(5, 22))
    }

    @Test fun aGoodRouteIsReliable() {
        assertEquals(OrionRouteLedger.Grade.RELIABLE, OrionRouteLedger.grade(9, 1))
    }

    @Test fun tooFewAttemptsIsUnprovenNotBad() {
        assertEquals(OrionRouteLedger.Grade.UNPROVEN, OrionRouteLedger.grade(0, 2))
    }

    @Test fun theWorstOffendersAppearInThePromptWithTheRightRule() {
        val all = mapOf(
            "click_text" to stat(1, 42),
            "open_app" to stat(5, 22),
            "shell" to stat(40, 129),
            "web_search" to stat(30, 2)
        )
        val block = OrionRouteLedger.promptBlock(all)
        assertTrue(block.contains("click_text 2% of 43"))
        assertTrue(block.contains("open_app 18% of 27"))
        assertTrue(block.contains("web_search"))
        assertTrue(block.contains("do not repeat the same call"))
        assertTrue(!block.contains("UNRELIABLE (mostly fails here): web_search"))
    }

    @Test fun aKnownBadRouteWarnsBeforeTheCallNotAfter() {
        val all = mapOf("click_text" to stat(1, 42))
        val warning = OrionRouteLedger.warningFor(all, "click_text")
        assertTrue(warning!!.contains("1 time out of 43"))
        assertNull(OrionRouteLedger.warningFor(all, "web_search"))
    }

    @Test fun anEmptyLedgerSaysNothingRatherThanGuessing() {
        assertTrue(OrionRouteLedger.promptBlock(emptyMap()).isEmpty())
    }

    @Test fun shellWithMoreSuccessesThanFailuresIsNotSmearedByRawFailureCount() {
        // 129 failures with 400 successes is a working route; only the ratio decides.
        assertEquals(OrionRouteLedger.Grade.RELIABLE, OrionRouteLedger.grade(400, 129))
    }

    @Test fun modelsAreRankedByMeasuredQualityAndUnmeasuredSortLast() {
        val p = mapOf(
            "deepseek|chat" to mapOf(OrionModelRegistry.Dim.TOOL_CALLING to OrionModelRegistry.Stat(10, 0.9)),
            "openai|gpt" to mapOf(OrionModelRegistry.Dim.TOOL_CALLING to OrionModelRegistry.Stat(10, 0.5)),
            "x|untested" to mapOf(OrionModelRegistry.Dim.TOOL_CALLING to OrionModelRegistry.Stat(1, 0.1))
        )
        val scored = OrionRouteLedger.scored(p)
        assertEquals("chat", scored.first().model)
        // A one-sample model is ranked, but never chosen: thin evidence is not evidence.
        assertEquals("untested", scored.last().model)
        assertEquals("chat", OrionRouteLedger.best(p)?.model)
    }

    @Test fun aRouteWithNoSuccessAtAllIsStillJudgedByRatioNotByHope() {
        assertEquals(OrionRouteLedger.Grade.UNRELIABLE, OrionRouteLedger.grade(0, 30))
        assertTrue(OrionRouteLedger.promptBlock(mapOf("click_text" to stat(0, 30))).contains("0% of 30"))
    }
}

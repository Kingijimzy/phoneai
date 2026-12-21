package com.phoneai.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionOutsideReachTest {
    @Test fun imageNeedFindsFreeGeneratorsAndAlwaysOffersAWorker() {
        val ids = OrionOutsideReach.rank("generate a logo picture", JSONObject()).map { it.id }
        assertTrue("pollinations" in ids)
        assertTrue("worker-browser" in ids)
    }

    @Test fun whatWorkedForHimRanksFirstAndFailuresSink() {
        val rec = JSONObject()
            .put("pollinations", JSONObject().put("bad", 3))
            .put("stablehorde", JSONObject().put("ok", 2))
        val ids = OrionOutsideReach.rank("image", rec).map { it.id }
        assertEquals("stablehorde", ids.first())
        assertTrue(ids.indexOf("pollinations") > ids.indexOf("stablehorde"))
    }

    @Test fun unknownNeedStillGetsSearchLibraryAndWorker() {
        val ids = OrionOutsideReach.rank("zzz qqq", JSONObject()).map { it.id }
        assertTrue(ids.containsAll(listOf("ddg", "github-search", "worker-browser")))
    }

    @Test fun missingCapabilityFailureGetsAnOutsideHintButOtherFailuresDoNot() {
        assertTrue(OrionOutsideReach.onFailureHint("shell", "error: no module named PIL").contains("reach"))
        assertEquals("", OrionOutsideReach.onFailureHint("shell", "syntax error on line 3"))
    }
}

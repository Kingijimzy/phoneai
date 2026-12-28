package com.phoneai.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionOutsideReachTest {
    @Test fun imageNeedFindsFreeGeneratorsAndAlwaysOffersAWorker() {
        val ids = OrionOutsideReach.rank("generate a logo picture", JSONObject()).map { it.id }
        assertTrue("cloudflare-flux" in ids)
        assertTrue("pollinations" !in ids)
        assertTrue("worker-browser" in ids)
    }

    @Test fun whatWorkedForHimRanksFirstAndFailuresSink() {
        val rec = JSONObject()
            .put("cloudflare-flux", JSONObject().put("bad", 3))
            .put("stablehorde", JSONObject().put("ok", 2))
        val ids = OrionOutsideReach.rank("image", rec).map { it.id }
        assertEquals("stablehorde", ids.first())
        assertTrue(ids.indexOf("cloudflare-flux") > ids.indexOf("stablehorde"))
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

class OrionForecastTest {
    @Test fun expectationIsSmoothedFromHisOwnRecord() {
        assertEquals(0.5, OrionForecast.expected(OrionForecast.Stat(0, 0, emptyList())), 0.001)
        assertTrue(OrionForecast.expected(OrionForecast.Stat(10, 9, emptyList())) > 0.8)
    }

    @Test fun overconfidenceNeedsAGoodRecordThenFailures() {
        assertTrue(OrionForecast.overconfident(OrionForecast.Stat(14, 10, listOf(1, 1, 0, 0, 0, 1).takeLast(6).let { listOf(1, 0, 0, 0) })))
        assertTrue(!OrionForecast.overconfident(OrionForecast.Stat(4, 0, listOf(0, 0, 0, 0))))
    }

    @Test fun sameErrorShapeGivesSameSignature() {
        assertEquals(OrionForecast.signature("shell", "No module named PIL (3)"), OrionForecast.signature("shell", "no module named pil (7)"))
    }
}

class OrionBigTaskTest {
    @Test fun bigRequestsGetTheBriefAndSmallOnesDoNot() {
        assertTrue(OrionBigTask.brief("build me a website for a burger restaurant with a menu and images").contains("spawn_worker"))
        assertEquals("", OrionBigTask.brief("what time is it"))
        assertTrue(OrionBigTask.brief("build a dashboard for my monthly sales data with charts and filters please", "shell 40% of 9").contains("shell 40%"))
    }
}

package com.phoneai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionAnswerGateTest {
    private val answer = "Classic 1.32 is the version that fits. It has no DX12 and needs far less video memory, so DXVK on the Adreno 650 runs it. " +
        "Next-gen 4.0 needs DX12 feature level and would crawl. Free about 35 GB first, because storage is the real limit, not the processor. " +
        "Use the Turnip driver with a 1280 by 720 container and the performance preset; expect playable frame rates in open areas and dips in the cities."

    @Test fun aFinishedAnswerToATellMeRequestStopsTheLoop() {
        assertTrue(OrionAnswerGate.delivered("tell me which file version would fit my phone", answer))
    }

    @Test fun narrationOrABuildRequestNeverStopsIt() {
        assertFalse(OrionAnswerGate.delivered("tell me which file version would fit my phone", "Let me check the storage first. " + answer))
        assertFalse(OrionAnswerGate.delivered("create the port and tell me which version fits", answer))
        assertFalse(OrionAnswerGate.delivered("check the vps", answer))
        assertFalse(OrionAnswerGate.delivered("tell me which version", "Short."))
    }
}

class OrionTellDetectorTest {
    @org.junit.Test fun plainWordingsOfAskingToBeToldAreRecognised() {
        listOf("Just tell what the issues", "what the issues are", "what happened to the build", "what's going on with it").forEach {
            org.junit.Assert.assertTrue(it, OrionRoundPacer.asksToBeTold(it))
        }
        org.junit.Assert.assertFalse(OrionRoundPacer.asksToBeTold("build me a currency converter"))
    }
}

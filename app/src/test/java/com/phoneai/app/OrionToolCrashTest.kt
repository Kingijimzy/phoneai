package com.phoneai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionToolCrashTest {
    @Test fun aCrashIsReportedAsAToolFaultNotANetworkFailure() {
        val text = OrionToolCrash.result("shell", IllegalArgumentException("Invalid guest command argument"))
        assertTrue(text.startsWith("error:"))
        assertTrue(text.contains("shell tool crashed"))
        assertTrue(text.contains("not the AI connection"))
        assertTrue(text.contains("workspace_write"))
        assertFalse(text.contains("internet", ignoreCase = true))
    }

    @Test fun anUnknownCrashStillTellsTheModelToChangeRoute() {
        val text = OrionToolCrash.result("open_app", IllegalStateException("boom"))
        assertTrue(text.contains("do not repeat the same call"))
    }
}

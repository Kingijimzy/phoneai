package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionClickVerifyTest {
    @Test fun anUnchangedScreenAfterAClickIsFlagged() {
        val h = OrionClickVerify.hint("click", "clicked element 3", "a1", "a1")
        assertNotNull(h)
        assertTrue(h!!.contains("screen unchanged"))
    }

    @Test fun aChangedScreenFailedActionOrMissingReadingStaysSilent() {
        assertNull(OrionClickVerify.hint("tap", "ok", "a1", "b2"))
        assertNull(OrionClickVerify.hint("tap", "error: blocked", "a1", "a1"))
        assertNull(OrionClickVerify.hint("tap", "ok", null, "a1"))
        assertNull(OrionClickVerify.hint("read_screen", "ok", "a1", "a1"))
    }

    @Test fun fingerprintReactsToAnyVisibleChange() {
        val a = OrionClickVerify.fingerprint(listOf("pkg", "Button|x|Send|false|false"))
        assertEquals(a, OrionClickVerify.fingerprint(listOf("pkg", "Button|x|Send|false|false")))
        assertNotEquals(a, OrionClickVerify.fingerprint(listOf("pkg", "Button|x|Sent|false|false")))
    }
}

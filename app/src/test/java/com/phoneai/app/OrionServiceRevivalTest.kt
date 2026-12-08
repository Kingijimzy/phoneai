package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OrionServiceRevivalTest {
    private val me = "com.phoneai.app/com.phoneai.app.PhoneAiService"

    @Test fun addsWhenMissing() {
        assertEquals(me, OrionServiceRevival.merged(null, me))
        assertEquals("a.b/.C:$me", OrionServiceRevival.merged("a.b/.C", me))
    }

    @Test fun nullWhenAlreadyListed() {
        assertNull(OrionServiceRevival.merged("x.y/.Z:$me", me))
    }

    @Test fun refusesUnsafeExistingValue() {
        assertNull(OrionServiceRevival.merged("x.y/.Z;rm -rf", me))
    }
}

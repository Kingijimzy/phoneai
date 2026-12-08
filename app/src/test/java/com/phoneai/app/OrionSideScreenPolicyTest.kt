package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionSideScreenPolicyTest {
    @Test fun packageValidation() {
        assertTrue(OrionSideScreenPolicy.validPackage("com.whatsapp"))
        assertFalse(OrionSideScreenPolicy.validPackage("whatsapp"))
        assertFalse(OrionSideScreenPolicy.validPackage("com.x; rm -rf /"))
    }

    @Test fun componentFromResolveOutput() {
        val out = "priority=0 preferredOrder=0 match=0x108000 specificIndex=-1 isDefault=false\ncom.whatsapp/.Main"
        assertEquals("com.whatsapp/.Main", OrionSideScreenPolicy.parseComponent(out, "com.whatsapp"))
        assertNull(OrionSideScreenPolicy.parseComponent("No activity found", "com.whatsapp"))
        assertNull(OrionSideScreenPolicy.parseComponent("com.other/.Main", "com.whatsapp"))
    }

    @Test fun intsAndBounds() {
        assertEquals(listOf(10, 20), OrionSideScreenPolicy.ints("10 20", 2))
        assertEquals(listOf(1, 2, 3, 4, 5), OrionSideScreenPolicy.ints("1,2,3,4,5", 5))
        assertNull(OrionSideScreenPolicy.ints("10", 2))
        assertNull(OrionSideScreenPolicy.ints("a b", 2))
        assertTrue(OrionSideScreenPolicy.point(539, 1199))
        assertFalse(OrionSideScreenPolicy.point(540, 0))
        assertFalse(OrionSideScreenPolicy.point(-1, 5))
    }

    @Test fun textAndKeys() {
        assertEquals("hello%sworld", OrionSideScreenPolicy.inputText("hello world"))
        assertEquals("100%25", OrionSideScreenPolicy.inputText("100%"))
        assertNull(OrionSideScreenPolicy.inputText("héllo"))
        assertNull(OrionSideScreenPolicy.inputText(""))
        assertEquals("KEYCODE_BACK", OrionSideScreenPolicy.keyCode(" Back "))
        assertNull(OrionSideScreenPolicy.keyCode("power"))
    }
}

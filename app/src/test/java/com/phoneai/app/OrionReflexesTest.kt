package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionReflexesTest {
    @Test fun plainOpenIsAReflex() {
        val r = OrionReflexes.match("Open WhatsApp")!!
        assertEquals("open_app", r.tool); assertEquals("whatsapp", r.args.getString("name")); assertEquals("Opened whatsapp.", r.label)
    }

    @Test fun anythingExtraGoesToTheModel() {
        assertNull(OrionReflexes.match("open whatsapp and message Dan"))
        assertNull(OrionReflexes.match("open the settings to fix wifi"))
        assertNull(OrionReflexes.match("open"))
        assertNull(OrionReflexes.match("can you open the camera for me"))
    }

    @Test fun flashlightBothWays() {
        assertEquals(true, OrionReflexes.match("flashlight on")!!.args.getBoolean("on"))
        assertEquals(false, OrionReflexes.match("turn off the torch")!!.args.getBoolean("on"))
        assertEquals(true, OrionReflexes.match("Turn on the flashlight")!!.args.getBoolean("on"))
    }

    @Test fun batteryAndClock() {
        assertEquals("battery", OrionReflexes.match("what's my battery?")!!.tool)
        val clock = OrionReflexes.match("what time is it")!!
        assertEquals("", clock.tool)
        assertTrue(OrionReflexes.reply(clock, "", java.util.Date(0)).endsWith("."))
        assertNotNull(OrionReflexes.match("battery level"))
    }

    @Test fun interruptRulesAreOneSharedPlace() {
        assertNull(OrionInterruptPolicy.hold(false, 14, false, "", 30.0))
        assertEquals("do not disturb is on", OrionInterruptPolicy.hold(false, 14, true, "", 30.0))
        assertNull(OrionInterruptPolicy.hold(true, 3, true, "", 0.0))
        assertTrue(OrionInterruptPolicy.hold(false, 14, false, "", 1.0)!!.contains("using the phone"))
        assertTrue(OrionInterruptPolicy.hold(false, 2, false, "", 60.0)!!.contains("night"))
    }

    @Test fun openReplyUsesWhatReallyHappened() {
        val r = OrionReflexes.match("open whatsapp")!!
        assertEquals("Opened WhatsApp.", OrionReflexes.reply(r, "opened WhatsApp; foreground package verified as com.whatsapp"))
        assertTrue(OrionReflexes.reply(r, "launch request sent to WhatsApp (x), but Android has not exposed it").startsWith("launch request sent"))
    }
}

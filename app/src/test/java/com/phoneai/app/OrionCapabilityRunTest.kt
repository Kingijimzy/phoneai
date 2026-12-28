package com.phoneai.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionCapabilityRunTest {
    @Test fun otherToolsPassThroughUntouched() {
        val args = JSONObject().put("q", "x")
        val r = OrionCapabilityRun.resolve("weather", args)
        assertEquals("weather", r.name)
        assertEquals(args, r.args)
        assertNull(r.error)
    }

    @Test fun runUnwrapsToTheInnerTool() {
        val r = OrionCapabilityRun.resolve("capability_run", JSONObject().put("tool_name", "weather").put("args", JSONObject().put("city", "Lagos")))
        assertEquals("weather", r.name)
        assertEquals("Lagos", r.args.getString("city"))
    }

    @Test fun argsGivenAsAJsonStringAreAccepted() {
        val r = OrionCapabilityRun.resolve("capability_run", JSONObject().put("tool_name", "weather").put("args", "{\"city\":\"Abuja\"}"))
        assertEquals("Abuja", r.args.getString("city"))
    }

    @Test fun missingNameAndRecursionAreRefused() {
        assertTrue(OrionCapabilityRun.resolve("capability_run", JSONObject()).error!!.contains("tool_name"))
        assertTrue(OrionCapabilityRun.resolve("capability_run", JSONObject().put("tool_name", "capability_run")).error!!.contains("itself"))
    }

    @Test fun registeredAndRoutedLikeCapabilityLoad() {
        assertTrue(ToolRegistry.find("capability_run") != null)
        assertTrue(OrionCapabilityAdapters.route("capability_run") != null)
    }
}

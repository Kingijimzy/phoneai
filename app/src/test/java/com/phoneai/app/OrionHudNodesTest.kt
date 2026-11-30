package com.phoneai.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OrionHudNodesTest {
    @Test fun noWorldNoNodes() = assertTrue(OrionHudNodes.from(null).isEmpty())

    @Test fun activityComesOnlyFromReportedState() {
        val w = JSONObject("""{"agents":{"cerebro":"ok","chronos":"","prometheus":"ok","workers":{"running":2,"max":4}},
            "missions":{"active":1,"objective":"ship"},"run":{"steps":3,"finished":2,"failed":0},
            "forge":{"own_tools":0},"network":"offline"}""")
        val n = OrionHudNodes.from(w).associateBy { it.id }
        assertEquals(0.5f, n.getValue("workers").activity, 0.001f)
        assertEquals(1f, n.getValue("mission").activity, 0.001f)
        assertEquals(1f, n.getValue("tools").activity, 0.001f)
        assertEquals(0f, n.getValue("forge").activity, 0.001f)
        assertEquals(0f, n.getValue("chronos").activity, 0.001f)
        assertEquals(0f, n.getValue("network").activity, 0.001f)
    }
}

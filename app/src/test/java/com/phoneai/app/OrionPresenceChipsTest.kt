package com.phoneai.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OrionPresenceChipsTest {
    @Test fun nullWorldGivesNoChips() = assertTrue(OrionPresenceChips.from(null).isEmpty())

    @Test fun summarisesLiveWorld() {
        val w = JSONObject("""{"run":{"steps":4,"failed":1},"network":"wifi","battery":{"percent":80,"charging":true},
            "tools":{"implemented":90},"forge":{"own_tools":2},"agents":{"workers":{"running":1}}}""")
        val c = OrionPresenceChips.from(w)
        assertEquals(listOf("4 steps · 1 failed", "wifi", "80% ⚡", "90 tools", "2 self-built", "1 workers"), c)
    }

    @Test fun idleRunShowsNoStepChip() {
        assertFalse(OrionPresenceChips.from(JSONObject("""{"run":{"steps":0,"failed":0}}""")).any { it.contains("steps") })
    }
}

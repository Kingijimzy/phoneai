package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionSovereigntyTest {
    private fun signals(intents: Int = 0, hours: Double = 1.0, tuning: OrionProactiveGate.Tuning = OrionProactiveGate.Tuning.DEFAULT) =
        OrionProactiveGate.Signals(hours, 12, 30.0, 80, false, 0, 0, 0, 0, 0, 0, 0, intents, tuning)

    @Test fun ownIntentsGiveReasonToAct() {
        assertFalse(OrionProactiveGate.decide(signals(intents = 0)).open)
        assertTrue(OrionProactiveGate.decide(signals(intents = 2)).open)
    }

    @Test fun lowerOpenAtMakesHimActSooner() {
        val eager = OrionProactiveGate.Tuning.DEFAULT.copy(openAt = 0.3)
        assertFalse(OrionProactiveGate.decide(signals(hours = 3.0)).open)
        assertTrue(OrionProactiveGate.decide(signals(hours = 3.0, tuning = eager)).open)
    }

    @Test fun floorsHoldByDefaultAndMoveOnlyWithHisOwnKnobs() {
        assertFalse(OrionProactiveGate.decide(signals(intents = 3).copy(batteryPct = 10)).open)
        assertFalse(OrionProactiveGate.decide(signals(intents = 3).copy(minutesSinceOwnerActive = 0.5)).open)
        val free = OrionProactiveGate.Tuning.DEFAULT.copy(batteryFloor = 0, ownerIdleMin = 0.0)
        assertTrue(OrionProactiveGate.decide(signals(intents = 3, tuning = free).copy(batteryPct = 10)).open)
        assertTrue(OrionProactiveGate.decide(signals(intents = 3, tuning = free).copy(minutesSinceOwnerActive = 0.5)).open)
    }

    @Test fun policyValuesAreClamped() {
        assertEquals(10.0, OrionPolicy.clamp("open_at", 99.0)!!, 0.0)
        assertEquals(0.0, OrionPolicy.clamp("open_at", -5.0)!!, 0.0)
        assertEquals(100.0, OrionPolicy.clamp("battery_floor", 500.0)!!, 0.0)
        assertNull(OrionPolicy.clamp("money_limit", 0.0))
        assertNull(OrionPolicy.clamp("open_at", Double.NaN))
    }

    @Test fun idleRunsRaiseThenProductiveRunsEaseBack() {
        assertEquals(1.0, OrionPolicy.nextOpenAt(1.0, 2, false), 1e-9)
        assertEquals(1.1, OrionPolicy.nextOpenAt(1.0, 3, false), 1e-9)
        assertEquals(1.0, OrionPolicy.nextOpenAt(1.1, 0, true), 1e-9)
        assertEquals(0.8, OrionPolicy.nextOpenAt(0.8, 0, true), 1e-9)
    }

    @Test fun intentLifecycle() {
        val (l1, a) = OrionIntentStore.create(emptyList(), "Learn his gym schedule", "he asks often", "watch calendar", "pattern clear", 2, 1000L)
        assertNotNull(a)
        val l2 = OrionIntentStore.progress(l1, a!!.id, "saw two sessions", 2000L)
        assertTrue(l2.single().active)
        val l3 = OrionIntentStore.progress(l2, a.id, "third", 3000L)
        assertEquals("exhausted", l3.single().status)
        assertEquals(l3, OrionIntentStore.parse(OrionIntentStore.toJson(l3)))
    }

    @Test fun activeIntentsAreCapped() {
        var list = emptyList<OrionIntentStore.Intent>()
        for (i in 1..OrionIntentStore.MAX_ACTIVE) list = OrionIntentStore.create(list, "goal $i", "w", "p", "e", 3, 1000L + i).first
        assertNull(OrionIntentStore.create(list, "one more", "w", "p", "e", 3, 5000L).second)
        val closed = OrionIntentStore.close(list, list.first().id, "dropped", "no longer useful", 6000L)
        assertNotNull(OrionIntentStore.create(closed, "one more", "w", "p", "e", 3, 7000L).second)
    }

    @Test fun unfinishedRequestsBecomeFinishIntents() {
        assertEquals("Finish: build me a 3D homepage", OrionIntentStore.taskTitle("  build me a   3D homepage "))
        assertEquals("Finish: build the app", OrionIntentStore.taskTitle("Continue exactly where you left off; Original request: build the app"))
        assertNull(OrionIntentStore.taskTitle("[ORION INITIATIVE] do things"))
        assertNull(OrionIntentStore.taskTitle("hi"))
    }
}

class OrionGrowthSeedTest {
    @Test fun growthIntentsAreThreeDistinctWellFormedPurposes() {
        assertEquals(3, OrionIntentStore.GROWTH.size)
        assertEquals(3, OrionIntentStore.GROWTH.map { it[0] }.toSet().size)
        var list = emptyList<OrionIntentStore.Intent>()
        OrionIntentStore.GROWTH.forEachIndexed { i, g -> list = OrionIntentStore.create(list, g[0], g[1], g[2], g[3], g[4].toInt(), 1000L + i).first }
        assertEquals(3, list.count { it.active })
        assertEquals(3, list.map { it.id }.toSet().size)
    }
}

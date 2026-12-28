package com.phoneai.app

import org.junit.Assert.*
import org.junit.Test

class OrionTapSnapTest {
    private val ok = OrionTapSnap.Target(100, 100, 200, 160, "OK")

    @Test fun aNearMissMovesOntoTheControl() = assertEquals(ok, OrionTapSnap.pick(215f, 130f, listOf(ok), 40f))
    @Test fun aHitStaysAsAsked() = assertNull(OrionTapSnap.pick(150f, 130f, listOf(ok), 40f))
    @Test fun farFromEverythingStaysAsAsked() = assertNull(OrionTapSnap.pick(600f, 600f, listOf(ok), 40f))
    @Test fun noControlsMeansNoChange() = assertNull(OrionTapSnap.pick(10f, 10f, emptyList(), 40f))
}

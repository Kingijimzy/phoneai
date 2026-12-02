package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Test

class OrionPicturePlacementTest {
    private val t0 = 1_780_000_000_000L
    private val ids = listOf(t0, t0 + 1_000, t0 + 600_000, t0 + 601_000)
    private val owner = listOf(true, false, true, false)

    @Test fun pictureFollowsTheOwnerMessageNearestInTime() {
        assertEquals(listOf(0, 2), OrionPicturePlacement.anchors(ids, owner, listOf(t0 + 500, t0 + 599_000)))
    }

    @Test fun noOwnerMessageMeansBottomFallback() =
        assertEquals(listOf(-1), OrionPicturePlacement.anchors(listOf(t0), listOf(false), listOf(t0)))

    @Test fun lineIdsThatAreNotTimestampsFallBackToTheFirstOwnerMessage() =
        assertEquals(listOf(0, 0), OrionPicturePlacement.anchors(listOf(11L, 12L, 13L), listOf(true, false, true), listOf(t0, t0 + 5)))
}

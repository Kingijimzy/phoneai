package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionChatIdsTest {
    @Test fun idsAreUniqueIncreasingEpochMillis() {
        val ids = (1..500).map { OrionChatIds.next() }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(ids.sorted(), ids)
        assertTrue(ids.first() > 1_000_000_000_000L)
    }

    @Test fun aPictureShownInlineIsNotListedTwiceButOthersStay() {
        val now = 1_800_000_000_000L
        val seen = OrionPicturePlacement.notInline(listOf(now), listOf(now + 2_000, now - 600_000))
        assertEquals(listOf(false, true), seen)
    }

    @Test fun aNewPictureAnchorsToItsOwnMessageNotTheFirst() {
        val a = 1_800_000_000_000L
        val ids = listOf(a, a + 1, a + 600_000, a + 600_001)
        val owner = listOf(true, false, true, false)
        assertEquals(listOf(2), OrionPicturePlacement.anchors(ids, owner, listOf(a + 600_500)))
    }
}

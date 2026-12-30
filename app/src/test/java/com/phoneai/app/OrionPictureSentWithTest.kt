package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Test

class OrionPictureSentWithTest {
    @Test fun oldPicturesStayAwayFromNewMessages() {
        val sent = 1_800_000_000_000L
        assertEquals(listOf(true, false), OrionPicturePlacement.sentWithShown(listOf(sent), listOf(sent + 2_000L, sent - 86_400_000L)))
    }
}

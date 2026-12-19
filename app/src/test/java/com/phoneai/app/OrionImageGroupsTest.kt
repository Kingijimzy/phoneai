package com.phoneai.app

import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OrionImageGroupsTest {
    private fun pic(id: Long, text: String = "", kind: String = "me") = OrionChatLine(id, kind, text, Uri.parse("file:///p$id.png"))

    @Test fun consecutivePictureOnlyMessagesBecomeOneGrid() {
        val merged = OrionImageGroups.merge(listOf(pic(1), pic(2), pic(3)))
        assertEquals(1, merged.size)
        assertEquals(2, merged[0].moreImages.size)
    }

    @Test fun aMessageWithWordsOrAReplyBreaksTheGroup() {
        val merged = OrionImageGroups.merge(listOf(pic(1), pic(2, "look"), OrionChatLine(3, "ai", "ok"), pic(4)))
        assertEquals(4, merged.size)
        assertTrue(merged.all { it.moreImages.isEmpty() })
        assertTrue(OrionImageGroups.isPictureOnly(merged[0]))
        assertFalse(OrionImageGroups.isPictureOnly(merged[1]))
    }
}

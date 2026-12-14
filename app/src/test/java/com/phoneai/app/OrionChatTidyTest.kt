package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OrionChatTidyTest {
    @Test fun repeatedParagraphShowsOnce() {
        val line = "Starting. First I map the actual source, then fix, then push."
        assertEquals(line, OrionChatDedup.tidy("$line\n\n$line\n\n$line"))
    }

    @Test fun thoughtScratchLinesNeverShowAsContent() {
        val out = OrionThinkTags.strip("[THOUGHT] Goal: test the chat UI.\n\nDone. Two bugs found.")
        assertFalse(out.contains("[THOUGHT]"))
        assertTrue(out.contains("Two bugs found"))
    }

    @Test fun differentParagraphsAndCodeAreKept() {
        assertEquals("First point here.\n\nSecond, different point.", OrionChatDedup.tidy("First point here.\n\nSecond, different point."))
        val code = "```\na\n\na\n```"
        assertEquals(code, OrionChatDedup.tidy(code))
    }

    @Test fun pictureSurvivesTheStoredTextRoundTrip() {
        val line = OrionChatLine(1, "ai", "here it is", android.net.Uri.parse("file:///data/x/pic.png"))
        val stored = OrionConversationRepository.encodeLine(line)
        assertTrue(OrionConversationRepository.persistable("ai", stored))
        val (uri, text) = OrionConversationRepository.decodeImage(stored)
        assertEquals("here it is", text)
        assertEquals("file:///data/x/pic.png", uri.toString())
        assertNull(OrionConversationRepository.decodeImage("plain").first)
    }
}

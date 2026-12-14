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

class OrionChatTidyNearDuplicateTest {
    @Test fun sameParagraphWithBackticksAndSeparatedByAnotherStillShowsOnce() {
        val a = "Evidence is conclusive: 20 hardcoded tween values across the two chat files, and Theme.MOTION used in zero chat surfaces. The design system exists; the chat ignores it."
        val b = "Evidence is conclusive: **20 hardcoded tween values** across the two chat files, and `Theme.MOTION` used in zero chat surfaces. The design system exists; the chat ignores it."
        val out = OrionChatDedup.tidy("$a\n\nPIL is live. Building the pixel skill as real code.\n\n$b")
        assertEquals(2, out.split("\n\n").size)
    }
}

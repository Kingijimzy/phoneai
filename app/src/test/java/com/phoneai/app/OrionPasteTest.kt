package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionPasteTest {
    @Test fun typingIsNotAPaste() {
        val (kept, block) = OrionPaste.split("hel", "hello")
        assertEquals("hello", kept)
        assertNull(block)
    }

    @Test fun longInsertBecomesAChipAndKeepsTypedText() {
        val big = "x".repeat(900)
        val (kept, block) = OrionPaste.split("fix this: ", "fix this: $big")
        assertEquals("fix this: ", kept)
        assertEquals(big, block)
    }

    @Test fun pasteInTheMiddleKeepsBothSides() {
        val big = "y".repeat(700)
        val (kept, block) = OrionPaste.split("ab", "a${big}b")
        assertEquals("ab", kept)
        assertEquals(big, block)
    }

    @Test fun composePutsPastedBeforeTyped() {
        assertEquals("one\n\ntwo\n\nask", OrionPaste.compose(listOf(" one ", "two"), " ask "))
        assertEquals("ask", OrionPaste.compose(emptyList(), "ask"))
    }

    @Test fun labelCountsLines() {
        assertTrue(OrionPaste.label("a\nb\nc").startsWith("3 lines"))
    }
}

class OrionCaptionTextTest {
    @Test fun shellResultIsRemoved() {
        val raw = "[SHELL:RESULT]\n\$ cd /workspace && head -c 400 three.min.js\nEXIT 0\n\nBuilding the lab now."
        assertEquals("Building the lab now.", OrionCaptionText.clean(raw))
    }

    @Test fun plainSpeechIsUntouched() {
        assertEquals("Ready when you are.", OrionCaptionText.clean("Ready when you are."))
    }

    @Test fun thinkTagsAreRemoved() {
        assertEquals("On it.", OrionCaptionText.clean("<think>plan</think>On it."))
    }

    @Test fun markedPasteRoundTripsToCardsAndPlainText() {
        val sent = OrionPaste.composeMarked(listOf(" big\nblock "), " fix it ")
        val (typed, blocks) = OrionPaste.extract(sent)
        assertEquals("fix it", typed)
        assertEquals(listOf("big\nblock"), blocks)
        assertEquals("big\nblock\n\nfix it", OrionPaste.plain(sent))
    }
    @Test fun ordinaryMessagesAreUntouchedByExtract() {
        assertEquals("hello" to emptyList<String>(), OrionPaste.extract("hello"))
        assertEquals("hello", OrionPaste.plain("hello"))
    }
}

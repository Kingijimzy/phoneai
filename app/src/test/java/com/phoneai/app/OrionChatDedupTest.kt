package com.phoneai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionChatDedupTest {
    private val answer = "Done. The full GameVerse site is now in your phone's shared storage at Downloads, Orion, orion-gameverse."

    @Test fun identicalAndWhitespaceDifferencesAreTheSameAnswer() {
        assertTrue(OrionChatDedup.sameAnswer(answer, answer))
        assertTrue(OrionChatDedup.sameAnswer(answer, "  " + answer.replace(" ", "  ") + "\n"))
    }

    @Test fun appendedOrTrimmedFinalIsTheSameAnswer() {
        assertTrue(OrionChatDedup.sameAnswer(answer, answer + "\n\nNote: verified."))
        assertTrue(OrionChatDedup.sameAnswer(answer + " extra", answer))
    }

    @Test fun lightlyRewordedTailIsTheSameAnswer() =
        assertTrue(OrionChatDedup.sameAnswer(answer, answer.dropLast(15) + " in Downloads/Orion."))

    @Test fun differentAnswersStayApart() {
        assertFalse(OrionChatDedup.sameAnswer(answer, "The folder is at /workspace/orion-gameverse inside Orion's coding workspace."))
        assertFalse(OrionChatDedup.sameAnswer("Yes.", "No."))
        assertFalse(OrionChatDedup.sameAnswer("", answer))
    }

    @Test fun twoDifferentMessagesThatOnlyStartAlikeStaySeparate() {
        val a = "Checked the workspace and the build folder. The APK is there and the install step passed on the first try."
        val b = "Checked the workspace and the build folder. The save file is corrupt, so the game cannot load it at all."
        assertFalse(OrionChatDedup.sameAnswer(a, b))
    }

    @Test fun aShorterCopyNeverErasesAnAnswerAlreadyShown() {
        val long = "The box is instabox-orion on Debian 13 with four cores and 7964 MB of RAM. " + "Root is at 81 percent with 2.9 G free, which is the constraint. ".repeat(6)
        assertFalse(OrionChatDedup.mayReplace(long, long.take(100)))
        assertFalse(OrionChatDedup.mayReplace(long, "Done."))
        assertTrue(OrionChatDedup.mayReplace(long, long + " Plus one more line."))
        assertTrue(OrionChatDedup.mayReplace("Short.", "A different but longer reply."))
    }

    @Test fun aThoughtGluedOntoASentenceIsCutAtItsMarker() {
        val shown = OrionChatDedup.tidy("Not measured on your device.[THOUGHT1] Verify the build sheet then push.\nthe real deliverable.\n\nNext paragraph stays.")
        assertFalse(shown.contains("THOUGHT")); assertFalse(shown.contains("Verify the build"))
        assertTrue(shown.contains("Not measured on your device.")); assertTrue(shown.contains("Next paragraph stays."))
    }

    @org.junit.Test fun repeatedParagraphsAreDroppedAndShortLinesKept() {
        val a = "The abort is in Low mode only. Mid mode ran 2.5 minutes with no abort."
        val b = "Mid mode did not abort in 2.5 minutes, it just had not rendered yet."
        val out = OrionChatDedup.withoutRepeats(listOf(a + "\n\n" + b), a + "\n\n" + b + "\n\nRemoving the override did not stop the crash, same abort.\n\nDone.")
        org.junit.Assert.assertEquals("Removing the override did not stop the crash, same abort.\n\nDone.", out)
        org.junit.Assert.assertEquals("Done.", OrionChatDedup.withoutRepeats(listOf("Done."), "Done."))
        org.junit.Assert.assertEquals(a, OrionChatDedup.withoutRepeats(emptyList(), a))
    }

    @org.junit.Test fun codeAndTablesAreNeverCutEvenWhenTheyRepeat() {
        val block = "```\npython3 build_the_whole_thing_now.py --target all\n\npython3 build_the_whole_thing_now.py --target all\n```"
        val seen = OrionChatDedup.seenParagraphs(listOf(block))
        org.junit.Assert.assertEquals(block, OrionChatDedup.withoutRepeats(seen, block))
        val row = "| Route | What we own | Cost | Verdict |"
        val seen2 = OrionChatDedup.seenParagraphs(listOf(row))
        org.junit.Assert.assertEquals(row + "\n\nafter", OrionChatDedup.withoutRepeats(seen2, row + "\n\nafter"))
    }
}

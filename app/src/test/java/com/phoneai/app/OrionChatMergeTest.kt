package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Test

class OrionChatMergeTest {
    private fun l(i: Long, kind: String, text: String) = OrionChatLine(i, kind, text)

    private val full = listOf(l(1, "me", "build the port"), l(2, "note", "[SHELL:RESULT] ok"), l(3, "ai", "On it, starting now"), l(4, "note", "[IMAGE] shot"))

    @Test fun aSlimSaveThatExtendsTheChatKeepsTheCardsAndAddsTheNewLines() {
        val slim = listOf(l(0, "me", "build the port"), l(1, "ai", "On it, starting now"), l(2, "me", "how is it going"))
        val merged = OrionChatMerge.mergeSlim(full, slim)
        assertEquals(listOf("me", "note", "ai", "note", "me"), merged.map { it.kind })
        assertEquals("how is it going", merged.last().text)
    }

    @Test fun aSlimSaveThatIsOnlyAnOlderPartChangesNothing() =
        assertEquals(full, OrionChatMerge.mergeSlim(full, listOf(l(0, "me", "build the port"))))

    @Test fun aRewrittenChatReplacesWhatWasStored() {
        val other = listOf(l(0, "me", "something else entirely"))
        assertEquals(other, OrionChatMerge.mergeSlim(full, other))
    }

    @Test fun aFullSaveAlwaysWinsAndAnEmptyStoreTakesTheIncoming() {
        val withCards = listOf(l(0, "me", "x"), l(1, "note", "[IMAGE] y"))
        assertEquals(withCards, OrionChatMerge.mergeSlim(full, withCards))
        val slim = listOf(l(0, "me", "hello there"))
        assertEquals(slim, OrionChatMerge.mergeSlim(emptyList(), slim))
    }

    @Test fun tidyingTheTextDoesNotCountAsARewrite() {
        val stored = listOf(l(1, "me", "build"), l(2, "ai", "Done.  **All** set!"), l(3, "note", "[IMAGE] z"))
        val merged = OrionChatMerge.mergeSlim(stored, listOf(l(0, "me", "build"), l(1, "ai", "done all set")))
        assertEquals(stored, merged)
    }
}

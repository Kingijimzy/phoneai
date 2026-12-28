package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionPatchHunksTest {
    private val file = "a\nb\nc\nd\n"

    @Test fun oneExactMatchIsReplaced() {
        val r = OrionPatchHunks.apply(file, listOf(OrionPatchHunks.Edit("b\nc", "B\nC")))
        assertEquals("a\nB\nC\nd\n", r.content)
        assertNull(r.error)
    }

    @Test fun missingTextWritesNothingAndPointsNearby() {
        val r = OrionPatchHunks.apply(file, listOf(OrionPatchHunks.Edit("b\n  c", "x")))
        assertNull(r.content)
        assertTrue(r.error!!.contains("near line 2"))
    }

    @Test fun ambiguousTextIsRefusedWithLines() {
        val r = OrionPatchHunks.apply("x\ny\nx\n", listOf(OrionPatchHunks.Edit("x", "z")))
        assertNull(r.content)
        assertTrue(r.error!!.contains("2 places"))
        assertTrue(r.error!!.contains("1, 3"))
    }

    @Test fun editsApplyInOrderToTheEvolvingText() {
        val r = OrionPatchHunks.apply(file, listOf(OrionPatchHunks.Edit("a", "A"), OrionPatchHunks.Edit("A\nb", "A\nB")))
        assertEquals("A\nB\nc\nd\n", r.content)
    }

    @Test fun oneBadEditFailsTheWholeBatch() {
        val r = OrionPatchHunks.apply(file, listOf(OrionPatchHunks.Edit("a", "A"), OrionPatchHunks.Edit("zzz", "q")))
        assertNull(r.content)
    }

    @Test fun truncatedRewriteIsCaught() {
        val old = "line\n".repeat(200)
        assertTrue(OrionPatchHunks.shrinkProblem(old, "line\n".repeat(50))!!.contains("truncated"))
        assertNull(OrionPatchHunks.shrinkProblem(old, "line\n".repeat(190)))
        assertNull(OrionPatchHunks.shrinkProblem("tiny", ""))
    }

    @Test fun trailingNewlineFollowsTheOriginal() {
        assertEquals("x\n", OrionPatchHunks.matchTrailingNewline("a\n", "x"))
        assertEquals("x", OrionPatchHunks.matchTrailingNewline("a", "x\n"))
        assertEquals("x", OrionPatchHunks.matchTrailingNewline(null, "x"))
    }
}

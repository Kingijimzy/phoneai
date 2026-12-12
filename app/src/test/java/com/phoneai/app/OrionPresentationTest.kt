package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionPresentationTest {

    private fun blocks(s: String) = OrionPresentation.parse(s)

    @Test
    fun aLongCodeBlockKeepsItsLanguageAndItsLines() {
        val b = blocks("```kotlin\nval a = 1\nval b = 2\nval c = 3\nval d = 4\nval e = 5\n```")
        val code = b.single() as OrionPresentation.Block.Code
        assertEquals("kotlin", code.lang)
        assertEquals(5, code.lines.size)
        assertTrue("a long block must be recognisably long", code.isLong)
        assertEquals(4, code.visible.size)
        assertEquals(1, code.hidden)
        // The content survives: this is the whole point of not collapsing to one line.
        assertEquals("val c = 3", code.visible[2])
    }

    @Test
    fun aShortCodeBlockIsNotCollapsedAtAll() {
        val code = blocks("```\nval a = 1\n```").single() as OrionPresentation.Block.Code
        assertFalse(code.isLong)
        assertEquals(0, code.hidden)
        assertEquals(listOf("val a = 1"), code.visible)
    }

    @Test
    fun theSummaryNamesTheLanguageAndTheRealSize() {
        val code = blocks("```kotlin\na\nb\nc\n```").single() as OrionPresentation.Block.Code
        assertEquals("kotlin · 3 lines", OrionPresentation.codeSummary(code))
        val one = blocks("```\nx\n```").single() as OrionPresentation.Block.Code
        // The summary always states the real size, so an unknown language reads "code · 1 line", not "code".
        assertEquals("code · 1 line", OrionPresentation.codeSummary(one.copy(lang = "")))
        assertEquals("kotlin · 1 line", OrionPresentation.codeSummary(one.copy(lang = "kotlin")))
    }

    @Test
    fun anUnclosedFenceStillProducesTheCode() {
        val code = blocks("```python\nprint(1)").single() as OrionPresentation.Block.Code
        assertEquals("python", code.lang)
        assertEquals(listOf("print(1)"), code.lines)
    }

    @Test
    fun aTableKeepsItsHeaderAndRows() {
        val t = blocks("| tool | result |\n| --- | --- |\n| shell | ok |\n| click | fail |")
            .single() as OrionPresentation.Block.Table
        assertEquals(listOf("tool", "result"), t.header)
        assertEquals(2, t.rows.size)
        assertEquals(listOf("click", "fail"), t.rows[1])
    }

    @Test
    fun aToolCallIsItsOwnBlockNotASentence() {
        val t = blocks("$ dev_shell 1.2s · ok").single() as OrionPresentation.Block.Tool
        assertEquals("dev_shell", t.name)
        assertEquals("1.2s · ok", t.detail)
        assertEquals(OrionPresentation.Outcome.OK, t.outcome)
    }

    @Test
    fun aToolFailureIsMarkedFailed() {
        val t = blocks("$ click_text error: no node").single() as OrionPresentation.Block.Tool
        assertEquals(OrionPresentation.Outcome.FAILED, t.outcome)
    }

    @Test
    fun softWrappedProseIsOneSentence() {
        val p = blocks("the build failed because\nthe assertion was stale").single()
        assertEquals("the build failed because the assertion was stale", (p as OrionPresentation.Block.Prose).text)
    }

    @Test
    fun structureIsRecognised() {
        val b = blocks("# Title\n\n- one\n- two\n\n1. first\n2. second\n\n- [x] shipped\n- [ ] pending\n\n> a quote\n\n---")
        assertTrue(b[0] is OrionPresentation.Block.Heading)
        assertEquals(1, (b[0] as OrionPresentation.Block.Heading).level)
        assertEquals(listOf("one", "two"), (b[1] as OrionPresentation.Block.Bullets).items)
        assertFalse((b[1] as OrionPresentation.Block.Bullets).ordered)
        assertTrue((b[2] as OrionPresentation.Block.Bullets).ordered)
        assertTrue((b[3] as OrionPresentation.Block.Task).done)
        assertFalse((b[4] as OrionPresentation.Block.Task).done)
        assertEquals("a quote", (b[5] as OrionPresentation.Block.Quote).text)
        assertTrue(b[6] is OrionPresentation.Block.Rule)
    }

    @Test
    fun anErrorLineIsAFailureBlock() {
        val f = blocks("error: owner permission was not granted").single() as OrionPresentation.Block.Failure
        assertEquals("owner permission was not granted", f.message)
    }

    @Test
    fun aCapturedScreenshotBecomesAnImageBlock() {
        val img = blocks("[IMAGE]\n/data/x/shot.png\nthe page I just built").single() as OrionPresentation.Block.Image
        assertEquals("/data/x/shot.png", img.path)
        assertEquals("the page I just built", img.caption)
    }

    @Test
    fun speechNeverReadsCodeAloud() {
        // This is the reason the voice path truncated: there was no way to say "code, 40 lines" and skip it.
        val text = "Here is the fix:\n```kotlin\nval secret = computeEverything()\n```\nThat should hold."
        val spoken = OrionPresentation.plain(blocks(text))
        assertTrue(spoken, spoken.contains("Here is the fix"))
        assertTrue(spoken, spoken.contains("That should hold"))
        assertFalse("code must not be spoken", spoken.contains("computeEverything"))
        assertTrue(spoken.contains("[kotlin · 1 line]"))
    }

    @Test
    fun speechNamesTablesAndTools() {
        val spoken = OrionPresentation.plain(blocks("| a | b |\n| --- | --- |\n| 1 | 2 |\n\n$ shell ok"))
        assertTrue(spoken, spoken.contains("[table, 1 row]"))
        assertTrue(spoken, spoken.contains("[shell ok]"))
    }

    @Test
    fun visualContentIsDetectedSoVoiceCanAddATail() {
        assertTrue(OrionPresentation.hasVisualContent(blocks("```\nx\n```")))
        assertTrue(OrionPresentation.hasVisualContent(blocks("| a |\n| --- |\n| 1 |")))
        assertFalse(OrionPresentation.hasVisualContent(blocks("just a sentence")))
    }

    @Test
    fun nothingIsDropped() {
        // Unrecognised markup must degrade to prose rather than vanish.
        val p = blocks("￥ 12,50 — größe: 3").single() as OrionPresentation.Block.Prose
        assertEquals("￥ 12,50 — größe: 3", p.text)
    }

    @Test
    fun windowsLineEndingsAreHandled() {
        assertEquals("a b", (blocks("a\r\nb").single() as OrionPresentation.Block.Prose).text)
    }

    @Test
    fun emptyInputProducesNoBlocks() {
        assertTrue(blocks("").isEmpty())
        assertTrue(blocks("\n\n\n").isEmpty())
        assertEquals("", OrionPresentation.plain(emptyList()))
    }
}
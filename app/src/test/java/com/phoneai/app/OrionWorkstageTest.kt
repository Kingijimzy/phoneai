package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionWorkstageTest {
    @Test fun pythonLineGetsKeywordStringAndComment() {
        val kinds = OrionSyntax.spans("def f(): return \"hi\"  # note").map { it.kind }
        assertEquals(listOf(OrionSyntax.Kind.KEYWORD, OrionSyntax.Kind.KEYWORD, OrionSyntax.Kind.STRING, OrionSyntax.Kind.COMMENT), kinds)
    }

    @Test fun numbersAreColoured() {
        assertEquals(listOf(OrionSyntax.Kind.NUMBER), OrionSyntax.spans("x = 42").map { it.kind })
    }

    @Test fun plainIdentifiersAreNotColoured() = assertTrue(OrionSyntax.spans("foo bar").isEmpty())

    @Test fun errorLinesAreRecognised() {
        assertTrue(OrionTerminalText.isError("Traceback (most recent call last):"))
        assertTrue(OrionTerminalText.isError("bash: x: command not found"))
        assertFalse(OrionTerminalText.isError("12 files copied"))
    }
}

class OrionLogExplainTest {
    @Test fun portInUseIsExplained() =
        assertTrue(OrionLogExplain.explain("OSError: [Errno 98] Address already in use")!!.contains("port"))

    @Test fun missingCommandIsExplained() =
        assertTrue(OrionLogExplain.explain("bash: node: command not found")!!.contains("not installed"))

    @Test fun ordinaryOutputHasNoExplanation() = org.junit.Assert.assertNull(OrionLogExplain.explain("12 files copied"))

    @Test fun selfCheckScriptIsShipped() {
        val ws = java.nio.file.Files.createTempDirectory("ws").toFile()
        OrionLiveFrames.ensureHelper(ws)
        assertTrue(java.io.File(ws, "orion_selfcheck.sh").readText().contains("PASS"))
    }
}

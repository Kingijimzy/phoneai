package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionDesignEditsTest {
    @Test fun retypedWordsGoIntoTheSourceAndRepeatedOnesAreLeftAlone() {
        val r = OrionDesignEdits.apply("<h1>Old title</h1><p>Go</p><b>Go</b><i>A &amp; B</i>", listOf("Old title" to "New <title>", "Go" to "Stop", "A & B" to "A and B"))
        assertEquals("<h1>New &lt;title&gt;</h1><p>Go</p><b>Go</b><i>A and B</i>", r.source)
        assertEquals(2, r.applied)
        assertEquals(1, r.skipped)
    }

    @Test fun onlyPagesOpenInTheDesignView() {
        assertTrue(OrionArtifactCards.isDesign(OrionArtifactCards.Card(OrionArtifactCards.Kind.FILE, "a.html", "site/a.html")))
        assertFalse(OrionArtifactCards.isDesign(OrionArtifactCards.Card(OrionArtifactCards.Kind.FILE, "a.md", "a.md")))
    }
}

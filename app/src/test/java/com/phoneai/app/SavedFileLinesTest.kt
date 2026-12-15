package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SavedFileLinesTest {
    @Test fun theMarkerLineIsDroppedButTheAnswerStays() {
        val text = "Here is the page.\n▣ **Code saved to workspace** · `orion_chat/1.html` · 120 lines · html — open it from the Workspace page\nDone."
        val shown = withoutSavedFileLines(text)
        assertFalse(shown.contains("saved to workspace"))
        assertEquals("Here is the page.\nDone.", shown)
    }
    @Test fun textWithoutMarkersIsUntouched() {
        assertEquals("Plain answer", withoutSavedFileLines("Plain answer"))
    }
    @Test fun aReplyThatIsOnlyTheMarkerIsKeptSoItNeverVanishes() {
        val only = "▣ **Code saved to workspace** · `a.py` · 12 lines — open it"
        assertEquals(only, withoutSavedFileLines(only))
    }
}

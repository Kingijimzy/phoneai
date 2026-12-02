package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Test

class OrionActivityWordsTest {
    @Test fun statusUsesPlainWords() {
        assertEquals("Done", OrionActivityWords.status("COMPLETED"))
        assertEquals("In progress", OrionActivityWords.status("running"))
        assertEquals("Didn't work", OrionActivityWords.status("FAILED"))
        assertEquals("Needs review", OrionActivityWords.status("NEEDS_REVIEW"))
    }

    @Test fun typeHumanizesInternalNames() {
        assertEquals("Using a tool", OrionActivityWords.type("tool_call"))
        assertEquals("Some new kind", OrionActivityWords.type("SOME_NEW_KIND"))
    }

    @Test fun cleanNoteStripsInternalTags() {
        assertEquals("The connection dropped", OrionActivityWords.cleanNote("[RECOVERY] The connection dropped"))
        assertEquals("Plain text", OrionActivityWords.cleanNote("Plain text"))
    }

    @Test fun siteIsAHostname() {
        assertEquals("example.com", OrionActivityWords.site("https://www.example.com/a/b"))
        assertEquals("Browser", OrionActivityWords.site("not a url"))
    }
}

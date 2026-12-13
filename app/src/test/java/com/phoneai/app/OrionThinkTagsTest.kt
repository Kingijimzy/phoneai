package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionThinkTagsTest {
    @Test fun plainTextIsUntouched() {
        assertEquals("Hello there", OrionThinkTags.strip("Hello there"))
    }

    @Test fun closedBlockIsRemoved() {
        assertEquals("Building it now.", OrionThinkTags.strip("<think>plan the scene</think>\n\nBuilding it now."))
    }

    @Test fun unclosedBlockHidesToTheEnd() {
        assertEquals("Go ahead", OrionThinkTags.strip("Go ahead\n\n<think>—"))
    }

    @Test fun strayClosingTagIsDropped() {
        assertEquals("Done", OrionThinkTags.strip("</think>Done"))
    }

    @Test fun codeFenceKeepsLiteralTags() {
        val text = "Use it like this:\n```\n<think>x</think>\n```"
        assertTrue(OrionThinkTags.strip(text).contains("<think>x</think>"))
    }

    @Test fun thoughtsAreReturnedForTheRow() {
        assertEquals("plan the scene", OrionThinkTags.thoughts("<think>plan the scene</think>Answer"))
        assertEquals("half a thought", OrionThinkTags.thoughts("Answer <think>half a thought"))
        assertEquals("", OrionThinkTags.thoughts("Answer"))
    }
}

class OrionThoughtsTidyTest {
    @Test fun decisionLinesReadAsWords() {
        assertEquals("Using · workspace_read {\"path\":\"a\"}", OrionThoughts.tidy("◆ USING: workspace_read {\"path\":\"a\"}"))
        assertEquals("plain reasoning line", OrionThoughts.tidy("plain reasoning line"))
    }
}

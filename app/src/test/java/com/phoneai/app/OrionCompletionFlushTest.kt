package com.phoneai.app

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionCompletionFlushTest {
    @Test fun nothingToReportWhenNoToolRan() = assertNull(OrionCompletionFlush.summary(emptyList(), emptyList()))

    @Test fun namesTheFilesThatWereWritten() {
        val s = OrionCompletionFlush.summary(listOf("workspace_write"), listOf("dualsense-lab/index.html"))!!
        assertTrue(s, s.contains("dualsense-lab/index.html"))
        assertTrue(s.contains("from the app"))
        assertTrue(s.contains("Code Space"))
    }

    @Test fun capsALongFileList() {
        val files = (1..8).map { "f$it.py" }
        val s = OrionCompletionFlush.summary(listOf("workspace_write"), files)!!
        assertTrue(s, s.contains("and 3 more"))
        assertTrue(!s.contains("f8.py"))
    }

    @Test fun fallsBackToToolNamesWithoutFiles() {
        val s = OrionCompletionFlush.summary(listOf("shell", "shell", "web_search"), emptyList())!!
        assertTrue(s, s.contains("shell, web_search"))
    }
}

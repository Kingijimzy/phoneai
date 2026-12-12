package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionFixMemoryTest {
    private fun tracker() = OrionFixMemory.Tracker(OrionFixMemory.MemoryStore())

    @Test fun aRecoveryIsRememberedAndOfferedNextTime() {
        val t = tracker()
        assertEquals("", t.step("shell", "python3 server.py", true, "OSError: address already in use"))
        t.step("bg_job", "start server.py", false, "")
        val hint = t.step("shell", "python3 server.py", true, "OSError: address already in use")
        assertTrue(hint.contains("FIX MEMORY") && hint.contains("bg_job"))
    }

    @Test fun sameToolSucceedingAgainIsNotAFix() {
        val t = tracker()
        t.step("shell", "a", true, "boom failed hard")
        t.step("shell", "b", false, "")
        assertEquals("", t.step("shell", "a", true, "boom failed hard"))
    }

    @Test fun lateRecoveryIsNotAttributed() {
        val t = tracker()
        t.step("shell", "a", true, "network is unreachable now")
        repeat(5) { t.step("shell", "ok", false, "") }
        t.step("web_fetch", "y", false, "")
        assertEquals("", t.step("shell", "a", true, "network is unreachable now"))
    }

    @Test fun numbersDoNotSplitTheSameError() =
        assertEquals(OrionFixMemory.signature("shell", "timeout after 30s on port 8080"), OrionFixMemory.signature("shell", "timeout after 45s on port 9090"))

    @Test fun storeStaysBounded() {
        val s = OrionFixMemory.MemoryStore()
        val t = OrionFixMemory.Tracker(s)
        repeat(200) { i -> t.step("shell", "x", true, "error number letters " + "abcdefghij".repeat(i % 9 + 1) + "z".repeat(i % 17)); t.step("tool$i", "fix", false, "") }
        assertTrue(s.size() <= 80)
    }
}

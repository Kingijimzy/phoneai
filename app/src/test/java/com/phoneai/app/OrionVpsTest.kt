package com.phoneai.app

import org.junit.Assert.*
import org.junit.Test

class OrionVpsTest {
    @Test fun recognisesPrivateKeys() {
        assertTrue(OrionVps.looksLikeKey("-----BEGIN OPENSSH PRIVATE KEY-----\nabc\n-----END OPENSSH PRIVATE KEY-----"))
        assertFalse(OrionVps.looksLikeKey("hunter2-token"))
    }
    @Test fun wrapQuotesSingleQuotes() {
        assertEquals("bash -lc 'echo '\\''hi'\\'''", OrionVps.wrap("echo 'hi'"))
    }
    @Test fun clipKeepsTheTail() {
        val long = "a".repeat(100) + "ERROR_AT_END"
        val out = OrionVps.clip(long, 60)
        assertTrue(out.endsWith("ERROR_AT_END")); assertTrue(out.contains("chars cut"))
        assertEquals("short", OrionVps.clip("short", 60))
    }
    @Test fun toolIsRegistered() {
        assertTrue(ToolRegistry.all.any { it.name == "vps" })
    }
}

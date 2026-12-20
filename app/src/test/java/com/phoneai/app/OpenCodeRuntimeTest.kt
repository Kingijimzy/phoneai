package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenCodeRuntimeTest {
    @Test fun modelGetsProviderPrefix() {
        assertEquals("opencode/big-pickle", OpenCodeRuntimeInstaller.fullModel("big-pickle"))
        assertEquals("anthropic/claude", OpenCodeRuntimeInstaller.fullModel("anthropic/claude"))
        assertNull(OpenCodeRuntimeInstaller.fullModel(" "))
    }

    @Test fun parsesTextAndErrorEvents() {
        val t = OpenCodeRuntimeInstaller.parseEvent("""{"type":"text","part":{"type":"text","text":"hello"}}""")!!
        assertEquals("hello", t.text)
        val e = OpenCodeRuntimeInstaller.parseEvent("""{"type":"error","error":{"name":"X","data":{"message":"Unauthorized"}}}""")!!
        assertEquals("Unauthorized", e.error)
        assertNull(OpenCodeRuntimeInstaller.parseEvent("plain output"))
    }

    @Test fun stripsTerminalCodesAndDetectsAuthFailures() {
        assertEquals("Select provider", OpenCodeRuntimeInstaller.clean("\u001B[36mSelect provider\u001B[0m\r"))
        assertTrue(OpenCodeRuntimeInstaller.looksUnauthenticated("Error: Unauthorized"))
        assertFalse(OpenCodeRuntimeInstaller.looksUnauthenticated("all good"))
    }

    @Test fun accountProvidersIncludeOpenCode() {
        assertTrue("opencode-account" in Prefs.ACCOUNT_PROVIDERS)
        assertTrue(Providers.all.any { it.id == "opencode-account" })
    }
}

class OpenCodeKeyTest {
    @Test fun onlyPlainKeysAreAccepted() {
        assertTrue(OpenCodeRuntimeInstaller.validKey("sk-abcdefghijklmnop1234"))
        assertFalse(OpenCodeRuntimeInstaller.validKey("short"))
        assertFalse(OpenCodeRuntimeInstaller.validKey("abcdefghijklmnop'; rm -rf /"))
    }

    @Test fun splitColourCodesAndShellNoiseAreRemoved() {
        assertEquals("Connect an integration", OpenCodeRuntimeInstaller.clean("\u001B[90m\u001B[39mConnect an integration\u001B[0m/bin/sh: can't access tty; job control turned off"))
    }
}

class OpenCodeFreeOnlyTest {
    @Test fun onlyFreeModelsPass() {
        assertTrue(OpenCodeRuntimeInstaller.isFree("big-pickle"))
        assertTrue(OpenCodeRuntimeInstaller.isFree("opencode/deepseek-v4.1-flash-free"))
        assertFalse(OpenCodeRuntimeInstaller.isFree("claude-opus-5-5"))
        assertFalse(OpenCodeRuntimeInstaller.isFree(null))
    }
}

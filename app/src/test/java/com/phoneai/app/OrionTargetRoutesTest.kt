package com.phoneai.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OrionTargetRoutesTest {
    private val now = 1_000_000L
    @Before fun fresh() = OrionTargetRoutes.resetForTest()

    @Test fun targetsAreFoundFromUrlsHostsAndTheVps() {
        assertEquals("github.com", OrionTargetRoutes.targetOf("git clone https://github.com/x/y"))
        assertEquals("box.example.com", OrionTargetRoutes.targetOf("ssh -p 22 me@box.example.com uptime"))
        assertEquals("vps", OrionTargetRoutes.targetOf("bash /workspace/scripts/vps.sh run \"ls\""))
        assertNull(OrionTargetRoutes.targetOf("ls -la"))
    }

    @Test fun theCommandIsReadFromTheUsualArgumentNames() {
        assertEquals("ls", OrionTargetRoutes.commandOf(JSONObject().put("command", "ls")))
        assertEquals("print(1)", OrionTargetRoutes.commandOf(JSONObject().put("code", "print(1)")))
    }

    @Test fun aRouteThatFailedIsRedirectedToTheOneKnownToWorkAndAskingAgainGoesThrough() {
        val book = OrionTargetRoutes.Book()
        OrionTargetRoutes.observe(book, "shell", "ssh vps ls", "ssh: cannot exec", true, now)
        OrionTargetRoutes.observe(book, "python_exec", "bash /workspace/scripts/vps.sh run \"ls\"", "file1", false, now + 1)
        val stop = OrionTargetRoutes.decide(book, "shell", "ssh vps df", now + 2)
        assertNotNull(stop); assertTrue(stop!!.contains("python_exec:vps"))
        assertNull(OrionTargetRoutes.decide(book, "shell", "ssh vps df", now + 3))
    }

    @Test fun theSameFailedCommandIsNotFiredTwiceInARowButIsAllowedAfterSomethingElse() {
        val book = OrionTargetRoutes.Book()
        OrionTargetRoutes.observe(book, "shell", "git clone https://github.com/a/b", "fatal: could not read Username", true, now)
        assertNotNull(OrionTargetRoutes.decide(book, "shell", "git clone https://github.com/a/b", now + 1))
        OrionTargetRoutes.observe(book, "shell", "echo ok", "ok", false, now + 2)
        assertNull(OrionTargetRoutes.decide(book, "shell", "git clone https://github.com/a/b", now + 3))
    }

    @Test fun aFailureWithNoKnownAlternativeDoesNotBlockADifferentCommand() {
        val book = OrionTargetRoutes.Book()
        OrionTargetRoutes.observe(book, "shell", "curl https://example.com/x", "404 not found", true, now)
        assertNull(OrionTargetRoutes.decide(book, "shell", "curl https://example.com/y", now + 1))
    }

    @Test fun oldRoutesExpire() {
        val book = OrionTargetRoutes.Book()
        OrionTargetRoutes.observe(book, "shell", "ssh vps ls", "ssh: cannot exec", true, now)
        OrionTargetRoutes.observe(book, "python_exec", "bash vps.sh run ls", "ok", false, now + 1)
        assertNull(OrionTargetRoutes.decide(book, "shell", "ssh vps df", now + 4L * 24 * 3_600_000L))
    }

    @Test fun theBriefingPutsWhatWorkedFirstAndWhatFailedAfter() {
        val book = OrionTargetRoutes.Book()
        OrionTargetRoutes.observe(book, "shell", "ssh vps ls", "ssh: cannot exec", true, now)
        OrionTargetRoutes.observe(book, "python_exec", "bash vps.sh run ls", "ok", false, now + 1)
        val b = OrionTargetRoutes.block(book, "build on the vps", now + 2)
        assertTrue(b.indexOf("WORKED") in 0 until b.indexOf("FAILED").takeIf { it >= 0 }.let { it ?: Int.MAX_VALUE })
        assertTrue(b.contains("vps via python_exec"))
        assertEquals("", OrionTargetRoutes.block(OrionTargetRoutes.Book(), "x", now))
    }
}

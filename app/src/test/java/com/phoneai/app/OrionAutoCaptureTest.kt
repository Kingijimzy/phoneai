package com.phoneai.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionAutoCaptureTest {
    @Test fun aDevServerOrDeployedSiteIsPhotographed() {
        val dev = OrionAutoCapture.target("dev_shell", JSONObject(), "Serving HTTP on 0.0.0.0 port 8000")
        assertEquals("http://localhost:8000/", dev?.url)
        val live = OrionAutoCapture.target("dev_shell", JSONObject(), "Deployed to https://orion-demo.netlify.app/ done")
        assertEquals("https://orion-demo.netlify.app/", live?.url)
    }

    @Test fun anHtmlFileJustWrittenIsPhotographed() {
        val args = JSONObject().put("path", "site/index.html").put("content", "<html><body><h1>Hello from Orion, built just now</h1></body></html>")
        val t = OrionAutoCapture.target("dev_write", args, "wrote site/index.html")
        assertNotNull(t)
        assertTrue(t!!.html.contains("Hello from Orion"))
    }

    @Test fun failuresAndNonPagesAreIgnored() {
        assertNull(OrionAutoCapture.target("dev_shell", JSONObject(), "error: port busy http://localhost:8000"))
        assertNull(OrionAutoCapture.target("dev_write", JSONObject().put("path", "notes.txt").put("content", "x".repeat(80)), "ok"))
        assertNull(OrionAutoCapture.target("capture_page", JSONObject(), "Serving HTTP on 0.0.0.0 port 8000"))
    }

    @Test fun eachPageIsPhotographedOnceAndNotMoreThanThreeTimes() {
        val a = OrionAutoCapture.Target("a", "u", "")
        assertFalse(OrionAutoCapture.allowed(setOf("a"), a))
        assertTrue(OrionAutoCapture.allowed(setOf("x"), a))
        assertFalse(OrionAutoCapture.allowed(setOf("x", "y", "z"), a))
    }
}

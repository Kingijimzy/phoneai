package com.phoneai.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class OrionHubTest {
    @Test fun urlRules() {
        assertTrue(OrionHub.validUrl("https://mcp.example.com/mcp"))
        assertTrue(OrionHub.validUrl("http://100.64.1.2:8080/mcp"))
        assertTrue(OrionHub.validUrl("http://localhost:3000/mcp"))
        assertTrue(OrionHub.validUrl("http://172.20.0.5/mcp"))
        assertFalse(OrionHub.validUrl("http://example.com/mcp"))
        assertFalse(OrionHub.validUrl("ftp://x"))
    }
    @Test fun names() {
        assertEquals("my-server", OrionHub.cleanName(" My Server "))
        assertEquals("", OrionHub.cleanName("!!!"))
    }
    @Test fun parsesPlainAndSse() {
        assertEquals(5, OrionHub.parseReply("""{"jsonrpc":"2.0","id":2,"result":{"a":5}}""", 2)!!.getJSONObject("result").getInt("a"))
        val sse = "event: message\ndata: {\"jsonrpc\":\"2.0\",\"id\":1,\"result\":{}}\n\ndata: {\"jsonrpc\":\"2.0\",\"id\":2,\"result\":{\"x\":1}}\n"
        assertEquals(1, OrionHub.parseReply(sse, 2)!!.getJSONObject("result").getInt("x"))
        assertNull(OrionHub.parseReply("garbage", 2))
    }
    @Test fun rendersContent() {
        val r = JSONObject("""{"content":[{"type":"text","text":"hello"},{"type":"image","mimeType":"image/png"}],"isError":true}""")
        val s = OrionHub.renderResult(r)
        assertTrue(s.contains("hello")); assertTrue(s.contains("[image image/png]")); assertTrue(s.contains("error"))
        assertTrue(ToolRegistry.all.any { it.name == "hub" })
    }
}

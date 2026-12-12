package com.phoneai.app

import org.junit.Assert.*
import org.junit.Test

class OrionGeminiVoiceTest {
    @Test fun requestNamesThePrebuiltVoiceTheWayGoogleDocuments() {
        val body = org.json.JSONObject(OrionGeminiVoice.requestBody("Hello Kingi", "Aoede"))
        val cfg = body.getJSONObject("generationConfig")
        assertEquals("AUDIO", cfg.getJSONArray("responseModalities").getString(0))
        assertEquals("Aoede", cfg.getJSONObject("speechConfig").getJSONObject("voiceConfig").getJSONObject("prebuiltVoiceConfig").getString("voiceName"))
        assertFalse(cfg.has("responseFormat"))
        assertEquals("Hello Kingi", body.getJSONArray("contents").getJSONObject(0).getJSONArray("parts").getJSONObject(0).getString("text"))
    }
    @Test fun pcmConvertsToSignedFloats() {
        val f = OrionGeminiVoice.toFloats(byteArrayOf(0x00, 0x40, 0x00, 0xC0.toByte()))
        assertEquals(0.5f, f[0], 0.001f); assertEquals(-0.5f, f[1], 0.001f)
    }
    @Test fun sentencesAreGroupedIntoFewRequestsCoveringEveryChunk() {
        val chunks = List(12) { "This is sentence number $it of the reply." }
        val groups = OrionGeminiVoice.group(chunks)
        assertTrue(groups.size < chunks.size)
        assertEquals(0, groups.first().start)
        assertEquals(chunks.lastIndex, groups.last().end)
        groups.zipWithNext().forEach { (a, b) -> assertEquals(a.end + 1, b.start) }
        assertTrue(groups.first().text.length <= 120)
        assertTrue(groups.drop(1).all { it.text.length <= 300 })
    }
    @Test fun oneLongSentenceStaysWhole() {
        val g = OrionGeminiVoice.group(listOf("x".repeat(500)))
        assertEquals(1, g.size); assertEquals(500, g[0].text.length)
    }
    @Test fun onlyTransientFailuresAreRetried() {
        listOf(null, 408, 429, 500, 503).forEach { assertTrue("$it", OrionGeminiVoice.retryable(it)) }
        listOf(400, 401, 403, 404).forEach { assertFalse("$it", OrionGeminiVoice.retryable(it)) }
    }
    @Test fun retryBacksOffThenGivesUp() {
        assertEquals(700L, OrionGeminiVoice.retryDelayMs(0, null))
        assertEquals(3_000L, OrionGeminiVoice.retryDelayMs(1, 3))
        assertEquals(1_800L, OrionGeminiVoice.retryDelayMs(1, 90))
        assertEquals(0L, OrionGeminiVoice.retryDelayMs(2, null))
    }
    @Test fun failuresAreExplainedInPlainWords() {
        assertTrue(OrionGeminiVoice.describeFailure(429, null).contains("quota"))
        assertTrue(OrionGeminiVoice.describeFailure(403, null).contains("key"))
        assertTrue(OrionGeminiVoice.describeFailure(null, "SocketTimeoutException").contains("SocketTimeoutException"))
    }
}

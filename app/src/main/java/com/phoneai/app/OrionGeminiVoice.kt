package com.phoneai.app

import android.content.Context
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Optional online chat voice: Gemini speech generation using the Gemini key already saved for Orion.
 * Opt-in only (the reply text goes to Google). Any failure falls back to the installed local voice, so Orion never goes silent.
 * Returns 24 kHz mono 16-bit PCM.
 */
internal object OrionGeminiVoice {
    const val MODEL = "gemini-3.8-flash-tts"
    const val SAMPLE_RATE = 24_000

    fun available(c: Context): Boolean = Prefs.geminiChatVoice(c) && Prefs.key(c, "gemini").isNotBlank() && System.currentTimeMillis() >= coolUntil

    internal fun requestBody(text: String, voice: String, style: String = "warm, calm, natural, conversational"): String =
        JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(
                JSONObject().put("text", text).put("speechMetadata", JSONObject().put("style", style))))))
            .put("generationConfig", JSONObject()
                .put("responseModalities", JSONArray().put("AUDIO"))
                // Documented shape: voiceConfig.prebuiltVoiceConfig.voiceName. A unary reply is a 24 kHz mono 16-bit WAV, which pcmFrom unwraps.
                .put("speechConfig", JSONObject().put("voiceConfig", JSONObject().put("prebuiltVoiceConfig", JSONObject().put("voiceName", voice)))))
            .toString()

    /** Pulls raw PCM out of a generateContent response; tolerates a WAV header in case the format hint is ignored. */
    internal fun pcmFrom(response: String): ByteArray? = runCatching {
        val data = JSONObject(response).getJSONArray("candidates").getJSONObject(0).getJSONObject("content")
            .getJSONArray("parts").getJSONObject(0).getJSONObject("inlineData").getString("data")
        var pcm = Base64.decode(data, Base64.DEFAULT)
        if (pcm.size > 44 && String(pcm, 0, 4, Charsets.US_ASCII) == "RIFF") pcm = pcm.copyOfRange(44, pcm.size)
        pcm.takeIf { it.size >= 2 }
    }.getOrNull()

    /** 16-bit little-endian PCM to floats, the format Orion's shared audio track plays. */
    internal fun toFloats(pcm: ByteArray): FloatArray = FloatArray(pcm.size / 2) { i ->
        ((pcm[2 * i].toInt() and 0xff) or (pcm[2 * i + 1].toInt() shl 8)).toShort() / 32768f
    }

    /** A run of consecutive sentences sent to Google as one request (indexes into the original sentence list). */
    internal data class Group(val start: Int, val end: Int, val text: String)

    /**
     * One request per sentence hit speech rate limits and left a gap before every sentence. Sentences are merged into
     * a few requests; the first stays short so speech still starts quickly.
     */
    internal fun group(chunks: List<String>, firstMax: Int = 120, maxChars: Int = 300): List<Group> {
        val out = ArrayList<Group>()
        var start = 0
        var text = StringBuilder()
        for ((i, chunk) in chunks.withIndex()) {
            val limit = if (out.isEmpty()) firstMax else maxChars
            if (text.isNotEmpty() && text.length + 1 + chunk.length > limit) {
                out.add(Group(start, i - 1, text.toString())); start = i; text = StringBuilder()
            }
            if (text.isNotEmpty()) text.append(' ')
            text.append(chunk)
        }
        if (text.isNotEmpty()) out.add(Group(start, chunks.lastIndex, text.toString()))
        return out
    }

    /** Rate limits, overload and flaky connections are worth another try; a rejected key or bad request is not. */
    internal fun retryable(code: Int?): Boolean = code == null || code in setOf(408, 429, 500, 502, 503, 504)

    internal fun retryDelayMs(attempt: Int, retryAfterSeconds: Int?): Long {
        val base = when (attempt) { 0 -> 700L; 1 -> 1_800L; else -> return 0L }
        val asked = retryAfterSeconds?.takeIf { it in 1..4 }?.times(1_000L) ?: 0L
        return maxOf(base, asked)
    }

    /** Plain words for why Google did not speak, so the reason is visible instead of silent. */
    internal fun describeFailure(code: Int?, detail: String?): String = when (code) {
        429 -> "Google says the Gemini voice quota is used up for now (429). Free keys allow only a few speech requests a minute and a limited number a day."
        401, 403 -> "Google rejected the Gemini key ($code). Save a working Gemini key."
        404 -> "Google has no speech model by that name (404)."
        400 -> "Google refused the request (400)" + (detail?.takeIf { it.isNotBlank() }?.let { ": " + it.replace(Regex("\\s+"), " ").take(120) } ?: "")
        in 500..599 -> "Google's speech service is busy ($code)."
        null -> "could not reach Google's speech service" + (detail?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: "")
        else -> "Google answered with an error ($code)."
    }

    @Volatile private var lastOkAt = 0L
    @Volatile private var lastFailure: String? = null
    @Volatile private var lastFailureAt = 0L
    @Volatile private var coolUntil = 0L

    /** After a failed reply, go straight to the local voice for a while instead of waiting out every sentence. */
    fun resetCooldown() { coolUntil = 0L }

    private fun noteSuccess() { lastOkAt = System.currentTimeMillis(); lastFailure = null; coolUntil = 0L }

    private fun noteFailure(code: Int?, detail: String?) {
        val now = System.currentTimeMillis()
        lastFailure = describeFailure(code, detail); lastFailureAt = now
        coolUntil = now + if (retryable(code)) 45_000L else 300_000L
    }

    fun status(c: Context, now: Long = System.currentTimeMillis()): String {
        if (!Prefs.geminiChatVoice(c)) return "Gemini voice is off."
        if (Prefs.key(c, "gemini").isBlank()) return "Gemini voice is on, but no Gemini key is saved, so Orion uses the local voice."
        val failure = lastFailure
        if (failure != null && now - lastFailureAt < 30 * 60_000L) return "Last Gemini voice attempt failed: $failure Orion used the local voice instead."
        if (lastOkAt > 0) return "Gemini voice worked ${((now - lastOkAt) / 60_000L).coerceAtLeast(0)} min ago."
        return "Gemini voice has not been used yet."
    }

    /** Text to audio, retrying the failures that pass on their own, or null with the reason recorded. Blocking: call from a worker thread. */
    fun synthesize(c: Context, text: String): FloatArray? {
        val key = Prefs.key(c, "gemini")
        var attempt = 0
        while (true) {
            var code: Int? = null
            var retryAfter: Int? = null
            var detail: String? = null
            try {
                val conn = (URL("https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"; connectTimeout = 8_000; readTimeout = 30_000; doOutput = true
                    setRequestProperty("x-goog-api-key", key); setRequestProperty("Content-Type", "application/json")
                }
                conn.outputStream.use { it.write(requestBody(text, Prefs.geminiVoice(c)).toByteArray()) }
                code = conn.responseCode
                if (code in 200..299) {
                    val pcm = pcmFrom(conn.inputStream.bufferedReader().readText())
                    if (pcm != null) { noteSuccess(); return toFloats(pcm) }
                    code = null; detail = "Google answered without any audio"
                } else {
                    retryAfter = conn.getHeaderField("Retry-After")?.trim()?.toIntOrNull()
                    detail = runCatching { conn.errorStream?.bufferedReader()?.readText()?.take(300) }.getOrNull()
                }
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt(); return null
            } catch (e: Exception) {
                code = null; detail = e.javaClass.simpleName + (e.message?.let { ": " + it.take(80) } ?: "")
            }
            val wait = if (retryable(code)) retryDelayMs(attempt, retryAfter) else 0L
            if (wait <= 0L) { noteFailure(code, detail); return null }
            try { Thread.sleep(wait) } catch (_: InterruptedException) { Thread.currentThread().interrupt(); return null }
            attempt++
        }
    }
}

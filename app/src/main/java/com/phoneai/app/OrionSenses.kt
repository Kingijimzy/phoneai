package com.phoneai.app

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.PowerManager
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

/**
 * What is happening around Kingi, read only through scopes he has granted (OrionSensorConsent). Light, motion,
 * a one-second sound LEVEL (never recorded, never kept), screen state and the foreground app are reduced to a few
 * words. The camera is deliberately not used: Android blocks background camera and it would be too invasive.
 */
internal object OrionSenses {
    data class Snapshot(
        val at: Long,
        val lux: Float? = null,
        val moving: Boolean? = null,
        val sound: String? = null,
        val screenOn: Boolean? = null,
        val dnd: Boolean? = null,
        val app: String? = null
    )

    /** Pure: the likely situation in words, or blank when nothing is known. */
    fun situation(s: Snapshot, hour: Int): String {
        val dark = s.lux != null && s.lux < 5f
        val still = s.moving == false
        return when {
            dark && still && (hour >= 22 || hour <= 6) && s.screenOn != true -> "He is probably in bed or asleep: stay silent unless something is urgent."
            dark && still && s.screenOn == false -> "The phone is dark and still (pocket, bag or a dark room): do not make sound."
            s.moving == true && s.screenOn == false -> "He is on the move with the phone away: keep any message very short."
            s.sound == "loud" -> "He is somewhere loud: prefer text, and make anything spoken short and clear."
            s.sound == "quiet" && s.screenOn == true -> "A quiet place and he is on the phone: normal voice is fine, keep it soft."
            else -> ""
        }
    }

    fun describe(s: Snapshot, hour: Int): String {
        val parts = ArrayList<String>()
        s.lux?.let { parts.add(if (it < 5f) "dark" else if (it < 60f) "dim light" else "bright light") }
        s.moving?.let { parts.add(if (it) "phone moving" else "phone still") }
        s.sound?.let { parts.add("$it surroundings") }
        s.screenOn?.let { parts.add(if (it) "screen on" else "screen off") }
        s.app?.takeIf { it.isNotBlank() && s.screenOn == true }?.let { parts.add("in $it") }
        if (parts.isEmpty()) return ""
        return "AROUND HIM (sensed just now): " + parts.joinToString(", ") + "." + situation(s, hour).let { if (it.isBlank()) "" else " $it" }
    }

    private fun prefs(c: Context) = c.getSharedPreferences("orion_senses", Context.MODE_PRIVATE)

    fun last(c: Context): Snapshot? = runCatching {
        val j = JSONObject(prefs(c).getString("snap", null) ?: return null)
        Snapshot(
            j.getLong("at"), if (j.has("lux")) j.getDouble("lux").toFloat() else null,
            if (j.has("moving")) j.getBoolean("moving") else null, j.optString("sound").ifBlank { null },
            if (j.has("screen")) j.getBoolean("screen") else null, if (j.has("dnd")) j.getBoolean("dnd") else null,
            j.optString("app").ifBlank { null }
        )
    }.getOrNull()

    private fun save(c: Context, s: Snapshot) {
        val j = JSONObject().put("at", s.at)
        s.lux?.let { j.put("lux", it.toDouble()) }; s.moving?.let { j.put("moving", it) }; s.sound?.let { j.put("sound", it) }
        s.screenOn?.let { j.put("screen", it) }; s.dnd?.let { j.put("dnd", it) }; s.app?.let { j.put("app", it) }
        prefs(c).edit().putString("snap", j.toString()).apply()
    }

    private fun allowed(c: Context, scope: OrionSensorScope): Boolean = runCatching {
        val g = OrionSensorConsent.read(c, scope)
        g.active() && !g.foregroundOnly
    }.getOrDefault(false)

    /** Reads every granted sensor (about two seconds). Call from a background thread, never from chat. */
    fun refresh(c: Context, now: Long = System.currentTimeMillis()): Snapshot {
        var lux: Float? = null; var moving: Boolean? = null; var sound: String? = null
        var screen: Boolean? = null; var dnd: Boolean? = null; var app: String? = null
        if (allowed(c, OrionSensorScope.DEVICE_STATE)) {
            screen = runCatching { (c.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive }.getOrNull()
            dnd = runCatching {
                val f = (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).currentInterruptionFilter
                f != NotificationManager.INTERRUPTION_FILTER_ALL && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
            }.getOrNull()
            lux = readLight(c)
        }
        if (allowed(c, OrionSensorScope.MOTION)) moving = readMotion(c)
        if (allowed(c, OrionSensorScope.MICROPHONE)) sound = readSoundLevel(c)
        if (allowed(c, OrionSensorScope.SCREEN_CONTEXT)) app = runCatching { PhoneAiService.instance?.rootInActiveWindow?.packageName?.toString() }.getOrNull()
        return Snapshot(now, lux, moving, sound, screen, dnd, app).also { save(c, it) }
    }

    private fun sensor(c: Context, type: Int, rateUs: Int, wait: Long, onEvent: (SensorEvent) -> Boolean): Boolean {
        val sm = c.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return false
        val s = sm.getDefaultSensor(type) ?: return false
        val latch = CountDownLatch(1)
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) { if (onEvent(e)) latch.countDown() }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }
        return try {
            sm.registerListener(l, s, rateUs)
            latch.await(wait, TimeUnit.MILLISECONDS)
        } finally { sm.unregisterListener(l) }
    }

    private fun readLight(c: Context): Float? = runCatching {
        var v: Float? = null
        sensor(c, Sensor.TYPE_LIGHT, SensorManager.SENSOR_DELAY_NORMAL, 800) { e -> v = e.values[0]; true }
        v
    }.getOrNull()

    private fun readMotion(c: Context): Boolean? = runCatching {
        val mags = ArrayList<Double>()
        sensor(c, Sensor.TYPE_ACCELEROMETER, SensorManager.SENSOR_DELAY_GAME, 900) { e ->
            mags.add(sqrt((e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2]).toDouble()))
            mags.size >= 40
        }
        if (mags.size < 5) null else {
            val mean = mags.average()
            sqrt(mags.sumOf { (it - mean) * (it - mean) } / mags.size) > 0.6
        }
    }.getOrNull()

    /** Loudness only: roughly one second of samples reduced to a word and thrown away. */
    private fun readSoundLevel(c: Context): String? = runCatching {
        if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return null
        val size = maxOf(AudioRecord.getMinBufferSize(16_000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), 8_000)
        val rec = AudioRecord(MediaRecorder.AudioSource.MIC, 16_000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return null }
        val buf = ShortArray(8_000)
        try {
            rec.startRecording()
            val n = rec.read(buf, 0, buf.size)
            if (n <= 0) null else sqrt(buf.take(n).sumOf { it.toDouble() * it } / n).let { rms ->
                // Android feeds pure silence to a background microphone; a real room never measures exactly zero, so that is "no reading", not "quiet".
                if (rms < 1.0) null else levelWord(rms)
            }
        } finally { runCatching { rec.stop() }; rec.release() }
    }.getOrNull()

    fun levelWord(rms: Double): String = when { rms < 300 -> "quiet"; rms < 2500 -> "normal"; else -> "loud" }

    /** The cached reading for prompts; never reads sensors itself and ignores anything over 40 minutes old. */
    fun block(c: Context, hour: Int, now: Long = System.currentTimeMillis()): String =
        last(c)?.takeIf { now - it.at < 40 * 60_000L }?.let { describe(it, hour) }.orEmpty()
}

/** What is happening in the world, fetched a few times a day so Orion lives in the same day Kingi does. */
internal object OrionWorldPulse {
    private const val EVERY_MS = 6 * 3_600_000L
    private fun prefs(c: Context) = c.getSharedPreferences("orion_world_pulse", Context.MODE_PRIVATE)

    /** Pure: headline lines out of LiveNews.rss text ("1. Title - Source (time)"). */
    fun headlines(text: String?, max: Int = 5): List<String> =
        text.orEmpty().lineSequence().map { it.trim() }
            .filter { Regex("^\\d+\\.\\s+").containsMatchIn(it) }
            .map { it.replace(Regex("^\\d+\\.\\s+"), "").take(140) }.take(max).toList()

    /** Pure: "M5.1 - place (3h ago)" lines from a USGS geojson summary feed, strongest first. */
    fun quakes(json: String?, now: Long, max: Int = 2): List<String> = runCatching {
        val features = org.json.JSONObject(json.orEmpty()).optJSONArray("features") ?: return@runCatching emptyList<String>()
        (0 until features.length()).mapNotNull { i ->
            val p = features.optJSONObject(i)?.optJSONObject("properties") ?: return@mapNotNull null
            val mag = p.optDouble("mag", Double.NaN)
            val place = p.optString("place", "").trim()
            val t = p.optLong("time", 0L)
            if (mag.isNaN() || place.isEmpty() || t <= 0L) null else Triple(mag, place, t)
        }.sortedByDescending { it.first }.take(max).map { (mag, place, t) ->
            val h = ((now - t) / 3_600_000L).coerceAtLeast(0L)
            "Earthquake M" + String.format(java.util.Locale.US, "%.1f", mag) + " - " + place.take(80) + " (" + (if (h < 1) "just now" else "${h}h ago") + ")"
        }
    }.getOrDefault(emptyList())

    private fun fetchQuakes(now: Long): List<String> = runCatching {
        val conn = (java.net.URL("https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/4.5_day.geojson").openConnection() as java.net.HttpURLConnection).apply {
            connectTimeout = 10_000; readTimeout = 10_000
        }
        val text = try {
            if (conn.responseCode !in 200..299) "" else conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText().take(400_000) }
        } finally { conn.disconnect() }
        quakes(text, now)
    }.getOrDefault(emptyList())

    fun refresh(c: Context, now: Long = System.currentTimeMillis()): Boolean {
        if (now - prefs(c).getLong("at", 0L) < EVERY_MS) return false
        val lines = headlines(runCatching { LiveNews.rss("world news") }.getOrNull()) + fetchQuakes(now)
        if (lines.isEmpty()) return false
        prefs(c).edit().putLong("at", now).putString("lines", lines.joinToString("\n")).apply()
        return true
    }

    fun top(c: Context): String? = prefs(c).getString("lines", null)?.lineSequence()?.firstOrNull { it.isNotBlank() }

    fun block(c: Context, now: Long = System.currentTimeMillis()): String {
        val p = prefs(c)
        val at = p.getLong("at", 0L)
        val lines = p.getString("lines", null) ?: return ""
        if (now - at > 36 * 3_600_000L) return ""
        val t = java.text.SimpleDateFormat("EEE HH:mm", java.util.Locale.US).format(java.util.Date(at))
        return "WORLD TODAY (news as of $t, use it only when it matters to him):\n" + lines.lineSequence().take(4).joinToString("\n") { "- $it" }
    }
}

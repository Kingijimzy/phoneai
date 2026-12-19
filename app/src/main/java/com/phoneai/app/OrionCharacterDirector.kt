package com.phoneai.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Orion's model directs her body. The words get an instant reaction from OrionCharacterMind; this asks the model that
 * is already connected for a short performance (a mood and two to four motions) that fits what was actually said, and
 * plays it as soon as it arrives. At most one request at a time, one every 25 seconds, and none for short replies.
 */
internal object OrionCharacterDirector {
    private val busy = AtomicBoolean(false)
    @Volatile private var lastAt = 0L
    private val main by lazy { Handler(Looper.getMainLooper()) }

    val MOTIONS = setOf("openPalm", "present", "pointUp", "toChest", "headTilt", "leanIn", "smileGlance", "sigh", "waveSmall", "wave", "laugh", "celebrate", "dance", "shy", "shrug", "nod", "shake", "bow", "surprised", "sad", "think", "hair", "glance", "sway", "cheer", "worry")
    val MOODS = setOf("neutral", "happy", "joyful", "sad", "angry", "surprised", "relaxed", "calm", "focused", "shy")

    const val SYSTEM = "You direct the body language of a living companion character while she says what is written below. " +
        "Reply with ONE JSON object and nothing else: {\"mood\":\"<neutral|happy|joyful|sad|angry|surprised|relaxed|calm|focused|shy>\"," +
        "\"steps\":[{\"play\":\"<wave|laugh|celebrate|dance|shy|shrug|nod|shake|bow|surprised|sad|think|hair|glance|sway|cheer|worry|openPalm|present|pointUp|toChest|headTilt|leanIn|smileGlance|sigh|waveSmall>\",\"seconds\":2}]}. " +
        "Give 2 to 4 steps that follow the feeling of the text in order, like a real person would move; use quiet motions (nod, glance, sway, think) most of the time " +
        "and big ones (dance, celebrate, laugh) only when the text really is joyful. seconds is 1 to 5."

    /** Pure: the model's reply as a performance {mood, steps:[{play,seconds,after}]} or null when nothing usable came back. */
    fun parse(reply: String): JSONObject? {
        val a = reply.indexOf('{'); val b = reply.lastIndexOf('}')
        if (a < 0 || b <= a) return null
        val o = runCatching { JSONObject(reply.substring(a, b + 1)) }.getOrNull() ?: return null
        val mood = o.optString("mood", "neutral").lowercase().takeIf { it in MOODS } ?: "neutral"
        val src = o.optJSONArray("steps") ?: return null
        val steps = JSONArray()
        for (i in 0 until minOf(src.length(), 4)) {
            val s = src.optJSONObject(i) ?: continue
            val m = MOTIONS.firstOrNull { it.equals(s.optString("play"), ignoreCase = true) } ?: continue
            val sec = s.optDouble("seconds", 2.0).coerceIn(1.0, 5.0)
            steps.put(JSONObject().put("play", m).put("seconds", sec).put("after", sec))
        }
        if (steps.length() == 0) return null
        return JSONObject().put("mood", mood).put("steps", steps)
    }

    @Volatile private var failures = 0

    fun maybeDirect(c: Context, text: String) {
        if (text.length < 50 || !OrionAppearance.character || !OrionCharacterBus.attached) return
        val now = System.currentTimeMillis()
        if (now - lastAt < 25_000L + failures.coerceAtMost(5) * 30_000L) return
        if (!busy.compareAndSet(false, true)) return
        lastAt = now
        val app = c.applicationContext
        Thread {
            try {
                val messages = JSONArray()
                    .put(JSONObject().put("role", "system").put("content", SYSTEM))
                    .put(JSONObject().put("role", "user").put("content", text.take(700)))
                val plan = parse(Nim(app).chat(messages, false, 220, 0.6))
                failures = if (plan == null) failures + 1 else 0
                if (plan != null) main.post {
                    OrionCharacterBus.mood(plan.getString("mood"), 9000)
                    OrionCharacterBus.perform(app, plan.getJSONArray("steps"))
                }
            } catch (_: Throwable) { failures++
            } finally { busy.set(false) }
        }.apply { isDaemon = true; name = "orion-character-director" }.start()
    }
}

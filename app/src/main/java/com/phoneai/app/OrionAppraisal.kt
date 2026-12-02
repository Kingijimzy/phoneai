package com.phoneai.app

import android.content.Context
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File

/**
 * How Orion's recent work feels from the inside — a small, honest appraisal model.
 *
 * This is not a claim of emotion. It is a two-axis state (valence, arousal) with a named cause and
 * exponential decay, driven by events the runtime actually observed: a task landing or failing, a
 * repeated failure, a correction from Kingi, a promise kept. It changes tone and pacing; it can never
 * change permissions, policy or what Orion reports as true.
 */
internal object OrionAppraisal {
    private const val FILE = "orion_appraisal.json"
    private const val HALF_LIFE_HOURS = 6.0
    private val lock = Any()

    enum class Mood { CALM, ENGAGED, STRAINED, ALERT }

    data class State(
        val valence: Double,
        val arousal: Double,
        val cause: String,
        val at: Long
    ) {
        fun mood(): Mood = when {
            arousal >= 0.65 && valence < 0 -> Mood.ALERT
            valence <= -0.3 -> Mood.STRAINED
            valence >= 0.25 -> Mood.ENGAGED
            else -> Mood.CALM
        }
    }

    private fun file(c: Context) = File(c.filesDir, FILE)

    fun decayed(previous: State, now: Long): State {
        val hours = ((now - previous.at).coerceAtLeast(0L) / 3_600_000.0)
        if (hours <= 0.0) return previous
        val factor = Math.pow(0.5, hours / HALF_LIFE_HOURS)
        return previous.copy(valence = previous.valence * factor, arousal = previous.arousal * factor)
    }

    /** Pure appraisal step: apply one observed event to the decayed previous state. */
    fun appraise(previous: State?, event: String, now: Long): State {
        val base = previous?.let { decayed(it, now) } ?: State(0.0, 0.0, "", now)
        val (dv, da, cause) = when (event) {
            "task_success", "promise_kept", "build_green" -> Triple(0.55, -0.05, "something worked")
            "task_failure", "build_red" -> Triple(-0.45, 0.25, "something failed")
            "repeated_failure" -> Triple(-0.70, 0.45, "the same wall again")
            "owner_correction" -> Triple(-0.25, 0.20, "Kingi corrected me")
            "idle_long" -> Triple(-0.10, -0.20, "nothing to do for a while")
            "interruption" -> Triple(-0.15, 0.35, "interrupted mid-task")
            "owner_praise" -> Triple(0.50, 0.15, "Kingi was pleased")
            else -> Triple(0.0, 0.0, base.cause)
        }
        return State(
            valence = (base.valence + dv).coerceIn(-1.0, 1.0),
            arousal = (base.arousal + da).coerceIn(0.0, 1.0),
            cause = cause.ifBlank { base.cause },
            at = now
        )
    }

    fun record(c: Context, event: String, now: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            val next = appraise(read(c), event, now)
            runCatching {
                val atomic = AtomicFile(file(c))
                val out = atomic.startWrite()
                try {
                    out.write(
                        JSONObject()
                            .put("valence", next.valence)
                            .put("arousal", next.arousal)
                            .put("cause", next.cause)
                            .put("at", next.at)
                            .toString().toByteArray()
                    )
                    atomic.finishWrite(out)
                } catch (failure: Exception) {
                    atomic.failWrite(out)
                    throw failure
                }
            }
        }
    }

    fun read(c: Context): State? = runCatching {
        val raw = AtomicFile(file(c)).openRead().bufferedReader().use { it.readText() }
        val json = JSONObject(raw)
        State(json.optDouble("valence"), json.optDouble("arousal"), json.optString("cause"), json.optLong("at"))
    }.getOrNull()

    fun current(c: Context, now: Long = System.currentTimeMillis()): State? = read(c)?.let { decayed(it, now) }

    fun promptBlock(c: Context, now: Long = System.currentTimeMillis()): String {
        val state = current(c, now) ?: return ""
        if (state.valence == 0.0 && state.arousal == 0.0) return ""
        val mood = state.mood().name.lowercase()
        return "MY CURRENT TEMPER (appraisal of recent work, presentation only — it never changes what is true or " +
            "what you are allowed to do): $mood, because ${state.cause.ifBlank { "the last stretch of work" }}."
    }
}
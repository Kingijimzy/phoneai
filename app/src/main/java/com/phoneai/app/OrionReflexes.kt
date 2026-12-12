package com.phoneai.app

/**
 * Requests so plain that no model is needed: matched exactly, run directly, answered from the real result.
 * Instant, offline-safe and impossible to hallucinate. Anything with extra words falls through to the model.
 */
internal object OrionReflexes {
    data class Reflex(val tool: String, val args: org.json.JSONObject, val label: String)

    private val open = Regex("^(?:please )?(?:open|launch|start) (?:the )?(?:app )?([a-z0-9][a-z0-9 .+&'-]{1,28})$")
    private val torch = Regex("^(?:please )?(?:turn |switch )?(?:the )?(?:flashlight|torch)(?: (on|off))$|^(?:please )?(?:turn |switch )(on|off) (?:the )?(?:flashlight|torch)$")
    private val battery = Regex("^(?:what(?:'s| is) (?:my |the )?)?(?:battery(?: level| status| percentage| percent)?|how much battery(?: do i have| is left| left)?)\\??$")
    private val clock = Regex("^(?:what(?:'s| is) the time|what time is it(?: now)?|time(?: now)?|what(?:'s| is) today(?:'s)? date|what day is it)\\??$")
    private val chained = Regex("\\b(and|then|after|before|to|for|so|because|that|which|if|when)\\b")

    private fun clean(text: String) = text.trim().lowercase().replace(Regex("[.!]+$"), "").replace(Regex("\\s+"), " ")

    fun match(text: String): Reflex? {
        val t = clean(text)
        if (t.length > 40 || t.isEmpty()) return null
        open.matchEntire(t)?.let { m ->
            val name = m.groupValues[1].trim()
            if (chained.containsMatchIn(name) || name.split(' ').size > 3) return null
            return Reflex("open_app", org.json.JSONObject().put("name", name), "Opened $name.")
        }
        torch.matchEntire(t)?.let { m ->
            val on = (m.groupValues[1].ifBlank { m.groupValues[2] }) == "on"
            return Reflex("flashlight", org.json.JSONObject().put("on", on), if (on) "Flashlight on." else "Flashlight off.")
        }
        if (battery.matches(t)) return Reflex("battery", org.json.JSONObject(), "")
        if (clock.matches(t)) return Reflex("", org.json.JSONObject(), "")
        return null
    }

    /** What to say after the tool ran; clock questions are answered here without any tool. */
    fun reply(r: Reflex, toolOutput: String, now: java.util.Date = java.util.Date()): String = when {
        r.tool == "" -> java.text.SimpleDateFormat("EEEE d MMMM, HH:mm", java.util.Locale.ENGLISH).format(now) + "."
        r.tool == "battery" -> toolOutput.lineSequence().firstOrNull { it.isNotBlank() }?.take(160) ?: "Battery status unavailable."
        r.tool == "open_app" -> when {
            toolOutput.startsWith("opened ") -> "Opened " + toolOutput.removePrefix("opened ").substringBefore(";").trim() + "."
            else -> toolOutput.lineSequence().firstOrNull { it.isNotBlank() }?.take(200) ?: r.label
        }
        else -> r.label
    }
}

/** When Orion may speak first or take over the screen: one place, plain rules, no model. */
internal object OrionInterruptPolicy {
    /** Null when it may interrupt, otherwise the reason it should wait. */
    fun hold(urgent: Boolean, hour: Int, dnd: Boolean, situation: String, minutesSinceOwnerActive: Double): String? = when {
        urgent -> null
        dnd -> "do not disturb is on"
        hour in 0..5 -> "it is the middle of the night"
        situation.contains("asleep") || situation.contains("do not make sound") -> "he seems to be asleep or the phone is away"
        minutesSinceOwnerActive < 3.0 -> "he is using the phone right now"
        else -> null
    }
}

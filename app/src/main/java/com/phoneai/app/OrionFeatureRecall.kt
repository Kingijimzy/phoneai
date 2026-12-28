package com.phoneai.app

/**
 * He should not need Kingi to remember his own abilities. This reads the request in code (no model call) and names the abilities that
 * fit it, so "use your workers", "check your history", "keep a belief" are reflexes he is handed at the start, not things he must recall.
 * Facts about what he can do, never an order: he still decides.
 */
internal object OrionFeatureRecall {
    private val parts = Regex("""(?i)\b(and then|also|as well as|plus|after that|then)\b|(^|\n)\s*(\d+[.)]|[-*•])\s""")
    private val heavy = Regex("""(?i)\b(build|port|compile|install|download|train|scrape|research|compare|benchmark|audit|test(s|ing)?|optimi[sz]e|generate|render|deploy)\b""")
    private val past = Regex("""(?i)\b(last time|before|earlier|again|remember|yesterday|previous(ly)?|we (did|made|built|talked)|you (did|made|built|said))\b""")
    private val learn = Regex("""(?i)\b(i (prefer|like|hate|always|never|want you to)|from now on|stop doing|don't do that|dont do that)\b""")

    /** Pure: one short block, empty when nothing fits. */
    fun hintFor(request: String): String {
        val r = request.trim()
        if (r.length < 12) return ""
        val tips = mutableListOf<String>()
        val manyParts = parts.findAll(r).count() >= 2 || (r.length > 220 && heavy.containsMatchIn(r))
        if (manyParts && heavy.containsMatchIn(r)) tips += "this has independent parts: hand the long or parallel ones to spawn_worker and keep the thread yourself, then read them with worker_result"
        if (past.containsMatchIn(r)) tips += "he is pointing at the past: call history / chat_read / discussion_search before answering, do not guess"
        if (learn.containsMatchIn(r)) tips += "this is a standing preference: record it with belief so it holds in every chat"
        val shift = OrionIntentShift.hint(r)
        if (tips.isEmpty()) return shift
        return (if (shift.isNotBlank()) shift + "\n" else "") + "ABILITIES THAT FIT THIS: " + tips.joinToString("; ") + "."
    }
}

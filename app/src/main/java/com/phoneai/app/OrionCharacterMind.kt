package com.phoneai.app

/**
 * Reads what Orion is saying and decides how she feels, so her reaction comes from the words and not from a script.
 * Laughter, pride, worry, surprise, thanks, a greeting, a question: each is judged from the text, with strength from
 * punctuation. It is a quick read, not a replacement for Orion choosing on purpose with the `character` tool, which always wins.
 */
internal object OrionCharacterMind {
    data class Feel(val mood: String, val motion: String?, val seconds: Float, val strength: Float)

    private val laugh = Regex("""(?i)\b(ha(ha)+|he(he)+|lol|lmao|rofl)\b|😂|🤣|😆|\bfunny\b|\bhilarious\b""")
    private val win = Regex("""(?i)\b(done|finished|works now|working now|passed|fixed|built|shipped|ready|success(ful)?|nailed it|perfect|complete(d)?)\b|✅|🎉|🚀""")
    private val trouble = Regex("""(?i)\b(failed|failure|error|broke|broken|crash(ed)?|stuck|blocked|can't|cannot|couldn't|unable|problem|denied|timed out)\b""")
    private val hello = Regex("""(?i)^\s*(hello|hi|hey|good (morning|afternoon|evening)|welcome back|yo)\b""")
    private val thanks = Regex("""(?i)\b(thank(s| you)|appreciate|grateful)\b""")
    private val unsure = Regex("""(?i)\b(hmm+|let me think|maybe|perhaps|not sure|i wonder|might be|could be)\b""")
    private val surprise = Regex("""(?i)\b(wow|whoa|unexpected(ly)?|surprising(ly)?|didn't expect|no way)\b|\?!|!\?""")
    private val sadWords = Regex("""(?i)\b(sad|unfortunately|miss(ed)? you|lost|gone|sorry to hear)\b""")

    private val angry = Regex("""(?i)\b(angry|furious|annoyed|annoying|pissed|hate|unacceptable|ridiculous|fed up|frustrat\w*)\b""")

    fun read(text: String): Feel {
        val t = text.trim()
        if (t.isEmpty()) return Feel("neutral", null, 0f, 0f)
        val bangs = t.count { it == '!' }.coerceAtMost(4)
        val strength = (0.45f + bangs * 0.15f).coerceAtMost(1f)
        return when {
            laugh.containsMatchIn(t) -> Feel("joyful", "laugh", 2.6f, strength)
            surprise.containsMatchIn(t) -> Feel("surprised", "surprised", 1.6f, strength)
            hello.containsMatchIn(t) -> Feel("happy", "wave", 2.6f, 0.6f)
            thanks.containsMatchIn(t) -> Feel("shy", "bow", 2.4f, 0.5f)
            win.containsMatchIn(t) && !trouble.containsMatchIn(t) -> Feel(if (bangs >= 2) "joyful" else "happy", if (bangs >= 2) "celebrate" else "nod", if (bangs >= 2) 3.2f else 1.4f, strength)
            angry.containsMatchIn(t) -> Feel("angry", "shrug", 1.8f, 0.6f)
            trouble.containsMatchIn(t) -> Feel("focused", "shrug", 1.6f, 0.5f)
            sadWords.containsMatchIn(t) -> Feel("sad", "sad", 3f, 0.6f)
            unsure.containsMatchIn(t) -> Feel("calm", "think", 3f, 0.4f)
            t.trimEnd().endsWith("?") -> Feel("calm", "listen", 2.4f, 0.4f)
            bangs >= 2 -> Feel("happy", "cheer", 2.4f, strength)
            else -> Feel("neutral", null, 0f, 0.2f)
        }
    }
}

/** What she draws on the screen: Orion describes shapes in screen fractions, this turns them into pen strokes. */
internal object OrionSketch {
    data class Stroke(val points: List<Pair<Float, Float>>, val color: Long, val widthDp: Float)
    data class Label(val x: Float, val y: Float, val text: String, val color: Long)

    private val state = androidx.compose.runtime.mutableStateOf(Result(emptyList(), emptyList(), 0L, 0L))
    data class Result(val strokes: List<Stroke>, val labels: List<Label>, val startedAt: Long, val holdMs: Long)
    val current: Result get() = state.value

    fun clear() { state.value = Result(emptyList(), emptyList(), 0L, 0L); runCatching { OrionSystemOverlay.sketchChanged() } }

    private fun f(v: Double) = v.toFloat().coerceIn(0f, 1f)
    private fun color(s: String, fallback: Long): Long =
        runCatching { (java.lang.Long.parseLong(s.removePrefix("#"), 16) or (if (s.removePrefix("#").length <= 6) 0xFF000000 else 0L)) }.getOrDefault(fallback)

    fun circle(cx: Float, cy: Float, r: Float, aspect: Float = 1f): List<Pair<Float, Float>> =
        (0..48).map { val a = it / 48.0 * 2 * Math.PI; (cx + (Math.cos(a) * r).toFloat()) to (cy + (Math.sin(a) * r * aspect).toFloat()) }

    fun arrow(x1: Float, y1: Float, x2: Float, y2: Float): List<Pair<Float, Float>> {
        val a = Math.atan2((y2 - y1).toDouble(), (x2 - x1).toDouble()); val h = 0.035
        fun tip(d: Double) = (x2 - (Math.cos(a + d) * h).toFloat()) to (y2 - (Math.sin(a + d) * h).toFloat())
        return listOf(x1 to y1, x2 to y2, tip(0.5), x2 to y2, tip(-0.5))
    }

    /** Parses items; returns an error text or null. At most 40 items so a single call cannot flood the screen. */
    fun draw(items: org.json.JSONArray, holdMs: Long, now: Long = System.currentTimeMillis()): String? {
        if (items.length() == 0 || items.length() > 40) return "items must hold 1 to 40 shapes"
        val strokes = ArrayList<Stroke>(); val labels = ArrayList<Label>()
        for (i in 0 until items.length()) {
            val o = items.optJSONObject(i) ?: return "item $i is not an object"
            val col = color(o.optString("color", "#FFE6B800"), 0xFFFFD84D)
            val w = o.optDouble("width", 4.0).toFloat().coerceIn(1f, 14f)
            when (o.optString("type")) {
                "line" -> strokes += Stroke(listOf(f(o.optDouble("x1")) to f(o.optDouble("y1")), f(o.optDouble("x2")) to f(o.optDouble("y2"))), col, w)
                "arrow" -> strokes += Stroke(arrow(f(o.optDouble("x1")), f(o.optDouble("y1")), f(o.optDouble("x2")), f(o.optDouble("y2"))), col, w)
                "circle" -> strokes += Stroke(circle(f(o.optDouble("x")), f(o.optDouble("y")), o.optDouble("r", 0.08).toFloat().coerceIn(0.01f, 0.5f), 0.46f), col, w)
                "rect" -> { val x = f(o.optDouble("x")); val y = f(o.optDouble("y")); val rw = o.optDouble("w", 0.2).toFloat(); val rh = o.optDouble("h", 0.1).toFloat()
                    strokes += Stroke(listOf(x to y, (x + rw).coerceAtMost(1f) to y, (x + rw).coerceAtMost(1f) to (y + rh).coerceAtMost(1f), x to (y + rh).coerceAtMost(1f), x to y), col, w) }
                "underline" -> { val y = f(o.optDouble("y")); strokes += Stroke(listOf(f(o.optDouble("x1")) to y, f(o.optDouble("x2")) to (y + 0.004f)), col, w) }
                "stroke" -> { val a = o.optJSONArray("points") ?: return "stroke $i needs points [[x,y],...]"
                    if (a.length() < 2 || a.length() > 400) return "stroke $i needs 2 to 400 points"
                    strokes += Stroke((0 until a.length()).map { val p = a.optJSONArray(it); f(p?.optDouble(0) ?: 0.0) to f(p?.optDouble(1) ?: 0.0) }, col, w) }
                "label" -> labels += Label(f(o.optDouble("x")), f(o.optDouble("y")), o.optString("text").take(60), col)
                else -> return "item $i has an unknown type; use line, arrow, circle, rect, underline, stroke or label"
            }
        }
        state.value = Result(strokes, labels, now, holdMs.coerceIn(2000L, 60_000L))
        runCatching { OrionSystemOverlay.sketchChanged() }
        return null
    }

    /** Where she should look first: the start of the first stroke or label. */
    fun firstPoint(): Pair<Float, Float>? = current.strokes.firstOrNull()?.points?.firstOrNull() ?: current.labels.firstOrNull()?.let { it.x to it.y }

    /** 0..1 reveal over the first 1.2 seconds per stroke, in order; after the hold it fades. */
    fun reveal(r: Result, index: Int, now: Long): Float {
        val per = 900L
        val t = now - r.startedAt - index * (per * 6 / 10)
        return (t.toFloat() / per).coerceIn(0f, 1f)
    }
    fun alpha(r: Result, now: Long): Float {
        val total = r.strokes.size * 540L + 900L
        val end = r.startedAt + total + r.holdMs
        return if (now < end) 1f else (1f - (now - end) / 700f).coerceIn(0f, 1f)
    }
    fun active(now: Long): Boolean { val r = current; return r.startedAt > 0 && alpha(r, now) > 0f }
}

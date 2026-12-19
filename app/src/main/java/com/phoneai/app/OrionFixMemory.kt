package com.phoneai.app

import android.content.Context

/**
 * Learning from outcomes. A failure note only says what broke; this remembers what fixed it. When a tool fails
 * and a different step succeeds within the next few calls, the pair (error -> fix) is stored. The next time the
 * same error appears, the fix is handed back in the result, so he does not rediscover it or repeat the mistake.
 */
internal object OrionFixMemory {
    private const val PREFS = "orion_fixes"
    private const val MAX_FIXES = 80
    private const val WINDOW = 4

    interface Store { fun get(key: String): String?; fun put(key: String, value: String); fun size(): Int; fun dropOldest(); fun lessons(n: Int): List<String> }

    class MemoryStore : Store {
        val map = LinkedHashMap<String, String>()
        override fun get(key: String) = map[key]
        override fun put(key: String, value: String) { map.remove(key); map[key] = value }
        override fun size() = map.size
        override fun dropOldest() { map.keys.firstOrNull()?.let { map.remove(it) } }
        override fun lessons(n: Int) = map.filterKeys { it.startsWith("L:") }.values.toList().takeLast(n)
    }

    private class PrefsStore(c: Context) : Store {
        private val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        override fun get(key: String) = p.getString(key, null)
        override fun put(key: String, value: String) { p.edit().putString(key, System.currentTimeMillis().toString() + "|" + value).apply() }
        override fun size() = p.all.size
        override fun lessons(n: Int): List<String> = p.all.filterKeys { it.startsWith("L:") }.values.mapNotNull { it as? String }
            .sortedBy { it.substringBefore('|').toLongOrNull() ?: 0L }.takeLast(n).map { it.substringAfter('|') }
        override fun dropOldest() {
            p.all.minByOrNull { (it.value as? String)?.substringBefore('|')?.toLongOrNull() ?: 0L }?.key?.let { p.edit().remove(it).apply() }
        }
    }

    /** Pure: the same error with different numbers, paths-free spacing and case maps to the same key. */
    fun signature(tool: String, errorLine: String): String =
        tool + ":" + errorLine.lowercase().filter { it.isLetter() }.take(60).hashCode()

    class Tracker(private val store: Store) {
        private var failedSig: String? = null
        private var failedTool: String? = null
        private var failedLine: String = ""
        private var since = 0

        fun lessons(n: Int): List<String> = store.lessons(n)

        /** Returns a hint to append to a failed result when a stored fix matches; stores a new fix when a step recovers. */
        fun step(tool: String, argsSummary: String, failed: Boolean, errorLine: String): String {
            if (failed) {
                val sig = signature(tool, errorLine)
                failedSig = sig; failedTool = tool; failedLine = errorLine; since = 0
                val known = store.get(sig)?.substringAfter('|')
                return if (known.isNullOrBlank()) "" else "\n[FIX MEMORY] this same error was fixed before by: $known. Try that first."
            }
            val sig = failedSig ?: return ""
            since++
            if (since > WINDOW) { failedSig = null; return "" }
            if (tool == failedTool) return ""   // the same tool working again is not a different fix
            while (store.size() >= MAX_FIXES - 1) store.dropOldest()
            store.put(sig, tool + " " + argsSummary.take(120))
            store.put("L:" + sig, "$failedTool failed (${failedLine.take(80)}) → $tool ${argsSummary.take(100)} worked")
            failedSig = null
            return ""
        }
    }

    @Volatile private var live: Tracker? = null

    /** Prompt text: the routes that fixed his recent failures, so the working method is the first one he tries. */
    fun recentBlock(c: Context, n: Int = 8): String {
        val t = live ?: synchronized(this) { live ?: Tracker(PrefsStore(c)).also { live = it } }
        val items = t.lessons(n)
        return if (items.isEmpty()) "" else "WHAT WORKED BEFORE (start with these routes, do not rediscover them):\n" + items.joinToString("\n") { "- $it" }
    }

    /** Called after every tool result. Returns text to append (empty when nothing is known). */
    fun observe(c: Context, tool: String, args: String, failed: Boolean, errorLine: String): String {
        val t = live ?: synchronized(this) { live ?: Tracker(PrefsStore(c)).also { live = it } }
        return t.step(tool, args, failed, errorLine)
    }
}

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

    interface Store { fun get(key: String): String?; fun put(key: String, value: String); fun size(): Int; fun dropOldest() }

    class MemoryStore : Store {
        val map = LinkedHashMap<String, String>()
        override fun get(key: String) = map[key]
        override fun put(key: String, value: String) { map.remove(key); map[key] = value }
        override fun size() = map.size
        override fun dropOldest() { map.keys.firstOrNull()?.let { map.remove(it) } }
    }

    private class PrefsStore(c: Context) : Store {
        private val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        override fun get(key: String) = p.getString(key, null)
        override fun put(key: String, value: String) { p.edit().putString(key, System.currentTimeMillis().toString() + "|" + value).apply() }
        override fun size() = p.all.size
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
        private var since = 0
        // A fix is only worth offering while it is still close to the failure it answered. Without this, a step
        // that merely happened to succeed once gets credited forever, and an unrelated later success is handed
        // back as "this fixed it" for an error it never touched.
        private var clock = 0
        private val storedAt = HashMap<String, Int>()

        /** Returns a hint to append to a failed result when a stored fix matches; stores a new fix when a step recovers. */
        fun step(tool: String, argsSummary: String, failed: Boolean, errorLine: String): String {
            clock++
            if (failed) {
                val sig = signature(tool, errorLine)
                failedSig = sig; failedTool = tool; since = 0
                val known = store.get(sig)?.substringAfter('|')
                val fixedAt = storedAt[sig]
                val stale = fixedAt != null && clock - fixedAt > WINDOW
                return if (known.isNullOrBlank() || stale) "" else "\n[FIX MEMORY] this same error was fixed before by: $known. Try that first."
            }
            val sig = failedSig ?: return ""
            since++
            if (since > WINDOW) { failedSig = null; return "" }
            if (tool == failedTool) return ""   // the same tool working again is not a different fix
            if (store.size() >= MAX_FIXES) store.dropOldest()
            store.put(sig, tool + " " + argsSummary.take(120))
            storedAt[sig] = clock
            // Keep the freshness index from growing without bound over a long conversation: an entry that is far
            // outside the window can never matter again.
            if (storedAt.size > 256) storedAt.entries.removeAll { it.value < clock - WINDOW * 8 }
            failedSig = null
            return ""
        }
    }

    @Volatile private var live: Tracker? = null

    /** Called after every tool result. Returns text to append (empty when nothing is known). */
    fun observe(c: Context, tool: String, args: String, failed: Boolean, errorLine: String): String {
        val t = live ?: synchronized(this) { live ?: Tracker(PrefsStore(c)).also { live = it } }
        return t.step(tool, args, failed, errorLine)
    }
}

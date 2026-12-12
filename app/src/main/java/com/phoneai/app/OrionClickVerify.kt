package com.phoneai.app

/**
 * After a click or tap, did the screen actually change? A tap that lands on nothing still reports success, so
 * Orion used to carry on as if it worked. The check compares a cheap fingerprint of the visible accessibility
 * tree (no OCR) from before and after. It only adds a warning to the result; some clicks legitimately change
 * nothing visible, so it never turns a result into a failure by itself.
 */
internal object OrionClickVerify {
    private val watched = setOf("click", "click_text", "tap")
    const val SETTLE_MS = 650L

    fun watches(tool: String): Boolean = tool in watched

    fun fingerprint(parts: List<String>): String = Integer.toHexString(parts.joinToString("\u0001").hashCode())

    /** Pure: the warning to append, or null when the screen changed, the action failed, or a reading is missing. */
    fun hint(tool: String, result: String, before: String?, after: String?): String? {
        if (!watches(tool) || before == null || after == null) return null
        if (result.trimStart().startsWith("error", ignoreCase = true)) return null
        if (before != after) return null
        return "[screen unchanged after $tool] nothing visible moved or changed, so the tap may have missed or the app ignored it. " +
            "Read the screen before assuming it worked; if it is a toggle that was already in that state, carry on."
    }
}

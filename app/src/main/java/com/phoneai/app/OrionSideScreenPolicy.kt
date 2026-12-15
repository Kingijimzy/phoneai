package com.phoneai.app

/** Pure rules for the hidden second display ("side screen"): validation and argument parsing, no Android calls. */
internal object OrionSideScreenPolicy {
    const val WIDTH = 540
    const val HEIGHT = 1200
    const val DPI = 270
    const val IDLE_STOP_MS = 10 * 60_000L
    const val MAX_TEXT = 200

    private val PACKAGE = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")
    private val COMPONENT = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+/[A-Za-z0-9_.$]+$")

    fun validPackage(p: String): Boolean = p.length <= 200 && PACKAGE.matches(p)

    /** The launcher component out of `cmd package resolve-activity --brief` output (last "pkg/Activity" line). */
    fun parseComponent(output: String, pkg: String): String? =
        output.lineSequence().map { it.trim() }.lastOrNull { it.startsWith("$pkg/") && COMPONENT.matches(it) }

    /** Exactly `n` integers separated by spaces or commas, else null. */
    fun ints(arg: String, n: Int): List<Int>? {
        val parts = arg.trim().split(Regex("[\\s,]+")).filter { it.isNotEmpty() }
        if (parts.size != n) return null
        return parts.map { it.toIntOrNull() ?: return null }
    }

    fun point(x: Int, y: Int): Boolean = x in 0 until WIDTH && y in 0 until HEIGHT

    /** The argument for `input text`: printable ASCII only (spaces become %s); null when unusable. */
    fun inputText(text: String): String? {
        val t = text.take(MAX_TEXT)
        if (t.isEmpty() || t.any { it.code !in 32..126 }) return null
        return t.replace("%", "%25").replace(" ", "%s")
    }

    private val KEYS = mapOf(
        "back" to "KEYCODE_BACK", "home" to "KEYCODE_HOME", "enter" to "KEYCODE_ENTER", "delete" to "KEYCODE_DEL",
        "tab" to "KEYCODE_TAB", "recents" to "KEYCODE_APP_SWITCH", "up" to "KEYCODE_DPAD_UP", "down" to "KEYCODE_DPAD_DOWN",
        "left" to "KEYCODE_DPAD_LEFT", "right" to "KEYCODE_DPAD_RIGHT", "search" to "KEYCODE_SEARCH"
    )
    fun keyCode(name: String): String? = KEYS[name.trim().lowercase()]

    /** Short operation reference shown to the model when it misuses the tool. */
    const val HELP = "side_screen_start <package>; side_screen_shot (then look {path}); side_screen_tap \"x y\"; " +
        "side_screen_swipe \"x1 y1 x2 y2 [ms]\"; side_screen_text <ascii text>; side_screen_key back|home|enter|delete|tab|recents|up|down|left|right; " +
        "side_screen_stop. Coordinates are in the ${WIDTH}x$HEIGHT side-screen space."
}

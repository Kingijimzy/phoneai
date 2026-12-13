package com.phoneai.app

/** Canonical achromatic Orion visual system. Legacy CYAN remains a silver alias during migration. */
object Theme {
    val BG = 0xFF080808.toInt()
    val PANEL = 0xFF141414.toInt()
    val PANEL2 = 0xFF202020.toInt()
    val PANEL3 = 0xFF292929.toInt()
    val LINE = 0xFF343434.toInt()
    val LINE_STRONG = 0xFF484848.toInt()
    val TEXT = 0xFFF5F5F5.toInt()
    val TEXT_SECONDARY = 0xFFD0D0D0.toInt()
    val MUTED = 0xFF999999.toInt()
    val SILVER = 0xFFBFC5CC.toInt()
    @Deprecated("Use SILVER; kept for existing screens during migration.")
    val CYAN = SILVER
    val VIOLET = 0xFF292D32.toInt()
    val DANGER = 0xFFE98291.toInt()
    val WARN = 0xFFE7BD7B.toInt()
    val OK = SILVER
    val ON_ACCENT = 0xFF080808.toInt()

    const val MOTION_FAST_MS = 140
    const val MOTION_MEDIUM_MS = 220
    const val MOTION_SLOW_MS = 280
    const val MOTION_PRESS_MS = 90
    const val CORNER_SMALL_DP = 10
    const val CORNER_MEDIUM_DP = 14
    const val CORNER_LARGE_DP = 20
}

/**
 * The console transcript's own scale.
 *
 * The chat is drawn as a terminal: monospace lines, a fixed gutter, hairline rules and almost no
 * curvature. That needs a scale of its own rather than the rounded-card numbers the rest of the app
 * uses, because a transcript's alignment carries meaning — characters must line up column to column,
 * or the whole thing reads as a styled list instead of output.
 */
object Console {
    /** One monospace face for everything in the transcript, so line height is predictable. */
    fun mono(): android.graphics.Typeface = android.graphics.Typeface.MONOSPACE

    /** Text sizes. Six steps, not twelve: header, body, and three annotation levels. */
    const val SIZE_HEADER = 16f
    const val SIZE_BODY = 14f
    const val SIZE_META = 11.5f
    const val SIZE_LABEL = 10f

    /** Extra leading for wrapped prose: monospace needs more than a proportional face at the same size. */
    const val LINE_SPACING_MULT = 1.18f
    const val LINE_SPACING_EXTRA = 3f

    /** The left column that carries the speaker mark. Fixed, so every line's text starts at one x. */
    const val GUTTER_DP = 26

    /** Terminal blocks are square. Two pixels is enough to stop a corner looking like a rendering bug. */
    const val CORNER_DP = 2

    /** A hairline rule. One pixel at any density: a "1dp" line is 3px on a 3x screen and reads as a border. */
    const val HAIRLINE_PX = 1

    /**
     * Minimum touch height. 48dp is the documented floor; the old 38dp rows were below it, which is why
     * a tap could land on the gap between two buttons.
     */
    const val TOUCH_MIN_DP = 48

    /** Speaker marks. ASCII-ish on purpose: a terminal prints characters, it does not draw badges. */
    const val MARK_USER = ">"
    const val MARK_TOOL = "\$"
    const val MARK_ERROR = "!"
}
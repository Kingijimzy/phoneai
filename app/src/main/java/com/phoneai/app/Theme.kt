package com.phoneai.app

/** Canonical classic Orion visual system: obsidian graphite, warm ivory text and champagne silver. Legacy CYAN remains an accent alias during migration. */
object Theme {
    val BG = 0xFF070708.toInt()
    val PANEL = 0xFF111113.toInt()
    val PANEL2 = 0xFF1A1B1E.toInt()
    val PANEL3 = 0xFF24262A.toInt()
    val LINE = 0xFF2D2F35.toInt()
    val LINE_STRONG = 0xFF4A4D56.toInt()
    val TEXT = 0xFFF6F3EC.toInt()
    val TEXT_SECONDARY = 0xFFD0CCC3.toInt()
    val MUTED = 0xFF96938C.toInt()
    val SILVER = 0xFFD8C7A4.toInt()
    @Deprecated("Use SILVER; kept for existing screens during migration.")
    val CYAN = SILVER
    val VIOLET = 0xFF2A2C31.toInt()
    val DANGER = 0xFFE68A8A.toInt()
    val WARN = 0xFFE8C27A.toInt()
    val OK = 0xFF9FC9AB.toInt()
    val ON_ACCENT = 0xFF0A0A0B.toInt()

    const val MOTION_FAST_MS = 140
    const val MOTION_MEDIUM_MS = 220
    const val MOTION_SLOW_MS = 280
    const val MOTION_PRESS_MS = 90
    const val CORNER_SMALL_DP = 10
    const val CORNER_MEDIUM_DP = 14
    const val CORNER_LARGE_DP = 20
}

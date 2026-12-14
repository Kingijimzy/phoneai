package com.phoneai.app

import android.content.Context
import androidx.compose.ui.graphics.Color

/**
 * Two complete colour systems for the same interface, plus the switch between them.
 *
 * The app shipped one palette — graphite with a silver accent — and every screen read its colours
 * from `Theme.*` at draw time. That makes a second theme impossible without a switch point. This
 * file is that switch point.
 *
 * Design rules the two surfaces follow, so they stay one product rather than two skins:
 *
 * - **Six surface levels, no more.** Background, panel, raised, well, line, strong line. A UI that
 *   invents a seventh grey for one card is how a "premium" surface starts looking improvised.
 * - **One accent.** Graphite uses silver; Slate uses a cool steel-blue. Never two accents on screen.
 * - **Text is three weights of one tone.** primary, secondary, muted — all derived from the same
 *   hue, differing in luminance, never in saturation.
 * - **Danger, warning, success keep their hue in both themes** and are the only saturated colours
 *   allowed. A fourth saturated colour means a defect.
 *
 * The palette is resolved once per composition and passed down, so a theme change recomposes the
 * whole surface instead of leaving stale colours in a cached draw scope.
 */
internal enum class OrionThemeMode(val id: String, val label: String) {
    /** The original: near-black, silver accent, built for long dark sessions. */
    GRAPHITE("graphite", "Graphite"),

    /** Cooler and softer: deep blue-black, steel accent, lower contrast on the eye at night. */
    SLATE("slate", "Slate");

    companion object {
        fun fromId(id: String?): OrionThemeMode =
            entries.firstOrNull { it.id == id } ?: GRAPHITE
    }
}

/**
 * One resolved palette. Every chat composable reads from here rather than from [Theme] directly,
 * which is what makes the switch work without touching a single call site.
 */
internal data class OrionColors(
    val mode: OrionThemeMode,
    val background: Color,
    val panel: Color,
    val raised: Color,
    val well: Color,
    val border: Color,
    val borderStrong: Color,
    val text: Color,
    val secondaryText: Color,
    val muted: Color,
    val accent: Color,
    val onAccent: Color,
    val danger: Color,
    val warning: Color,
    val success: Color
) {
    /** A faint wash of the accent, for selected rows and active chips. */
    val accentSoft: Color get() = accent.copy(alpha = 0.14f)

    /** The divider used between transcript rows: a hairline that never competes with text. */
    val hairline: Color get() = border.copy(alpha = 0.65f)
}

internal object OrionThemes {

    private val graphite = OrionColors(
        mode = OrionThemeMode.GRAPHITE,
        background = Color(0xFF080808),
        panel = Color(0xFF141414),
        raised = Color(0xFF202020),
        well = Color(0xFF0E0E0F),
        border = Color(0xFF343434),
        borderStrong = Color(0xFF484848),
        text = Color(0xFFF5F5F5),
        secondaryText = Color(0xFFD0D0D0),
        muted = Color(0xFF999999),
        accent = Color(0xFFBFC5CC),
        onAccent = Color(0xFF080808),
        danger = Color(0xFFE98291),
        warning = Color(0xFFE7BD7B),
        success = Color(0xFFBFC5CC)
    )

    private val slate = OrionColors(
        mode = OrionThemeMode.SLATE,
        background = Color(0xFF0B0F13),
        panel = Color(0xFF11171D),
        raised = Color(0xFF182029),
        well = Color(0xFF0D1216),
        border = Color(0xFF25303A),
        borderStrong = Color(0xFF394856),
        text = Color(0xFFEDF2F7),
        secondaryText = Color(0xFFC3CDD7),
        muted = Color(0xFF8C9AA8),
        accent = Color(0xFF8FB3CC),
        onAccent = Color(0xFF0B0F13),
        danger = Color(0xFFE98291),
        warning = Color(0xFFE7BD7B),
        success = Color(0xFF8FB3CC)
    )

    fun of(mode: OrionThemeMode): OrionColors = when (mode) {
        OrionThemeMode.GRAPHITE -> graphite
        OrionThemeMode.SLATE -> slate
    }

    fun all(): List<OrionColors> = listOf(graphite, slate)
}

/**
 * Persists the choice. Small and synchronous on purpose: the palette must be known before the first
 * frame, or the app opens graphite and flips to slate in front of the user.
 */
internal object OrionThemeStore {
    private const val FILE = "orion_theme"
    private const val KEY = "mode"

    fun load(context: Context): OrionThemeMode =
        OrionThemeMode.fromId(
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null)
        )

    fun save(context: Context, mode: OrionThemeMode) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY, mode.id).apply()
    }

    fun next(current: OrionThemeMode): OrionThemeMode {
        val all = OrionThemeMode.entries
        return all[(all.indexOf(current) + 1) % all.size]
    }
}

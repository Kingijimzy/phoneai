package com.phoneai.app

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color

/**
 * Shared graphite/silver palette for the native and Compose surfaces.
 *
 * The properties below are **state-backed**, not constants. Before this, each one was a `val`
 * bound to a `Theme.*` int, which meant the palette was fixed at class-load and no second theme
 * could exist. Now the values read from [colors], which is a Compose state object, so calling
 * [apply] swaps the whole interface's palette and every composable that read these properties
 * recomposes with the new one — without a single call site changing.
 *
 * That matters because there are several hundred `OrionUiPalette.x` references across the app. A
 * theme that requires editing all of them is one that never ships.
 */
internal object OrionUiPalette {

    private val state = mutableStateOf(OrionThemes.of(OrionThemeMode.GRAPHITE))

    /** The live palette. Reading it in composition subscribes the reader to theme changes. */
    val colors: OrionColors get() = state.value

    /** Switch the whole app to [mode]. Safe to call from any thread. */
    fun apply(mode: OrionThemeMode) {
        val next = OrionThemes.of(mode)
        if (state.value.mode != next.mode) state.value = next
    }

    fun currentMode(): OrionThemeMode = state.value.mode

    val background get() = colors.background
    val panel get() = colors.panel
    val raised get() = colors.raised
    val well get() = colors.well
    val border get() = colors.border
    val borderStrong get() = colors.borderStrong
    val text get() = colors.text
    val secondaryText get() = colors.secondaryText
    val muted get() = colors.muted
    val accent get() = colors.accent
    val accentSoft get() = colors.accentSoft
    val hairline get() = colors.hairline
    val onAccent get() = colors.onAccent
    val success get() = colors.success
    val warning get() = colors.warning
    val danger get() = colors.danger
}

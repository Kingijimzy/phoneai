package com.phoneai.app

import android.content.Context
import android.content.res.Configuration

/** Orion's screens sit a size down, fonts included, so more fits without shrinking each one by hand. */
internal object OrionCompact {
    private const val SCALE = .9f

    fun wrap(base: Context): Context = runCatching {
        val config = Configuration(base.resources.configuration)
        config.densityDpi = (config.densityDpi * SCALE).toInt()
        config.fontScale = minOf(config.fontScale, 1f)
        base.createConfigurationContext(config)
    }.getOrDefault(base)
}

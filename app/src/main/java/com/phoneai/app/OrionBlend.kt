package com.phoneai.app

import android.content.Context
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.view.Gravity

/** A section belongs to its page: no box, only a hairline where it ends. */
internal object OrionBlend {
    fun section(c: Context): Drawable = LayerDrawable(arrayOf(GradientDrawable().apply { setColor(Theme.LINE) })).apply {
        setLayerGravity(0, Gravity.BOTTOM or Gravity.FILL_HORIZONTAL)
        setLayerHeight(0, c.resources.displayMetrics.density.toInt().coerceAtLeast(1))
    }
}

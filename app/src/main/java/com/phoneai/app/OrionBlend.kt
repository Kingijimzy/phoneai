package com.phoneai.app

import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity

/** The classic pages in the chat's language: sections end in a hairline, controls are soft pills that ripple. */
internal object OrionBlend {
    private val density get() = Resources.getSystem().displayMetrics.density

    /** A section belongs to its page: no box, only a hairline where it ends. */
    fun section(): Drawable = LayerDrawable(arrayOf(GradientDrawable().apply { setColor(0x22FFFFFF) })).apply {
        setLayerGravity(0, Gravity.BOTTOM or Gravity.FILL_HORIZONTAL)
        setLayerHeight(0, density.toInt().coerceAtLeast(1))
    }

    /** Buttons, chips and fields: a quiet fill, no outline, light under the finger. */
    fun control(): Drawable = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), GradientDrawable().apply {
        setColor(0x14FFFFFF)
        cornerRadius = 22 * density
    }, null)

    /** The body of a pop-up. */
    fun sheet(): Drawable = GradientDrawable().apply {
        setColor(Theme.PANEL)
        cornerRadius = 28 * density
    }
}

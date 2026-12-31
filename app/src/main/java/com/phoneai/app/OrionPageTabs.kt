package com.phoneai.app

import android.app.Activity
import android.app.Application
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.view.MotionEvent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.compose.ui.graphics.toArgb

/**
 * Pages about one thing are one place with tabs: Mind, Tools and Settings. Each tab is still its own screen,
 * so nothing was removed; switching cross-fades and Back goes straight to where you came from.
 */
internal object OrionPageTabs {
    data class Tab(val page: String, val label: String)

    val families: List<List<Tab>> = listOf(
        listOf(Tab("memory", "Memory"), Tab("knowledge", "Knowledge"), Tab("soul", "Soul"), Tab("mind", "Character")),
        listOf(Tab("capabilities", "Tools"), Tab("report", "Health"), Tab("extensions", "Built by Orion")),
        listOf(Tab("settings", "Settings"), Tab("control", "Owner control"))
    )

    fun familyOf(page: String): List<Tab>? = families.firstOrNull { f -> f.any { it.page == page } }

    private const val MARK = "orion-page-tabs"

    fun install(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(a: Activity, state: Bundle?) {}
            override fun onActivityPostCreated(a: Activity, state: Bundle?) { attach(a) }
            override fun onActivityStarted(a: Activity) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivityStopped(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, out: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }

    private fun attach(a: Activity) {
        val here = OrionPages.all.firstOrNull { it.cls == a.javaClass && familyOf(it.id) != null } ?: return
        val content = a.findViewById<ViewGroup>(android.R.id.content) ?: return
        wrap(a, content, here.id)
        // Some screens replace their content when they redraw; put the tabs back when that happens.
        content.viewTreeObserver.addOnGlobalLayoutListener { wrap(a, content, here.id) }
    }

    private fun wrap(a: Activity, content: ViewGroup, current: String) {
        val body = content.getChildAt(0) ?: return
        if (body.tag == MARK) return
        content.removeView(body)
        val column = LinearLayout(a).apply {
            tag = MARK
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Theme.BG)
        }
        column.addView(strip(a, current), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        column.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        content.addView(column, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    private fun strip(a: Activity, current: String): View =
        TabStrip(a, familyOf(current).orEmpty(), current) { go(a, it) }

    /**
     * The labels are painted here at a fixed height. Built from text widgets, the strip showed on the
     * phone as an empty black band with only the underline visible.
     */
    private class TabStrip(context: Context, private val tabs: List<Tab>, private val current: String, private val open: (String) -> Unit) : View(context) {
        private val d = resources.displayMetrics.density
        private val face = runCatching { resources.getFont(R.font.figtree_semibold) }.getOrDefault(Typeface.DEFAULT_BOLD)
        private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = 15 * d; textAlign = Paint.Align.CENTER }
        private var downX = 0f

        override fun onMeasure(widthSpec: Int, heightSpec: Int) = setMeasuredDimension(MeasureSpec.getSize(widthSpec), (48 * d).toInt())

        override fun onDraw(canvas: Canvas) {
            val cell = width / tabs.size.coerceAtLeast(1).toFloat()
            tabs.forEachIndexed { i, tab ->
                val x = cell * i + cell / 2
                val on = tab.page == current
                ink.color = (if (on) OrionUiPalette.text else OrionUiPalette.muted).toArgb()
                canvas.drawText(tab.label, x, 30 * d, ink)
                if (on) {
                    ink.color = OrionUiPalette.accent.toArgb()
                    canvas.drawRoundRect(x - 12 * d, 39 * d, x + 12 * d, 42 * d, 2 * d, 2 * d, ink)
                }
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> downX = event.x
                MotionEvent.ACTION_UP -> if (kotlin.math.abs(event.x - downX) < 24 * d) {
                    val tab = tabs.getOrNull((event.x / (width / tabs.size.coerceAtLeast(1).toFloat())).toInt())
                    if (tab != null && tab.page != current) open(tab.page)
                }
            }
            return true
        }
    }

    @Suppress("DEPRECATION")
    private fun go(a: Activity, page: String) {
        val target = OrionPages.find(page) ?: return
        a.startActivity(Intent(a, target.cls))
        a.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        a.finish()
    }
}

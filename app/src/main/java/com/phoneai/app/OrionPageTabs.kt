package com.phoneai.app

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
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
            setBackgroundColor(OrionUiPalette.background.toArgb())
        }
        column.addView(strip(a, current), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        column.addView(body, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        content.addView(column, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

    private fun strip(a: Activity, current: String): View {
        val d = a.resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; setPadding(px(10), px(4), px(10), 0) }
        familyOf(current).orEmpty().forEach { tab ->
            val on = tab.page == current
            val label = TextView(a).apply {
                text = tab.label
                textSize = 14f
                gravity = Gravity.CENTER
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor((if (on) OrionUiPalette.text else OrionUiPalette.muted).toArgb())
                setPadding(px(12), px(12), px(12), px(8))
            }
            val line = View(a).apply {
                background = GradientDrawable().apply { cornerRadius = 2 * d; setColor(OrionUiPalette.accent.toArgb()) }
                visibility = if (on) View.VISIBLE else View.INVISIBLE
            }
            val cell = LinearLayout(a).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                addView(label)
                addView(line, LinearLayout.LayoutParams(px(22), px(3)))
                isClickable = true
                contentDescription = tab.label
                setOnClickListener { if (!on) go(a, tab.page) }
            }
            OrionGlassViews.press(cell)
            row.addView(cell)
        }
        return HorizontalScrollView(a).apply { isHorizontalScrollBarEnabled = false; addView(row) }
    }

    @Suppress("DEPRECATION")
    private fun go(a: Activity, page: String) {
        val target = OrionPages.find(page) ?: return
        a.startActivity(Intent(a, target.cls))
        a.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        a.finish()
    }
}

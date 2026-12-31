package com.phoneai.app

import android.app.Activity
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.text.DateFormat
import java.util.Date

/** What Orion sent the owner and what is new in Orion, in one page. */
class OrionInboxActivity : Activity() {
    override fun attachBaseContext(newBase: android.content.Context) = super.attachBaseContext(OrionCompact.wrap(newBase))

    private lateinit var root: LinearLayout
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        OrionInbox.ctx = applicationContext
        window.statusBarColor = Theme.BG
        window.navigationBarColor = Theme.BG
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(24), dp(18), dp(32)) }
        setContentView(ScrollView(this).apply { setBackgroundColor(Theme.BG); addView(root) })
    }

    override fun onResume() { super.onResume(); render() }

    private fun label(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(2), 0, dp(2)); setLineSpacing(dp(2).toFloat(), 1f)
    }

    private fun card(title: String, trailing: String, body: LinearLayout.() -> Unit) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(13), dp(15), dp(14))
            background = OrionBlend.section()
        }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(label(title.uppercase(), 11f, Theme.SILVER, true), LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(label(trailing, 12f, Theme.MUTED))
        box.addView(head); box.body()
        root.addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
    }

    private fun item(parent: LinearLayout, title: String, meta: String, text: String) {
        val r = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dp(8), 0, dp(8)) }
        r.addView(label(title.ifBlank { "Orion" }, 14f, Theme.TEXT, true))
        if (text.isNotBlank()) r.addView(label(text, 12f, Theme.TEXT_SECONDARY))
        r.addView(label(meta, 10f, Theme.MUTED))
        parent.addView(r)
    }

    private fun render() {
        root.removeAllViews()
        root.addView(label("ORION / INBOX", 10f, Theme.MUTED, true))
        root.addView(label("Inbox and what's new", 26f, Theme.TEXT, true))
        root.addView(label("Every notification Orion sent you, and everything new he can do.", 13f, Theme.MUTED).apply { setPadding(0, 0, 0, dp(4)) })

        card("Sound", "") {
            val row = LinearLayout(this@OrionInboxActivity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(52) }
            row.addView(label("Chime for quiet notifications", 14f, Theme.TEXT), LinearLayout.LayoutParams(0, -2, 1f))
            row.addView(Switch(this@OrionInboxActivity).apply {
                isChecked = OrionInbox.soundEnabled(applicationContext)
                contentDescription = "Chime for quiet notifications"
                setOnCheckedChangeListener { _, on -> OrionInbox.setSound(applicationContext, on); if (on) OrionInbox.chime(applicationContext) }
            })
            addView(row)
            addView(label("Notifications whose channel already makes a sound are left alone, so nothing rings twice.", 11f, Theme.MUTED))
        }

        val entries = OrionInbox.load(applicationContext).asReversed()
        val fmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
        card("Sent to you", entries.size.toString()) {
            if (entries.isEmpty()) addView(label("Nothing yet. Reminders, briefings, alerts and reports Orion sends will be listed here.", 12f, Theme.MUTED).apply { setPadding(0, dp(8), 0, dp(4)) })
            entries.take(60).forEach { e -> item(this, e.title, fmt.format(Date(e.at)) + " · " + e.source, e.text) }
            if (entries.isNotEmpty()) addView(label("Clear the list", 12f, Theme.SILVER, true).apply {
                setPadding(0, dp(12), 0, dp(6)); isClickable = true
                setOnClickListener { OrionInbox.clear(applicationContext); render() }
            })
        }

        card("What's new", OrionChangelog.items.size.toString()) {
            OrionChangelog.items.forEach { c -> item(this, c.title, c.date, c.detail) }
        }
    }
}

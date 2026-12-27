package com.phoneai.app

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.provider.Settings
import android.speech.SpeechRecognizer
import android.text.InputType
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ProgressBar
import java.util.concurrent.atomic.AtomicBoolean
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.net.HttpURLConnection
import java.net.URL

/** Orion's control room: turn things on, save keys, tune the voice, manage memory, test recording. */
class SettingsActivity : Activity() {
    private companion object { const val REQUEST_KNOWLEDGE_IMPORT = 7421; const val REQUEST_SKILL_IMPORT = 7422; const val REQUEST_SKILL_EXPORT = 7423 }
    private lateinit var status: TextView
    private lateinit var chatBtn: Button
    private lateinit var visionBtn: Button
    private lateinit var nameBtn: Button
    private lateinit var memBtn: Button
    private lateinit var characterBtn: Button
    private lateinit var routBtn: Button
    private lateinit var skillBtn: Button
    private var pendingSkillExport: PhoneAiSkill? = null
    private lateinit var cliRuntimeBtn: Button

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun installNeuralVoice() {
        AlertDialog.Builder(this)
            .setTitle("Install local neural voice")
            .setMessage(
                "Install Kokoro Emma, a British female neural voice that runs entirely on this phone. " +
                    "The quantized model download is about 104 MB; allow additional space for the installed model and pronunciation data. " +
                    "Orion will download it only after you confirm. The model is not included in the APK."
            )
            .setNegativeButton("NOT NOW", null)
            .setPositiveButton("DOWNLOAD & INSTALL") { _, _ -> runNeuralVoiceInstall() }
            .show()
    }

    private fun runWakeWordInstall() {
        val progressText = text("Preparing download…", 13f, Theme.MUTED)
        val progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100; progress = 0 }
        val panel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(14), dp(20), dp(10)); addView(progressText, LinearLayout.LayoutParams(-1, -2)); addView(progressBar, LinearLayout.LayoutParams(-1, dp(12)).apply { topMargin = dp(14) }) }
        val cancelled = AtomicBoolean(false)
        val dialog = AlertDialog.Builder(this).setTitle("Installing offline wake word").setView(panel).setNegativeButton("CANCEL", null).create()
        dialog.setCancelable(false); dialog.show()
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener { cancelled.set(true); progressText.text = "Cancelling safely…"; it.isEnabled = false }
        WakeWordModelInstaller.install(applicationContext, { cancelled.get() }, { label, percent -> runOnUiThread {
            if (!isFinishing && !isDestroyed && dialog.isShowing) { progressText.text = label; progressBar.progress = percent }
        } }, { error -> runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            if (dialog.isShowing) dialog.dismiss()
            when {
                error == null -> { PhoneAiService.instance?.updateWakeWord(Prefs.wake(applicationContext)); showInfoDialog("Offline wake word ready", "The dedicated on-device ORION detector is installed. Enable the Wake word setting to use it. The first spoken command should follow the wake phrase.") }
                error is InterruptedException -> Toast.makeText(this, "Wake-word installation cancelled.", Toast.LENGTH_SHORT).show()
                else -> showInfoDialog("Wake-word installation failed", (error.message ?: "Download or model validation failed.") + "\n\nThe existing experimental Android-recognizer wake mode remains available.")
            }
        } })
    }

    private fun runNeuralVoiceInstall() {
        val progressText = text("Preparing download…", 13f, Theme.MUTED)
        val progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(10))
            addView(progressText, LinearLayout.LayoutParams(-1, -2))
            addView(progressBar, LinearLayout.LayoutParams(-1, dp(12)).apply { topMargin = dp(14) })
        }
        val cancelled = AtomicBoolean(false)
        val dialog = AlertDialog.Builder(this)
            .setTitle("Installing neural voice")
            .setView(panel)
            .setNegativeButton("CANCEL", null)
            .create()
        dialog.setCancelable(false)
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener {
            cancelled.set(true)
            progressText.text = "Cancelling safely…"
            it.isEnabled = false
        }

        NeuralVoiceInstaller.install(
            applicationContext,
            { cancelled.get() },
            { label, percent ->
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && dialog.isShowing) {
                        progressText.text = label
                        progressBar.progress = percent
                    }
                }
            },
            { error ->
                if (error == null) Prefs.setNeuralVoice(applicationContext, true)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (dialog.isShowing) dialog.dismiss()
                    when {
                        error == null -> showInfoDialog(
                            "Neural voice ready",
                            "Kokoro Emma is installed. Orion now synthesizes British-English replies on-device and streams real PCM audio to the speaker sentence by sentence. Android TextToSpeech remains the fallback if the neural engine cannot start."
                        )
                        error is InterruptedException -> Toast.makeText(this, "Neural voice installation cancelled.", Toast.LENGTH_SHORT).show()
                        else -> showInfoDialog(
                            "Neural voice installation failed",
                            (error.message ?: "The download or model validation failed.") +
                                "\n\nYour existing Android voice remains available. Check your connection and free storage before trying again."
                        )
                    }
                }
            }
        )
    }

    /** Orion-styled choice sheet replacing stock Android list dialogs. */
    private fun showChoiceDialog(title: String, subtitle: String, items: List<String>, onPick: (Int) -> Unit, onClose: () -> Unit = {}) {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(12))
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xF21E1E1E.toInt(), 0xF0101010.toInt())).apply { cornerRadius = dp(18).toFloat(); setStroke(dp(1), 0x55464646) }
        }
        outer.addView(text("ORION  /  SELECT", 10f, Theme.TEXT, true).apply { letterSpacing = .12f; setPadding(0, 0, 0, dp(6)) })
        outer.addView(text(title, 21f, Theme.TEXT, true))
        if (subtitle.isNotBlank()) outer.addView(text(subtitle, 12f, Theme.MUTED).apply { setPadding(0, dp(4), 0, dp(12)) })
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var sheet: AlertDialog? = null
        items.forEachIndexed { index, label ->
            val pieces = label.split(" · ", limit = 2)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(13), dp(12), dp(13), dp(12))
                background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(0xEA1B1B1B.toInt(), 0xEA101010.toInt())).apply {
                    cornerRadius = dp(10).toFloat()
                    setStroke(dp(1), 0x333A3A3A)
                }
                isClickable = true; isFocusable = true; contentDescription = label
            }
            row.addView(text(pieces[0], 14f, Theme.TEXT, true))
            if (pieces.size > 1) row.addView(text(pieces[1], 11f, Theme.MUTED).apply { setPadding(0, dp(4), 0, 0) })
            row.setOnClickListener { sheet?.dismiss(); onPick(index) }
            list.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        }
        val scroll = ScrollView(this).apply { overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS; addView(list, -1, -2) }
        val height = (resources.displayMetrics.heightPixels - dp(270)).coerceAtLeast(dp(180)).coerceAtMost(dp(470))
        outer.addView(scroll, LinearLayout.LayoutParams(-1, height))
        val dialog = AlertDialog.Builder(this).setView(outer).setNegativeButton("CLOSE") { _, _ -> onClose() }.create()
        sheet = dialog
        dialog.setOnShowListener { dialog.window?.setBackgroundDrawableResource(android.R.color.transparent); dialog.window?.setLayout((resources.displayMetrics.widthPixels - dp(24)).coerceAtMost(dp(460)), -2) }
        dialog.show(); dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout((resources.displayMetrics.widthPixels - dp(24)).coerceAtMost(dp(460)), -2)
    }

    private fun showInfoDialog(title: String, message: String, positive: String = "GOT IT", onPositive: () -> Unit = {}) {
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(12), dp(18), dp(8)); background = GradientDrawable().apply { setColor(Theme.BG); cornerRadius = dp(16).toFloat(); setStroke(dp(1), Theme.LINE) } }
        body.addView(text("ORION  /  INFORMATION", 10f, Theme.TEXT, true).apply { letterSpacing = .1f; setPadding(0, 0, 0, dp(7)) })
        body.addView(text(title, 20f, Theme.TEXT, true))
        val detail = text(message, 13f, Theme.MUTED).apply { setPadding(0, dp(8), 0, dp(4)); setTextIsSelectable(true) }
        val scroll = ScrollView(this).apply { addView(detail); isFillViewport = true }
        body.addView(scroll, LinearLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels - dp(360)).coerceAtLeast(dp(100)).coerceAtMost(dp(360))))
        val dialog = AlertDialog.Builder(this).setView(body).setPositiveButton(positive) { _, _ -> onPositive() }.setNegativeButton("CLOSE", null).create()
        dialog.setOnShowListener { dialog.window?.setBackgroundDrawableResource(android.R.color.transparent); dialog.window?.setLayout((resources.displayMetrics.widthPixels - dp(24)).coerceAtMost(dp(460)), -2) }
        dialog.show(); dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout((resources.displayMetrics.widthPixels - dp(24)).coerceAtMost(dp(460)), -2)
    }

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false): TextView {
        val t = TextView(this)
        t.text = s
        t.textSize = size
        t.setTextColor(color)
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        return t
    }

    private fun button(label: String, primary: Boolean, onClick: () -> Unit): Button {
        val b = Button(this)
        b.text = label
        b.isAllCaps = false
        b.textSize = 14f
        b.maxLines = 2
        b.ellipsize = android.text.TextUtils.TruncateAt.END
        b.minWidth = 0
        b.setPadding(dp(8), dp(8), dp(8), dp(8))
        b.setTextColor(if (primary) Theme.ON_ACCENT else Theme.TEXT)
        val g = if (primary) {
            GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xFFD8D8D8.toInt(), 0xFFBFBFBF.toInt()))
        } else {
            GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xF0202020.toInt(), 0xF0101010.toInt()))
        }
        g.cornerRadius = dp(10).toFloat()
        g.setStroke(dp(1), if (primary) 0xFFE5E5E5.toInt() else 0x55484848)
        b.background = g
        b.elevation = 0f
        b.stateListAnimator = null
        b.setOnClickListener {
            try {
                onClick()
            } catch (error: Exception) {
                val detail = error.javaClass.simpleName + ": " + (error.message ?: "action failed")
                runCatching { AgentPolicy.log(this, "settings_button:$label", "activate", false, detail) }
                Toast.makeText(this, "Couldn't open this setting. The failure was recorded; check app permissions or installed apps.", Toast.LENGTH_LONG).show()
            }
        }
        Motion.pressFeedback(b)
        return b
    }

    private fun add(col: LinearLayout, v: View, top: Int = 10) {
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.setMargins(0, dp(top), 0, 0)
        col.addView(v, lp)
    }

    /** A rounded section with a title. Returns the inside column. */
    private fun card(parent: LinearLayout, title: String, note: String? = null): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        val g = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xF0202020.toInt(), 0xF0141414.toInt(), 0xF0101010.toInt()))
        g.cornerRadius = dp(20).toFloat()
        g.setStroke(dp(1), 0x55464646)
        c.background = g
        c.setPadding(dp(16), dp(15), dp(16), dp(16))
        c.elevation = dp(1).toFloat()
        Motion.enter(c, parent.childCount)
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heading.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xFF303030.toInt(), 0xFF141414.toInt())).apply {
                cornerRadius = dp(9).toFloat()
                setStroke(dp(1), 0x55484848)
            }
            addView(OrionIconView(this@SettingsActivity).apply {
                icon = settingsIcon(title)
                tint = Theme.TEXT
                contentDescription = null
            }, LinearLayout.LayoutParams(dp(17), dp(17)))
        }, LinearLayout.LayoutParams(dp(30), dp(30)).apply { rightMargin = dp(10) })
        heading.addView(text(title, 16f, Theme.TEXT, true).apply {
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, -2, 1f))
        heading.addView(OrionIconView(this@SettingsActivity).apply {
            icon = "chevron-down"
            tint = Theme.MUTED
            contentDescription = "Expand or collapse section"
        }, LinearLayout.LayoutParams(dp(24), dp(30)))
        heading.isClickable = true
        heading.isFocusable = true
        heading.contentDescription = "$title, expanded. Tap to collapse."
        heading.tag = if (note != null) 2 else 1
        c.tag = true
        c.contentDescription = title
        heading.setOnClickListener { setCardExpanded(c, c.tag != true) }
        c.addView(heading)
        if (note != null) {
            val n = text(note, 13f, Theme.MUTED).apply {
                setLineSpacing(dp(2).toFloat(), 1f)
            }
            n.setPadding(dp(31), dp(4), 0, 0)
            c.addView(n)
        }
        val delay = (parent.childCount.coerceAtMost(8) * 35L)
        c.alpha = 0f
        c.translationY = dp(7).toFloat()
        add(parent, c, 10)
        c.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(230)
            .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        return c
    }

    /** Keep settings compact by default while leaving each section one tap away. */
    private fun setCardExpanded(card: LinearLayout, expanded: Boolean) {
        val heading = card.getChildAt(0) as? LinearLayout ?: return
        val contentStart = heading.tag as? Int ?: 1
        card.tag = expanded
        for (index in contentStart until card.childCount) {
            card.getChildAt(index).visibility = if (expanded) View.VISIBLE else View.GONE
        }
        (heading.getChildAt(heading.childCount - 1) as? OrionIconView)?.icon = if (expanded) "chevron-down" else "chevron-right"
        val title = card.contentDescription?.toString() ?: "Settings section"
        heading.contentDescription = "$title, ${if (expanded) "expanded. Tap to collapse." else "collapsed. Tap to expand."}"
    }

    private fun settingsIcon(title: String): String {
        val t = title.lowercase()
        return when {
            "access" in t || "permission" in t || "privacy" in t -> "shield"
            "provider" in t || "model" in t || "ai health" in t -> "spark"
            "voice" in t || "character" in t -> "voice"
            "memory" in t || "routine" in t -> "memory"
            "skill" in t -> "skills"
            "integrat" in t || "telegram" in t || "mcp" in t -> "network"
            "record" in t || "screen" in t -> "browser"
            "undo" in t || "history" in t -> "clock"
            else -> "settings"
        }
    }

    private fun switchRow(col: LinearLayout, label: String, on: Boolean, onChange: (Boolean) -> Unit) {
        val sw = Switch(this)
        sw.text = label
        sw.setTextColor(Theme.TEXT)
        sw.isChecked = on
        sw.setOnCheckedChangeListener { _, v -> onChange(v) }
        add(col, sw, 10)
    }

    /** Compact horizontal shortcuts keep the long control room easy to navigate on phones. */
    private fun quickJump(label: String, target: View, scroll: ScrollView): TextView {
        return text(label, 10f, Theme.TEXT, true).apply {
            gravity = Gravity.CENTER
            letterSpacing = .06f
            setPadding(dp(14), dp(11), dp(14), dp(11))
            background = GradientDrawable().apply {
                setColor(0xFF181818.toInt())
                cornerRadius = dp(11).toFloat()
                setStroke(dp(1), 0x55484848)
            }
            isClickable = true
            isFocusable = true
            setOnClickListener { scroll.post { scroll.smoothScrollTo(0, (target.top - dp(16)).coerceAtLeast(0)) } }
        }
    }

    /** Convenient in-app legal notice required for GPL-covered interactive UI. */
    private fun showOpenSourceLicenses() {
        val notice = "PHONEAI — GPL-3.0-or-later\n\n" +
            "PhoneAI is free software: you may copy, modify, and convey it under the GNU General Public License, version 3 or (at your option) any later version. The complete license text is available from the VIEW FULL GPL LICENSE action below.\n\n" +
            "NO WARRANTY: to the extent permitted by law, this program is provided without warranty, including implied warranties of merchantability or fitness for a particular purpose. See GPLv3 sections 15 and 16.\n\n" +
            "NANOMUSE COMPONENT: ToolLoopDetector is adapted from nanoMuse, Copyright (C) nanoMuse contributors, and is licensed under GPLv3. The PhoneAI adaptation changes its package and logging adapter.\n\n" +
            "HERMES AGENT COMPONENTS: The model-output repetition guard and head/tail tool-output truncation are Kotlin adaptations of MIT-licensed Hermes Agent code, Copyright (c) 2025 Nous Research. The MIT license is included in licenses/HERMES-MIT-LICENSE.txt and the source adaptations are identified in THIRD_PARTY_NOTICES.md.\n\n" +
            "CORRESPONDING SOURCE: the PhoneAI source repository and third-party notices are publicly available at github.com/Kingijimzy/phoneai. Preserve the nanoMuse attribution and license notices when redistributing. Other bundled components may carry separate licenses listed in THIRD_PARTY_NOTICES.md."
        AlertDialog.Builder(this)
            .setTitle("Open-source licenses")
            .setMessage(notice)
            .setPositiveButton("VIEW FULL GPL LICENSE") { _, _ ->
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Kingijimzy/phoneai/blob/orion/gpl-nanomuse-integration-20261031-v2/LICENSE")))
            }
            .setNeutralButton("THIRD-PARTY NOTICES") { _, _ ->
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Kingijimzy/phoneai/blob/orion/gpl-nanomuse-integration-20261031-v2/THIRD_PARTY_NOTICES.md")))
            }
            .setNegativeButton("CLOSE", null)
            .show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Theme.BG
        window.navigationBarColor = Theme.BG
        val sv = ScrollView(this).apply {
            setBackgroundColor(Theme.BG)
            isFillViewport = true
            clipToPadding = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        }
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(18), dp(18), dp(18), dp(30))
        sv.addView(col)
        setContentView(sv)

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(19), dp(20), dp(19), dp(20))
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xFF242424.toInt(), 0xFF141414.toInt(), 0xFF121212.toInt())).apply {
                cornerRadius = dp(25).toFloat()
                setStroke(dp(1), 0x66464646)
            }
        }
        val headerTop = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val brandMark = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xFF454545.toInt(), 0xFF252525.toInt())).apply {
                cornerRadius = dp(15).toFloat(); setStroke(dp(1), 0x666B6B6B)
            }
            addView(OrionIconView(this@SettingsActivity).apply {
                icon = "spark"; tint = Theme.TEXT; contentDescription = null
            }, LinearLayout.LayoutParams(dp(25), dp(25)))
        }
        headerTop.addView(brandMark, LinearLayout.LayoutParams(dp(46), dp(46)))
        val brandText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
            addView(text("ORION CONTROL", 10f, Theme.TEXT, true).apply { letterSpacing = .16f })
            addView(text("Personal AI", 17f, Theme.TEXT, true).apply { setPadding(0, dp(3), 0, 0) })
        }
        headerTop.addView(brandText, LinearLayout.LayoutParams(0, -2, 1f))
        headerTop.addView(OrionIconView(this).apply {
            icon = "settings"; tint = Theme.MUTED; contentDescription = "Settings"
        }, LinearLayout.LayoutParams(dp(22), dp(22)))
        header.addView(headerTop)
        header.addView(text("Make Orion work\nyour way.", 29f, Theme.TEXT, true).apply {
            setLineSpacing(dp(1).toFloat(), 1f)
            setPadding(0, dp(22), 0, dp(8))
        })
        header.addView(text("Tap a section title to expand it. Start with setup; optional integrations show what still needs configuration or permission.", 13f, Theme.MUTED).apply {
            setLineSpacing(dp(3).toFloat(), 1f)
        })
        add(col, header, 0)
        val sectionLabel = text("PERSONALISE YOUR SYSTEM", 10f, Theme.MUTED, true).apply {
            letterSpacing = .15f
            setPadding(dp(2), dp(16), dp(2), dp(1))
        }
        add(col, sectionLabel, 5)
        add(col, button("‹  Back to Orion", false) { finish() }, 8)
        add(col, button("Soul Engine · live system dashboard", true) {
            startActivity(Intent(this, SoulEngineActivity::class.java))
        }, 8)
        add(col, button("Open-source licenses & legal notices", false) {
            showOpenSourceLicenses()
        }, 8)
        
        // ---- 1. setup
        val s1 = card(col, "Access & permissions")
        status = text("", 13f, Theme.OK)
        status.typeface = Typeface.MONOSPACE
        add(s1, status, 8)
        add(
            s1,
            text(
                "Turn on Orion AI in Accessibility. If it says Restricted setting: App info of this app, " +
                    "three dots, Allow restricted settings, then try again.",
                12f, Theme.MUTED
            ),
            8
        )
        add(s1, button("Open Accessibility settings", true) {
            AccessibilityDisclosure.requestSettings(this)
        }, 8)
        add(s1, button("Sensor & context permissions", false) {
            startActivity(Intent(this, SensorContextActivity::class.java))
        }, 8)
        add(s1, button("Enable Orion Private Keyboard", false) {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }, 8)
        add(s1, button("Select Orion Private Keyboard", false) {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.showInputMethodPicker()
        }, 8)
        add(s1, text(
            "Typing setup: enable Orion Private Keyboard and select it in Android's picker. If Orion asks for the keyboard during a typing action, tap Orion in that picker; it requests restoration of your previous keyboard afterward. Orion selects existing field text before replacement and refuses to type if select-all is unsupported, rather than silently appending duplicates. The keyboard never reads field contents.",
            12f, Theme.MUTED
        ), 8)
        add(s1, button("Allow location", false) {
            val missing = arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)
                .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
                .toTypedArray()
            if (missing.isEmpty()) {
                Toast.makeText(this, "Location permission is already granted.", Toast.LENGTH_SHORT).show()
            } else {
                requestPermissions(missing, 75)
            }
        }, 8)
        add(s1, button("Allow microphone and notifications", false) {
            val requested = mutableListOf(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) requested += Manifest.permission.POST_NOTIFICATIONS
            val missing = requested.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }.toTypedArray()
            if (missing.isEmpty()) {
                Toast.makeText(this, "Microphone and notification runtime permissions are already granted.", Toast.LENGTH_SHORT).show()
            } else {
                requestPermissions(missing, 1)
            }
        }, 8)
        add(s1, button("Open Orion", true) {
            val s = PhoneAiService.instance
            if (s == null) {
                Toast.makeText(this, "Turn on Accessibility first.", Toast.LENGTH_LONG).show()
            } else {
                s.showPanel()
                moveTaskToBack(true)
            }
        }, 8)

        // ---- 2. permission health and updates
        val updateCard = card(col, "Orion health & updates",
            "Check required permissions and see whether a newer public GitHub release is available.")
        val installedVersion = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown" } catch (_: Exception) { "unknown" }
        val updateStatus = text("Installed version: $installedVersion\nUpdate status: not checked yet", 12f, Theme.MUTED)
        updateStatus.typeface = Typeface.MONOSPACE
        add(updateCard, updateStatus, 8)
        add(updateCard, button("Orion Terminal (shell + Termux)", false) { startActivity(android.content.Intent(this, CodeSpaceActivity::class.java).putExtra("page", "terminal")) }, 8)
        add(updateCard, button("Capability board (connect GitHub / Gmail)", false) { startActivity(android.content.Intent(this, CapabilityBoardActivity::class.java)) }, 8)
        add(updateCard, button("Run Orion self-test", true) {
            Toast.makeText(this, "Testing… this takes a few seconds.", Toast.LENGTH_SHORT).show()
            Thread {
                val report = try { SelfTest.format(SelfTest.run(applicationContext)) } catch (e: Exception) { "Self-test crashed: " + (e.message ?: e.javaClass.simpleName) }
                runOnUiThread { showInfoDialog("Orion self-test", report) }
            }.start()
        }, 8)
        add(updateCard, button("Refresh permission health", false) {
            refresh()
            Toast.makeText(this, "Permission health refreshed.", Toast.LENGTH_SHORT).show()
        }, 8)
        add(updateCard, button("Check for Orion updates", true) { checkForUpdates(updateStatus) }, 8)
        add(updateCard, button("Xiaomi / Redmi background & overlay guide", false) {
            showInfoDialog("Xiaomi / Redmi permissions",
                "For reliable wake word and background work on MIUI/HyperOS:\n\n" +
                "1. Open Settings → Apps → Manage apps → Orion.\n" +
                "2. Enable Autostart (if your version shows it).\n" +
                "3. Battery saver → No restrictions; allow background activity.\n" +
                "4. Permissions → enable microphone and notifications as needed.\n" +
                "5. Other permissions → Display pop-up windows / Display over other apps, only if you use Orion's floating overlay.\n" +
                "6. Open Recent apps and lock Orion if your launcher offers a lock option.\n\n" +
                "Xiaomi changes these labels by OS version and region. Orion cannot enable the vendor's Autostart switch itself; confirm each setting manually.")
        }, 8)
        add(updateCard, button("Open Android battery optimization settings", false) {
            runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                .onFailure { Toast.makeText(this, "Battery optimization settings are unavailable on this Android build.", Toast.LENGTH_LONG).show() }
        }, 8)
        add(updateCard, button("Open Orion app details · HyperOS permissions", false) {
            runCatching {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }.onFailure { Toast.makeText(this, "App details settings could not be opened.", Toast.LENGTH_LONG).show() }
        }, 8)
        add(updateCard, text(
            "HyperOS note: Orion cannot silently enable Xiaomi Autostart or exempt itself from battery management. Enable Autostart and No restrictions manually where your MIUI/HyperOS version exposes them. WorkManager jobs are durable/deferred, not guaranteed sub-second. An open Python WebSocket starts a visible data-sync foreground notification and stops it when all sessions close; Android/HyperOS can still stop it after force-stop, vendor cleanup or foreground-service time limits. Python WebSocket transport does not secretly activate the microphone; audio capture still requires the existing owner-started voice flow and microphone permission.",
            12f, Theme.MUTED
        ), 8)
        add(updateCard, button("OPPO / realme background & overlay guide", false) {
            showInfoDialog("OPPO / realme permissions",
                "For ColorOS / realme UI (labels vary by version):\n\n" +
                "1. Settings → Apps → App management → Orion → Battery usage; allow background activity or choose Unrestricted if available.\n" +
                "2. Enable Auto launch / Allow auto-launch where offered.\n" +
                "3. Enable Display over other apps only if you use Orion's floating overlay.\n" +
                "4. Allow Microphone and Notifications when using voice or notification tools.\n" +
                "5. If Orion stops after screen-off, check Recent tasks and disable vendor app-freezing for Orion.\n\n" +
                "Android does not expose every vendor switch to apps; confirm the options manually.")
        }, 8)
        add(updateCard, button("vivo background & overlay guide", false) {
            showInfoDialog("vivo permissions",
                "For Funtouch OS / OriginOS (labels vary by version):\n\n" +
                "1. Settings → Apps → Orion → Permissions; allow Microphone and Notifications as needed.\n" +
                "2. Enable Display over other apps only if you use Orion's floating overlay.\n" +
                "3. Battery → Background power consumption / High background power consumption; allow Orion to run when needed.\n" +
                "4. Check iManager or Background app management for restrictions on Orion.\n\n" +
                "Do not disable system security protections globally; change only Orion's settings.")
        }, 8)
        add(updateCard, button("Huawei / Honor background & overlay guide", false) {
            showInfoDialog("Huawei / Honor permissions",
                "For EMUI / MagicOS (labels vary by version):\n\n" +
                "1. Settings → Apps → Orion → Permissions; allow Microphone and Notifications as needed.\n" +
                "2. Special access → Display over other apps, only if you use Orion's floating overlay.\n" +
                "3. Battery → App launch / Launch management; disable automatic management for Orion and allow Auto-launch, Secondary launch, and Run in background if available.\n" +
                "4. Check Protected apps / App launch restrictions if background wake word stops after screen-off.\n\n" +
                "These are manual vendor settings; Orion cannot change them silently.")
        }, 8)
        add(updateCard, button("Open overlay permission settings", false) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } catch (_: Exception) {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            }
        }, 8)
        add(updateCard, button("Open Orion releases", false) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Kingijimzy/phoneai/releases")))
        }, 8)

        // ---- 3. AI services
        val s2 = card(
            col, "AI providers & models",
            "Chat and screen vision have independent provider and model selections below. Orion uses each selected provider first; when Auto-switch is enabled, recoverable timeouts, rate limits, temporary server errors, unsupported/retired models, empty replies, and oversized requests can trigger bounded fallback. Authentication, billing, cancellation, safety blocks, and exhausted budgets stop. Simple phone actions need no AI request."
        )
        add(s2, button("Get a free Gemini key", false) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
        }, 10)
        add(s2, button("Get an NVIDIA API key", false) {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://build.nvidia.com/settings")))
        }, 8)
        add(s2, button("Sign in with OpenRouter", true) { startOpenRouterSignIn() }, 8)
        cliRuntimeBtn = button("Coding-agent CLI runtime · " + cliRuntimeLabel(Prefs.cliRuntime(this)), false) {
            cliRuntimeDialog()
        }
        add(s2, cliRuntimeBtn, 8)
        add(s2, text("Choose Muse Code, Cursor Agent, or OpenCode for terminal-based coding sessions. Orion saves your choice and guides setup; a CLI must be installed and authenticated in a compatible terminal before it can run.", 12f, Theme.MUTED), 4)
        add(s2, text("OpenRouter supports account sign-in that securely returns an API key to Orion. Other providers keep their API-key flow unless they offer a compatible authorization method.", 12f, Theme.MUTED), 4)
        add(s2, button("Add a custom API provider", true) { customProviderDialog() }, 8)
        add(s2, button("Add or change an API key", false) { keyDialog() }, 8)
        chatBtn = button("", false) { providerDialog(false) }
        add(s2, chatBtn, 8)
        visionBtn = button("", false) { providerDialog(true) }
        add(s2, visionBtn, 8)
        switchRow(s2, "Full autonomy: Orion wipes, deletes, pays and messages without asking (off = confirm each; merging to main always asks)", Prefs.fullAutonomy(this)) { Prefs.setFullAutonomy(this, it) }
        switchRow(s2, "Multiple models (off = single model for everything)", Prefs.autoSwitch(this)) { Prefs.setAutoSwitch(this, it) }
        switchRow(s2, "Conserve API quota (fewer retries; recommended)", Prefs.quotaSaver(this)) {
            Prefs.setQuotaSaver(this, it)
        }
        add(s2, button("Execution mode · " + Prefs.executionMode(this), false) {
            showChoiceDialog(
                "Execution mode",
                "PLAN blocks write actions. ACT follows your task scope and existing approvals. FULL permits broader tool use but never bypasses safety checks, task scope, or confirmations.",
                listOf("PLAN · plan and inspect, no write actions", "ACT · execute within the request scope", "FULL · broader tools, safety gates remain"),
                { index ->
                    Prefs.setExecutionMode(this, listOf("PLAN", "ACT", "FULL")[index])
                    recreate()
                }
            )
        }, 8)
        add(s2, text("PLAN blocks write tools at the dispatch boundary. ACT is the default. FULL does not bypass confirmation, sensitive-screen, or task-scope protections.", 12f, Theme.MUTED), 4)
        add(s2, button("Task preset · " + Prefs.taskPreset(this), false) {
            showChoiceDialog(
                "Task preset",
                "Presets change Orion's planning emphasis only. They do not grant extra permissions or bypass approvals.",
                listOf("GENERAL · everyday companion", "TRADING · evidence-first, read-only bias", "GAMING · bounded visual steps", "RESEARCH · sources and uncertainty"),
                { index ->
                    Prefs.setTaskPreset(this, listOf("GENERAL", "TRADING", "GAMING", "RESEARCH")[index])
                    recreate()
                }
            )
        }, 8)
        switchRow(s2, "Allow potentially paid/metered providers (off by default)", Prefs.allowPaidProviders(this)) {
            Prefs.setAllowPaidProviders(this, it)
        }
        add(s2, text("When enabled, providers or models marked paid/metered may consume paid credits. With this off, Orion blocks those requests and will not use them as a fallback.", 12f, Theme.MUTED), 4)
        add(s2, button("AI health, provider status & quota", false) { showAiHealth() }, 10)
        add(s2, button("Recent tool actions · local privacy-safe log", false) { showActionLog() }, 8)
        add(s2, button("Test the AI", false) { testAi() }, 10)
        add(s2, button("Choose chat model", false) { pickModel(false) }, 8)
        add(s2, button("Choose vision model", false) { pickModel(true) }, 8)

        // ---- knowledge base
        val sk = card(col, "Knowledge base", "Documents stay on this phone. Orion searches them when you ask about their contents.")
        add(sk, button("Import text document (.txt, .md, .csv, .json)", false) {
            val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("text/*", "application/json"))
            try { startActivityForResult(pick, REQUEST_KNOWLEDGE_IMPORT) }
            catch (_: Exception) { Toast.makeText(this, "No file picker is available.", Toast.LENGTH_LONG).show() }
        }, 8)
        add(sk, button("Documents · " + KnowledgeStore.list(this).size + " saved (tap to remove)", false) { knowledgeDialog() }, 6)
        // ---- 3. voice
        val s3 = card(col, "Voice & response style")
        switchRow(s3, "Speak the answers", Prefs.voice(this)) { Prefs.setVoice(this, it) }
        val liveStyleKeys = arrayOf("character", "orb", "dot_matrix", "eyes")
        val liveStyleNames = arrayOf("Anime character", "Glass orb", "Dot matrix", "Eyes")
        add(s3, button("Live-call visual · " + liveStyleNames[liveStyleKeys.indexOf(Prefs.liveCallStyle(this)).coerceAtLeast(0)], false) {
            val selected = liveStyleKeys.indexOf(Prefs.liveCallStyle(this)).coerceAtLeast(0)
            AlertDialog.Builder(this)
                .setTitle("Live-call visual")
                .setSingleChoiceItems(liveStyleNames, selected) { dialog, which ->
                    Prefs.setLiveCallStyle(this, liveStyleKeys[which])
                    dialog.dismiss()
                    Toast.makeText(this, liveStyleNames[which] + " selected for your next live call.", Toast.LENGTH_SHORT).show()
                    refresh()
                }
                .setNegativeButton("Cancel", null)
                .show()
        }, 8)
        switchRow(s3, "Experimental Gemini Live mode for live calls (uses API quota)", Prefs.geminiLiveEnabled(this)) {
            Prefs.setGeminiLiveEnabled(this, it)
            Toast.makeText(
                this,
                if (it) "Gemini Live is enabled for the next call. A quota warning appears before every session."
                else "Standard Orion live call restored.",
                Toast.LENGTH_LONG
            ).show()
        }
        add(s3, button("Gemini Live voice · " + Prefs.geminiVoice(this), false) {
            val voices = Prefs.GEMINI_VOICES.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle("Gemini Live voice")
                .setSingleChoiceItems(voices, voices.indexOf(Prefs.geminiVoice(this)).coerceAtLeast(0)) { dialog, which ->
                    Prefs.setGeminiVoice(this, voices[which]); dialog.dismiss(); refresh()
                }
                .setNegativeButton("Cancel", null).show()
        }, 6)
        add(s3, button("Gemini Live mic sensitivity · " + Prefs.geminiMicSensitivity(this), false) {
            val levels = arrayOf("low", "medium", "high")
            AlertDialog.Builder(this)
                .setTitle("How readily Gemini detects that you are speaking")
                .setSingleChoiceItems(levels, levels.indexOf(Prefs.geminiMicSensitivity(this)).coerceAtLeast(0)) { dialog, which ->
                    Prefs.setGeminiMicSensitivity(this, levels[which]); dialog.dismiss(); refresh()
                }
                .setNegativeButton("Cancel", null).show()
        }, 6)
        add(s3, TextView(this).apply {
            text = "Gemini Live streams microphone audio to Google and uses usage-based quota. Each session is capped at five minutes; account limits and costs vary."
            textSize = 12f
            setTextColor(Theme.MUTED)
        }, 6)
        switchRow(s3, "Lower pitch on Android TTS fallback only", Prefs.deepVoice(this)) { Prefs.setDeepVoice(this, it) }
        switchRow(s3, "Offline-only speech input (no network fallback)", Prefs.offlineSpeechOnly(this)) {
            Prefs.setOfflineSpeechOnly(this, it)
            Toast.makeText(
                this,
                if (it) "Offline-only speech enabled. If Android has no offline speech model, voice input will stop instead of sending audio to a network service."
                else "Offline-only speech disabled. Android may use its configured speech service.",
                Toast.LENGTH_LONG
            ).show()
        }
        switchRow(s3, "Offline-only voice output (no network TTS)", Prefs.offlineVoiceOnly(this)) {
            Prefs.setOfflineVoiceOnly(this, it)
            Toast.makeText(
                this,
                if (it) "Offline-only output enabled. Orion will stay silent if no installed offline voice is available."
                else "Offline-only output disabled. Android may use its configured TTS voice.",
                Toast.LENGTH_LONG
            ).show()
        }
        switchRow(s3, "Stay on the Kokoro voice even when it is slow", Prefs.keepNeuralVoice(this)) { Prefs.setKeepNeuralVoice(this, it) }
        switchRow(s3, "Use Orion's British neural voice (Kokoro)", Prefs.neuralVoice(this)) {
            Prefs.setNeuralVoice(this, it)
            Toast.makeText(
                this,
                if (it && !NeuralVoiceInstaller.isInstalled(this)) "Kokoro is not installed yet. Download the British voice below to activate it."
                else if (it) "Kokoro British neural speech enabled on-device."
                else "Android TextToSpeech is selected.",
                Toast.LENGTH_LONG
            ).show()
        }
        add(s3, button(
            if (NeuralVoiceInstaller.isInstalled(this)) "Repair / reinstall Kokoro British voice" else "Install Kokoro British neural voice · about 104 MB",
            true
        ) { installNeuralVoice() }, 8)
        add(s3, text(
            "Kokoro supplies Orion's British English voice locally. Each sentence is synthesized separately and real PCM audio streams to the speaker as the model generates it. Other languages continue using Android's voice; the neural model is downloaded only when you press Install.",
            12f, Theme.MUTED
        ), 8)
        switchRow(s3, "Hands-free: keep listening after each answer", Prefs.hands(this)) { Prefs.setHands(this, it) }
        add(s3, button(if (WakeWordModelInstaller.isInstalled(this)) "Offline wake-word model · installed" else "Install dedicated offline wake-word model · about 16 MB", false) {
            if (WakeWordModelInstaller.isInstalled(this)) {
                showInfoDialog("Offline wake word installed", "Orion uses the local sherpa-onnx keyword spotter with a custom ORION phrase. Audio is processed on-device; Android speech recognition starts only after the wake phrase is detected.")
            } else {
                runWakeWordInstall()
            }
        }, 6)
        val wakeSensitivityLabel = text("Wake-word sensitivity: ${Prefs.wakeSensitivity(this)} / 100 · lower threshold is more sensitive", 13f, Theme.MUTED)
        add(s3, wakeSensitivityLabel, 10)
        val wakeSensitivityBar = SeekBar(this).apply {
            max = 100
            progress = Prefs.wakeSensitivity(this@SettingsActivity)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) {
                        Prefs.setWakeSensitivity(this@SettingsActivity, progress)
                        wakeSensitivityLabel.text = "Wake-word sensitivity: $progress / 100 · threshold ${String.format(java.util.Locale.US, "%.2f", Prefs.wakeThreshold(this@SettingsActivity))}"
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    if (Prefs.wake(this@SettingsActivity)) PhoneAiService.instance?.updateWakeWord(true)
                }
            })
        }
        add(s3, wakeSensitivityBar, 2)
        switchRow(s3, "Wake-word test mode (shows audio level and threshold)", Prefs.wakeTestMode(this)) {
            Prefs.setWakeTestMode(this, it)
            Toast.makeText(this, if (it) "Test mode shows audio level and threshold. The native model API does not expose a confidence score." else "Wake-word test mode disabled.", Toast.LENGTH_LONG).show()
            if (Prefs.wake(this)) PhoneAiService.instance?.updateWakeWord(true)
        }
        switchRow(s3, "Wake word: say \"Orion\" (offline model when installed; experimental fallback otherwise)", Prefs.wake(this)) {
            val hasMic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (it && !hasMic) {
                Prefs.setWake(this, false)
                PhoneAiService.instance?.updateWakeWord(false)
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 74)
                Toast.makeText(this, "Allow microphone access, then enable wake word again.", Toast.LENGTH_LONG).show()
            } else {
                Prefs.setWake(this, it)
                PhoneAiService.instance?.updateWakeWord(it)
                Toast.makeText(
                    this,
                    if (it) "Wake word enabled. Say “Orion” followed by your command." else "Wake word disabled.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        add(s3, text(
            "Offline-only speech input applies to spoken conversation turns; it never silently falls back to a network recognizer. It requires Android 12+ and an installed offline language model. Wake detection is still experimental and uses Android's speech-recognition service in short sessions, not a dedicated always-on keyword model.",
            12f, Theme.MUTED
        ), 8)
        add(s3, text("Speaking speed", 13f, Theme.MUTED), 12)
        val bar = SeekBar(this)
        bar.max = 100
        bar.progress = ((Prefs.rate(this) - 0.5f) * 100f).toInt().coerceIn(0, 100)
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                if (fromUser) Prefs.setRate(this@SettingsActivity, 0.5f + p / 100f)
            }

            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        add(s3, bar, 2)
        characterBtn = button("Response personality profile", false) { characterDialog() }
        add(s3, characterBtn, 8)
        add(s3, button("Choose a voice", false) { voiceDialog() }, 8)
        add(s3, button("Hear Orion's voice", false) { testVoice() }, 8)
        add(s3, button("Languages Orion may speak", false) { knownLanguagesDialog() }, 8)

        // ---- 4. memory
        val s4 = card(
            col, "Memory, routines & skills",
            "Orion remembers your preferences, projects, decisions and unfinished work, even after you close the app. " +
                "You can view, edit or delete everything."
        )
        switchRow(s4, "Learn successful task routes", Prefs.routeLearning(this)) {
            Prefs.setRouteLearning(this, it)
            Toast.makeText(this, if (it) "Route learning enabled." else "Route learning paused; saved routes are not used.", Toast.LENGTH_SHORT).show()
        }
        switchRow(s4, "Soul Watcher thinks and acts on its own", Prefs.watcherBrain(this)) {
            Prefs.setWatcherBrain(this, it)
            Toast.makeText(this, if (it) "Watcher brain on: it may start a worker on CI failures, faults and a periodic sweep." else "Watcher brain off: it still watches and lists, but starts nothing.", Toast.LENGTH_SHORT).show()
        }
        nameBtn = button("", false) { nameDialog() }
        add(s4, nameBtn, 10)
        memBtn = button("", true) { memoryDialog() }
        add(s4, memBtn, 8)
        add(s4, button("View or wipe route memory", false) { routeMemoryDialog() }, 8)
        add(
            s4,
            text(
                "Routines: after Orion finishes a task, say \"save this as a routine called morning check\". " +
                    "Later say \"run morning check\" and it repeats the steps with NO AI, so no limits and no waiting.",
                12f, Theme.MUTED
            ),
            12
        )
        routBtn = button("", false) { routinesDialog() }
        add(s4, routBtn, 8)
        skillBtn = button("", false) { skillsDialog() }
        add(s4, skillBtn, 8)

        // ---- 5. recording
        val s5 = card(
            col, "Screen recording",
            "Say \"record my screen\" to Orion, or test here. Android asks permission each time. Videos are saved in Movies/Orion."
        )
        add(s5, button("Start a test recording", false) {
            if (RecordService.state == "recording") {
                Toast.makeText(this, "Already recording.", Toast.LENGTH_SHORT).show()
            } else {
                RecordService.state = "waiting"
                startActivity(Intent(this, RecordRequestActivity::class.java))
            }
        }, 10)
        add(s5, button("Stop recording", false) {
            val svc = RecordService.instance
            if (svc == null || RecordService.state != "recording") {
                Toast.makeText(this, "Not recording.", Toast.LENGTH_SHORT).show()
            } else {
                svc.stopRecording()
                Toast.makeText(this, "Saving to Movies/Orion...", Toast.LENGTH_LONG).show()
            }
        }, 8)

        // ---- 6. browser and automation
        val browser = card(
            col, "Browser & automation",
            "Open a website, then ask Orion to research it or navigate visible page elements. Automation uses the Android accessibility service, checks the screen between steps, and stops for sensitive or uncertain actions."
        )
        add(browser, button("Open browser", true) {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com")))
            } catch (_: Exception) {
                Toast.makeText(this, "No browser app is available.", Toast.LENGTH_LONG).show()
            }
        }, 8)
        add(browser, text(
            "Try: “Research this page”, “Find the settings button”, “Scroll down and summarize”, or “Wait until the results load”. For sign-in, payment, posting, sending, purchases, or account changes, Orion must stop and ask you.",
            12f, Theme.MUTED
        ), 8)

        // ---- 7. local device utilities
        val s6 = card(
            col, "Phone diagnostics & files",
            "Network Radar, Game Sentinel, and user-selected file handling. These tools run locally on your phone."
        )
        add(s6, button("Open Network Radar, Game Sentinel & Files", true) {
            startActivity(Intent(this, DeviceUtilitiesActivity::class.java))
        }, 10)

        // ---- 7. external integrations
        val s7 = card(
            col, "Integrations & workflows",
            "Connect Orion to your private Telegram chat. Owner instructions use the same central coordinator as the app; task results and proactive alerts can return through Telegram and Android notifications. Only delete/wipe operations require your confirmation. Bot tokens stay encrypted with Android Keystore."
        )
        add(s7, button("Configure Telegram bot", true) { telegramDialog() }, 8)
        add(s7, button("Configure remote MCP server", true) { mcpDialog() }, 8)
        add(s7, button("Discover MCP tools", false) {
            Toast.makeText(this, "Contacting MCP server...", Toast.LENGTH_SHORT).show()
            Thread {
                val result = McpConnector.listTools(this)
                runOnUiThread {
                    showInfoDialog("MCP tools", result)
                }
            }.start()
        }, 8)
        add(s7, button("MCP permissions & scopes", true) { mcpPermissionsDialog() }, 8)
        add(s7, button(if (McpConnector.isPaired(this)) "Re-pair MCP endpoint" else "Pair MCP endpoint with PIN", true) { mcpPairingDialog() }, 8)
        add(s7, button("MCP connection status", false) {
            showInfoDialog("MCP connection", McpConnector.status(this))
        }, 8)
        add(s7, button(
            if (TelegramListenerService.isEnabled(this)) "Stop continuous Telegram replies" else "Start continuous Telegram replies",
            true
        ) {
            if (TelegramListenerService.isEnabled(this)) {
                TelegramListenerService.stop(this)
                showInfoDialog("Telegram listener", "Continuous replies stopped. Orion will no longer poll Telegram in the background.")
            } else {
                val started = TelegramListenerService.start(this)
                showInfoDialog(
                    "Telegram listener",
                    if (started) "Continuous Telegram control started. Keep the ongoing Orion notification visible. Orion checks for owner messages about every 3 seconds while Android allows the service to run. Instructions use your selected Orion provider and shared coordinator. Delete/wipe actions send a warning and wait for YES or NO. Send /start to test."
                    else "Could not start the listener. First configure a valid bot token and numeric personal chat ID, then try again."
                )
            }
            recreate()
        }, 8)
        add(s7, button("Check inbox & reply once", false) {
            Toast.makeText(this, "Checking saved Telegram chat...", Toast.LENGTH_SHORT).show()
            Thread {
                val result = TelegramBridge.checkUpdates(this)
                runOnUiThread {
                    showInfoDialog("Telegram inbox / replies", result)
                }
            }.start()
        }, 8)
        add(s7, button("Check Telegram bot connection", false) {
            Toast.makeText(this, "Checking Telegram...", Toast.LENGTH_SHORT).show()
            Thread {
                val result = TelegramBridge.status(this)
                runOnUiThread {
                    showInfoDialog("Telegram connection", result)
                }
            }.start()
        }, 8)
        add(s7, button("Show integrations and MCP status", false) {
            showInfoDialog("Connector status", IntegrationStatus.summary(this))
        }, 8)

        add(
            col,
            text(
                "Safety: Orion asks before sending, paying, buying or deleting, and never types passwords or codes. " +
                    "Tap Stop any time. Free AI services may read what you send them, so avoid private screens. " +
                    "Games can ban accounts that use automation.",
                12f, Theme.MUTED
            ),
            20
        )

        // Show setup first; keep advanced configuration out of the way until requested.
        listOf(updateCard, s2, sk, s3, s4, s5, browser, s6, s7).forEach { setCardExpanded(it, false) }

        // Compact, fully visible settings index: no sideways scrolling or hidden destinations.
        val shortcutItems = listOf(
            "ACCESS" to s1,
            "HEALTH" to updateCard,
            "AI MODELS" to s2,
            "VOICE" to s3,
            "KNOWLEDGE" to sk,
            "MEMORY" to s4,
            "RECORDING" to s5,
            "BROWSER" to browser,
            "TOOLS" to s6,
            "INTEGRATIONS" to s7
        )
        val shortcutGrid = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(2), 0, dp(3))
        }
        shortcutItems.chunked(3).forEach { group ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            group.forEach { (label, target) ->
                row.addView(quickJump(label, target, sv), LinearLayout.LayoutParams(0, -2, 1f).apply {
                    rightMargin = dp(6)
                    bottomMargin = dp(6)
                })
            }
            if (group.size < 3) {
                repeat(3 - group.size) {
                    row.addView(View(this), LinearLayout.LayoutParams(0, dp(1), 1f).apply { rightMargin = dp(6) })
                }
            }
            shortcutGrid.addView(row, LinearLayout.LayoutParams(-1, -2))
        }
        col.addView(shortcutGrid, 2, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(8)
            bottomMargin = dp(2)
        })

        if (intent.getBooleanExtra("start_openrouter_signin", false)) {
            // Wait until the Settings screen is attached before launching the external OAuth page.
            window.decorView.post {
                if (!isFinishing && !isDestroyed) startOpenRouterSignIn()
            }
        } else {
            val requestedSection = intent.getStringExtra("open_section")
            val target = when (requestedSection) {
                "permissions" -> s1
                "health" -> updateCard
                "providers" -> s2
                "knowledge" -> sk
                "voice", "character" -> s3
                "memory", "routines", "skills" -> s4
                "recording" -> s5
                "browser" -> browser
                "tools" -> s6
                "integrations" -> s7
                else -> null
            }
            if (target != null) {
                setCardExpanded(target, true)
                val sectionTitle = target.contentDescription?.toString() ?: "Settings"
                // A section shortcut should open the selected controls, not dump the user
                // into the entire legacy settings index with the requested card buried below.
                val backButton = (0 until col.childCount)
                    .map { col.getChildAt(it) }
                    .firstOrNull { it is Button && it.text.toString().contains("Back to Orion") }
                for (index in 0 until col.childCount) {
                    val child = col.getChildAt(index)
                    val keep = child === header || child === target || child === backButton
                    if (!keep) child.visibility = View.GONE
                }
                add(col, text(sectionTitle.uppercase(), 11f, Theme.MUTED, true).apply {
                    letterSpacing = .12f
                    setPadding(dp(2), dp(14), dp(2), dp(2))
                }, 2)
                // The section title was appended; move it directly above the selected card.
                val focusTitle = col.getChildAt(col.childCount - 1)
                col.removeView(focusTitle)
                col.addView(focusTitle, col.indexOfChild(target))
                (backButton as? Button)?.text = "‹  Back"
                window.decorView.post {
                    if (!isFinishing && !isDestroyed) {
                        sv.smoothScrollTo(0, (target.top - dp(16)).coerceAtLeast(0))
                    }
                }
                if (requestedSection == "character") {
                    window.decorView.postDelayed({ if (!isFinishing && !isDestroyed) characterDialog() }, 220)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val accessibilityEnabled = runCatching {
            Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?.split(':')
                ?.any { it.substringBefore('/').equals(packageName, ignoreCase = true) } == true
        }.getOrDefault(false)
        val acc = if (accessibilityEnabled) "enabled" else "disabled"
        val mic = if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) "allowed" else "not allowed"
        val notifications = if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED || Build.VERSION.SDK_INT < 33) "allowed" else "not allowed"
        val contacts = if (checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) "allowed" else "not allowed"
        val locationPermission = when {
            checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED -> "precise allowed"
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED -> "approximate allowed"
            else -> "not allowed"
        }
        val locationEnabled = runCatching {
            (getSystemService(LOCATION_SERVICE) as? android.location.LocationManager)?.getProviders(true)?.isNotEmpty() == true
        }.getOrDefault(false)
        // Android 14+ restricts direct reads of enabled_input_methods for modern target SDKs.
        // Use the public InputMethodManager list instead, and guard the selected-method setting
        // because system settings access can vary by Android version/device policy.
        val enabledKeyboard = KeyboardStatus.enabled(packageName) {
            (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)?.enabledInputMethodList?.map { it.packageName }
        }
        val selectedKeyboard = KeyboardStatus.selected(packageName) {
            Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
        }
        val notificationListener = runCatching {
            Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
                ?.split(':')
                ?.any { it.substringBefore('/').equals(packageName, ignoreCase = true) } == true
        }.getOrDefault(false)
        val overlayAllowed = if (Build.VERSION.SDK_INT >= 23) Settings.canDrawOverlays(this) else true
        val batteryExempt = runCatching {
            getSystemService(android.os.PowerManager::class.java)?.isIgnoringBatteryOptimizations(packageName) == true
        }.getOrDefault(false)
        val onDeviceSpeechAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && runCatching {
            SpeechRecognizer.isOnDeviceRecognitionAvailable(this)
        }.getOrDefault(false)
        val neuralVoiceInstalled = runCatching { NeuralVoiceInstaller.isInstalled(this) }.getOrDefault(false)
        val sb = StringBuilder()
        sb.append("Accessibility: ").append(acc).append("\n")
        sb.append("Microphone:    ").append(mic).append("\n")
        sb.append("Notifications: ").append(notifications).append("\n")
        sb.append("Contacts:      ").append(contacts).append("\n")
        sb.append("Location:      ").append(locationPermission).append(" / device location ").append(if (locationEnabled) "on" else "off").append("\n")
        sb.append("Private keyboard: ").append(if (selectedKeyboard) "selected" else if (enabledKeyboard) "enabled, not selected" else "disabled").append("\n")
        sb.append("Notification access: ").append(if (notificationListener) "enabled" else "disabled").append("\n")
        sb.append("Overlay access: ").append(if (overlayAllowed) "allowed" else "missing").append("\n")
        sb.append("Battery optimization: ").append(if (batteryExempt) "unrestricted" else "may restrict background work").append("\n")
        sb.append("On-device speech: ").append(if (onDeviceSpeechAvailable) "available" else "unavailable; install an offline speech model").append(" (offline-only ").append(if (Prefs.offlineSpeechOnly(this)) "on" else "off").append(")\n")
        sb.append("Neural voice package: ").append(if (neuralVoiceInstalled) "installed" else "not installed").append(" (offline-only output ").append(if (Prefs.offlineVoiceOnly(this)) "on" else "off").append(")\n")
        sb.append("Keys saved:    ")
        val saved = Providers.all.filter { Prefs.hasKey(this, it.id) }.map { it.label }
        sb.append(if (saved.isEmpty()) "none yet" else saved.joinToString(", "))
        status.text = sb.toString()
        chatBtn.text = "Chat AI: " + Prefs.provider(this, false).label + "  (tap to change)"
        visionBtn.text = "Screen-vision AI: " + Prefs.provider(this, true).label + "  (tap to change)"
        val n = Prefs.userName(this)
        nameBtn.text = if (n.isEmpty()) "Tell Orion your name" else "Your name: $n  (tap to change)"
        memBtn.text = "View and edit memory (" + MemoryStore.all(this).size + ")"
        routBtn.text = "My routines (" + MacroStore.names(this).size + ")"
        skillBtn.text = "Skill Studio · " + SkillRegistry.list(this).count { it.enabled } + " enabled / " + SkillRegistry.list(this).size + " total"
    }

    private fun checkForUpdates(target: TextView) {
        val installed = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown" } catch (_: Exception) { "unknown" }
        target.text = "Installed version: $installed\nUpdate status: checking latest release…"
        Thread {
            var connection: HttpURLConnection? = null
            val message = try {
                connection = (URL("https://api.github.com/repos/Kingijimzy/phoneai/releases/latest").openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 7000
                    readTimeout = 7000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "Orion-Android-App")
                }
                if (connection.responseCode !in 200..299) {
                    "Installed version: $installed\nUpdate status: unable to check (HTTP ${connection.responseCode})."
                } else {
                    val payload = JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
                    val tag = payload.optString("tag_name").ifBlank { "unknown" }
                    val normalizedInstalled = installed.removePrefix("v")
                    val normalizedLatest = tag.removePrefix("v")
                    if (normalizedLatest != normalizedInstalled && tag != "unknown")
                        "Installed version: $installed\nLatest release: $tag\nA release differs from your installed version. Review the release page before installing."
                    else
                        "Installed version: $installed\nLatest release: $tag\nYou appear to be on the latest tagged release."
                }
            } catch (_: Exception) {
                "Installed version: $installed\nUpdate status: check failed. Check your connection or open Releases manually."
            } finally {
                connection?.disconnect()
            }
            runOnUiThread { target.text = message }
        }.start()
    }

    // ------------------------------------------------------------ keys and providers

    /** Pick a service using the same dark, card-based selector language as Orion's main UI. */
    private fun startOpenRouterSignIn() {
        try {
            val verifierBytes = ByteArray(32)
            java.security.SecureRandom().nextBytes(verifierBytes)
            val verifier = android.util.Base64.encodeToString(
                verifierBytes, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING
            )
            val challengeBytes = java.security.MessageDigest.getInstance("SHA-256")
                .digest(verifier.toByteArray(Charsets.US_ASCII))
            val challenge = android.util.Base64.encodeToString(
                challengeBytes, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING
            )
            if (!Prefs.setOpenRouterOAuthVerifier(this, verifier)) {
                Toast.makeText(this, "Secure storage unavailable. Sign-in was not started.", Toast.LENGTH_LONG).show()
                return
            }
            val callback = "phoneai://oauth/openrouter"
            val authUrl = "https://openrouter.ai/auth?callback_url=" +
                android.net.Uri.encode(callback) +
                "&code_challenge=" + android.net.Uri.encode(challenge) +
                "&code_challenge_method=S256"
            startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(authUrl)))
        } catch (e: Exception) {
            Prefs.setOpenRouterOAuthVerifier(this, "")
            Toast.makeText(this, "Could not start OpenRouter sign-in: " + (e.message ?: "unknown error"), Toast.LENGTH_LONG).show()
        }
    }

    private fun cliRuntimeLabel(id: String): String = when (id) {
        "muse-code" -> "Muse Code"
        "cursor-agent" -> "Cursor Agent"
        else -> "OpenCode"
    }

    private fun cliRuntimeDialog() {
        val ids = listOf("muse-code", "cursor-agent", "opencode")
        val labels = listOf("Muse Code", "Cursor Agent", "OpenCode")
        val selected = ids.indexOf(Prefs.cliRuntime(this)).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Choose coding-agent runtime")
            .setSingleChoiceItems(labels.toTypedArray(), selected) { dialog, which ->
                Prefs.setCliRuntime(this, ids[which])
                dialog.dismiss()
                updateCliRuntimeButton()
                cliRuntimeSetupDialog(ids[which])
            }
            .setNegativeButton("CANCEL", null)
            .setNeutralButton("SET UP SELECTED") { _, _ -> cliRuntimeSetupDialog(Prefs.cliRuntime(this)) }
            .show()
    }

    private fun updateCliRuntimeButton() {
        if (::cliRuntimeBtn.isInitialized) cliRuntimeBtn.text = "Coding-agent CLI runtime · " + cliRuntimeLabel(Prefs.cliRuntime(this))
        Toast.makeText(this, "Selected " + cliRuntimeLabel(Prefs.cliRuntime(this)), Toast.LENGTH_SHORT).show()
    }

    private fun cliRuntimeSetupDialog(id: String) {
        val name = cliRuntimeLabel(id)
        if (id == "cursor-agent") {
            startActivity(Intent(this, CursorCloudAgentActivity::class.java))
            return
        }
        if (id == "opencode") {
            AlertDialog.Builder(this)
                .setTitle("Connect OpenCode without a broken CLI install")
                .setMessage(
                    "OpenCode does not provide one universal OAuth login that turns any app into the OpenCode coding agent. " +
                    "OpenCode Zen sign-in creates an API key for its hosted models; Orion can use that key for chat. " +
                    "The full OpenCode coding agent requires an OpenCode runtime/server, and the npm package you tried rejects Android (EBADPLATFORM). " +
                    "This flow will not send you to Orion's own Code Agent or attempt another Termux install."
                )
                .setPositiveButton("SIGN IN TO OPENCODE ZEN") { _, _ ->
                    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://opencode.ai/auth"))) }
                    catch (_: Exception) { Toast.makeText(this, "Could not open the browser.", Toast.LENGTH_LONG).show() }
                }
                .setNeutralButton("CONNECT ZEN KEY IN ORION") { _, _ ->
                    startActivity(Intent(this, MainChatActivity::class.java)
                        .putExtra("open_provider_connection", "opencode-zen"))
                }
                .setNegativeButton("OFFICIAL OPENCODE DOCS") { _, _ ->
                    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://opencode.ai/docs/providers"))) }
                    catch (_: Exception) { Toast.makeText(this, "Could not open the browser.", Toast.LENGTH_LONG).show() }
                }
                .show()
            return
        }
        val installCommand = when (id) {
            "muse-code" -> "pkg update && pkg install -y curl && curl -fsSL https://dev.meta.ai/install.sh | sh && muse"
            "cursor-agent" -> "pkg update && pkg install -y curl && curl https://cursor.com/install -fsS | bash && agent"
            else -> "(pkg update || (echo 'Termux mirror may be syncing; retrying in 10 seconds…' && sleep 10 && pkg update)) && pkg install -y nodejs-lts && npm install -g @opencode/cli && opencode auth login && opencode"
        }
        val docs = when (id) {
            "muse-code" -> "https://dev.meta.ai/docs/muse-code"
            "cursor-agent" -> "https://cursor.com/docs/cli/overview"
            else -> "https://opencode.ai/docs"
        }
        AlertDialog.Builder(this)
            .setTitle("$name setup")
            .setMessage(
                "Selected runtime: $name\n\n" +
                "1. Install and authenticate it in a compatible terminal.\n" +
                "2. Orion cannot mark it connected until the CLI is installed and signed in.\n\n" +
                "Android note: these vendors do not guarantee native Android support. Termux compatibility may vary. If Termux's external-command bridge is enabled and PhoneAI has its RUN_COMMAND permission, Orion can open a foreground terminal session and run this selected install/sign-in command. Otherwise it copies the command and opens Termux for manual setup."
            )
            .setPositiveButton("RUN SETUP IN TERMUX") { _, _ ->
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as android.content.ClipboardManager
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("$name install", installCommand))
                try {
                    val run = Intent("com.termux.RUN_COMMAND").apply {
                        setClassName("com.termux", "com.termux.app.RunCommandService")
                        putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
                        putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", installCommand))
                        putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home")
                        putExtra("com.termux.RUN_COMMAND_BACKGROUND", false)
                        putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0")
                        putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL", "$name setup")
                        putExtra("com.termux.RUN_COMMAND_COMMAND_DESCRIPTION", "Install and authenticate the selected coding-agent CLI")
                    }
                    startService(run)
                    Toast.makeText(this, "Requested a Termux setup session for $name. Complete any prompts in Termux.", Toast.LENGTH_LONG).show()
                } catch (_: Exception) {
                    val termux = packageManager.getLaunchIntentForPackage("com.termux")
                    if (termux != null) {
                        try { startActivity(termux) } catch (_: Exception) { }
                    }
                    showInfoDialog(
                        "Termux permission required",
                        "The command has been copied. To let Orion start it directly, install/open Termux, enable allow-external-apps in ~/.termux/termux.properties, restart Termux, and grant PhoneAI the 'Run commands in Termux environment' permission in Android app settings. Then retry. For now, open Termux and paste the copied command."
                    )
                }
            }
            .setNeutralButton("OPEN OFFICIAL DOCS") { _, _ ->
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(docs))) }
                catch (_: Exception) { Toast.makeText(this, "Could not open documentation.", Toast.LENGTH_SHORT).show() }
            }
            .setNegativeButton("CLOSE", null)
            .show()
    }

    private fun openRouterConnectionChoice() {
        AlertDialog.Builder(this)
            .setTitle("Connect OpenRouter")
            .setMessage("Choose how to connect. Sign-in uses OpenRouter's PKCE authorization flow; API key entry remains available.")
            .setPositiveButton("SIGN IN") { _, _ -> startOpenRouterSignIn() }
            .setNeutralButton("ENTER API KEY") { _, _ -> pasteKey(Providers.get("openrouter")) }
            .setNegativeButton("CANCEL", null)
            .show()
    }

    private fun keyDialog() {
        providerPickerDialog(
            title = "Add an AI provider",
            subtitle = "Choose a service. Saved keys stay on this phone.",
            providers = Providers.all,
            showKeyState = true
        ) { pasteKey(it) }
    }

    private fun providerPickerDialog(
        title: String,
        subtitle: String,
        providers: List<Provider>,
        showKeyState: Boolean,
        onPick: (Provider) -> Unit
    ) {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(12))
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xF21E1E1E.toInt(), 0xF0101010.toInt())).apply {
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), 0x55484848)
            }
        }
        outer.addView(text("ORION  /  AI CONNECTIONS", 10f, Theme.TEXT, true).apply {
            letterSpacing = .12f
            setPadding(0, 0, 0, dp(7))
        })
        outer.addView(text(title, 22f, Theme.TEXT, true))
        outer.addView(text(subtitle, 12f, Theme.MUTED).apply {
            setPadding(0, dp(4), 0, dp(12))
        })
        val cards = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val routeIsVision = title == "Screen-vision AI"
        val routeIsChat = title == "Chat AI provider"
        var pickerDialog: AlertDialog? = null
        providers.forEach { provider ->
            val saved = Prefs.hasKey(this, provider.id)
            val selected = when {
                routeIsVision -> Prefs.provider(this, true).id == provider.id
                routeIsChat -> Prefs.provider(this, false).id == provider.id
                else -> Prefs.provider(this, false).id == provider.id ||
                    Prefs.provider(this, true).id == provider.id
            }
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(11), dp(11), dp(11))
                background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(
                        if (selected) 0xFF222222.toInt() else if (saved) 0xFF1C1C1C.toInt() else 0xE61A1A1A.toInt(),
                        if (selected) 0xFF181818.toInt() else 0xE8141414.toInt()
                    )).apply {
                    cornerRadius = dp(13).toFloat()
                    setStroke(dp(1), if (selected) Theme.TEXT else if (saved) 0xFF363636.toInt() else 0x33383838)
                }
                isClickable = true
                isFocusable = true
                contentDescription = provider.label
            }
            val iconName = when (provider.id) {
                "gemini", "openai", "nvidia", "openrouter" -> "spark"
                "local" -> "tools"
                "anthropic", "deepseek" -> "memory"
                "groq", "cerebras", "mistral", "sambanova" -> "network"
                "together", "fireworks", "huggingface" -> "network"
                else -> "settings"
            }
            val icon = OrionIconView(this).apply {
                icon = iconName
                tint = if (saved || selected) Theme.TEXT else Theme.MUTED
                background = GradientDrawable().apply {
                    setColor(if (saved || selected) 0xFF303030.toInt() else 0xFF202020.toInt())
                    cornerRadius = dp(11).toFloat()
                    setStroke(dp(1), if (selected) 0xFF737373.toInt() else 0x44464646)
                }
                contentDescription = null
            }
            card.addView(icon, LinearLayout.LayoutParams(dp(40), dp(40)).apply { rightMargin = dp(11) })
            val details = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            details.addView(text(provider.label, 14f, Theme.TEXT, true))
            val state = when {
                provider.noKey && saved -> "LOCAL SERVICE · AVAILABLE"
                provider.noKey -> "LOCAL SERVICE · NEEDS SETUP"
                saved -> "KEY SAVED · CONNECTION NOT VERIFIED"
                else -> "KEY NOT ADDED"
            }
            details.addView(text(state, 10f, if (saved) Theme.TEXT else Theme.MUTED, true).apply {
                setPadding(0, dp(4), 0, 0)
            })
            card.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
            if (selected) card.addView(text("ACTIVE", 8f, Theme.TEXT, true).apply {
                gravity = Gravity.CENTER
                letterSpacing = .04f
            }, LinearLayout.LayoutParams(dp(42), dp(30)))
            card.setOnClickListener {
                pickerDialog?.dismiss()
                onPick(provider)
            }
            cards.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(cards, -1, -2)
        }
        val height = (resources.displayMetrics.heightPixels - dp(240)).coerceAtLeast(dp(260)).coerceAtMost(dp(500))
        outer.addView(scroll, LinearLayout.LayoutParams(-1, height))
        val dialog = AlertDialog.Builder(this).setView(outer).setNegativeButton("CLOSE", null).create()
        pickerDialog = dialog
        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
            dialog.window?.setLayout((resources.displayMetrics.widthPixels - dp(24)).coerceAtMost(dp(460)), -2)
        }
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout((resources.displayMetrics.widthPixels - dp(24)).coerceAtMost(dp(460)), -2)
    }

    private fun pasteKey(p: Provider) {
        if (p.noKey) {
            localDialog(p)
            return
        }
        val box = EditText(this).apply {
            hint = p.keyHint
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setSingleLine(true)
            setTextColor(Theme.TEXT)
            setHintTextColor(Theme.MUTED)
            background = GradientDrawable().apply { setColor(Theme.PANEL2); cornerRadius = dp(12).toFloat(); setStroke(dp(1), Theme.LINE) }
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(8))
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0xF21E1E1E.toInt(), 0xF0101010.toInt())).apply {
                cornerRadius = dp(22).toFloat()
                setStroke(dp(1), 0x55484848)
            }
            addView(text("ORION  /  PROVIDER SECURITY", 10f, Theme.TEXT, true).apply {
                letterSpacing = .1f; setPadding(0, 0, 0, dp(7))
            })
            addView(text(p.label + " API key", 20f, Theme.TEXT, true))
            addView(text(p.info + "\n\nPaste the key below. It is saved in app preferences and is not displayed back in plain text.", 12f, Theme.MUTED)
                .apply { setPadding(0, dp(5), 0, dp(10)) })
            addView(box)
        }
        val dialog = AlertDialog.Builder(this).setView(wrap)
            .setPositiveButton("SAVE KEY", null).setNegativeButton("CANCEL", null).create()
        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
            dialog.window?.setLayout((resources.displayMetrics.widthPixels - dp(24)).coerceAtMost(dp(460)), -2)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val k = box.text.toString().trim()
                if (k.isEmpty()) {
                    box.error = "Paste an API key first"
                    return@setOnClickListener
                }
                // Saving a key must not change provider routing. The Chat AI and
                // Screen-vision AI pickers own their independent selections; providerDialog()
                // saves the chosen route before opening this key dialog.
                if (!Prefs.setKey(this, p.id, k)) {
                    AlertDialog.Builder(this)
                        .setTitle("Secure storage unavailable")
                        .setMessage("Orion could not encrypt and save this key. Your existing key was preserved; no plaintext fallback was written. Check the device lock/Keystore and try again.")
                        .setPositiveButton("OK", null)
                        .show()
                    return@setOnClickListener
                }
                dialog.dismiss()
                Toast.makeText(this, p.label + " key saved securely.", Toast.LENGTH_SHORT).show()
                refresh()
            }
        }
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout((resources.displayMetrics.widthPixels - dp(24)).coerceAtMost(dp(460)), -2)
    }

    private fun providerDialog(vision: Boolean) {
        val providers = Providers.all.filter { !vision || it.hasVision }
        providerPickerDialog(
            title = if (vision) "Screen-vision AI" else "Chat AI provider",
            subtitle = if (vision)
                "Choose the provider used for screen reading. This selection is independent of Chat AI and has its own saved model."
            else "Choose the provider used for normal chat. This selection is independent of Screen-vision AI and has its own saved model.",
            providers = providers,
            showKeyState = true
        ) { provider ->
            Prefs.setProvider(this, vision, provider.id)
            if (!Prefs.hasKey(this, provider.id)) {
                if (provider.id == "openrouter") {
                    openRouterConnectionChoice()
                } else {
                    Toast.makeText(this, "Add a " + provider.label + " key first.", Toast.LENGTH_LONG).show()
                    if (!provider.noKey) pasteKey(provider) else localDialog(provider)
                }
            }
            refresh()
        }
    }

    /** Shows every model the chosen service offers; tap one to use it. */
    private fun pickModel(vision: Boolean) {
        val p = Prefs.provider(this, vision)
        Toast.makeText(this, "Loading " + p.label + " models...", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val nim = Nim(this)
                val modelRuntime = AccountAwareModelProvider(this, nim, commandMode = false)
                val all = modelRuntime.allModels(p)
                // NVIDIA's catalogue includes embeddings, rerankers, OCR, speech and other
                // task-specific endpoints that are not chat-completion models. Do not present
                // those as selectable chat models; many return 404/400 or empty content.
                val chatOnly = listOf(
                    "embed", "embedding", "rerank", "retriev", "ocr", "whisper", "parakeet",
                    "tts", "asr", "translat", "moderation", "content-safety", "nemoguard",
                    "parse", "clip", "segment", "detect", "diffusion", "image-generation",
                    "video-generation", "pose-estimation", "classifier"
                )
                // Live-preview models require Gemini's Live API and cannot use this app's standard image payload.
                val eligible = all.filter { id ->
                    chatOnly.none { id.lowercase().contains(it) } &&
                        !id.lowercase().contains("live")
                }
                val nvidiaPreferred = listOf(
                    "deepseek-v4.1-flash", "nemotron-3.5-lightning", "nemotron-3.5-super-vl",
                    "llama-3.3-70b", "llama-4", "qwen"
                )
                val ordered = when {
                    p.id == "nvidia" -> eligible.sortedWith(
                        compareBy<String> { id ->
                            if (vision) {
                                when {
                                    id.lowercase().contains("nemotron-3.5-super-vl") -> 0
                                    nim.isVision(id) -> 1
                                    else -> 999
                                }
                            } else {
                                nvidiaPreferred.indexOfFirst { id.lowercase().contains(it) }
                                    .let { if (it < 0) 999 else it }
                            }
                        }.thenBy { it.lowercase() }
                    )
                    vision -> eligible.sortedBy { if (nim.isVision(it)) 0 else 1 }
                    else -> eligible
                }
                // Show the catalogue immediately. Probing every model burned quota and made the
                // picker appear frozen; the chosen model is live-tested once, on selection.
                val candidates = if (p.id == "nvidia" && vision) ordered.filter { nim.isVision(it) } else ordered
                runOnUiThread {
                    if (candidates.isEmpty()) {
                        showInfoDialog("No models found", "${p.label} returned no usable chat models for this key.")
                    } else {
                        showChoiceDialog(
                            p.label + (if (vision) " vision models" else " chat models"),
                            "${candidates.size} models available. Tap one; Orion tests it with a real request before saving.",
                            candidates,
                            { which ->
                                val selected = candidates[which]
                                Toast.makeText(this, "Testing " + selected + "...", Toast.LENGTH_SHORT).show()
                                Thread {
                                    val problem = try { modelRuntime.testModel(p, selected, vision) } catch (e: Exception) { e.message ?: "Probe failed" }
                                    runOnUiThread {
                                        if (problem.isBlank()) {
                                            Prefs.setModel(this, p, vision, selected)
                                            Toast.makeText(this, "Saved: " + selected, Toast.LENGTH_LONG).show()
                                        } else {
                                            AlertDialog.Builder(this)
                                                .setTitle("Model test failed")
                                                .setMessage(selected + " did not pass a live test.\n\n" + problem)
                                                .setPositiveButton("Use anyway") { _, _ ->
                                                    Prefs.setModel(this, p, vision, selected)
                                                    Toast.makeText(this, "Saved (untested): " + selected, Toast.LENGTH_LONG).show()
                                                }
                                                .setNegativeButton("Cancel", null)
                                                .show()
                                        }
                                    }
                                }.start()
                            }
                        )
                    }
                }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this, "Problem: " + e.message, Toast.LENGTH_LONG).show() }
            }
        }.start()
    }

    private fun showActionLog() {
        val events = ActionLogStore.all(this).take(30)
        val formatter = SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault())
        val body = if (events.isEmpty()) {
            "No recorded tool actions yet."
        } else {
            events.joinToString("\n\n") { event ->
                val state = if (event.outcome.contains("error", true)) "FAILED / UNVERIFIED" else "RESULT RETURNED"
                formatter.format(Date(event.at)) + "  ·  " + state + "\nTool: " + event.tool +
                    if (event.failureCategory.isNotBlank()) "\nCategory: " + event.failureCategory else ""
            }
        }
        AlertDialog.Builder(this)
            .setTitle("Recent tool actions")
            .setMessage(body + "\n\nPrivacy: this local log stores tool names and generic outcomes only, not arguments, message contents, or screen text. A returned result is not proof that the overall task completed.")
            .setPositiveButton("Close", null)
            .setNeutralButton("Clear log") { _, _ ->
                AlertDialog.Builder(this)
                    .setTitle("Clear local action history?")
                    .setMessage("This deletes the locally saved tool-name/outcome history.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Clear") { _, _ -> ActionLogStore.clear(this); Toast.makeText(this, "Action history cleared.", Toast.LENGTH_SHORT).show() }
                    .show()
            }
            .show()
    }

    private fun showAiHealth() {
        showInfoDialog("AI health & quota", Nim.status(this), "REFRESH") { showAiHealth() }
    }

    private fun testAi() {
        val progressText = text(
            "Preparing a real request to the selected chat provider…",
            14f, Theme.TEXT
        ).apply { setPadding(dp(18), dp(14), dp(18), dp(14)) }
        var activeProvider: OrionModelProvider? = null
        val progress = AlertDialog.Builder(this)
            .setTitle("Testing Orion AI")
            .setView(progressText)
            .setNegativeButton("Cancel") { _, _ -> activeProvider?.cancel() }
            .create()
        progress.setCancelable(false)
        progress.show()

        Thread {
            val sb = StringBuilder()
            for (vision in listOf(false, true)) {
                if (isFinishing) break
                val p = Prefs.provider(this, vision)
                val name = if (vision) "Vision route (real image probe)" else "Chat route"
                val nim = Nim(this)
                val modelRuntime = AccountAwareModelProvider(this, nim, commandMode = false)
                activeProvider = modelRuntime
                nim.onStatus = { stage ->
                    runOnUiThread {
                        if (progress.isShowing) progressText.text = "$name\n$stage\n\nThis test waits for the provider response. It can take a while if a model is cold or busy."
                    }
                }
                runOnUiThread {
                    if (progress.isShowing) progressText.text =
                        "$name\nSelected provider: ${p.label}\nSelected model: ${Prefs.model(this, p, vision)}\nSending a real test request…"
                }
                try {
                    val m = if (vision) {
                        // Exercise the same image_url/base64 format used by uploaded pictures.
                        val bitmap = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.RED)
                        val bytes = ByteArrayOutputStream()
                        bitmap.compress(Bitmap.CompressFormat.JPEG, 80, bytes)
                        bitmap.recycle()
                        val encoded = Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
                        val parts = JSONArray()
                            .put(JSONObject().put("type", "text").put(
                                "text", "Look at the attached test image. What is its main color? Reply with one word."
                            ))
                            .put(JSONObject().put("type", "image_url").put(
                                "image_url", JSONObject()
                                    .put("url", "data:image/jpeg;base64,$encoded")
                                    .put("detail", "low")
                            ))
                        JSONArray().put(JSONObject().put("role", "user").put("content", parts))
                    } else {
                        JSONArray().put(
                            JSONObject().put("role", "user").put(
                                "content", "Reply with exactly this one word: OK"
                            )
                        )
                    }
                    val answer = modelRuntime.chat(m, vision, if (vision) 96 else 16, 0.0).trim()
                    val actual = if (vision) "vision route" else "chat route"
                    sb.append("$name: RESPONSE RECEIVED.\n")
                    sb.append("Selected: ${p.label} / ${Prefs.model(this, p, vision)}\n")
                    sb.append("Returned text: ${answer.take(160).ifBlank { "(empty response)" }}\n")
                    sb.append("Note: Orion may have switched to a saved backup provider; check AI health for the provider that actually succeeded.\n\n")
                } catch (e: Exception) {
                    sb.append("$name: FAILED.\n")
                    sb.append("Selected: ${p.label} / ${Prefs.model(this, p, vision)}\n")
                    sb.append("Reason: ${e.message ?: e.javaClass.simpleName}\n\n")
                } finally {
                    nim.onStatus = null
                }
            }
            runOnUiThread {
                if (progress.isShowing) progress.dismiss()
                showInfoDialog("AI connection test", sb.toString().trim().ifBlank { "Test cancelled before a result was returned." })
                refresh()
            }
        }.start()
    }

    private fun readAtMost(input: java.io.InputStream, max: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (out.size() < max) {
            val n = input.read(buffer, 0, minOf(buffer.size, max - out.size()))
            if (n < 0) break
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    private fun knowledgeDialog() {
        val docs = KnowledgeStore.list(this)
        if (docs.isEmpty()) { showInfoDialog("No documents yet", "Import a text document. PDF and Word files are not supported yet; paste their text into a .txt file first."); return }
        showChoiceDialog("Knowledge base (${docs.size})", "Choose a document to remove.", docs.map { it.title + " · " + it.chunks.size + " passages" },
            { which ->
                AlertDialog.Builder(this)
                    .setTitle("Remove \"" + docs[which].title + "\"?")
                    .setPositiveButton("Remove") { _, _ -> KnowledgeStore.delete(this, docs[which].id); refresh() }
                    .setNegativeButton("Cancel", null).show()
            })
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        if (requestCode == REQUEST_SKILL_IMPORT) {
            Thread {
                val message = try {
                    val raw = contentResolver.openInputStream(uri)?.use { input ->
                        val out = ByteArrayOutputStream()
                        val buffer = ByteArray(4096)
                        var total = 0
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            total += n
                            if (total > 100_000) throw IllegalArgumentException("Skill package exceeds 100 KB.")
                            out.write(buffer, 0, n)
                        }
                        String(out.toByteArray(), Charsets.UTF_8)
                    } ?: throw IllegalArgumentException("Could not open that file.")
                    val (candidate, detail) = SkillPackageCodec.parse(raw)
                    if (candidate == null) detail else {
                        val result = SkillRegistry.register(this, candidate)
                        if (result.allowed) "Installed disabled skill " + candidate.id + ". Review and enable it in Skill Studio."
                        else result.reason
                    }
                } catch (e: Exception) { "Skill import failed: " + (e.message ?: e.javaClass.simpleName) }
                runOnUiThread { showInfoDialog("Skill package import", message); refresh() }
            }.start()
            return
        }
        if (requestCode == REQUEST_SKILL_EXPORT) {
            val skill = pendingSkillExport
            pendingSkillExport = null
            if (skill == null) return
            try {
                contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(SkillPackageCodec.export(skill)) }
                    ?: throw IllegalArgumentException("Could not write to the selected location.")
                Toast.makeText(this, "Exported skill package: " + skill.id, Toast.LENGTH_LONG).show()
            } catch (e: Exception) { showInfoDialog("Skill export failed", e.message ?: e.javaClass.simpleName) }
            return
        }
        if (requestCode != REQUEST_KNOWLEDGE_IMPORT) return
        Thread {
            val message = try {
                val bytes = contentResolver.openInputStream(uri)?.use { readAtMost(it, 400_000) } ?: ByteArray(0)
                val name = contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Imported document"
                val text = String(bytes, Charsets.UTF_8)
                if (text.count { it == '\u0000' } > 0) "That file is not plain text."
                else when (val n = KnowledgeStore.add(this, name, text)) {
                    -2 -> "Knowledge base is full; remove a document first."
                    in Int.MIN_VALUE..0 -> "Could not save that document."
                    else -> "Saved \"" + name + "\" as " + n + " passages."
                }
            } catch (e: Exception) { "Could not read that file (" + e.javaClass.simpleName + ")." }
            runOnUiThread { Toast.makeText(this, message, Toast.LENGTH_LONG).show(); refresh() }
        }.start()
    }

    private fun testVoice() {
        val v = Voice(this)
        val n = Prefs.userName(this)
        v.onProblem = { message ->
            runOnUiThread {
                showInfoDialog("Voice output test failed", message)
                v.shutdown()
            }
        }
        // TTS startup is asynchronous; Voice queues this test until initialization completes.
        v.speak("Hello" + (if (n.isEmpty()) "" else " $n") + ". I am Orion, at your service.") {
            runOnUiThread { v.shutdown() }
        }
        Toast.makeText(this, "Testing voice output…", Toast.LENGTH_SHORT).show()
    }

    // ------------------------------------------------------------ name and memory

    private fun routinesDialog() {
        val names = MacroStore.names(this)
        if (names.isEmpty()) {
            showInfoDialog("No routines yet", "Ask Orion to complete a task, then say: save this as a routine called <name>. Saved routines can replay steps without asking the AI each time.")
            return
        }
        showChoiceDialog("My routines (${names.size})", "Choose a routine to remove. To run it, tell Orion: run <name>.", names,
            { which ->
                val n = names[which]
                AlertDialog.Builder(this)
                    .setTitle("Delete \"" + n + "\"?")
                    .setMessage("Say \"run " + n + "\" to Orion to play it.")
                    .setPositiveButton("Delete") { _, _ ->
                        MacroStore.delete(this, n)
                        refresh()
                        routinesDialog()
                    }
                    .setNegativeButton("Keep") { _, _ -> routinesDialog() }
                    .show()
            },
            { refresh() }
        )
    }

    private fun skillsDialog() {
        val skills = SkillRegistry.list(this)
        val message = "Install portable JSON skill packages, create a local skill, or browse reviewed templates. Imported skills start disabled, can only reference tools already in this app, and cannot install executable code."
        val actions = listOf(
            "Import skill package · Install a .json skill",
            "Create skill · Define a skill using supported tools",
            "Skill templates · Browse reviewed starters"
        )
        if (skills.isEmpty()) {
            showChoiceDialog("Skill studio · 0 skills", message, actions,
                { which -> when (which) { 0 -> importSkillPackage(); 1 -> addSkillDialog(); else -> skillTemplateDialog() } })
            return
        }
        showChoiceDialog("Skill studio · " + skills.size + " skills", message,
            skills.map { it.id + " · " + if (it.enabled) "ENABLED" else "DISABLED" } + actions,
            { which ->
                if (which < skills.size) skillOptions(skills[which])
                else when (which - skills.size) { 0 -> importSkillPackage(); 1 -> addSkillDialog(); else -> skillTemplateDialog() }
            })
    }

    private fun importSkillPackage() {
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
        try { startActivityForResult(pick, REQUEST_SKILL_IMPORT) }
        catch (_: Exception) { showInfoDialog("Cannot open file picker", "Choose a JSON skill package from device storage.") }
    }

    private fun exportSkillPackage(skill: PhoneAiSkill) {
        pendingSkillExport = skill
        val create = Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/json").putExtra(Intent.EXTRA_TITLE, skill.id + ".phoneai-skill.json")
        try { startActivityForResult(create, REQUEST_SKILL_EXPORT) }
        catch (_: Exception) { pendingSkillExport = null; showInfoDialog("Cannot open file picker", "Choose a folder where Orion can save the package.") }
    }

    /** Creates reviewed starter skills from existing tools only; every generated skill starts disabled. */
    private fun skillTemplateDialog() {
        val templates = listOf(
            PhoneAiSkill("web_research", "1.0.0", "Research a public topic, read a public page, and report source URLs.",
                setOf("web_search", "research_web", "fetch_url"), maxCalls = 6, maxDurationMs = 30_000L),
            PhoneAiSkill("browser_operator", "1.0.0", "Navigate public websites with visible screen checks, wait for page elements, and stop before sign-in, payment, posting, or account changes.",
                setOf("open_app", "open_url", "browser_snapshot", "browser_click", "browser_type", "browser_scroll", "browser_navigate", "browser_back", "web_search", "read_screen", "click_text", "scroll", "wait_for", "research_web"),
                maxCalls = 8, maxDurationMs = 45_000L, requiresApproval = true),
            PhoneAiSkill("device_brief", "1.0.0", "Summarize time, battery, and basic device information.",
                setOf("time", "battery", "device_info"), maxCalls = 4, maxDurationMs = 15_000L),
            PhoneAiSkill("crypto_snapshot", "1.0.0", "Read a public Bybit spot ticker and explain that it is market data, not a trade signal.",
                setOf("bybit_public_ticker", "time"), maxCalls = 3, maxDurationMs = 15_000L),
            PhoneAiSkill("memory_review", "1.0.0", "Recall relevant saved context and optionally save a user-approved summary.",
                setOf("recall", "remember"), maxCalls = 4, maxDurationMs = 20_000L)
        )
        showChoiceDialog("Reviewed skill templates", "Select a starter. Each skill is created disabled and can only use its listed existing tools.",
            templates.map { it.id + " · " + it.description },
            { which ->
                val candidate = templates[which]
                val result = SkillRegistry.register(this, candidate)
                Toast.makeText(this, result.reason, Toast.LENGTH_LONG).show()
                if (result.allowed) {
                    refresh()
                    showInfoDialog("Skill created disabled", candidate.description + "\n\nAllowed tools: " +
                        candidate.allowedTools.sorted().joinToString(", ") +
                        "\nBudget: " + candidate.maxCalls + " calls / " +
                        (candidate.maxDurationMs / 1000L) + " seconds. Review it before enabling.",
                        "REVIEW SKILL") {
                        SkillRegistry.list(this).firstOrNull { it.id == candidate.id }?.let { skillOptions(it) }
                    }
                }
            })
    }

    private fun skillOptions(skill: PhoneAiSkill) {
        showChoiceDialog(skill.id + " · v" + skill.version,
            skill.description + "\n\nAllowed tools: " + skill.allowedTools.sorted().joinToString(", ") +
                "\nBudget: " + skill.maxCalls + " calls / " + (skill.maxDurationMs / 1000L) + " seconds" +
                "\nApproval: " + (if (skill.requiresApproval) "required before every run" else "write-capable tools still require approval"),
            listOf(if (skill.enabled) "Disable skill · Stop this skill from running" else "Enable skill · Allow this reviewed skill to run", "Export skill package · Save portable JSON", "Delete skill · Remove its local definition"),
            { which ->
                if (which == 0) {
                    val result = SkillRegistry.setEnabled(this, skill.id, !skill.enabled)
                    Toast.makeText(this, result.reason, Toast.LENGTH_SHORT).show()
                    refresh()
                    skillsDialog()
                } else if (which == 1) {
                    exportSkillPackage(skill)
                } else {
                    AlertDialog.Builder(this)
                        .setTitle("Delete skill " + skill.id + "?")
                        .setMessage("This removes its local definition. It cannot be undone.")
                        .setPositiveButton("Delete") { _, _ ->
                            val result = SkillRegistry.remove(this, skill.id)
                            Toast.makeText(this, result.reason, Toast.LENGTH_SHORT).show()
                            refresh()
                            skillsDialog()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                }
            })
    }

    private fun addSkillDialog() {
        val idBox = EditText(this).apply { hint = "Skill ID, e.g. market_brief"; setSingleLine(true) }
        val descBox = EditText(this).apply { hint = "What should this skill do?"; minLines = 2 }
        val toolsBox = EditText(this).apply {
            hint = "Allowed tools, comma-separated"
            setText("web_search,fetch_url,recall")
            minLines = 2
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        val approvalBox = android.widget.CheckBox(this).apply {
            text = "Require approval for every run"
            isChecked = true
            setTextColor(Theme.TEXT)
            buttonTintList = android.content.res.ColorStateList.valueOf(Theme.TEXT)
        }
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(idBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(descBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(toolsBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(approvalBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            val examples = listOf("web_search", "browser_snapshot", "browser_click", "read_screen", "open_app", "task_add", "remember", "ask_user")
                .filter { ToolRegistry.find(it) != null }
                .joinToString(", ")
            addView(text("Tool names are validated against the live registry. Examples: $examples. Skills cannot add code or bypass approvals.", 11f, Theme.MUTED))
        }
        AlertDialog.Builder(this)
            .setTitle("Create a declarative skill")
            .setMessage("Use a short ID and only supported tool names. New skills are saved disabled. Write-capable tools always require explicit approval.")
            .setView(wrap)
            .setPositiveButton("Save skill") { _, _ ->
                val allowed = toolsBox.text.toString().split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                val candidate = PhoneAiSkill(
                    id = idBox.text.toString().trim().lowercase(Locale.ROOT),
                    version = "1.0.0",
                    description = descBox.text.toString().trim(),
                    allowedTools = allowed,
                    maxCalls = 6,
                    maxDurationMs = 30_000L,
                    requiresApproval = approvalBox.isChecked,
                    enabled = false
                )
                val result = SkillRegistry.register(this, candidate)
                Toast.makeText(this, result.reason, Toast.LENGTH_LONG).show()
                if (result.allowed) {
                    refresh()
                    AlertDialog.Builder(this)
                        .setTitle("Enable " + candidate.id + "?")
                        .setMessage("Enable it only if the purpose and tool allowlist look right.")
                        .setPositiveButton("Enable") { _, _ ->
                            val enabled = SkillRegistry.setEnabled(this, candidate.id, true)
                            Toast.makeText(this, enabled.reason, Toast.LENGTH_SHORT).show()
                            refresh()
                        }
                        .setNegativeButton("Keep disabled", null)
                        .show()
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun avatarDialog() {
        showChoiceDialog("Pick Orion's look", "Choose the visual identity shown in the assistant panel.",
            listOf("Orion · Robot head", "Nova · Friendly face", "Atlas · Tactical visor", "Lumen · Luminous guide", "Ava · Human face", "Kai · Human face"),
            { which ->
                Prefs.setAvatar(this, which)
                refresh()
                Toast.makeText(this, "Saved. Close and reopen the Orion panel to see it.", Toast.LENGTH_LONG).show()
            })
    }

    private fun characterDialog() {
        val profiles = CharacterProfile.all
        val current = Prefs.characterProfile(this)
        val descriptions = mapOf(
            "orion" to "Calm, sharp and quietly witty. Your everyday co-pilot.",
            "nova" to "Warm, attentive and encouraging.",
            "atlas" to "Direct, decisive and focused on action.",
            "lumen" to "Patient explanations without judgment.",
            "cipher" to "Evidence, alternatives and clear uncertainty.",
            "tech" to "Technical specialist for code, Android and debugging.",
            "muse" to "Imaginative concepts and creative options."
        )
        val icons = mapOf(
            "orion" to "spark", "nova" to "voice", "atlas" to "tools",
            "lumen" to "memory", "cipher" to "shield", "tech" to "settings", "muse" to "network"
        )
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(12))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF101010.toInt(), 0xFF171717.toInt(), 0xFF0B0B0B.toInt()))
        }
        outer.addView(text("ORION  /  RESPONSE STYLE", 10f, Theme.TEXT, true).apply {
            letterSpacing = .12f; setPadding(0, 0, 0, dp(7))
        })
        outer.addView(text("Choose your personality", 22f, Theme.TEXT, true))
        outer.addView(text("Changes how Orion communicates, not the AI provider.", 12f, Theme.MUTED).apply {
            setPadding(0, dp(4), 0, dp(12))
        })
        val cards = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var personalityDialog: AlertDialog? = null
        profiles.forEach { profile ->
            val selected = profile.id == current
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(11), dp(10), dp(10), dp(10))
                background = GradientDrawable().apply {
                    setColor(if (selected) 0xFF1B1B1B.toInt() else 0xFF121212.toInt())
                    cornerRadius = dp(13).toFloat()
                    setStroke(dp(1), if (selected) Theme.TEXT else 0x33383838)
                }
                isClickable = true; isFocusable = true
                contentDescription = profile.label + ", " + descriptions[profile.id].orEmpty()
            }
            card.addView(OrionIconView(this).apply {
                icon = icons[profile.id] ?: "spark"
                tint = if (selected) Theme.TEXT else Theme.MUTED
                background = GradientDrawable().apply {
                    setColor(if (selected) 0xFF3A3A3A.toInt() else 0xFF202020.toInt())
                    cornerRadius = dp(11).toFloat()
                    setStroke(dp(1), if (selected) Theme.TEXT else 0x44464646)
                }
                contentDescription = profile.label
            }, LinearLayout.LayoutParams(dp(40), dp(40)).apply { rightMargin = dp(11) })
            val details = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            details.addView(text(profile.label.substringBefore(" — "), 14f, Theme.TEXT, true))
            details.addView(text(descriptions[profile.id].orEmpty(), 11f, Theme.MUTED).apply {
                setPadding(0, dp(3), 0, 0)
            })
            card.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
            if (selected) card.addView(text("ACTIVE", 8f, Theme.TEXT, true).apply {
                gravity = Gravity.CENTER
                letterSpacing = .03f
            }, LinearLayout.LayoutParams(dp(42), dp(28)))
            card.setOnClickListener {
                Prefs.setCharacterProfile(this, profile.id)
                refresh()
                Toast.makeText(this, "Personality saved. New replies will use it.", Toast.LENGTH_SHORT).show()
                personalityDialog?.dismiss()
            }
            cards.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(7) })
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = false
            overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
            addView(cards, -1, -2)
        }
        val height = (resources.displayMetrics.heightPixels - dp(240)).coerceAtLeast(dp(260)).coerceAtMost(dp(500))
        outer.addView(scroll, LinearLayout.LayoutParams(-1, height))
        outer.addView(text("PERSONALITY SAVED ON THIS PHONE", 9f, Theme.MUTED, true).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(2))
        })
        val dialog = AlertDialog.Builder(this).setView(outer).setNegativeButton("CLOSE", null).create()
        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
            dialog.window?.setLayout((resources.displayMetrics.widthPixels - dp(24)).coerceAtMost(dp(460)), -2)
        }
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout((resources.displayMetrics.widthPixels - dp(24)).coerceAtMost(dp(460)), -2)
    }

    private fun describeVoice(x: android.speech.tts.Voice): String {
        val q = if (x.quality >= 400) "high quality" else "standard"
        val net = if (x.isNetworkConnectionRequired) ", online" else ""
        val place = x.locale.displayCountry.ifEmpty { x.locale.displayLanguage }
        return place + " - " + q + net + " - " + x.name.split("-").takeLast(2).joinToString("-")
    }

    private fun voiceDialog() {
        val v = Voice(this)
        Toast.makeText(this, "Loading voices...", Toast.LENGTH_SHORT).show()
        window.decorView.postDelayed({
            val list = v.voiceList()
            if (list.isEmpty()) {
                Toast.makeText(
                    this, "No voices found. Install Speech Services by Google from the Play Store.", Toast.LENGTH_LONG
                ).show()
                v.shutdown()
            } else {
                val labels = ArrayList<String>()
                labels.add("Automatic · Best available")
                for (x in list) labels.add(describeVoice(x))
                showChoiceDialog("Choose Orion's voice", "Select the speech voice used for spoken replies.", labels,
                    { which ->
                        Prefs.setVoiceName(this, if (which == 0) "" else list[which - 1].name)
                        v.refreshVoice()
                        v.speak("Hello. This is how I sound.") { runOnUiThread { v.shutdown() } }
                    },
                    { v.shutdown() })
            }
        }, 1000)
    }

    /** Any OpenAI- or Anthropic-compatible endpoint: name, base URL, model, key. Saved providers appear in every picker. */
    private fun customProviderDialog() {
        fun field(h: String, secret: Boolean = false) = EditText(this).apply {
            hint = h; setSingleLine(true); setTextColor(Theme.TEXT); setHintTextColor(Theme.MUTED)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                (if (secret) InputType.TYPE_TEXT_VARIATION_PASSWORD else 0)
        }
        val name = field("Name (e.g. WusRouter)"); val base = field("Base URL (e.g. https://wusrouter.com/v1)")
        val model = field("Model id (e.g. deepseek-v4.1-flash)"); val key = field("API key (blank if none)", true)
        val anth = android.widget.CheckBox(this).apply { text = "Anthropic-style (/messages) instead of OpenAI-style"; setTextColor(Theme.TEXT) }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(4))
            listOf<View>(name, base, model, key, anth).forEach { addView(it) }
            val existing = Providers.custom
            if (existing.isNotEmpty()) addView(text("Saved: " + existing.joinToString { it.label }, 12f, Theme.MUTED))
        }
        AlertDialog.Builder(this).setTitle("Add a custom API provider").setView(col)
            .setPositiveButton("Save") { _, _ ->
                val id = Prefs.addCustomProvider(this, name.text.toString(), base.text.toString(), model.text.toString(),
                    anth.isChecked, key.text.toString())
                if (id == null) Toast.makeText(this, "Need a name and a URL starting with http(s)://", Toast.LENGTH_LONG).show()
                else {
                    Prefs.setProvider(this, false, id)
                    Toast.makeText(this, "Saved. It is now your chat AI; it also shows in every provider list.", Toast.LENGTH_LONG).show()
                    refresh()
                }
            }
            .setNeutralButton("Remove one") { _, _ ->
                val list = Providers.custom
                if (list.isEmpty()) Toast.makeText(this, "No custom providers saved.", Toast.LENGTH_SHORT).show()
                else AlertDialog.Builder(this).setTitle("Remove which?")
                    .setItems(list.map { it.label }.toTypedArray()) { _, i -> Prefs.removeCustomProvider(this, list[i].id); refresh() }.show()
            }
            .setNegativeButton("Cancel", null).show()
    }

    private fun localDialog(p: Provider) {
        val on = Prefs.hasKey(this, p.id)
        AlertDialog.Builder(this)
            .setTitle("Local AI on this phone")
            .setMessage(
                "Free, unlimited and private. It runs inside Termux, so it is slower and best for plain chat.\n\n" +
                    "Set it up once in Termux:\n" +
                    "1. pkg update && pkg install ollama\n" +
                    "2. ollama serve &\n" +
                    "3. ollama pull llama3.2:3b   (or llama3.2:1b for faster)\n\n" +
                    "Keep Termux open in the background, then tap Turn on here.\n\nNow: " + (if (on) "ON" else "off")
            )
            .setPositiveButton("Turn on") { _, _ ->
                Prefs.setKey(this, p.id, "on")
                Prefs.setProvider(this, false, p.id)
                refresh()
                Toast.makeText(this, "Local AI is now the chat AI. Tap Test the AI.", Toast.LENGTH_LONG).show()
            }
            .setNeutralButton("Turn off") { _, _ ->
                Prefs.setKey(this, p.id, "")
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun nameDialog() {
        val box = EditText(this)
        box.hint = "Your name"
        box.setSingleLine(true)
        box.setText(Prefs.userName(this))
        val wrap = LinearLayout(this)
        wrap.setPadding(dp(20), dp(8), dp(20), 0)
        wrap.addView(box, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        AlertDialog.Builder(this)
            .setTitle("What should Orion call you?")
            .setView(wrap)
            .setPositiveButton("Save") { _, _ ->
                Prefs.setUserName(this, box.text.toString())
                refresh()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun when2(ms: Long): String =
        if (ms <= 0) "" else SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(ms))

    private fun knownLanguagesDialog() {
        val codes = Prefs.knownLanguageLabels.keys.toList()
        val names = codes.map { Prefs.knownLanguageLabels[it] ?: it }.toTypedArray()
        val selected = Prefs.knownLanguages(this).toMutableSet()
        val checked = codes.map { it in selected }.toBooleanArray()
        AlertDialog.Builder(this)
            .setTitle("Languages Orion may speak")
            .setMessage("Orion will be instructed to reply only in selected languages. Spoken pronunciation also depends on the phone having a suitable Text-to-speech voice installed.")
            .setMultiChoiceItems(names, checked) { _, which, isChecked ->
                if (isChecked) selected.add(codes[which]) else selected.remove(codes[which])
            }
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                Prefs.setKnownLanguages(this, selected)
                Toast.makeText(
                    this,
                    "Allowed languages: " + Prefs.knownLanguages(this).mapNotNull { Prefs.knownLanguageLabels[it] }.joinToString(", "),
                    Toast.LENGTH_LONG
                ).show()
            }
            .show()
    }

    private fun routeMemoryDialog() {
        val routes = RouteMemoryStore.summaries(this)
        val wipeLabel = "WIPE ALL ROUTE MEMORY · Permanently delete encrypted route history"
        val items = routes + wipeLabel
        showChoiceDialog(
            "Completed route memory · ${routes.size}",
            "Encrypted on this phone. Orion stores only a sanitized task label and tool sequence, not screen text, tool arguments, results or credentials. Select a route to inspect its summary, or wipe all route history.",
            items,
            { which ->
                if (which == routes.size) {
                    AlertDialog.Builder(this)
                        .setTitle("Wipe route memory?")
                        .setMessage("This permanently deletes Orion's encrypted completed-route history and its device-local encryption key. Long-term preferences and saved tasks are not affected.")
                        .setPositiveButton("WIPE ROUTES") { _, _ ->
                            val ok = RouteMemoryStore.clear(this)
                            Toast.makeText(this, if (ok) "Route memory wiped." else "Could not wipe route memory.", Toast.LENGTH_SHORT).show()
                            routeMemoryDialog()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                } else {
                    showInfoDialog("Saved route", routes[which], "BACK") { routeMemoryDialog() }
                }
            },
            { }
        )
    }

    private fun memoryDialog() {
        val items = MemoryStore.all(this).sortedByDescending { it.updated }
        if (items.isEmpty()) {
            showChoiceDialog("Orion's memory (0)", "Nothing saved yet. Tell Orion things like “remember I prefer short answers”, or add a note here.",
                listOf("Add a memory · Save a preference, fact, or project note"),
                { editMemory(null) },
                { refresh() })
            return
        }
        showChoiceDialog("Orion's memory (${items.size})", "Select a memory to edit. Entries are stored locally on this phone.",
            items.map { "(" + it.category + ") · " + it.text + "  ·  " + when2(it.updated) } +
                listOf("Add memory · Save a new note", "Clear all memories · Permanently delete saved entries"),
            { which ->
                when {
                    which < items.size -> editMemory(items[which])
                    which == items.size -> editMemory(null)
                    else -> AlertDialog.Builder(this)
                        .setTitle("Delete all memories?")
                        .setMessage("Orion will forget everything it saved. This cannot be undone.")
                        .setPositiveButton("Delete all") { _, _ ->
                            MemoryStore.clear(this)
                            refresh()
                            memoryDialog()
                        }
                        .setNegativeButton("Cancel") { _, _ -> memoryDialog() }
                        .show()
                }
            },
            { refresh() })
    }

    private fun editMemory(m: Memory?) {
        val box = EditText(this).apply {
            hint = "What should Orion remember?"
            setText(m?.text ?: "")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            minLines = 3
            setTextColor(Theme.TEXT)
        }
        var selectedCategory = MemoryStore.CATEGORIES.indexOf(m?.category ?: "fact").coerceAtLeast(0)
        lateinit var categoryButton: Button
        categoryButton = button("CATEGORY  ·  " + MemoryStore.CATEGORIES[selectedCategory].uppercase(Locale.ROOT), false) {
            showChoiceDialog("Memory category", "Choose how Orion should classify this note.",
                MemoryStore.CATEGORIES.map { it + " ·  Organize saved context" },
                { which ->
                    selectedCategory = which
                    categoryButton.text = "CATEGORY  ·  " + MemoryStore.CATEGORIES[selectedCategory].uppercase(Locale.ROOT)
                })
        }
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(8))
            background = GradientDrawable().apply { setColor(Theme.BG); cornerRadius = dp(20).toFloat(); setStroke(dp(1), Theme.LINE) }
            addView(text("ORION  /  MEMORY", 10f, Theme.TEXT, true).apply { letterSpacing = .1f; setPadding(0, 0, 0, dp(8)) })
            addView(text(if (m == null) "Add a memory" else "Edit memory", 20f, Theme.TEXT, true))
            addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
            addView(categoryButton, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        }
        val dialog = AlertDialog.Builder(this).setView(wrap)
            .setPositiveButton("SAVE MEMORY") { _, _ ->
                val cat = MemoryStore.CATEGORIES[selectedCategory]
                val t = box.text.toString()
                if (m == null) MemoryStore.add(this, cat, t) else MemoryStore.update(this, m.id, cat, t)
                refresh()
                memoryDialog()
            }
            .setNegativeButton("CANCEL") { _, _ -> memoryDialog() }
            .create()
        if (m != null) dialog.setButton(AlertDialog.BUTTON_NEUTRAL, "DELETE") { _, _ ->
            MemoryStore.delete(this, m.id)
            refresh()
            memoryDialog()
        }
        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
            dialog.window?.setLayout((resources.displayMetrics.widthPixels - dp(24)).coerceAtMost(dp(460)), -2)
        }
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout((resources.displayMetrics.widthPixels - dp(24)).coerceAtMost(dp(460)), -2)
    }

    private fun telegramDialog() {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.setPadding(dp(20), dp(8), dp(20), 0)
        val token = EditText(this)
        token.hint = "BotFather token (stored encrypted)"
        token.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        token.setSingleLine(true)
        val chat = EditText(this)
        chat.hint = "Your private numeric chat ID"
        chat.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        chat.setSingleLine(true)
        wrap.addView(token)
        wrap.addView(chat)
        AlertDialog.Builder(this)
            .setTitle("Telegram bot setup")
            .setMessage("Create a bot with @BotFather, open its private chat, and send /start first. Enter your positive numeric private chat ID (not a group or channel). The token is encrypted on this device and never included in Orion prompts. Old pending messages are discarded when connecting.")
            .setView(wrap)
            .setPositiveButton("Save securely") { _, _ ->
                val result = TelegramBridge.save(this, token.text.toString(), chat.text.toString())
                showInfoDialog("Telegram setup", result)
            }
            .setNeutralButton("Disconnect") { _, _ ->
                TelegramBridge.clear(this)
                Toast.makeText(this, "Telegram settings cleared from this device.", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }



    private fun mcpPairingDialog() {
        val pin = McpConnector.beginPairing(this)
        if (pin.length != 6 || !pin.all { it.isDigit() }) {
            showInfoDialog("MCP pairing", pin)
            return
        }
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.setPadding(dp(20), dp(8), dp(20), 0)
        val code = TextView(this).apply {
            text = "LOCAL CONFIRMATION CODE\n$pin\n\nEnter this same code below within 2 minutes to confirm you intentionally trust this configured endpoint on this device."
            textSize = 18f
            gravity = android.view.Gravity.CENTER
            setPadding(0, dp(12), 0, dp(16))
        }
        val entry = EditText(this).apply {
            hint = "Enter 6-digit code"
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
        }
        wrap.addView(code)
        wrap.addView(entry)
        AlertDialog.Builder(this)
            .setTitle("Approve MCP endpoint")
            .setMessage("This is a local confirmation step, not proof of remote server identity. Use HTTPS and only connect to a server you trust. WebRTC pairing is not available yet.")
            .setView(wrap)
            .setPositiveButton("Confirm pairing") { _, _ ->
                showInfoDialog("MCP pairing", McpConnector.confirmPairing(this, entry.text.toString()))
                recreate()
            }
            .setNeutralButton("Revoke pairing") { _, _ ->
                McpConnector.unpair(this)
                showInfoDialog("MCP pairing", "Local endpoint approval revoked.")
                recreate()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun mcpPermissionsDialog() {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.setPadding(dp(20), dp(8), dp(20), 0)
        val selected = McpConnector.scopes(this).toMutableSet()
        val options = listOf(
            "read" to "Read / search / inspect (always enabled)",
            "write" to "Create / edit / delete / execute",
            "communication" to "Send messages / email / publish",
            "system" to "System / device / settings tools",
            "other" to "Unclassified tools (use cautiously)"
        )
        val boxes = options.map { (scope, label) ->
            android.widget.CheckBox(this).apply {
                text = label
                isChecked = scope in selected
                isEnabled = scope != "read"
                setOnCheckedChangeListener { _, checked ->
                    if (checked) selected.add(scope) else selected.remove(scope)
                }
                wrap.addView(this)
            }
        }
        AlertDialog.Builder(this)
            .setTitle("MCP permissions")
            .setMessage("Choose the categories Orion may call. Read-only stays enabled. Each remote tool call still requires a separate approval, and server tool names are classified conservatively.")
            .setView(wrap)
            .setPositiveButton("Save scopes") { _, _ ->
                showInfoDialog("MCP permissions", McpConnector.setScopes(this, selected))
            }
            .setNeutralButton("Revoke remote access") { _, _ ->
                McpConnector.clear(this)
                showInfoDialog("MCP access revoked", "The saved endpoint, token, and scopes have been cleared.")
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun mcpDialog() {
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        wrap.setPadding(dp(20), dp(8), dp(20), 0)
        val endpoint = EditText(this)
        endpoint.hint = "MCP endpoint URL (HTTPS)"
        endpoint.setText(McpConnector.endpoint(this))
        endpoint.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        endpoint.setSingleLine(true)
        val bearer = EditText(this)
        bearer.hint = "Optional bearer token (encrypted)"
        bearer.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        bearer.setSingleLine(true)
        wrap.addView(endpoint)
        wrap.addView(bearer)
        AlertDialog.Builder(this).setTitle("Remote MCP setup")
            .setMessage("Use only an MCP server you trust. Remote tools can execute actions, so configure least-privilege scopes and approve every call. Use HTTPS; HTTP is allowed only for localhost. Credentials are encrypted with Android Keystore.")
            .setView(wrap)
            .setPositiveButton("Save server") { _, _ ->
                val result = McpConnector.save(this, endpoint.text.toString(), bearer.text.toString())
                showInfoDialog("MCP setup", result)
            }
            .setNeutralButton("Disconnect") { _, _ ->
                McpConnector.clear(this)
                Toast.makeText(this, "MCP server settings cleared.", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Cancel", null).show()
    }


}

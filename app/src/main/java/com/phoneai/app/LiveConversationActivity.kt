package com.phoneai.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.compose.ui.graphics.toArgb

/**
 * Full-screen live-call surface. One black canvas renderer serves both visual styles;
 * voice state and levels come from PhoneAiService/Voice, never a fabricated meter.
 */
class LiveConversationActivity : Activity(), PhoneAiService.MainChatListener {
    override fun attachBaseContext(newBase: android.content.Context) = super.attachBaseContext(OrionCompact.wrap(newBase))

    private lateinit var visual: LiveCallVisualView
    private lateinit var caption: TextView
    private lateinit var status: TextView
    private lateinit var stepChip: TextView
    private var attachedService: PhoneAiService? = null
    private var lastMode = OrbView.Mode.IDLE
    private var listeningRequested = false
    private var autoStarted = false
    private var redirectedToGemini = false
    private val main = Handler(Looper.getMainLooper())
    private val captionFade = Runnable { if (::caption.isInitialized) caption.animate().alpha(0f).setDuration(650L).start() }
    private val clearError = Runnable { if (::visual.isInitialized) visual.errorState = false }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Prefs.geminiLiveEnabled(this)) {
            // GeminiLiveActivity takes ownership of microphone/wake-word coordination.
            // Avoid restarting the wake listener as this routing Activity finishes.
            redirectedToGemini = true
            startActivity(Intent(this, GeminiLiveActivity::class.java))
            finish()
            return
        }
        window.statusBarColor = android.graphics.Color.BLACK
        window.navigationBarColor = android.graphics.Color.BLACK
        applyImmersiveMode()

        // The call screen now opens on the glowing orb; the dot grid and eyes can still be picked in Settings.
        val marks = getSharedPreferences("orion_ui", MODE_PRIVATE)
        if (!marks.getBoolean("call_orb_v2", false)) {
            if (Prefs.liveCallStyle(this) == "dot_matrix") Prefs.setLiveCallStyle(this, "orb")
            marks.edit().putBoolean("call_orb_v2", true).apply()
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(14), dp(12), dp(14), dp(18))
            background = aurora(OrbView.Mode.IDLE)
        }

        fun round(iconName: String, description: String, size: Int, run: () -> Unit) = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            contentDescription = description
            background = OrionGlassViews.surface(this, size / 2)
            OrionGlassViews.press(this)
            addView(OrionIconView(this@LiveConversationActivity).apply { icon = iconName; tint = Theme.TEXT }, LinearLayout.LayoutParams(dp(size * 68 / 100), dp(size * 68 / 100)))
            setOnClickListener { run() }
        }

        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(round("lines", "More call options", 42) { callMenu() }, LinearLayout.LayoutParams(dp(42), dp(42)))
        val pill = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            addView(label(Prefs.orionEntityName(this@LiveConversationActivity), 14f, Theme.TEXT, false))
            addView(OrionIconView(this@LiveConversationActivity).apply { icon = "chevron"; tint = Theme.SILVER }, LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginStart = dp(4) })
            setPadding(dp(18), dp(9), dp(14), dp(9))
            background = OrionGlassViews.surface(this, 22)
            OrionGlassViews.press(this)
            contentDescription = "Call options"
            setOnClickListener { callMenu() }
        }
        top.addView(LinearLayout(this).apply { gravity = Gravity.CENTER; addView(pill) }, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(round("edit", "Type to Orion instead", 42) { backToChat(false) }, LinearLayout.LayoutParams(dp(42), dp(42)))
        root.addView(top, LinearLayout.LayoutParams(-1, -2))

        visual = LiveCallVisualView(this).apply {
            style = LiveCallVisualView.Style.fromPref(Prefs.liveCallStyle(this@LiveConversationActivity))
            onVisualTap = { handleVisualTap() }
            contentDescription = "Live voice visual. Tap to start listening or interrupt the current response."
            isFocusable = true
        }
        root.addView(visual, LinearLayout.LayoutParams(-1, 0, 1f))

        root.addView(label(Prefs.orionEntityName(this), 12f, Theme.MUTED, false).apply { gravity = Gravity.CENTER })
        caption = label("", 19f, Theme.TEXT, false).apply {
            gravity = Gravity.CENTER
            maxLines = 4
            ellipsize = android.text.TextUtils.TruncateAt.END
            setLineSpacing(dp(3).toFloat(), 1f)
            setPadding(dp(10), dp(6), dp(10), dp(4))
            contentDescription = "Live conversation captions"
        }
        root.addView(caption, LinearLayout.LayoutParams(-1, dp(112)))
        say("Hello, I'm here. Tap the orb and talk to me.")

        stepChip = label("", 11f, Theme.SILVER, false).apply {
            gravity = Gravity.CENTER
            visibility = View.GONE
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        root.addView(stepChip, LinearLayout.LayoutParams(-1, -2))

        status = label("Ready  ılı", 13f, Theme.TEXT, false).apply {
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(8), dp(18), dp(8))
            background = OrionGlassViews.surface(this, 20, true)
            contentDescription = "Orion live conversation status"
        }
        root.addView(status, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6); bottomMargin = dp(54) })

        val bar = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        fun place(view: View, width: Int, height: Int, gap: Int) = bar.addView(view, LinearLayout.LayoutParams(dp(width), dp(height)).apply { marginStart = dp(gap) })
        place(round("video", "Start live video so Orion can see through the camera", 46) { startVideo() }, 46, 46, 0)
        place(round("photo", "Take or attach a photo or file", 46) { backToChat(true) }, 46, 46, 8)
        val mic = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            contentDescription = "Talk, pause or interrupt"
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.BL_TR,
                intArrayOf(0xFF34373D.toInt(), 0xFF101113.toInt(), 0xFF26282D.toInt())).apply {
                cornerRadius = dp(27).toFloat()
                setStroke(dp(1), 0x44FFFFFF)
            }
            OrionGlassViews.press(this)
            addView(OrionIconView(this@LiveConversationActivity).apply { icon = "mic"; tint = Theme.TEXT }, LinearLayout.LayoutParams(dp(26), dp(26)))
            setOnClickListener { handleVisualTap() }
        }
        fun stretch() = bar.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        stretch()
        place(mic, 108, 54, 0)
        stretch()
        place(round("wave", "Voice settings", 46) { startActivity(Intent(this, VoiceSettingsActivity::class.java)) }, 46, 46, 0)
        place(round("close", "End live conversation", 46) {
            PhoneAiService.instance?.endLiveConversation()
            listeningRequested = false
            finish()
        }, 46, 46, 8)
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
        applyCharacterStyle()
    }

    private fun aurora(mode: OrbView.Mode) = OrionAuroraDrawable(orionMoodLight(mode, false).toArgb())

    /** The words being said, lit like the reference: a coloured opening, then fading into what comes after. */
    private fun say(text: String) {
        val styled = android.text.SpannableString(text)
        fun paint(from: Int, to: Int, color: Int) {
            if (from < to && from < text.length) styled.setSpan(android.text.style.ForegroundColorSpan(color), from, minOf(to, text.length), 0)
        }
        val first = text.indexOf(' ').let { if (it < 0) text.length else it }
        paint(0, first, OrionUiPalette.accent.toArgb())
        val from = text.indexOf(' ', 18)
        if (from > 0) paint(from, from + 16, OrionUiPalette.accent.toArgb())
        paint(60, 95, 0x99F5F5F5.toInt())
        paint(95, text.length, 0x55F5F5F5)
        caption.text = styled
    }

    /** Everything that is not on the bar, so nothing is lost to the clean look. */
    private fun callMenu() {
        val options = arrayOf("Record the screen", "Read the phone sensors", "Orb look", "Dot grid look", "Eyes look", "Character look", "Settings")
        android.app.AlertDialog.Builder(this).setItems(options) { _, which ->
            when (which) {
                0 -> startActivity(Intent(this, RecordRequestActivity::class.java))
                1 -> {
                    val service = PhoneAiService.instance
                    if (service == null) Toast.makeText(this, "Orion is not running yet.", Toast.LENGTH_SHORT).show()
                    else service.sendFromMainChat(
                        "Read my phone's sensors (light, motion, noise, battery, network) from what you can sense right now and tell me in two short spoken sentences what is going on around the phone.",
                        conversationOnly = false, autoRoute = false, shownText = "Check the sensors")
                }
                2, 3, 4, 5 -> {
                    Prefs.setLiveCallStyle(this, listOf("orb", "dot_matrix", "eyes", "character")[which - 2])
                    recreate()
                }
                else -> startActivity(Intent(this, SettingsActivity::class.java))
            }
        }.show()
    }

    private fun backToChat(pickImage: Boolean) {
        PhoneAiService.instance?.endLiveConversation()
        listeningRequested = false
        val open = Intent(this, MainChatActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        if (pickImage) open.putExtra(MainChatActivity.EXTRA_PICK_IMAGE, true)
        startActivity(open)
        finish()
    }

    /** Video runs on Gemini Live, the one voice route that can watch a camera. */
    private fun startVideo() {
        if (Prefs.key(this, "gemini").isBlank()) {
            Toast.makeText(this, "Live video needs a Gemini key. Add it in Settings.", Toast.LENGTH_LONG).show()
            return
        }
        PhoneAiService.instance?.endLiveConversation()
        listeningRequested = false
        redirectedToGemini = true
        startActivity(Intent(this, GeminiLiveActivity::class.java).putExtra(GeminiLiveActivity.EXTRA_CAMERA, true))
        finish()
    }

    /** Anime character call: the character stage replaces the orb; the orb stays hidden but keeps driving state/mouth. */
    private fun applyCharacterStyle() {
        if (Prefs.liveCallStyle(this) == "character") {
            runCatching { OrionCharacterDock.attach(this, big = true) }
            visual.visibility = View.INVISIBLE
        } else {
            visual.visibility = View.VISIBLE
        }
    }

    @Suppress("DEPRECATION")
    private fun applyImmersiveMode() {
        window.statusBarColor = android.graphics.Color.BLACK
        window.navigationBarColor = android.graphics.Color.BLACK
        window.decorView.systemUiVisibility = (
            View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            )
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyImmersiveMode()
    }

    private fun startVoiceInput() {
        val service = PhoneAiService.instance
        if (service == null) {
            Toast.makeText(this, "Enable Orion's screen access to use phone control.", Toast.LENGTH_LONG).show()
            AccessibilityDisclosure.requestSettings(this)
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 73)
            return
        }
        listeningRequested = true
        service.startLiveConversation()
    }

    private fun handleVisualTap() {
        when (lastMode) {
            OrbView.Mode.SPEAKING -> startVoiceInput()
            OrbView.Mode.LISTENING -> {
                PhoneAiService.instance?.stopVoiceInput()
                listeningRequested = false
            }
            OrbView.Mode.THINKING, OrbView.Mode.ACTING, OrbView.Mode.WAITING_APPROVAL -> {
                PhoneAiService.instance?.endLiveConversation()
                Toast.makeText(this, "Requested interruption. A running phone action may need to finish safely.", Toast.LENGTH_SHORT).show()
            }
            OrbView.Mode.ERROR ->
                Toast.makeText(this, "Task paused — check the last step.", Toast.LENGTH_SHORT).show()
            else -> startVoiceInput()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 73 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) startVoiceInput()
        else if (requestCode == 73) Toast.makeText(this, "Microphone permission is required for live voice.", Toast.LENGTH_LONG).show()
    }

    override fun onResume() {
        super.onResume()
        visual.animationEnabled = true
        visual.invalidate()
        val service = PhoneAiService.instance
        if (service != null && attachedService !== service) {
            attachedService?.detachMainChat(this)
            attachedService = service
            service.attachMainChat(this)
        }
        // Apply a Settings change immediately whenever this live screen resumes.
        visual.style = LiveCallVisualView.Style.fromPref(Prefs.liveCallStyle(this))
        applyCharacterStyle()
        if (!autoStarted && Prefs.hands(this)) {
            autoStarted = true
            visual.post { startVoiceInput() }
        }
    }

    override fun onPause() {
        if (::visual.isInitialized) visual.animationEnabled = false
        super.onPause()
    }

    override fun onStop() {
        attachedService?.detachMainChat(this)
        attachedService = null
        super.onStop()
    }

    override fun onDestroy() {
        main.removeCallbacks(captionFade)
        main.removeCallbacks(clearError)
        if (isFinishing && !redirectedToGemini) PhoneAiService.instance?.endLiveConversation()
        attachedService?.detachMainChat(this)
        attachedService = null
        super.onDestroy()
    }

    override fun onMessage(kind: String, message: String) {
        if (kind == "note") return
        runOnUiThread {
            caption.animate().cancel()
            val spoken = OrionCaptionText.clean(message)
            if (spoken.isNotBlank()) say(spoken)
            caption.alpha = 1f
            main.removeCallbacks(captionFade)
            main.postDelayed(captionFade, 7200L)
        }
    }

    override fun onAudioLevel(level: Float) {
        runOnUiThread { visual.micLevel = level.coerceIn(0f, 1f) }
    }

    override fun onAudioAmplitude(amplitude: Float) {
        runOnUiThread { visual.speechAmplitude = amplitude.coerceIn(0f, 1f) }
    }

    override fun onSpeechWord() {
        runOnUiThread { visual.pulseWord() }
    }

    override fun onStatus(value: String, mode: OrbView.Mode) {
        runOnUiThread {
            lastMode = mode
            visual.mode = mode
            visual.stepText = if (mode == OrbView.Mode.ACTING) value.take(54) else ""
            stepChip.visibility = if (mode == OrbView.Mode.ACTING && value.isNotBlank()) View.VISIBLE else View.GONE
            stepChip.text = value.take(54)
            status.text = when (mode) {
                OrbView.Mode.IDLE -> "Ready  ılı"
                OrbView.Mode.LISTENING -> "Listening  ılı"
                OrbView.Mode.THINKING -> "Thinking  ılı"
                OrbView.Mode.SPEAKING -> "Speaking  ılı"
                OrbView.Mode.ACTING -> "Working  ılı"
                OrbView.Mode.WAITING_APPROVAL -> "Approval  ılı"
                OrbView.Mode.ERROR -> "Error  ılı"
            }
            // The ground follows his state.
            (status.parent as? View)?.let { it.background = aurora(mode) }
            status.setTextColor(if (mode == OrbView.Mode.WAITING_APPROVAL) Theme.WARN else Theme.SILVER)
            val failed = value.contains("error", true) || value.contains("failed", true) ||
                value.contains("could not", true) || value.contains("unavailable", true)
            if (failed) {
                visual.errorState = true
                main.removeCallbacks(clearError)
                main.postDelayed(clearError, 850L)
                say(value)
                caption.alpha = 1f
            }
            if (mode == OrbView.Mode.WAITING_APPROVAL) say(value)
        }
    }

    override fun onTranscriptRestored(messages: List<Pair<String, String>>) {
        // The live call intentionally shows one uncluttered, fading caption rather than a chat card list.
        val latest = messages.lastOrNull() ?: return
        onMessage(latest.first, latest.second)
    }
}

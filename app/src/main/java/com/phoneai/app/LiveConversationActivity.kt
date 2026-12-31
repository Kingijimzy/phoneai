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
    private lateinit var visual: LiveCallVisualView
    private lateinit var caption: TextView
    private lateinit var status: TextView
    private lateinit var stepChip: TextView
    private lateinit var headline: TextView
    private lateinit var micCaption: TextView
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
            setPadding(dp(14), dp(12), dp(14), dp(14))
            // The ground takes the colour of his state.
            background = OrionGlassViews.ambient(this, orionMoodLight(OrbView.Mode.IDLE, false).toArgb())
        }

        status = label("ORION  ·  READY", 11f, Theme.SILVER, true).apply {
            gravity = Gravity.CENTER
            contentDescription = "Orion live conversation status"
            letterSpacing = .16f
            setPadding(dp(16), dp(7), dp(16), dp(7))
        }
        root.addView(status, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(6) })

        caption = label("Ready when you are.", 22f, Theme.TEXT, false).apply {
            typeface = Typeface.SERIF
            gravity = Gravity.BOTTOM or Gravity.START
            maxLines = 8
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(46))
            ellipsize = android.text.TextUtils.TruncateAt.END
            setLineSpacing(dp(4).toFloat(), 1f)
            setPadding(dp(12), dp(8), dp(12), dp(14))
            contentDescription = "Live conversation captions"
        }
        root.addView(caption, LinearLayout.LayoutParams(-1, 0, 1f))

        stepChip = label("", 12f, Theme.SILVER, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(13), dp(7), dp(13), dp(7))
            visibility = View.GONE
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        root.addView(stepChip, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL })

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = OrionGlassViews.surface(this, 34, true)
            setPadding(dp(8), dp(20), dp(8), dp(14))
        }
        headline = label("Tap to talk.", 24f, Theme.TEXT, false).apply { typeface = Typeface.SERIF; gravity = Gravity.CENTER }
        panel.addView(headline, LinearLayout.LayoutParams(-1, -2))

        visual = LiveCallVisualView(this).apply {
            style = LiveCallVisualView.Style.fromPref(Prefs.liveCallStyle(this@LiveConversationActivity))
            onVisualTap = { handleVisualTap() }
            contentDescription = "Live voice visual. Tap to start listening or interrupt the current response."
            isFocusable = true
        }
        val tall = (resources.displayMetrics.heightPixels * .30f).toInt()
        panel.addView(visual, LinearLayout.LayoutParams(-1, tall))

        micCaption = label("Tap the orb to talk", 12f, Theme.MUTED, false).apply { gravity = Gravity.CENTER }
        panel.addView(micCaption, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })

        fun action(iconName: String, name: String, description: String, run: () -> Unit) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            isClickable = true
            isFocusable = true
            contentDescription = description
            OrionGlassViews.press(this)
            val circle = LinearLayout(this@LiveConversationActivity).apply {
                gravity = Gravity.CENTER
                background = OrionGlassViews.surface(this, 24)
                isDuplicateParentStateEnabled = true
                addView(OrionIconView(this@LiveConversationActivity).apply { icon = iconName; tint = Theme.TEXT; contentDescription = null }, LinearLayout.LayoutParams(dp(21), dp(21)))
            }
            addView(circle, LinearLayout.LayoutParams(dp(48), dp(48)))
            addView(label(name, 10f, Theme.MUTED, false).apply { gravity = Gravity.CENTER; setPadding(0, dp(5), 0, 0); maxLines = 1 })
            setOnClickListener { run() }
        }
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun put(view: View) = actions.addView(view, LinearLayout.LayoutParams(0, -2, 1f))
        put(action("video", "Video", "Start live video so Orion can see through the camera") { startVideo() })
        put(action("record", "Record", "Record the screen") {
            startActivity(Intent(this@LiveConversationActivity, RecordRequestActivity::class.java))
        })
        put(action("photo", "Photo", "Take or attach a photo or file") { backToChat(true) })
        put(action("radar", "Sensors", "Ask Orion to read the phone sensors") {
            val service = PhoneAiService.instance
            if (service == null) Toast.makeText(this@LiveConversationActivity, "Orion is not running yet.", Toast.LENGTH_SHORT).show()
            else service.sendFromMainChat(
                "Read my phone's sensors (light, motion, noise, battery, network) from what you can sense right now and tell me in two short spoken sentences what is going on around the phone.",
                conversationOnly = false, autoRoute = false, shownText = "Check the sensors")
        })
        put(action("edit", "Type", "Type to Orion instead") { backToChat(false) })
        put(action("close", "End", "End live conversation") {
            PhoneAiService.instance?.endLiveConversation()
            listeningRequested = false
            finish()
        })
        panel.addView(actions, LinearLayout.LayoutParams(-1, -2))
        root.addView(panel, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
        applyCharacterStyle()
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
        runOnUiThread {
            caption.animate().cancel()
            val spoken = OrionCaptionText.clean(message)
            if (spoken.isNotBlank()) caption.text = spoken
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
            status.text = "ORION  ·  " + when (mode) {
                OrbView.Mode.IDLE -> "READY"
                OrbView.Mode.LISTENING -> "LISTENING"
                OrbView.Mode.THINKING -> "THINKING"
                OrbView.Mode.SPEAKING -> "SPEAKING"
                OrbView.Mode.ACTING -> "WORKING"
                OrbView.Mode.WAITING_APPROVAL -> "APPROVAL"
                OrbView.Mode.ERROR -> "ERROR"
            }
            // The ground follows his state.
            (status.parent as? View)?.let { it.background = OrionGlassViews.ambient(it, orionMoodLight(mode, false).toArgb()) }
            status.setTextColor(if (mode == OrbView.Mode.WAITING_APPROVAL) Theme.WARN else Theme.SILVER)
            headline.text = when (mode) {
                OrbView.Mode.IDLE -> "Tap to talk."
                OrbView.Mode.LISTENING -> "I'm listening."
                OrbView.Mode.THINKING -> "Thinking."
                OrbView.Mode.SPEAKING -> "Speaking."
                OrbView.Mode.ACTING -> "Working on it."
                OrbView.Mode.WAITING_APPROVAL -> "I need your yes."
                OrbView.Mode.ERROR -> "Something went wrong."
            }
            micCaption.text = when (mode) {
                OrbView.Mode.LISTENING -> "Tap the orb to pause"
                OrbView.Mode.SPEAKING -> "Tap the orb to interrupt"
                else -> "Tap the orb to talk"
            }
            val failed = value.contains("error", true) || value.contains("failed", true) ||
                value.contains("could not", true) || value.contains("unavailable", true)
            if (failed) {
                visual.errorState = true
                main.removeCallbacks(clearError)
                main.postDelayed(clearError, 850L)
                caption.text = value
                caption.alpha = 1f
            }
            if (mode == OrbView.Mode.WAITING_APPROVAL) caption.text = value
        }
    }

    override fun onTranscriptRestored(messages: List<Pair<String, String>>) {
        // The live call intentionally shows one uncluttered, fading caption rather than a chat card list.
        val latest = messages.lastOrNull() ?: return
        onMessage(latest.first, latest.second)
    }
}

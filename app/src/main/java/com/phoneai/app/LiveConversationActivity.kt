package com.phoneai.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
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
    private lateinit var micButton: LinearLayout
    private lateinit var micIcon: OrionIconView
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

    private fun round(fill: Int, stroke: Int, radius: Int) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(fill)
        cornerRadius = dp(radius).toFloat()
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

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(22), dp(12), dp(22), dp(12))
            // The orb and the words are the screen; the ground takes the colour of his state.
            background = OrionGlassViews.ambient(this, orionMoodLight(OrbView.Mode.IDLE, false).toArgb())
        }

        status = label("ORION  ·  READY", 11f, Theme.SILVER, true).apply {
            gravity = Gravity.CENTER
            contentDescription = "Orion live conversation status"
            letterSpacing = .16f
        }
        status.background = OrionGlassViews.surface(status, 22, true)
        status.setPadding(dp(16), dp(7), dp(16), dp(7))
        root.addView(status, LinearLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = dp(6)
            bottomMargin = dp(4)
        })

        visual = LiveCallVisualView(this).apply {
            style = LiveCallVisualView.Style.fromPref(Prefs.liveCallStyle(this@LiveConversationActivity))
            onVisualTap = { handleVisualTap() }
            contentDescription = "Live voice visual. Tap to start listening or interrupt the current response."
            isFocusable = true
        }
        // Glass halo behind the orb: a soft silver radial that reads as a lens, not a flat black canvas.
        visual.background = GradientDrawable().apply {
            gradientType = GradientDrawable.RADIAL_GRADIENT
            gradientRadius = dp(210).toFloat()
            setGradientCenter(.5f, .5f)
            colors = intArrayOf(0x2ABFC5CC, 0x0ABFC5CC, 0x00000000)
        }
        root.addView(visual, LinearLayout.LayoutParams(-1, 0, 1f))

        stepChip = label("", 12f, Theme.SILVER, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(13), dp(7), dp(13), dp(7))
            background = OrionGlassViews.surface(this, 18)
            visibility = View.GONE
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        root.addView(stepChip, LinearLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.CENTER
            bottomMargin = dp(8)
        })

        caption = label("Ready when you are.", 26f, Theme.TEXT, false).apply {
            typeface = Typeface.SERIF
            gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            maxLines = 6
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(46))
            ellipsize = android.text.TextUtils.TruncateAt.END
            setLineSpacing(dp(3).toFloat(), 1f)
            alpha = .88f
            setPadding(dp(4), dp(8), dp(4), dp(9))
            contentDescription = "Live conversation captions"
        }
        // Older lines dim, the newest line bright, so the eye follows what is being said now.
        caption.addOnLayoutChangeListener { v, _, top, _, bottom, _, _, _, _ ->
            (v as TextView).paint.shader = android.graphics.LinearGradient(
                0f, 0f, 0f, (bottom - top).toFloat().coerceAtLeast(1f),
                intArrayOf(0x66FFFFFF, 0xFFFFFFFF.toInt()), null, android.graphics.Shader.TileMode.CLAMP)
            v.invalidate()
        }
        // A share of the height, not a fixed block, so small and turned screens keep the orb and the controls.
        root.addView(caption, LinearLayout.LayoutParams(-1, 0, .42f))

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = OrionGlassViews.surface(this, 40, true)
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
        fun roundButton(iconName: String, description: String, action: () -> Unit) = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = OrionGlassViews.surface(this, 28)
            OrionGlassViews.press(this)
            isClickable = true
            isFocusable = true
            contentDescription = description
            addView(OrionIconView(this@LiveConversationActivity).apply {
                icon = iconName
                tint = Theme.TEXT
                contentDescription = null
            }, LinearLayout.LayoutParams(dp(24), dp(24)))
            setOnClickListener { action() }
        }
        controls.addView(roundButton("photo", "Take or attach a photo or file") {
            PhoneAiService.instance?.endLiveConversation()
            listeningRequested = false
            startActivity(Intent(this@LiveConversationActivity, MainChatActivity::class.java)
                .putExtra(MainChatActivity.EXTRA_PICK_IMAGE, true)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            finish()
        }, LinearLayout.LayoutParams(dp(56), dp(56)))

        controls.addView(roundButton("edit", "Type to Orion instead") {
            PhoneAiService.instance?.endLiveConversation()
            listeningRequested = false
            startActivity(Intent(this@LiveConversationActivity, MainChatActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            finish()
        }, LinearLayout.LayoutParams(dp(56), dp(56)).apply { marginStart = dp(10) })

        micButton = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = round(Theme.SILVER, 0, 30)
            isClickable = true
            isFocusable = true
            contentDescription = "Start voice input"
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> view.animate().scaleX(.97f).scaleY(.97f).setDuration(Theme.MOTION_PRESS_MS.toLong()).start()
                    android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> view.animate().scaleX(1f).scaleY(1f).setDuration(Theme.MOTION_PRESS_MS.toLong()).start()
                }
                false
            }
            micIcon = OrionIconView(this@LiveConversationActivity).apply {
                icon = "mic"
                tint = android.graphics.Color.BLACK
                contentDescription = null
            }
            addView(micIcon, LinearLayout.LayoutParams(dp(26), dp(26)))
            micCaption = label("MIC", 12f, android.graphics.Color.BLACK, true).apply {
                letterSpacing = .08f
                setPadding(dp(8), 0, 0, 0)
            }
            addView(micCaption)
            setOnClickListener { handleMicTap() }
        }
        controls.addView(micButton, LinearLayout.LayoutParams(0, dp(60), 1f).apply {
            marginStart = dp(12)
            marginEnd = dp(12)
        })

        controls.addView(roundButton("close", "End live conversation") {
            PhoneAiService.instance?.endLiveConversation()
            listeningRequested = false
            finish()
        }, LinearLayout.LayoutParams(dp(56), dp(56)))
        // Real actions only: record the screen (Android's own permission popup) and ask Orion to read the phone's sensors.
        fun pill(iconName: String, text: String, description: String, action: () -> Unit) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = OrionGlassViews.surface(this, 22)
            OrionGlassViews.press(this)
            setPadding(dp(16), 0, dp(18), 0)
            isClickable = true
            isFocusable = true
            contentDescription = description
            addView(OrionIconView(this@LiveConversationActivity).apply { icon = iconName; tint = Theme.TEXT; contentDescription = null }, LinearLayout.LayoutParams(dp(20), dp(20)))
            addView(label(text, 12f, Theme.TEXT, true).apply { setPadding(dp(8), 0, 0, 0) })
            setOnClickListener { action() }
        }
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        actions.addView(pill("record", "Record screen", "Record the screen") {
            startActivity(Intent(this@LiveConversationActivity, RecordRequestActivity::class.java))
        }, LinearLayout.LayoutParams(-2, dp(44)))
        actions.addView(pill("radar", "Sensors", "Ask Orion to read the phone sensors") {
            val service = PhoneAiService.instance
            if (service == null) Toast.makeText(this@LiveConversationActivity, "Orion is not running yet.", Toast.LENGTH_SHORT).show()
            else service.sendFromMainChat(
                "Read my phone's sensors (light, motion, noise, battery, network) from what you can sense right now and tell me in two short spoken sentences what is going on around the phone.",
                conversationOnly = false, autoRoute = false, shownText = "Check the sensors")
        }, LinearLayout.LayoutParams(-2, dp(44)).apply { marginStart = dp(10) })
        root.addView(actions, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(10) })
        root.addView(controls, LinearLayout.LayoutParams(-1, -2))
        setContentView(root)
        applyCharacterStyle()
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

    private fun control(iconName: String, captionText: String, fill: Int, stroke: Int, action: () -> Unit): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            contentDescription = captionText
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    android.view.MotionEvent.ACTION_DOWN -> view.animate().scaleX(.97f).scaleY(.97f).setDuration(Theme.MOTION_PRESS_MS.toLong()).start()
                    android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> view.animate().scaleX(1f).scaleY(1f).setDuration(Theme.MOTION_PRESS_MS.toLong()).start()
                }
                false
            }
            val iconBox = LinearLayout(this@LiveConversationActivity).apply {
                gravity = Gravity.CENTER
                background = round(fill, stroke, 24)
                addView(OrionIconView(this@LiveConversationActivity).apply {
                    icon = iconName
                    tint = if (captionText == "END") Theme.TEXT else Theme.TEXT
                    contentDescription = null
                }, LinearLayout.LayoutParams(dp(23), dp(23)))
            }
            addView(iconBox, LinearLayout.LayoutParams(dp(52), dp(52)))
            addView(label(captionText, 10f, Theme.MUTED, true).apply {
                gravity = Gravity.CENTER
                letterSpacing = .07f
                setPadding(0, dp(6), 0, 0)
            })
            setOnClickListener { action() }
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

    private fun handleMicTap() {
        when (lastMode) {
            OrbView.Mode.LISTENING -> {
                PhoneAiService.instance?.stopVoiceInput()
                listeningRequested = false
            }
            OrbView.Mode.SPEAKING -> startVoiceInput()
            OrbView.Mode.THINKING, OrbView.Mode.ACTING, OrbView.Mode.WAITING_APPROVAL ->
                Toast.makeText(this, "Orion is handling the current step.", Toast.LENGTH_SHORT).show()
            OrbView.Mode.ERROR ->
                Toast.makeText(this, "Task paused — check the last step.", Toast.LENGTH_SHORT).show()
            else -> startVoiceInput()
        }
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
            micIcon.icon = if (mode == OrbView.Mode.LISTENING) "pause" else if (mode == OrbView.Mode.SPEAKING) "mic" else "mic"
            micCaption.text = when (mode) {
                OrbView.Mode.LISTENING -> "PAUSE"
                OrbView.Mode.SPEAKING -> "INTERRUPT"
                else -> "MIC"
            }
            micButton.contentDescription = when (mode) {
                OrbView.Mode.LISTENING -> "Stop listening"
                OrbView.Mode.SPEAKING -> "Interrupt Orion and speak"
                else -> "Start voice input"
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

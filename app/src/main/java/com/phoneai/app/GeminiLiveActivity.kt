package com.phoneai.app

import androidx.compose.ui.graphics.toArgb
import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** Optional short-lived, quota-visible Gemini Live conversation. Voice is the ears and mouth; real work goes through ask_orion to Orion's one agent and tool registry. */
internal class GeminiLiveActivity : Activity(), GeminiLiveSession.Listener, PhoneAiService.MainChatListener {
    override fun attachBaseContext(newBase: android.content.Context) = super.attachBaseContext(OrionCompact.wrap(newBase))

    private lateinit var visual: LiveCallVisualView
    private lateinit var statusView: TextView
    private lateinit var transcriptView: TextView
    private lateinit var usageView: TextView
    private lateinit var micButton: TextView
    private lateinit var pttButton: TextView
    private var pushToTalk = false
    private lateinit var endButton: TextView
    private lateinit var standardModeButton: TextView

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var session: GeminiLiveSession? = null
    @Volatile private var orionVoice: Voice? = null
    @Volatile private var liveConversationId: String? = null
    private var attachedService: PhoneAiService? = null
    @Volatile private var active = false
    @Volatile private var liveConnected = false
    @Volatile private var microphoneEnabled = true
    @Volatile private var quotaWarningAccepted = false
    private val liveCamera by lazy { OrionLiveCamera(this) }
    private var cameraMode = 0 // 0 off, 1 back, 2 front
    private var videoMode = false
    private var preview: android.view.TextureView? = null
    private var previewSurface: android.view.Surface? = null
    private lateinit var cameraButton: TextView
    private val transcripts = ArrayDeque<String>()
    @Volatile private var lastHandoffCommand = ""
    @Volatile private var pendingWakeTranscript = false

    private val sessionLimit = Runnable {
        if (active) {
            session?.stop()
            session = null
            orionVoice?.stopSpeaking()
            active = false
            visual.mode = OrbView.Mode.IDLE
            visual.speechAmplitude = 0f
            statusView.text = "SESSION LIMIT REACHED"
            transcriptView.text = "The five-minute Gemini Live session limit has been reached. End this call or start another session after reviewing the quota warning."
            Toast.makeText(this, "Gemini Live session ended at the five-minute limit.", Toast.LENGTH_LONG).show()
            updateControls()
        }
    }

    private val connectTimeout = Runnable {
        if (active && !liveConnected) {
            session?.stop()
            session = null
            active = false
            visual.mode = OrbView.Mode.IDLE
            statusView.text = "CONNECTION TIMEOUT"
            transcriptView.text = "Gemini Live did not finish connecting. Check the network and Gemini API access before retrying."
            updateControls()
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false) =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            gravity = Gravity.CENTER
            if (bold) typeface = android.graphics.Typeface.DEFAULT_BOLD
        }

    private fun control(text: String, primary: Boolean = false, action: () -> Unit): TextView =
        label(text, 13f, if (primary) Color.BLACK else Theme.TEXT, true).apply {
            minHeight = dp(48)
            setPadding(dp(18), dp(10), dp(18), dp(10))
            background = if (primary) GradientDrawable().apply { cornerRadius = dp(24).toFloat(); setColor(Theme.SILVER) } else OrionGlassViews.surface(this, 24)
            OrionGlassViews.press(this)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(22), dp(18), dp(22), dp(20))
            background = OrionGlassViews.ambient(this, orionMoodLight(OrbView.Mode.LISTENING, false).toArgb())
        }
        root.addView(label("ORION  ·  GEMINI LIVE", 11f, Theme.SILVER, true),
            LinearLayout.LayoutParams(-1, dp(32)))
        statusView = label("READY · NOT STREAMING", 11f, 0xFFBDBDBD.toInt(), true)
        root.addView(statusView, LinearLayout.LayoutParams(-1, dp(28)))

        visual = LiveCallVisualView(this).apply {
            style = LiveCallVisualView.Style.fromPref(Prefs.liveCallStyle(this@GeminiLiveActivity))
            mode = OrbView.Mode.IDLE
            contentDescription = "Gemini Live voice visualization"
            onVisualTap = { toggleMicrophone() }
        }
        root.addView(visual, LinearLayout.LayoutParams(-1, 0, 1f))

        transcriptView = label(
            "Gemini Live is an optional network voice mode. No microphone audio is streamed until you accept the quota warning.",
            17f, Theme.TEXT, true
        ).apply {
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            maxLines = 5
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(dp(4), dp(8), dp(4), dp(8))
        }
        root.addView(transcriptView, LinearLayout.LayoutParams(-1, dp(130)))

        usageView = label("No live session started · quota not yet used by this screen", 11f, 0xFF9B9B9B.toInt())
        usageView.maxLines = 2
        usageView.setPadding(dp(4), dp(6), dp(4), dp(8))
        root.addView(usageView, LinearLayout.LayoutParams(-1, dp(48)))

        micButton = control("Start microphone", true) { toggleMicrophone() }
        endButton = control("End call") { endCall(returnToStandard = false) }
        pttButton = control("Push to talk: off") { togglePushToTalk() }
        micButton.setOnTouchListener { v, ev ->
            if (!pushToTalk || !active) return@setOnTouchListener false
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { microphoneEnabled = true; session?.setMicrophoneEnabled(true); visual.mode = OrbView.Mode.LISTENING; updateControls(); true }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> { microphoneEnabled = false; session?.setMicrophoneEnabled(false); visual.mode = OrbView.Mode.IDLE; updateControls(); true }
                else -> true
            }
        }
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        controls.addView(micButton, LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(8)
        })
        controls.addView(endButton, LinearLayout.LayoutParams(0, android.view.ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginStart = dp(8)
        })
        root.addView(controls, LinearLayout.LayoutParams(-1, android.view.ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(pttButton, LinearLayout.LayoutParams(-1, android.view.ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        cameraButton = control("Camera: off") { cycleCamera() }
        root.addView(cameraButton, LinearLayout.LayoutParams(-1, android.view.ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        standardModeButton = label("Switch to standard Orion voice", 12f, Theme.SILVER, true).apply {
            setPadding(dp(10), dp(12), dp(10), dp(8))
            isClickable = true
            isFocusable = true
            setOnClickListener { endCall(returnToStandard = true) }
        }
        root.addView(standardModeButton, LinearLayout.LayoutParams(-1, dp(44)))

        root.addView(label("Ask Orion to do things out loud · calls reconnect up to 40 min · daily Live budget applies", 10f, 0xFF787878.toInt()),
            LinearLayout.LayoutParams(-1, dp(30)))
        videoMode = intent.getBooleanExtra(EXTRA_CAMERA, false)
        if (videoMode) setContentView(overCamera(root, listOf(usageView, pttButton, standardModeButton))) else setContentView(root)
        if (!videoMode) runCatching {
            OrionCharacterDock.attach(this, big = true)
            // In a live call she replaces the orb: same state, same voice, her body.
            if (OrionAppearance.inCall) visual.visibility = View.INVISIBLE
        }

        val key = Prefs.key(this, "gemini")
        if (key.isBlank()) {
            AlertDialog.Builder(this)
                .setTitle("Gemini API key required")
                .setMessage("Add your own Gemini API key in Orion Settings before enabling Gemini Live. The key is stored by Orion's encrypted credential vault.")
                .setPositiveButton("Open Settings") { _, _ ->
                    startActivity(Intent(this, SettingsActivity::class.java))
                    finish()
                }
                .setNegativeButton("Cancel") { _, _ -> finish() }
                .setOnCancelListener { finish() }
                .show()
            return
        }
        orionVoice = Voice(this).apply {
            onSpeaking = { speaking ->
                session?.setLocalSpeechActive(speaking)
                if (::visual.isInitialized) {
                    visual.speechAmplitude = if (speaking) visual.speechAmplitude else 0f
                    visual.mode = if (speaking) OrbView.Mode.SPEAKING
                        else if (active && microphoneEnabled) OrbView.Mode.LISTENING else OrbView.Mode.IDLE
                }
            }
            onAudioAmplitude = { level ->
                if (::visual.isInitialized && active) {
                    visual.speechAmplitude = level.coerceIn(0f, 1f)
                    if (level > 0.006f) visual.mode = OrbView.Mode.SPEAKING
                }
            }
            onProblem = { problem ->
                runOnUiThread { if (!isFinishing) Toast.makeText(this@GeminiLiveActivity, problem, Toast.LENGTH_LONG).show() }
            }
        }
        ensureMicrophoneThenWarn()
    }

    /** The camera fills the screen; only the words and the call controls lie over it. */
    private fun overCamera(panel: LinearLayout, extras: List<View>): View {
        val frame = android.widget.FrameLayout(this)
        frame.setBackgroundColor(Color.BLACK)
        val view = android.view.TextureView(this)
        preview = view
        view.surfaceTextureListener = object : android.view.TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(texture: android.graphics.SurfaceTexture, width: Int, height: Int) {
                texture.setDefaultBufferSize(1280, 720)
                previewSurface = android.view.Surface(texture)
                openVideo()
            }
            override fun onSurfaceTextureSizeChanged(texture: android.graphics.SurfaceTexture, width: Int, height: Int) {}
            override fun onSurfaceTextureDestroyed(texture: android.graphics.SurfaceTexture): Boolean {
                liveCamera.stop(); cameraMode = 0; previewSurface?.release(); previewSurface = null
                return true
            }
            override fun onSurfaceTextureUpdated(texture: android.graphics.SurfaceTexture) {}
        }
        // Portrait picture, 9:16, wide enough to fill the screen.
        val screen = resources.displayMetrics
        val height = maxOf(screen.heightPixels, screen.widthPixels * 16 / 9)
        frame.addView(view, android.widget.FrameLayout.LayoutParams(height * 9 / 16, height, Gravity.CENTER))
        panel.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x55000000, 0, 0, 0xDD000000.toInt()))
        visual.visibility = View.INVISIBLE
        extras.forEach { it.visibility = View.GONE }
        frame.addView(panel, android.widget.FrameLayout.LayoutParams(-1, -1))
        return frame
    }

    private fun openVideo() {
        if (!videoMode || cameraMode != 0 || previewSurface == null || !liveCamera.hasPermission()) return
        cameraMode = 1
        applyCamera()
    }

    private fun ensureMicrophoneThenWarn() {
        if (videoMode && !liveCamera.hasPermission()) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA), REQUEST_MIC)
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            showQuotaWarning()
        } else {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
        }
    }

    @Deprecated("Use Activity Result APIs after app's minimum API level is raised.")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 61) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED && (active || videoMode)) { cameraMode = 1; applyCamera() }
            return
        }
        if (requestCode != REQUEST_MIC) return
        openVideo()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            showQuotaWarning()
        } else {
            statusView.text = "MICROPHONE PERMISSION REQUIRED"
            transcriptView.text = "Gemini Live needs microphone access to stream voice. Nothing was sent. Enable microphone permission to use this optional mode."
            AlertDialog.Builder(this)
                .setTitle("Microphone permission is off")
                .setMessage("No audio has been sent. Grant microphone permission to start Gemini Live.")
                .setPositiveButton("OK") { _, _ -> finish() }
                .setOnCancelListener { finish() }
                .show()
        }
    }

    private fun showQuotaWarning() {
        if (isFinishing || quotaWarningAccepted) return
        AlertDialog.Builder(this)
            .setTitle("Before starting Gemini Live")
            .setMessage(
                GeminiLivePolicy.QUOTA_WARNING +
                    "\n\nYour microphone audio and conversation will be sent to Google's Gemini Live service. " +
                    "The original API key is used only to request a single-use, short-lived session token. " +
                    "No Orion phone-control tools are available in this mode."
            )
            .setPositiveButton("Accept and start (5 min max)") { _, _ ->
                quotaWarningAccepted = true
                startSession()
            }
            .setNegativeButton("Cancel") { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun startSession() {
        if (active || isFinishing) return
        // The user's confirmation applies to this session only. Any reconnect/retry must show
        // the quota/privacy warning again before another microphone stream is started.
        quotaWarningAccepted = false
        val key = Prefs.key(this, "gemini")
        if (key.isBlank()) {
            statusView.text = "GEMINI KEY NOT AVAILABLE"
            Toast.makeText(this, "Add a Gemini key in Settings.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        val usedMs = GeminiLiveBudget.usedToday(this)
        val budget = GeminiLiveBudget.budgetMinutes(this)
        if (GeminiLiveBudget.remainingMs(usedMs, budget) <= 0L) {
            Toast.makeText(this, "Today's Live budget ($budget min) is used up. Orion's normal voice still works.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        sessionBudgetLimitMs = GeminiLiveBudget.sessionLimitMs(usedMs, budget)
        sessionStartedMs = System.currentTimeMillis()
        liveConversationId = ChatHistoryStore.activeSessionId(this)
        active = true
        liveConnected = false
        microphoneEnabled = !pushToTalk
        visual.mode = OrbView.Mode.THINKING
        statusView.text = "CONNECTING · QUOTA MAY APPLY"
        transcriptView.text = "Connecting securely with a short-lived session token…"
        updateControls()
        main.removeCallbacks(sessionLimit)
        main.removeCallbacks(connectTimeout)
        main.postDelayed(sessionLimit, sessionBudgetLimitMs)
        main.postDelayed(connectTimeout, CONNECT_TIMEOUT_MS)
        session = GeminiLiveSession(this, key, this).also { it.start() }
        main.removeCallbacks(counterTick)
        main.post(counterTick)
    }

    private val counterTick = object : Runnable {
        override fun run() {
            if (!active || isFinishing) return
            val elapsed = (System.currentTimeMillis() - sessionStartedMs).coerceAtLeast(0L)
            val left = GeminiLiveBudget.remainingMs(GeminiLiveBudget.usedToday(this@GeminiLiveActivity) + elapsed, GeminiLiveBudget.budgetMinutes(this@GeminiLiveActivity))
            usageView.text = GeminiLivePolicy.counterText(elapsed, left)
            main.postDelayed(this, 1000)
        }
    }

    private fun togglePushToTalk() {
        pushToTalk = !pushToTalk
        pttButton.text = if (pushToTalk) "Push to talk: on (hold the button to speak)" else "Push to talk: off"
        if (active) {
            microphoneEnabled = !pushToTalk
            session?.setMicrophoneEnabled(microphoneEnabled)
            visual.mode = if (microphoneEnabled) OrbView.Mode.LISTENING else OrbView.Mode.IDLE
        }
        updateControls()
    }

    private fun toggleMicrophone() {
        if (!active) {
            if (quotaWarningAccepted) startSession() else showQuotaWarning()
            return
        }
        if (pushToTalk) return
        microphoneEnabled = !microphoneEnabled
        session?.setMicrophoneEnabled(microphoneEnabled)
        visual.mode = if (microphoneEnabled) OrbView.Mode.LISTENING else OrbView.Mode.IDLE
        statusView.text = if (microphoneEnabled) "MICROPHONE ON · GEMINI LIVE" else "MICROPHONE MUTED"
        updateControls()
    }

    /** Off, then back camera, then front camera. Frames go to the live session about once a second. */
    private fun cycleCamera() {
        if (!active && !videoMode) { Toast.makeText(this, "Start the call first, then turn the camera on.", Toast.LENGTH_SHORT).show(); return }
        if (!liveCamera.hasPermission()) {
            requestPermissions(arrayOf(android.Manifest.permission.CAMERA), 61)
            return
        }
        cameraMode = (cameraMode + 1) % 3
        applyCamera()
    }

    private fun applyCamera() {
        liveCamera.stop()
        if (cameraMode == 0) { cameraButton.text = "Camera: off"; return }
        val facing = if (cameraMode == 1) OrionLiveCamera.Facing.BACK else OrionLiveCamera.Facing.FRONT
        val problem = liveCamera.start(facing, { jpeg -> session?.sendVideoFrame(jpeg) }, { reason ->
            runOnUiThread { cameraMode = 0; cameraButton.text = "Camera: off"; Toast.makeText(this, reason, Toast.LENGTH_LONG).show() }
        }, previewSurface)
        if (problem.isNotEmpty()) { cameraMode = 0; cameraButton.text = "Camera: off"; Toast.makeText(this, problem, Toast.LENGTH_LONG).show(); return }
        cameraButton.text = if (cameraMode == 1) "Camera: back · live" else "Camera: front · live"
    }

    private fun endCall(returnToStandard: Boolean) {
        cameraMode = 0; if (::cameraButton.isInitialized) cameraButton.text = "Camera: off"; liveCamera.stop()
        if (sessionStartedMs > 0L) GeminiLiveBudget.record(this, System.currentTimeMillis() - sessionStartedMs)
        sessionStartedMs = 0L
        main.removeCallbacks(counterTick)
        main.removeCallbacks(sessionLimit)
        main.removeCallbacks(connectTimeout)
        session?.stop()
        session = null
        orionVoice?.stopSpeaking()
        active = false
        visual.mode = OrbView.Mode.IDLE
        liveConnected = false
        statusView.text = if (returnToStandard) "STANDARD ORION MODE" else "CALL ENDED"
        updateControls()
        if (returnToStandard) {
            Prefs.setGeminiLiveEnabled(this, false)
            Toast.makeText(this, "Standard Orion live-call mode is restored.", Toast.LENGTH_SHORT).show()
        }
        finish()
    }

    private fun updateControls() {
        if (!::micButton.isInitialized || !::endButton.isInitialized) return
        micButton.text = when {
            !active -> "Start microphone"
            pushToTalk -> if (microphoneEnabled) "Listening…" else "Hold to talk"
            microphoneEnabled -> "Mute microphone"
            else -> "Resume microphone"
        }
        endButton.text = "End call"
        endButton.alpha = if (active) 1f else .65f
    }

    override fun onStatus(message: String) {
        runOnUiThread {
            if (isFinishing) return@runOnUiThread
            statusView.text = message.uppercase().take(90)
            visual.mode = if (orionVoice?.isSpeaking() == true) OrbView.Mode.SPEAKING else when {
                message.contains("connect", true) || message.contains("thinking", true) || message.contains("preparing", true) -> OrbView.Mode.THINKING
                message.contains("error", true) || message.contains("quota", true) || message.contains("failed", true) -> OrbView.Mode.IDLE
                message.contains("ready", true) || message.contains("microphone", true) -> if (microphoneEnabled) OrbView.Mode.LISTENING else OrbView.Mode.IDLE
                else -> visual.mode
            }
            if (message.contains("connected", true)) {
                liveConnected = true
                main.removeCallbacks(connectTimeout)
            }
        }
    }

    override fun onTranscript(text: String, fromModel: Boolean) {
        runOnUiThread {
            if (isFinishing || text.isBlank()) return@runOnUiThread
            // She is part of the call: she hears what you say and acts out what Orion says.
            runCatching {
                if (fromModel) { OrionCharacterBus.feel(text.take(600)); OrionCharacterBus.said(text) } else OrionCharacterBus.heard(text.take(300))
            }
            if (!fromModel) {
                val trimmed = text.trim()
                if (trimmed.equals("Orion", ignoreCase = true) || trimmed.equals("Hey Orion", ignoreCase = true)) {
                    pendingWakeTranscript = true
                    transcripts.addLast("YOU: $trimmed")
                    while (transcripts.size > 6) transcripts.removeFirst()
                    transcriptView.text = transcripts.joinToString("\\n")
                    return@runOnUiThread
                }
                val command = if (GeminiLivePolicy.NATIVE_AUDIO) null else SharedToolSurfacePolicy.commandAfterWake(text)
                    ?: trimmed.takeIf { !GeminiLivePolicy.NATIVE_AUDIO && pendingWakeTranscript && it.isNotBlank() }
                if (command != null) {
                    pendingWakeTranscript = false
                    if (command.equals(lastHandoffCommand, ignoreCase = true)) return@runOnUiThread
                    lastHandoffCommand = command
                    transcripts.addLast("YOU: Orion, $command")
                    while (transcripts.size > 6) transcripts.removeFirst()
                    transcriptView.text = transcripts.joinToString("\\n")
                    val service = PhoneAiService.instance
                    if (service == null) {
                        statusView.text = "ORION ACCESSIBILITY SERVICE UNAVAILABLE"
                        usageView.text = "Enable Orion's accessibility service, then retry the command."
                        return@runOnUiThread
                    }
                    statusView.text = "HANDING OFF TO ORION TOOLS"
                    usageView.text = "Gemini Live is ending so Orion can run the request through app-approved tool permissions."
                    endCall(returnToStandard = true)
                    service.executeSharedToolRequest(command, "Gemini Live")
                    return@runOnUiThread
                }
            }
            if (fromModel) {
                visual.mode = OrbView.Mode.SPEAKING
                // Gemini output transcription enters the same Voice engine as every other Orion reply;
                // native Gemini audio is not played, preserving the selected local Kokoro voice.
                if (!GeminiLivePolicy.NATIVE_AUDIO) orionVoice?.speak(text)
            } else if (microphoneEnabled && orionVoice?.isSpeaking() != true) {
                // The user's completed turn has arrived; show the real response-planning phase.
                visual.mode = OrbView.Mode.THINKING
            }
            val prefix = if (fromModel) "ORION: " else "YOU: "
            transcripts.addLast(prefix + text.trim())
            while (transcripts.size > 6) transcripts.removeFirst()
            transcriptView.text = transcripts.joinToString("\\n")
            persistLiveTurn(fromModel, text)
        }
    }

    /** Persist final live transcripts as text in the shared SQLite conversation index. Raw audio is never stored. */
    private fun persistLiveTurn(fromModel: Boolean, text: String) {
        val clean = text.trim().take(4_000)
        if (clean.isBlank() || MemoryGovernancePolicy.sensitivity(clean) == "sensitive") return
        runCatching {
            if (!fromModel) {
                MemoryAutoIndexer.observe(this, clean)
                    ?.takeIf { it.reviewStatus == "pending" && it.sourceRole == "user_observation" }
                    ?.let { proposal ->
                        OrionConversationRepository.get(this).recordEvent(
                            this, null, "memory_proposal", "pending",
                            "Suggested memory from Gemini Live for owner review: category=${proposal.category}"
                        )
                    }
            }
            // Live sessions stay attached to the chat that was active when the call began.
            // A chat switch during the call must not redirect this transcript into another chat.
            liveConversationId?.let { sessionId ->
                ChatHistoryStore.appendTurnToSession(
                    this, sessionId, if (fromModel) "ai" else "me", clean
                )
            }
            if (OrionSensorConsent.read(this, OrionSensorScope.MICROPHONE).active()) {
                OrionMultimodalEvidenceStore.record(
                    this,
                    ChatHistoryStore.activeSessionId(this),
                    modality = OrionMultimodalEvidenceStore.Modality.AUDIO_TRANSCRIPT,
                    source = "gemini_live_final_transcript",
                    digest = java.security.MessageDigest.getInstance("SHA-256")
                        .digest(clean.toByteArray(Charsets.UTF_8))
                        .joinToString("") { "%02x".format(it) },
                    summary = if (fromModel) "Assistant speech transcript is available in the shared conversation history; raw audio was not stored."
                        else "User speech transcript is available in the shared conversation history; raw audio was not stored."
                )
            }
        }
    }

    /** Partial speech recognition is intentionally ignored for execution; only final transcripts may hand off. */
    override fun onInterimTranscript(text: String) { }

    override fun onInputLevel(level: Float) {
        runOnUiThread {
            if (::visual.isInitialized) {
                visual.micLevel = if (microphoneEnabled) level.coerceIn(0f, 1f) else 0f
                if (active && microphoneEnabled &&
                    visual.mode != OrbView.Mode.SPEAKING &&
                    visual.mode != OrbView.Mode.THINKING
                ) visual.mode = OrbView.Mode.LISTENING
            }
        }
    }

    override fun onOutputLevel(level: Float) {
        // Gemini Live is text-output in Orion voice mode. The local Voice engine supplies
        // the real PCM amplitude; an empty Gemini audio queue must not flatten the orb.
        if (GeminiLivePolicy.NATIVE_AUDIO) {
            runOnUiThread {
                if (::visual.isInitialized && active) {
                    visual.speechAmplitude = level
                    if (level > 0.02f) visual.mode = OrbView.Mode.SPEAKING
                    else if (visual.mode == OrbView.Mode.SPEAKING) visual.mode = if (microphoneEnabled) OrbView.Mode.LISTENING else OrbView.Mode.IDLE
                }
            }
            return
        }
        if (orionVoice?.isSpeaking() == true) return
        runOnUiThread {
            if (::visual.isInitialized) {
                visual.speechAmplitude = 0f
                if (active) visual.mode = if (microphoneEnabled) OrbView.Mode.LISTENING else OrbView.Mode.IDLE
            }
        }
    }

    override fun onOutputInterrupted() {
        orionVoice?.stopSpeaking()
        runOnUiThread {
            if (::visual.isInitialized && active) {
                visual.speechAmplitude = 0f
                visual.mode = if (microphoneEnabled) OrbView.Mode.LISTENING else OrbView.Mode.IDLE
            }
        }
    }

    override fun onUsage(message: String) {
        runOnUiThread { if (!isFinishing) usageView.text = message.take(260) }
    }

    override fun onError(message: String) {
        runOnUiThread {
            if (isFinishing) return@runOnUiThread
            main.removeCallbacks(sessionLimit)
            main.removeCallbacks(connectTimeout)
            active = false
            liveConnected = false
            session = null
            orionVoice?.stopSpeaking()
            visual.mode = OrbView.Mode.IDLE
            visual.speechAmplitude = 0f
            visual.errorState = true
            statusView.text = "GEMINI LIVE ERROR"
            transcriptView.text = message
            usageView.text = "Session ended. Verify provider access/quota before retrying."
            updateControls()
            AlertDialog.Builder(this)
                .setTitle("Gemini Live stopped")
                .setMessage(message)
                .setPositiveButton("Close") { _, _ -> finish() }
                .show()
        }
    }

    override fun onBackPressed() {
        endCall(returnToStandard = false)
    }

    override fun onResume() {
        super.onResume()
        val service = PhoneAiService.instance
        if (service != null && attachedService !== service) {
            attachedService?.detachMainChat(this)
            attachedService = service
            // This marks the visible Live screen as microphone owner and stops the wake recognizer.
            service.attachMainChat(this)
        }
        openVideo()
    }

    override fun onStop() {
        cameraMode = 0; if (::cameraButton.isInitialized) cameraButton.text = "Camera: off"; liveCamera.stop()
        // Do not leave mic capture active when another activity covers Orion or the phone is locked.
        if (active) {
            main.removeCallbacks(sessionLimit)
            main.removeCallbacks(connectTimeout)
            session?.stop()
            session = null
            active = false
            liveConnected = false
            // The call really ended here; say so, instead of leaving "ready · speak naturally" over a dead session.
            runCatching {
                orionVoice?.stopSpeaking()
                visual.mode = OrbView.Mode.IDLE
                visual.speechAmplitude = 0f
                statusView.text = "PAUSED · TAP START TO RESUME"
                transcriptView.text = "Live stopped when Orion left the screen, so the microphone is never left open. Start it again when you are back."
                updateControls()
            }
        }
        attachedService?.detachMainChat(this)
        attachedService = null
        super.onStop()
    }

    // Gemini Live owns the transcript and output; service callbacks are intentionally ignored.
    override fun onMessage(kind: String, text: String) { }
    override fun onStatus(text: String, mode: OrbView.Mode) { }

    private var sessionBudgetLimitMs = GeminiLivePolicy.SESSION_LIMIT_MS
    private var sessionStartedMs = 0L

    override fun onDestroy() {
        if (sessionStartedMs > 0L) GeminiLiveBudget.record(this, System.currentTimeMillis() - sessionStartedMs)
        sessionStartedMs = 0L
        main.removeCallbacks(sessionLimit)
        main.removeCallbacks(connectTimeout)
        session?.stop()
        session = null
        orionVoice?.shutdown()
        orionVoice = null
        active = false
        attachedService?.detachMainChat(this)
        attachedService = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_CAMERA = "camera"
        private const val REQUEST_MIC = 4317
        private const val CONNECT_TIMEOUT_MS = 30_000L
    }
}

package com.phoneai.app

import android.Manifest
import android.app.KeyguardManager
import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.ImageDecoder
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.util.Base64
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.ByteArrayOutputStream
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/** A screenshot shrunk for the vision model. scale = real width / sent width. */
class Shot(val b64: String, val scale: Float, val w: Int, val h: Int)

class PhoneAiService : AccessibilityService(), AgentUi {

    companion object {
        @Volatile
        var instance: PhoneAiService? = null

        private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
        private const val OVERLAY = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        private const val NOT_FOCUSABLE = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        private const val NOT_MODAL = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        private const val NOT_TOUCHABLE = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE

        private val WAKE = Regex("\\b(orion|orian|oryan|orrion|oreon|o ryan|o'ryan)\\b", RegexOption.IGNORE_CASE)
    }

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    /** Light, separate lane for window-change bookkeeping so it never queues behind long agent work or the UI. */
    private val eventWorker = Executors.newSingleThreadExecutor()
    fun entityChatOpen(): Boolean = mainChatActive
    fun entityWorking(): Boolean = running
    private val windowWorkQueued = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var lastWindowPackage: String? = null
    private val shotExec = Executors.newSingleThreadExecutor()
    /**
     * Soul observation is event-driven; without this tick an idle phone would never run a due
     * autonomy goal. Only enqueues the bounded SOUL_WATCH item, and only in AUTOPILOT.
     */
    private val autonomyTick = object : Runnable {
        override fun run() {
            if (OrionAutonomyRunPolicy.canRun(
                    mode = OrionAutonomySettings.read(this@PhoneAiService).mode,
                    coreEnabled = AgentPolicy.backgroundEnabled(this@PhoneAiService, "orion_core"),
                    proactiveEnabled = AgentPolicy.backgroundEnabled(this@PhoneAiService, "proactive"),
                    serviceConnected = instance === this@PhoneAiService,
                    agentReady = ::agent.isInitialized,
                    userTaskRunning = running
                )) {
                val runtime = orionRuntime
                if (runtime != null && runtime.enqueue(
                        OrionRuntime.WorkType.SOUL_WATCH, "autonomy-tick", 2,
                        goal = "Run due autonomy goals", checkpoint = "autonomy_tick"
                    )) {
                    scheduleRuntimeDrain()
                }
            }
            Thread({ runCatching { OrionDevspace.runDue(this@PhoneAiService) } }, "orion-jobs").apply { isDaemon = true }.start()
            main.postDelayed(this, 10 * 60_000L)
        }
    }
    private lateinit var wm: WindowManager
    private lateinit var agent: Agent
    private lateinit var voice: Voice
    @Volatile private var orionRuntime: OrionRuntime? = null
    @Volatile private var decisionScheduler: OrionDecisionScheduler? = null
    @Volatile private var runtimeDrainScheduled = false
    @Volatile private var runtimeDrainRequested = false
    @Volatile private var runtimeRetryRunnable: Runnable? = null
    @Volatile private var runtimeRetryAtElapsed = 0L
    @Volatile private var lastCapabilityReport: OrionCapabilityAudit.Report? = null
    @Volatile private var lastContinuousWatcherAt = 0L
    @Volatile private var approvedRoutineReplayName = ""
    @Volatile private var approvedRoutineReplayAt = 0L

    private val transcript = CopyOnWriteArrayList<Pair<String, String>>()
    private val nodes = ArrayList<AccessibilityNodeInfo>()
    /** OCR-only elements from the latest read_screen; bounds are in physical screen coordinates. */
    private val ocrElements = ArrayList<ScreenPerception.OcrItem>()
    private val visualElements = ArrayList<VisualElementDetector.Region>()
    private data class ScreenAnnotation(
        val bounds: Rect,
        val shape: String,
        val caption: String,
        val targetLabel: String,
        val expiresAtMs: Long
    )
    // Mutations run on the main thread; one overlay renders the live annotation set.
    private val screenAnnotations = ArrayList<ScreenAnnotation>()
    private var pointOverlay: View? = null
    private var pointOverlayRemoval: Runnable? = null
    @Volatile private var screenGeneration = 0L
    @Volatile private var screenSnapshotGeneration = -1L
    @Volatile private var screenSnapshotWindowId = -1
    @Volatile private var screenSnapshotPackage = ""
    @Volatile private var screenSnapshotAtMs = 0L
    @Volatile private var lastScreenshotScale = 1f

    private var bubble: OrbView? = null
    private var panel: LinearLayout? = null
    private var panelOrb: OrbView? = null
    private var panelStatus: TextView? = null
    private var stopBtnRef: TextView? = null
    private var activityView: TextView? = null
    private var activityRunnable: Runnable? = null
    private var micBtnRef: TextView? = null
    private var strip: LinearLayout? = null
    private var stripOrb: OrbView? = null
    private var stripText: TextView? = null
    private var confirmView: LinearLayout? = null
    private var logBox: LinearLayout? = null
    private var logScroll: ScrollView? = null
    private var pendingConfirm: ((Boolean) -> Unit)? = null
    @Volatile private var mainChatListener: PhoneAiService.MainChatListener? = null
    @Volatile private var mainChatActive = false

    interface MainChatListener {
        fun onMessage(kind: String, text: String)
        fun onAssistantDelta(text: String) {}
        fun onStatus(text: String, mode: OrbView.Mode)
        fun onAudioLevel(level: Float) {}
        fun onAudioAmplitude(amplitude: Float) {}
        fun onSpeechWord() {}
        fun onTranscriptRestored(messages: List<Pair<String, String>>) {}
        fun onChatEvents(events: List<OrionConversationRepository.ChatEvent>) {}
        /** Orion decided the request needs (or no longer needs) the tool agent; the UI should follow. */
        fun onModeSwitch(commandMode: Boolean) {}
        /** Open a safe HTTP(S) page in the chat-owned browser surface. */
        fun onOpenBrowser(url: String) {}
    }

    fun notifyModeSwitch(commandMode: Boolean) {
        main.post { mainChatListener?.onModeSwitch(commandMode) }
    }

    override fun openBrowser(url: String) {
        val safe = ChatBrowserUrlPolicy.normalize(url) ?: return
        main.post { mainChatListener?.onOpenBrowser(safe) }
    }

    @Volatile
    private var running = false

    /**
     * When the current `running = true` span started. One global flag is shared by every surface
     * (chat, voice, autonomy, initiative); if a task thread dies between setting this and its own
     * `finishRun()` — a crash inside `worker.execute`, the executor itself being in a bad state, the
     * process getting frozen mid-task — nothing ever clears it, and every chat (old sessions included,
     * since this is process-wide, not per-session) is stuck showing "another task is still running"
     * until the app is killed and restarted. `submit()` uses this timestamp to self-heal: a span this
     * old did not survive to tell anyone it finished, so it is treated as dead rather than trusted forever.
     */
    @Volatile
    private var runningSince = 0L
    private val RUNNING_STALE_MS = 180_000L

    private var lastCueAt = 0L
    private val thinkingCues = listOf("Mm, give me a second.", "Right, looking into it.", "Let me think about that.", "One sec.", "On it.", "Okay, checking.")
    /** A slow model can take many seconds to say its first word. A person would not sit in silence: a short spoken beat covers the wait. */
    private fun scheduleThinkingCue() {
        val gen = stopWatchdogGen
        main.postDelayed({
            val now = System.currentTimeMillis()
            if (gen == stopWatchdogGen && running && !listening && Prefs.voice(this) && !voice.isSpeaking() && !speechStreamer.spokeAny && now - lastCueAt > 30_000L) {
                lastCueAt = now
                voice.speak(thinkingCues.random())
            }
        }, 3500L)
    }

    private fun markRunning() { running = true; runningSince = System.currentTimeMillis(); stopWatchdogGen++; scheduleThinkingCue() }

    /** Call before every `if (running)` gate that can block a user action. Self-heals a stuck flag instead of trusting it forever. */
    private fun clearIfStale() {
        if (running && System.currentTimeMillis() - runningSince > RUNNING_STALE_MS) {
            AgentPolicy.log(this, "stuck_task_recovered", "auto_cleared", null,
                "running flag was stuck for over ${RUNNING_STALE_MS / 1000}s with no finishRun(); a previous task likely died mid-run. Clearing it so chat can continue.")
            running = false
        }
    }

    /** Entry surface for the active shared task; used only to return destructive confirmations to Telegram. */
    @Volatile
    private var activeRequestSource: String = "app"

    @Volatile
    private var speaking = false

    @Volatile
    private var phase = "thinking"
    private var listening = false
    private var handsActive = false
    private var emptyListens = 0
    private var wakeGen = 0
    private var wakeErr = false
    /** Back off repeated speech-service failures so wake detection cannot hammer the recognizer. */
    private var wakeErrorStreak = 0
    @Volatile private var offlineWakeDetector: OfflineWakeWordDetector? = null
    @Volatile private var offlineWakeFailedForSession = false

    // ---------------------------------------------------------------- lifecycle

    override fun onServiceConnected() {
        OrionInbox.ctx = applicationContext
        super.onServiceConnected()
        instance = this
        runCatching { OrionSystemOverlay.install(this) }
        OrionOwnLog.attach(this)
        TelegramListenerService.ensureRunning(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        voice = Voice(this)
        voice.warmUp()
        OrionMeshLink.startServer(this)
        OrionFolderSync.startBackground(this)
        voice.onSpeaking = { s ->
            speaking = s
            if (s && Prefs.bargeIn(this)) bargeMonitor.start { onBargeIn() } else bargeMonitor.stop()
            if (!s) for (o in orbs()) o.speechAmplitude = 0f
            refreshMode()
        }
        voice.onWord = {
            for (o in orbs()) o.pulseMouth()
            mainChatListener?.onSpeechWord()
        }
        voice.onLevel = { l ->
            for (o in orbs()) o.level = l
            mainChatListener?.onAudioLevel(l)
        }
        voice.onAudioAmplitude = { amplitude ->
            // Straight from the voice to her mouth, so she speaks with Orion even when none of his screens is open.
            runCatching { OrionCharacterBus.mouth(amplitude) }
            for (o in orbs()) o.speechAmplitude = amplitude
            mainChatListener?.onAudioAmplitude(amplitude)
        }
        voice.onProblem = { message ->
            appendTranscript("note", "Voice output: $message")
            main.post {
                mainChatListener?.onMessage("note", "Voice output: $message")
                if (panel == null && !mainChatActive) showStrip("Voice output unavailable: $message")
            }
        }
        transcript.clear()
        transcript.addAll(ChatHistoryStore.load(this))
        agent = Agent(this, this)
        val runtime = OrionRuntime(this)
        orionRuntime = runtime
        if (OrionMasterControl.isEnabled(this)) {
            // Reconcile both durable specialist ledgers whenever the live brain reconnects.
            runCatching { OrionUnifiedExecutionCoordinator.reconcileAndSchedule(this) }
            runtime.start()
            val scheduler = OrionDecisionScheduler(runtime)
            decisionScheduler = scheduler
            scheduler.onServiceReady()
            scheduleRuntimeDrain()
            OrionProactiveWork.ensureScheduled(this)
            OrionDeviceHealthWork.ensureScheduled(this)
            OrionServiceRevival.markConnected(this)
            main.removeCallbacks(autonomyTick)
            main.postDelayed(autonomyTick, 5 * 60_000L)
            requestContinuousWatcherObservation("service_connected")
            showBubble()
            startWake()
        } else {
            runtime.stop()
            main.removeCallbacks(autonomyTick)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || orionRuntime == null || !OrionMasterControl.isEnabled(this)) return
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                screenGeneration += 1L
                main.post { clearPointOverlay() }
                return
            }
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                screenGeneration += 1L
                main.post { clearPointOverlay() }
                // This callback runs on the main thread: everything past the cheap counters goes to a light worker,
                // and a burst of window changes is folded into one pass so the UI never waits on it.
                val pkg = event.packageName?.toString()
                lastWindowPackage = pkg
                OrionMindState.foregroundPackage = pkg
                OrionMindState.landscape = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                if (windowWorkQueued.compareAndSet(false, true)) {
                    eventWorker.execute {
                        windowWorkQueued.set(false)
                        runCatching {
                            if (orionRuntime?.snapshot()?.state == OrionRuntime.State.PAUSED) orionRuntime?.resume()
                            OrionChronosAwareness.onWindowChanged(this, lastWindowPackage)
                            OrionCharacterBus.signal("app", lastWindowPackage.orEmpty())
                            decisionScheduler?.onWindowChanged()
                            requestContinuousWatcherObservation("window_changed")
                            scheduleRuntimeDrain()
                        }
                    }
                }
            }
        }
    }

    override fun onInterrupt() {
        main.post { clearPointOverlay() }
        orionRuntime?.pause("accessibility_interrupted")
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // Removing the launcher task is not a request to shut down the accessibility
        // companion. Drop the Activity reference and restore the orb while the service
        // remains enabled by the owner in Android Accessibility settings.
        main.post {
            mainChatListener = null
            mainChatActive = false
            closePanel(false)
            closeFloatingBrowser()
            if (OrionMasterControl.isEnabled(this)) {
                showBubble()
                if (!running) startWake()
            }
        }
    }

    override fun onDestroy() {
        main.removeCallbacks(autonomyTick)
        clearPointOverlay()
        closeFloatingBrowser()
        closePanel(false)
        hideBubble()
        hideStrip()
        runCatching { OrionSystemOverlay.uninstall() }
        if (instance === this) instance = null
        super.onDestroy()
    }

    /** Called by optional system event sources; never starts the accessibility service. */
    internal fun onExternalPresenceEvent(eventKey: String, safeDescription: String): Boolean {
        if (!OrionMasterControl.isEnabled(this)) return false
        val runtime = orionRuntime ?: return false
        if (!AgentPolicy.backgroundEnabled(this, "orion_core")) return false
        val decision = decisionScheduler?.onExternalPresenceEvent(eventKey, safeDescription) ?: return false
        if (decision.accepted) scheduleRuntimeDrain()
        return decision.accepted
    }

    /** Stop every Orion-owned activity while leaving Android's user-managed accessibility grant intact. */
    internal fun stopOrionForMasterShutdown() {
        main.post {
            main.removeCallbacks(autonomyTick)
            clearPointOverlay()
            wakeGen++
            stopOfflineWakeDetector()
            if (::agent.isInitialized) runCatching { agent.stop() }
            if (listening) runCatching { voice.stopListening() }
            orionRuntime?.stop()
            runCatching { bubble?.let { wm.removeView(it) } }
            bubble = null
        }
    }

    /** Resume the existing connected service only after an explicit owner Start action. */
    internal fun startOrionAfterMasterStart() {
        if (!OrionMasterControl.isEnabled(this)) return
        main.post {
            // A manual Core restart is also a durable worker recovery boundary.
            runCatching { OrionUnifiedExecutionCoordinator.reconcileAndSchedule(this) }
            val runtime = orionRuntime ?: OrionRuntime(this).also { orionRuntime = it }
            runtime.start()
            val scheduler = OrionDecisionScheduler(runtime)
            decisionScheduler = scheduler
            scheduler.onServiceReady()
            OrionProactiveWork.refresh(this)
            main.removeCallbacks(autonomyTick)
            main.postDelayed(autonomyTick, 5 * 60_000L)
            scheduleRuntimeDrain()
            requestContinuousWatcherObservation("master_started")
            if (bubble == null) showBubble()
            startWake()
        }
    }

    /** WorkManager may request a drain only while this already-enabled service is connected. */
    internal fun requestRuntimeDrain(): Boolean {
        if (!OrionMasterControl.isEnabled(this)) return false
        val runtime = orionRuntime ?: return false
        if (runtime.snapshot().state in setOf(
                OrionRuntime.State.STOPPED,
                OrionRuntime.State.PAUSED,
                OrionRuntime.State.DEGRADED
            )) return false
        scheduleRuntimeDrain()
        return true
    }

    /**
     * Keep the Soul watcher attached to the live AccessibilityService event stream.
     * Meaningful foreground-window transitions trigger a bounded local observation;
     * a cooldown coalesces rapid app/window churn. The periodic WorkManager job remains
     * a recovery/standing-order fallback, not the primary observer.
     */
    private fun requestContinuousWatcherObservation(reason: String) {
        if (!OrionMasterControl.isEnabled(this)) return
        val now = SystemClock.elapsedRealtime()
        synchronized(this) {
            val elapsed = if (lastContinuousWatcherAt == 0L) Long.MAX_VALUE else now - lastContinuousWatcherAt
            val shouldObserve = OrionContinuousWatcherPolicy.shouldObserve(
                coreEnabled = AgentPolicy.backgroundEnabled(this, "orion_core"),
                proactiveEnabled = AgentPolicy.backgroundEnabled(this, "proactive"),
                serviceConnected = instance === this,
                elapsedSinceLastObservationMs = elapsed
            )
            if (!shouldObserve) return
            lastContinuousWatcherAt = now
        }
        worker.execute {
            if (!OrionMasterControl.isEnabled(this) || instance !== this ||
                !AgentPolicy.backgroundEnabled(this, "orion_core") ||
                !AgentPolicy.backgroundEnabled(this, "proactive")) return@execute
            val gate = runCatching { OrionProactiveGate.decide(OrionProactiveGate.gather(this)) }
                .getOrElse { OrionProactiveGate.Decision(false, 0.0, "gate unavailable: ${it.javaClass.simpleName}") }
            AgentPolicy.log(this, "soul_watcher", "continuous_gate", null,
                "event=$reason; open=${gate.open}; score=${"%.2f".format(gate.score)}; reason=${gate.reason}")
            runCatching {
                if (!OrionMasterControl.isEnabled(this)) return@runCatching
                val result = SoulEngineWatcher.run(this, allowUnpromptedInitiative = gate.open)
                if (gate.open && result.action == "chronos_review_suggestion") OrionProactiveGate.recordAction(this)
            }.onFailure {
                AgentPolicy.log(
                    this, "soul_watcher", "continuous_observation", null,
                    "event=$reason; failure=" + it.javaClass.simpleName
                )
            }
        }
    }

    private fun scheduleRuntimeDrain() {
        if (!OrionMasterControl.isEnabled(this)) return
        if (runtimeDrainScheduled) {
            runtimeDrainRequested = true
            return
        }
        runtimeDrainScheduled = true
        worker.execute {
            try {
                // Bounded event-driven drain; no polling loop and no provider/network calls.
                repeat(4) {
                    if (!OrionMasterControl.isEnabled(this)) return@repeat
                    val runtime = orionRuntime ?: return@repeat
                    val item = runtime.claimNext() ?: return@repeat
                    val brainTracked = item.type in setOf(
                        OrionRuntime.WorkType.SOUL_WATCH,
                        OrionRuntime.WorkType.PRESENCE_EVENT,
                        OrionRuntime.WorkType.LEARN_FROM_RESULT,
                        OrionRuntime.WorkType.RESTORE_PENDING
                    )
                    if (brainTracked) recordChatEvent(
                        "runtime", "started",
                        "work=" + item.type.name.lowercase() + "; key=" + item.key.take(80) +
                            "; checkpoint=" + item.checkpoint.take(100) + "; attempt=" + item.attempts,
                        messageId = item.key
                    )
                    try {
                        when (item.type) {
                            OrionRuntime.WorkType.RESTORE_PENDING -> {
                                if (::agent.isInitialized) agent.restoreConversationContext(ChatHistoryStore.load(this))
                                else throw IllegalStateException("agent_not_ready")
                            }
                            OrionRuntime.WorkType.CAPABILITY_RECHECK -> {
                                if (!::agent.isInitialized) {
                                    throw IllegalStateException("agent_not_ready")
                                }
                                val report = OrionCapabilityAudit.evaluate(
                                    registeredTools = ToolRegistry.all.size,
                                    implementedPacks = AgentPolicy.packs.count { it.implemented },
                                    enabledPacks = AgentPolicy.packs.count { it.implemented && AgentPolicy.enabled(this, it.id) },
                                    accessibilityReady = serviceInfo != null,
                                    // The local screen reader combines accessibility nodes, OCR and visual regions;
                                    // this is availability, not a claim that every screen is readable.
                                    screenPerceptionReady = serviceInfo != null && rootInActiveWindow != null,
                                    shizukuReady = OrionShizukuBridge.state().ready
                                )
                                lastCapabilityReport = report
                                if (report.status == OrionCapabilityAudit.Status.BLOCKED) {
                                    throw IllegalStateException("capability_audit_blocked:" + report.limitations.joinToString(","))
                                }
                                // LIMITED is a valid, honest state: the user may not have accepted screen access
                                // or enabled a pack. Never auto-enable either to make the audit look healthy.
                            }
                            OrionRuntime.WorkType.SOUL_WATCH -> {
                                // Opt-in, read-only watcher: standing orders plus connected-service checks; no AI call.
                                // Connector failures back off via the runtime; standing orders always run.
                                SoulWatch.run(this)
                                // In AUTOPILOT the owner has explicitly allowed Orion to start due goals.
                                runDueAutonomyGoal()
                            }
                            OrionRuntime.WorkType.LEARN_FROM_RESULT -> {
                                // Agent has already persisted detailed success/failure evidence to ExperienceStore.
                                // This queue item records the outcome event and is acknowledged only when its key is valid.
                                if (!item.key.endsWith(":success") && !item.key.endsWith(":failure")) {
                                    throw IllegalArgumentException("invalid_task_outcome_event")
                                }
                            }
                            OrionRuntime.WorkType.PRESENCE_EVENT -> {
                                // Event awareness is local and privacy-minimal: only the sanitized source label
                                // is retained. Notification bodies, sender names and message text never enter Soul.
                                val source = item.goal.substringAfter("Record safe external event: ", "system")
                                    .take(100)
                                if (!SoulEngineState.recordWatcherStatus(this, "event_received", source)) {
                                    throw IllegalStateException("presence_event_state_write_failed")
                                }
                            }
                        }
                        val completed = runtime.complete(item)
                        if (completed && brainTracked) recordChatEvent(
                            "runtime", "completed",
                            "work=" + item.type.name.lowercase() + "; key=" + item.key.take(80) +
                                "; checkpoint=" + item.checkpoint.take(100),
                            messageId = item.key
                        )
                        if (completed && item.type == OrionRuntime.WorkType.SOUL_WATCH) {
                            OrionRuntimeNotifier.postResult(this, item, success = true)
                        }
                    } catch (error: Exception) {
                        val retryQueued = runtime.fail(item, error.javaClass.simpleName + ": " + error.message.orEmpty())
                        if (brainTracked) recordChatEvent(
                            "runtime", if (retryQueued) "retry_scheduled" else "failed",
                            "work=" + item.type.name.lowercase() + "; key=" + item.key.take(80) +
                                "; attempt=" + (item.attempts + 1) + "; retry=" + retryQueued +
                                "; error=" + error.javaClass.simpleName,
                            messageId = item.key
                        )
                        if (!retryQueued && item.type == OrionRuntime.WorkType.SOUL_WATCH) {
                            OrionRuntimeNotifier.postResult(this, item, success = false)
                        }
                    }
                }
            } finally {
                runtimeDrainScheduled = false
                // Only schedule again when a real event arrived during processing. A delayed
                // retry must wait for a future event, never spin in a tight retry loop.
                if (runtimeDrainRequested) {
                    runtimeDrainRequested = false
                    scheduleRuntimeDrain()
                } else {
                    scheduleRuntimeRetry(orionRuntime?.nextEligibleDelayMs())
                }
            }
        }
    }

    /** Keep exactly one monotonic wake-up, replacing it if a newly queued retry is due sooner. */
    private fun scheduleRuntimeRetry(delayMs: Long?) {
        main.post {
            if (delayMs == null) {
                runtimeRetryRunnable?.let { main.removeCallbacks(it) }
                runtimeRetryRunnable = null
                runtimeRetryAtElapsed = 0L
                return@post
            }
            val delay = delayMs.coerceAtLeast(1L)
            val deadline = SystemClock.uptimeMillis() + delay
            val existing = runtimeRetryRunnable
            if (existing != null && runtimeRetryAtElapsed <= deadline) return@post
            existing?.let { main.removeCallbacks(it) }
            lateinit var next: Runnable
            next = Runnable {
                if (runtimeRetryRunnable === next) {
                    runtimeRetryRunnable = null
                    runtimeRetryAtElapsed = 0L
                    scheduleRuntimeDrain()
                }
            }
            runtimeRetryRunnable = next
            runtimeRetryAtElapsed = deadline
            main.postDelayed(next, delay)
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        OrionChronosAwareness.clear(this)
        orionRuntime?.stop()
        main.removeCallbacks(autonomyTick)
        runtimeRetryRunnable?.let { main.removeCallbacks(it) }
        runtimeRetryRunnable = null
        runtimeRetryAtElapsed = 0L
        orionRuntime = null
        decisionScheduler = null
        instance = null
        wakeGen++
        stopOfflineWakeDetector()
        removeAllViews()
        try {
            voice.shutdown()
        } catch (e: Exception) {
        }
        return super.onUnbind(intent)
    }

    private fun removeAllViews() {
        for (v in listOf<View?>(bubble, panel, strip, confirmView)) {
            if (v != null) {
                try {
                    wm.removeView(v)
                } catch (e: Exception) {
                }
            }
        }
        bubble = null
        panel = null
        panelOrb = null
        panelStatus = null
        strip = null
        stripOrb = null
        stripText = null
        confirmView = null
    }

    // ---------------------------------------------------------------- small UI helpers

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    fun replayScreenSize(): Pair<Int, Int> = screenSize()

    /** Called only after the saved-routine preview dialog's explicit Replay confirmation. */
    fun replayConfirmedRoutineFromUi(name: String) {
        approvedRoutineReplayName = MacroStore.norm(name)
        approvedRoutineReplayAt = SystemClock.uptimeMillis()
        sendFromMainChat("run routine $name")
    }

    internal fun consumeRoutineReplayApproval(name: String): Boolean {
        val accepted = approvedRoutineReplayName == MacroStore.norm(name) &&
            SystemClock.uptimeMillis() - approvedRoutineReplayAt in 0L..30_000L
        approvedRoutineReplayName = ""
        approvedRoutineReplayAt = 0L
        return accepted
    }

    /** Bring the exact recorded target package forward; caller still verifies its screen before tapping. */
    fun openRoutineTarget(packageName: String): String {
        val target = packageName.trim()
        if (!Regex("^[A-Za-z0-9_.]{3,255}$").matches(target)) return "error: saved routine has no valid target app package"
        if (currentPackageName().equals(target, true)) return "ok"
        return try {
            val intent = packageManager.getLaunchIntentForPackage(target)
                ?: return "error: the recorded target app is not installed or has no launchable activity"
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
            "ok"
        } catch (e: Exception) {
            "error: could not open the recorded target app (" + (e.message ?: e.javaClass.simpleName) + ")"
        }
    }

    fun waitForRoutinePackage(packageName: String, timeoutMs: Long = 6_000L, stopped: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMs.coerceIn(0L, 15_000L)
        while (SystemClock.uptimeMillis() < end) {
            if (stopped()) return false
            if (currentPackageName().equals(packageName, true)) return true
            Thread.sleep(100L)
        }
        return currentPackageName().equals(packageName, true)
    }

    /** One immediate local comparison used to disambiguate an interrupted recorded gesture. */
    fun checkRecordedSignature(x: Int, y: Int, expected: IntArray): String {
        if (expected.size != 108) return "invalid"
        val bitmap = grabBitmap() ?: return "unavailable"
        return try {
            if (sigDistance(signature(bitmap, x, y), expected) <= 32.0) "match" else "mismatch"
        } catch (_: Exception) {
            "unavailable"
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private fun screenSize(): Pair<Int, Int> {
        val b = wm.maximumWindowMetrics.bounds
        return Pair(b.width(), b.height())
    }

    private fun rounded(fill: Int, radius: Float, stroke: Int = 0): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(fill)
        g.cornerRadius = radius
        if (stroke != 0) g.setStroke(dp(1), stroke)
        return g
    }

    private fun label(text: String, size: Float, color: Int): TextView {
        val t = TextView(this)
        t.text = text
        t.textSize = size
        t.setTextColor(color)
        return t
    }

    private fun pill(text: String, bg: Int, fg: Int, onClick: () -> Unit): TextView {
        val t = TextView(this)
        t.text = text
        t.setTextColor(fg)
        t.textSize = 14f
        t.typeface = Typeface.DEFAULT_BOLD
        t.gravity = Gravity.CENTER
        t.setPadding(dp(16), dp(10), dp(16), dp(10))
        t.background = rounded(bg, dp(14).toFloat())
        t.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(75L).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(125L).start()
            }
            false
        }
        t.setOnClickListener { onClick() }
        return t
    }

    private fun chip(text: String, onClick: () -> Unit): TextView {
        val t = TextView(this)
        t.text = text
        t.setTextColor(Theme.CYAN)
        t.textSize = 12f
        t.gravity = Gravity.CENTER
        t.setPadding(dp(12), dp(7), dp(12), dp(7))
        t.background = rounded(Theme.PANEL2, dp(16).toFloat(), Theme.LINE)
        t.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.97f).scaleY(0.97f).setDuration(75L).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    v.animate().scaleX(1f).scaleY(1f).setDuration(125L).start()
            }
            false
        }
        t.setOnClickListener { onClick() }
        return t
    }

    private fun makeDraggable(v: View, lp: WindowManager.LayoutParams, onClick: () -> Unit, onLong: (() -> Unit)? = null) {
        var sx = 0f
        var sy = 0f
        var ox = 0
        var oy = 0
        var moved = false
        var longFired = false
        val longRun = Runnable {
            longFired = true
            onLong?.invoke()
        }
        v.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    sx = e.rawX
                    sy = e.rawY
                    ox = lp.x
                    oy = lp.y
                    moved = false
                    longFired = false
                    if (onLong != null) main.postDelayed(longRun, 650)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - sx).toInt()
                    val dy = (e.rawY - sy).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        moved = true
                        main.removeCallbacks(longRun)
                    }
                    lp.x = ox + dx
                    lp.y = oy + dy
                    try {
                        wm.updateViewLayout(v, lp)
                    } catch (ex: Exception) {
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    main.removeCallbacks(longRun)
                    if (!moved && !longFired) onClick()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    main.removeCallbacks(longRun)
                    true
                }
                else -> false
            }
        }
    }

    private fun onMainWait(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
            return
        }
        val l = CountDownLatch(1)
        main.post {
            try {
                block()
            } finally {
                l.countDown()
            }
        }
        l.await(2, TimeUnit.SECONDS)
    }

    /** While the character floats over other apps she is the floating orb, so the orb steps aside. */
    @Volatile private var characterCoversBubble = false
    internal fun characterFloating(on: Boolean) { main.post { characterCoversBubble = on; bubble?.visibility = if (on) View.GONE else View.VISIBLE } }
    internal fun openPanelFromCharacter() { main.post { openPanel() } }
    internal fun listenFromCharacter() { main.post { quickListen() } }

    private fun setOverlaysVisible(visible: Boolean) {
        val vis = if (visible) View.VISIBLE else View.INVISIBLE
        bubble?.visibility = if (characterCoversBubble) View.GONE else vis
        panel?.visibility = vis
        strip?.visibility = vis
        confirmView?.visibility = vis
    }

    // ---------------------------------------------------------------- orb state

    private fun orbs(): List<OrbView> = listOfNotNull(bubble, panelOrb, stripOrb)

    /** Decides what the avatar should be doing and what the status line says. Main thread. */
    private fun refreshMode() {
        main.post {
            val m = when {
                speaking -> OrbView.Mode.SPEAKING
                confirmView != null -> OrbView.Mode.WAITING_APPROVAL
                listening -> OrbView.Mode.LISTENING
                phase == "error" -> OrbView.Mode.ERROR
                running -> if (phase == "acting") OrbView.Mode.ACTING else OrbView.Mode.THINKING
                else -> OrbView.Mode.IDLE
            }
            for (o in orbs()) o.mode = m
            // The character follows what Orion is doing even when none of his own screens is open.
            runCatching { OrionCharacterBus.state(m) }
            mainChatListener?.onStatus(
                when (m) {
                    OrbView.Mode.IDLE -> "Ready when you are"
                    OrbView.Mode.LISTENING -> "Listening…"
                    OrbView.Mode.THINKING -> "Thinking through it…"
                    OrbView.Mode.SPEAKING -> "Speaking…"
                    OrbView.Mode.ACTING -> "Working on your request…"
                    OrbView.Mode.WAITING_APPROVAL -> "Waiting for your approval"
                    OrbView.Mode.ERROR -> "Task paused — check the last step"
                }, m
            )
            micBtnRef?.text = if (listening) "Stop" else "Mic"
            stopBtnRef?.visibility = if (running) View.VISIBLE else View.GONE
            panelStatus?.text = when (m) {
                OrbView.Mode.IDLE -> if (Prefs.wake(this)) "Say \"Orion\" or tap the mic" else "Ready"
                OrbView.Mode.LISTENING -> "Listening..."
                OrbView.Mode.THINKING -> "Thinking..."
                OrbView.Mode.SPEAKING -> "Speaking..."
                OrbView.Mode.ACTING -> "Working on it..."
                OrbView.Mode.WAITING_APPROVAL -> "Waiting for your approval"
                OrbView.Mode.ERROR -> "Task paused — check the last step"
            }
        }
    }

    // ---------------------------------------------------------------- floating button

    /** Adds an accessibility overlay; a refused window (BadTokenException and friends) is a skipped overlay, not a crash. */
    private fun addOverlaySafely(view: View, lp: WindowManager.LayoutParams): Boolean = try {
        wm.addView(view, lp)
        true
    } catch (e: Exception) {
        android.util.Log.w("PhoneAiService", "overlay refused: " + e.javaClass.simpleName)
        false
    }

    private fun showBubble() {
        if (bubble != null || panel != null) return
        // The conversation already renders live status while Orion chat is foreground.
        // Outside Orion, keep only the compact orb visible; never cover another app with text.
        val ownAppForeground = try { currentPackageName() == packageName } catch (_: Exception) { false }
        if (mainChatActive && ownAppForeground) return
        val b = OrbView(this)
        b.backing = true
        b.contentDescription = if (running) "Orion is working. Tap to view progress." else "Orion assistant. Tap to open."
        val lp = WindowManager.LayoutParams(dp(56), dp(56), OVERLAY, NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = dp(8)
        lp.y = dp(180)
        makeDraggable(b, lp, { openPanel() }, { quickListen() })
        // The overlay token can be missing while the service is rebinding or the app is closing; that must never crash the app.
        if (!addOverlaySafely(b, lp)) return
        bubble = b
        if (characterCoversBubble) b.visibility = View.GONE
        refreshMode()
    }

    private fun hideBubble() {
        val b = bubble
        if (b != null) {
            try {
                wm.removeView(b)
            } catch (e: Exception) {
            }
        }
        bubble = null
    }

    private fun quickListen() {
        handsActive = Prefs.hands(this)
        emptyListens = 0
        listenNow()
    }

    // ---------------------------------------------------------------- chat panel

    /** Called by the setup screen. */
    fun showPanel() {
        main.post { openPanel() }
    }

    fun openMainChat(pickImage: Boolean = false) {
        main.post {
            closePanel(false)
            hideBubble()
            try {
                startActivity(Intent(this, MainChatActivity::class.java).putExtra(MainChatActivity.EXTRA_PICK_IMAGE, pickImage).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: Exception) {
                Toast.makeText(this, "Could not open Orion chat. Try opening it from the app home screen.", Toast.LENGTH_LONG).show()
                showBubble()
            }
        }
    }

    fun attachMainChat(listener: MainChatListener) {
        main.post {
            stopOfflineWakeDetector()
            // A visible chat/live-call surface owns microphone interaction. Cancel any
            // background wake recognizer so it cannot compete with the foreground mic.
            wakeGen++
            if (!listening) voice.stopListening()
            mainChatListener = listener
            mainChatActive = true
            if (panel != null) closePanel(false)
            hideBubble()
            listener.onStatus(if (running) "Orion is working…" else "Ready when you are", currentMode())
            if (transcript.isEmpty()) {
                listener.onMessage("ai", "Hi. I’m Orion. What are we working on today?")
            } else {
                // Rebuild the screen from the saved conversation; adding line by line on top of what the
                // activity already shows is what repeated a message and its reply after re-opening.
                listener.onTranscriptRestored(transcript.toList())
            }
            listener.onChatEvents(activeChatEvents())
        }
    }

    fun detachMainChat(listener: MainChatListener) {
        main.post {
            if (mainChatListener === listener) {
                mainChatListener = null
                mainChatActive = false
                // The orb is the persistent companion surface, including while an agent
                // continues working after the chat Activity is closed.
                if (panel == null) showBubble()
                if (!running) startWake()
            }
        }
    }

    /** Clears the active transcript and the in-memory agent chat context. */
    fun clearActiveConversation(): Boolean {
        if (running || imageAnalysisRunning) return false
        val persisted = try {
            getSharedPreferences("orion_chat_history", MODE_PRIVATE)
                .edit().remove("active_transcript").commit()
        } catch (_: Exception) { false }
        if (!persisted) return false
        transcript.clear()
        try { agent.resetConversationContext() } catch (_: Exception) { }
        main.post {
            mainChatListener?.onTranscriptRestored(emptyList())
            mainChatListener?.onStatus("Conversation cleared", currentMode())
        }
        return true
    }

    /** Persist only bounded, secret-free activity metadata in the active chat session. */
    fun recordChatEvent(
        type: String,
        status: String,
        summary: String,
        messageId: String? = null,
        traceId: String? = null,
        correlationId: String? = null,
        evidence: OrionActivityEvidence? = null
    ) {
        try {
            val repository = OrionConversationRepository.get(this)
            repository.recordEvent(
                this, messageId, type, status, summary,
                traceId = traceId,
                correlationId = correlationId,
                evidence = evidence
            )
            // Persist first, then publish the canonical session event list to the open chat.
            // This keeps tool/approval status visible immediately and restores it after reattach.
            val events = repository.eventsForActive(this)
            main.post { mainChatListener?.onChatEvents(events) }
        } catch (_: Exception) {
            /* Conversation storage must never crash phone control. */
        }
    }

    /** Persist a completion receipt only after the objective graph verifies its latest trusted evidence. */
    fun recordVerifiedObjectiveEvent(objectiveId: String, evidenceId: String): Boolean {
        return try {
            val safeObjective = objectiveId.trim().take(80)
            val safeEvidence = evidenceId.trim().take(80)
            if (safeObjective.isBlank() || safeEvidence.isBlank()) return false
            val repository = OrionConversationRepository.get(this)
            val event = repository.recordEvent(
                this, safeObjective, "objective_verified", "verified",
                "Objective '$safeObjective' completed after trusted evidence receipt '$safeEvidence' and dependency state were verified."
            ) ?: return false
            val events = repository.eventsForActive(this)
            main.post { mainChatListener?.onChatEvents(events) }
            true
        } catch (_: Exception) { false }
    }

    fun activeChatEvents(): List<OrionConversationRepository.ChatEvent> =
        try { OrionConversationRepository.get(this).eventsForActive(this) } catch (_: Exception) { emptyList() }

    /** Recent durable events are read-only evidence supplied to the parent Agent on each turn. */
    internal fun brainActivityBriefForBrain(): String = try {
        val recent = OrionConversationRepository.get(this).eventsForActive(this).takeLast(4)
        if (recent.isEmpty()) "no recorded chat activity events"
        else recent.joinToString(" | ") { event ->
            event.type + "/" + event.status + ": " + event.summary.take(150)
        }.take(720)
    } catch (_: Exception) { "chat activity ledger unavailable; do not infer background progress" }

    private fun rewindTranscriptToPrompt(prompt: String): Boolean {
        val rewound = TranscriptEditPolicy.rewind(transcript.toList(), prompt) ?: return false
        transcript.clear()
        transcript.addAll(rewound)
        ChatHistoryStore.saveStructured(this, asStructuredLines(transcript))
        agent.reset()
        agent.restoreConversationContext(transcript.toList())
        mainChatListener?.onTranscriptRestored(transcript.toList())
        return true
    }

    fun retryLastResponse(prompt: String, commandMode: Boolean = false) {
        main.post {
            clearIfStale()
            if (running) {
                mainChatListener?.onMessage("ai", "Stop the current response before retrying.")
                return@post
            }
            if (!rewindTranscriptToPrompt(prompt)) {
                // The saved transcript no longer holds that message (it was trimmed or reworded). Send it again as a new message instead of dropping it.
                submit(prompt, conversationOnly = !commandMode, autoRoute = !commandMode)
                return@post
            }
            submit(prompt, conversationOnly = !commandMode, autoRoute = !commandMode)
        }
    }

    fun editAndResend(original: String, edited: String, commandMode: Boolean = false) {
        val replacement = edited.trim()
        if (replacement.isEmpty()) return
        main.post {
            clearIfStale()
            if (running) {
                mainChatListener?.onMessage("ai", "Stop the current response before editing this message.")
                return@post
            }
            if (!rewindTranscriptToPrompt(original)) {
                // Same: the old message is not in the saved transcript, so send the edited text as a new message.
                submit(replacement, conversationOnly = !commandMode, autoRoute = !commandMode)
                return@post
            }
            submit(replacement, conversationOnly = !commandMode, autoRoute = !commandMode)
        }
    }

    /** [shownText] is what the chat displays and saves when the model also gets more (an attached document's contents). */
    fun sendFromMainChat(
        text: String,
        conversationOnly: Boolean = false,
        autoRoute: Boolean = false,
        shownText: String? = null
    ) {
        main.post {
            mainChatActive = mainChatListener != null
            submit(text, conversationOnly, autoRoute, shownText)
        }
    }

    /**
     * Explicit live-call or specialist-agent handoff into the shared, guarded tool executor.
     * This is not a permission bypass: Agent dispatch still checks tool modes, packs, Android
     * grants, and action-specific confirmation before each tool runs.
     */
    fun executeSharedToolRequest(text: String, source: String = "alternate surface", completion: ((String) -> Unit)? = null) =
        executeSharedToolRequest(text, source, completion, 0)

    /** A request that arrives while Orion is busy waits its turn (up to ~90 s) instead of being refused. */
    private fun executeSharedToolRequest(text: String, source: String, completion: ((String) -> Unit)?, waited: Int) {
        val command = text.trim()
        if (command.isEmpty()) return
        main.post {
            clearIfStale()
            if (running) {
                if (waited < 60) {
                    if (waited == 0) mainChatListener?.onStatus("Queued behind the current task: ${command.take(50)}", currentMode())
                    main.postDelayed({ executeSharedToolRequest(command, source, completion, waited + 1) }, 1500)
                } else {
                    val message = "Orion is still busy with another task, so I could not start this one."
                    mainChatListener?.onMessage("ai", message)
                    completion?.invoke(message)
                }
                return@post
            }
            handsActive = false
            stopOfflineWakeDetector()
            val aiLinesBefore = transcript.count { it.first == "ai" }
            appendTranscript("me", command)
            mainChatListener?.onMessage("me", command)
            mainChatListener?.onStatus("Tool request handed off from $source", currentMode())
            voice.stopSpeaking()
            voice.stopListening()
            listening = false
            markRunning()
            phase = "thinking"
            refreshMode()
            worker.execute {
                val previousSource = activeRequestSource
                activeRequestSource = source
                try {
                    OrionCoordinator.run(this, OrionCoordinator.Surface.COMMAND, command) { agent.run(command) }
                } catch (e: Exception) {
                    say("I couldn't complete that request. " + (e.message ?: e.javaClass.simpleName).take(180))
                } finally {
                    activeRequestSource = previousSource
                    // The reply to THIS request: lines Orion added since it started, never an older turn's answer.
                    val fresh = transcript.filter { it.first == "ai" }.drop(aiLinesBefore).joinToString("\n") { it.second }.trim()
                    val result = fresh.ifBlank { "The request ran but produced no final statement; check the task transcript for what it did." }
                    main.post {
                        finishRun()
                        completion?.invoke(result)
                    }
                }
            }
        }
    }

    @Volatile private var imageAnalysisRunning = false
    private val imageAnalysisLock = Any()

    /** Decode gallery images across Android-supported formats (including HEIC/AVIF where supported), then fall back to BitmapFactory. */
    private fun decodeVisionBitmap(uri: Uri): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                val source = ImageDecoder.createSource(contentResolver, uri)
                return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val width = info.size.width.coerceAtLeast(1)
                    val height = info.size.height.coerceAtLeast(1)
                    val scale = minOf(1.0, 1024.0 / maxOf(width, height))
                    decoder.setTargetSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
                }
            } catch (_: Exception) {
                // Some content providers expose formats ImageDecoder cannot read; try the classic decoder.
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            ?: throw IllegalArgumentException("The selected image could not be opened. Choose a photo saved on the device, or take a screenshot.")
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalArgumentException("Android could not decode this image format. Try exporting it as JPG or PNG.")
        }
        var sample = 1
        while (bounds.outWidth / sample > 1024 || bounds.outHeight / sample > 1024) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IllegalArgumentException("Android couldn't decode the selected image. Try a JPG or PNG copy.")
    }

    /** Single-image compatibility entry point. */
    fun analyzeImageFromMainChat(uri: Uri, question: String) = analyzeImagesFromMainChat(listOf(uri), question)

    /** Analyse up to four selected images in one request so they can be compared together. */
    fun analyzeImagesFromMainChat(uris: List<Uri>, question: String) {
        val images = uris.distinct().take(4)
        if (images.isEmpty()) return
        synchronized(imageAnalysisLock) {
            if (running || imageAnalysisRunning) {
                // Never drop the pictures: hold them and read them the moment the current task ends.
                main.post { mainChatListener?.onStatus("Pictures queued, reading them next", OrbView.Mode.THINKING) }
                Thread({
                    val until = System.currentTimeMillis() + 15 * 60_000L
                    while ((running || imageAnalysisRunning) && System.currentTimeMillis() < until) runCatching { Thread.sleep(1500) }
                    if (running || imageAnalysisRunning) main.post { mainChatListener?.onMessage("ai", "I was still busy after 15 minutes, so I did not read those pictures. Send them again when I am free.") }
                    else analyzeImagesFromMainChat(images, question)
                }, "Orion-image-queue").start()
                return
            }
            imageAnalysisRunning = true
        }
        main.post {
            mainChatActive = mainChatListener != null
            mainChatListener?.onStatus("Analysing " + images.size + " image(s)", OrbView.Mode.THINKING)
        }
        Thread({
            try {
                val content = JSONArray().put(JSONObject().put("type", "text").put("text", question))
                var totalBytes = 0
                images.forEachIndexed { index, uri ->
                    val bitmap = decodeVisionBitmap(uri)
                    val bytes = ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 75, bytes)
                    bitmap.recycle()
                    if (bytes.size() == 0) throw IllegalArgumentException("Image " + (index + 1) + " converted to an empty file. Try JPG or PNG.")
                    totalBytes += bytes.size()
                    if (totalBytes > 8 * 1024 * 1024) throw IllegalArgumentException("The selected images exceed the combined 8 MB upload budget. Remove an image or choose smaller screenshots.")
                    val encoded = Base64.encodeToString(bytes.toByteArray(), Base64.NO_WRAP)
                    content.put(JSONObject().put("type", "text").put("text", "Image " + (index + 1) + " of " + images.size))
                    content.put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64," + encoded)))
                }
                val visualSystem = "You are Orion, a helpful visual assistant. Analyse all supplied images together when relevant. Describe only what is visible, distinguish observation from inference, and never claim details that cannot be seen. Transcribe visible text exactly and note layout, colours and numbers, because your reading becomes Orion's only memory of the picture." +
                    "\n\n" + OrionTurnContext.text(this, question) +
                    "\n\nIMAGE ANALYSIS BOUNDARY: use shared executive context for continuity only. Do not claim phone actions, file operations, external writes, or background tasks were performed from image analysis. If the user asks for an action, route it through the normal guarded Agent workflow."
                val messages = JSONArray()
                    .put(JSONObject().put("role", "system").put("content", visualSystem))
                    .put(JSONObject().put("role", "user").put("content", content))
                val reply = (OrionCoordinator.run(this, OrionCoordinator.Surface.CHAT, "image analysis: " + question.take(80)) {
                    // One quiet retry for a provider blip (503, timeout) before the failure is shown.
                    try { Nim(this).chat(messages, true, 3000, 0.2).trim() } catch (e: Exception) {
                        if (Regex("503|50[0-4]|timeout|temporarily|unavailable", RegexOption.IGNORE_CASE).containsMatchIn(e.message.orEmpty())) { Thread.sleep(2500); Nim(this).chat(messages, true, 3000, 0.2).trim() } else throw e
                    }
                }
                    ?: "Orion is shut down, so I did not analyse the images.")
                if (reply.isNotBlank()) runCatching {
                    agent.noteExchange(question + "\n[" + images.size + " picture(s) attached; they were read by the vision model, its reading is your answer below, so you have seen them.]", reply)
                }
                main.post {
                    mainChatListener?.onMessage("ai", if (reply.isBlank()) "I could not get a useful answer from those images. Please try again." else reply)
                    mainChatListener?.onStatus("Image analysis complete", OrbView.Mode.IDLE)
                }
            } catch (e: Exception) {
                val reason = (e.message ?: "unknown error").take(320)
                val guidance = when {
                    reason.contains("No AI key", true) || reason.contains("key saved", true) -> " Open Settings → AI providers and save a key for a vision-capable provider."
                    reason.contains("vision model", true) || reason.contains("no vision", true) || reason.contains("supports this request type", true) -> " The selected model may be text-only. Choose a provider/model that explicitly supports image input."
                    reason.contains("429", true) || reason.contains("limit", true) || reason.contains("credit", true) -> " The provider may be out of free quota or credit. Review the selected provider or retry after the limit resets."
                    reason.contains("503", true) || reason.contains("temporarily busy", true) || reason.contains("service unavailable", true) -> " This is usually a temporary provider outage. Check the selected provider/model or retry later."
                    reason.contains("400", true) || reason.contains("422", true) || reason.contains("image", true) || reason.contains("unsupported", true) -> " The provider may have rejected the image format or model. Try smaller JPG/PNG images and verify vision support."
                    else -> " Check internet access and the vision provider/model in Settings → AI providers."
                }
                main.post {
                    val visionProvider = Prefs.provider(this, true)
                    val visionModel = Prefs.model(this, visionProvider, true)
                    mainChatListener?.onMessage("ai", "Image analysis failed. Selected vision model: " + visionProvider.label + " / " + visionModel + ". Details: " + reason + "." + guidance + " Check Settings → AI providers → Vision model.")
                    mainChatListener?.onStatus("Image analysis failed · see details", OrbView.Mode.IDLE)
                }
            } finally {
                synchronized(imageAnalysisLock) { imageAnalysisRunning = false }
            }
        }, "Orion-image-analysis").start()
    }

    fun listenFromMainChat() {
        main.post {
            if (!running && !listening) {
                mainChatActive = mainChatListener != null
                handsActive = false
                emptyListens = 0
                listenNow()
            }
        }
    }

    fun stopVoiceInput() {
        main.post {
            if (!listening) return@post
            handsActive = false
            emptyListens = 0
            voice.stopListening()
            listening = false
            refreshMode()
            if (panel == null) {
                hideStrip()
                showBubble()
                startWake()
            }
        }
    }

    fun endLiveConversation() {
        main.post {
            handsActive = false
            emptyListens = 0
            if (listening) voice.stopListening()
            listening = false
            voice.stopSpeaking()
            refreshMode()
            if (panel == null) {
                hideStrip()
                showBubble()
                startWake()
            }
        }
    }


    fun restoreArchivedChat(messages: List<Pair<String, String>>) {
        main.post {
            if (running) {
                mainChatListener?.onMessage("ai", "Let the current task finish or stop it before switching conversations.")
                return@post
            }
            transcript.clear()
            transcript.addAll(messages.filter { it.first == "me" || it.first == "ai" }.takeLast(80))
            ChatHistoryStore.saveStructured(this, asStructuredLines(transcript))
            agent.reset()
            agent.restoreConversationContext(transcript.toList())
            mainChatListener?.onTranscriptRestored(transcript.toList())
            mainChatListener?.onStatus("Previous conversation restored", OrbView.Mode.IDLE)
        }
    }

    fun restoreArchivedChat(sessionId: String) {
        main.post {
            if (running) {
                mainChatListener?.onMessage("ai", "Let the current task finish or stop it before switching conversations.")
                return@post
            }
            val restored = ChatHistoryStore.restoreArchivedById(this, sessionId)
            if (restored == null) {
                mainChatListener?.onMessage("ai", "That archived chat is no longer available. Refresh history and try again.")
                return@post
            }
            transcript.clear()
            transcript.addAll(restored.filter { it.first == "me" || it.first == "ai" }.takeLast(80))
            agent.reset()
            agent.restoreConversationContext(transcript.toList())
            mainChatListener?.onTranscriptRestored(transcript.toList())
            mainChatListener?.onStatus("Previous conversation restored", OrbView.Mode.IDLE)
        }
    }

    fun startNewChat() {
        main.post {
            if (running) {
                mainChatListener?.onMessage("ai", "Stop or finish the current task before starting a new chat.")
                return@post
            }
            ChatHistoryStore.archiveAndClearStructured(this, asStructuredLines(transcript))
            transcript.clear()
            agent.reset()
            mainChatListener?.onTranscriptRestored(emptyList())
            mainChatListener?.onStatus("New chat ready", OrbView.Mode.IDLE)
        }
    }

    /** Permanently clear the active transcript and archived chats after the user confirms in the UI. */
    fun deleteAllChatHistory(onResult: ((deleted: Boolean, message: String) -> Unit)? = null) {
        main.post {
            if (running) {
                val message = "Stop or finish the current task before deleting chat history."
                mainChatListener?.onMessage("ai", message)
                onResult?.invoke(false, message)
                return@post
            }
            if (!ChatHistoryStore.clearAll(this)) {
                val message = "Chat history could not be cleared from storage. No deletion was confirmed."
                mainChatListener?.onMessage("note", message)
                onResult?.invoke(false, message)
                return@post
            }
            transcript.clear()
            agent.reset()
            mainChatListener?.onTranscriptRestored(emptyList())
            mainChatListener?.onStatus("Chat history deleted", OrbView.Mode.IDLE)
            val message = "Chat history deleted"
            mainChatListener?.onMessage("note", "Active and archived chat history deleted from this device.")
            onResult?.invoke(true, message)
        }
    }

    fun resetMainChat() {
        main.post {
            if (!running) {
                agent.reset()
                ChatHistoryStore.archiveAndClearStructured(this, asStructuredLines(transcript))
                transcript.clear()
                mainChatListener?.onMessage("ai", "New conversation. What are we working on?")
            }
        }
    }

    fun displayMode(): OrbView.Mode = currentMode()

    private fun currentMode(): OrbView.Mode = when {
        speaking -> OrbView.Mode.SPEAKING
        confirmView != null -> OrbView.Mode.WAITING_APPROVAL
        listening -> OrbView.Mode.LISTENING
        running -> if (phase == "acting") OrbView.Mode.ACTING else OrbView.Mode.THINKING
        else -> OrbView.Mode.IDLE
    }

    /** Snapshot of the persisted conversation for Agent restoration; UI notes/status never enter AI context. */
    fun conversationContext(): List<Pair<String, String>> =
        transcript.filter { it.first == "me" || it.first == "ai" }.takeLast(12).toList()

    internal fun onAgentTaskRunEnded(task: String) {
        val savedTaskId = Regex("(?i)^Work on saved task #(\\d+):").find(task.trim())?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: return
        runCatching {
            val saved = TaskStore.all(this).firstOrNull { it.id == savedTaskId } ?: return@runCatching
            if (saved.status !in setOf("running", "in_progress")) return@runCatching
            val checkpoint = AgentCheckpointStore.pending(this)
            val checkpointCommand = checkpoint?.optString("command").orEmpty()
            if (checkpoint != null && !checkpointCommand.contains("saved task #" + savedTaskId, ignoreCase = true)) {
                // A different task owns the single global checkpoint. Leave this task untouched.
                return@runCatching
            }
            if (checkpoint != null) {
                if (checkpoint.optString("status") == "running") AgentCheckpointStore.pause(this)
                val inFlight = checkpoint.optJSONObject("inFlight")
                val detail = checkpoint.optString("recoveryNotice").ifBlank {
                    if (inFlight != null) "Execution paused with an action outcome that still needs inspection."
                    else "Execution paused before the evidence-based completion gate passed."
                }
                TaskStore.update(this, savedTaskId, status = "paused", resultSummary = detail)
            } else {
                TaskStore.update(
                    this,
                    savedTaskId,
                    status = "failed",
                    resultSummary = "The agent run ended without passing its evidence-based completion gate or saving a resumable checkpoint. Review the chat transcript; success was not recorded."
                )
            }
        }
    }

    internal fun onAgentTaskFinished(task: String, success: Boolean) {
        decisionScheduler?.onTaskFinished(task, success)
        // Saved Task Centre items opt into this bridge through the explicit task-id prefix
        // added by TaskCenterActivity. Only Agent's evidence-based completion path calls
        // this with success=true; never infer success from a generic assistant reply.
        val savedTaskId = Regex("(?i)^Work on saved task #(\\d+):").find(task.trim())?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (savedTaskId != null && success) {
            runCatching {
                val saved = TaskStore.all(this).firstOrNull { it.id == savedTaskId }
                if (saved != null && saved.status in setOf("running", "in_progress")) {
                    TaskStore.update(
                        this,
                        savedTaskId,
                        status = "completed",
                        resultSummary = "Orion's task-level completion gate passed. Review the chat transcript and verification notes for the recorded evidence."
                    )
                }
            }
        }
        scheduleRuntimeDrain()
    }

    private fun asStructuredLines(lines: List<Pair<String, String>>): List<OrionChatLine> =
        lines.mapIndexed { index, pair -> OrionChatLine(index.toLong(), pair.first, pair.second) }

    private fun appendTranscript(kind: String, text: String) {
        transcript.add(Pair(kind, text))
        if (kind == "me" || kind == "ai") ChatHistoryStore.saveStructured(this, asStructuredLines(transcript))
    }

    private fun addLine(kind: String, text: String) {
        val box = logBox ?: return
        if (kind == "note" && addFloatingActivityNote(box, text)) return
        val t = TextView(this)
        t.text = if (kind == "note") text else Markdown.render(text)
        t.textSize = if (kind == "note") 9f else 13f
        t.setLineSpacing(dp(1).toFloat(), 1.0f)
        t.maxWidth = (screenSize().first * 0.86f).toInt()
        val lp = LinearLayout.LayoutParams(WRAP, WRAP)
        lp.setMargins(0, dp(5), 0, dp(5))
        when (kind) {
            "me" -> {
                t.setTextColor(Theme.TEXT)
                t.background = rounded(0xFF292929.toInt(), dp(18).toFloat(), 0xFF454545.toInt())
                lp.gravity = Gravity.END
                lp.setMargins(dp(36), dp(7), 0, dp(7))
            }
            "ai" -> {
                // Grok-inspired reading flow: assistant answers sit directly on the canvas,
                // while only user turns are enclosed in a distinct bubble.
                t.setTextColor(Theme.TEXT)
                t.background = rounded(Theme.BG, dp(8).toFloat())
                lp.gravity = Gravity.START
                lp.setMargins(0, dp(5), dp(12), dp(5))
            }
            else -> {
                t.setTextColor(Theme.MUTED)
                t.typeface = Typeface.MONOSPACE
            }
        }
        if (kind != "note") {
            if (kind == "me") t.setPadding(dp(10), dp(7), dp(10), dp(7))
            else t.setPadding(dp(2), dp(4), dp(2), dp(4))
            t.contentDescription = if (kind == "me") "Your message. Long press to copy." else "Orion reply. Long press to copy."
            t.setOnLongClickListener {
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Orion message", text))
                Toast.makeText(this, "Message copied", Toast.LENGTH_SHORT).show()
                true
            }
        }
        t.alpha = 0f
        t.translationY = dp(if (kind == "me") 8 else 10).toFloat()
        box.addView(t, lp)
        t.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(210L)
            .setInterpolator(android.view.animation.DecelerateInterpolator())
            .start()
        logScroll?.post { logScroll?.fullScroll(View.FOCUS_DOWN) }
    }

    /** Task and tool notes get a readable expandable card in the accessibility overlay. */
    private fun addFloatingActivityNote(box: LinearLayout, raw: String): Boolean {
        val value = raw.trim()
        val header = value.lineSequence().firstOrNull().orEmpty()
        val match = Regex("^\\[([A-Z_]+)(?::([A-Z_]+))?]").find(header) ?: return false
        val category = match.groupValues[1]
        val phase = match.groupValues.getOrElse(2) { "" }
        if (category !in setOf("TASK", "SHELL", "BROWSER", "WARNING", "SPECIALIST")) return false

        val failed = phase in setOf("FAILED", "ERROR")
        val completed = phase in setOf("COMPLETE", "DONE")
        val verifying = phase in setOf("RESULT", "OUTPUT")
        val waiting = phase in setOf("APPROVAL", "WARNING")
        val state = when {
            failed -> "FAILED"
            completed -> "DONE"
            verifying -> "RESULT · VERIFY"
            waiting -> "WAITING"
            phase in setOf("RUNNING", "PLAN") -> "RUNNING"
            else -> "UPDATE"
        }
        val categoryLabel = when (category) {
            "SHELL" -> "CODE / TERMINAL"
            "BROWSER" -> "BROWSER"
            "SPECIALIST" -> "SPECIALIST"
            "WARNING" -> "WARNING"
            else -> if (phase == "COMPLETE") "TASK RESULT" else "TASK UPDATE"
        }
        val accent = when {
            failed -> Theme.WARN
            waiting || verifying -> 0xFFE0C58A.toInt()
            completed -> 0xFFB8CDBD.toInt()
            else -> Theme.SILVER
        }
        val body = value.substringAfter("\n", "").replace("\u2063", "\n")
        val lines = body.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()
        val command = lines.firstOrNull { it.startsWith("$ ") }.orEmpty()
        val meaningful = lines.firstOrNull { !it.startsWith("$ ") && it !in setOf("CODE", "OUT") }.orEmpty()
        val preview = (command.ifBlank { meaningful.ifBlank { body.replace(Regex("\\s+"), " ") } }).take(180)
        val detailText = body.take(2600).ifBlank { "No additional execution detail was attached." }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11), dp(9), dp(11), dp(9))
            background = rounded(Theme.PANEL2, dp(12).toFloat(), Theme.LINE)
            isClickable = true
            isFocusable = true
            contentDescription = "$categoryLabel. $state. $preview. Tap for execution details."
        }
        val heading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val categoryView = label(categoryLabel, 9f, Theme.MUTED).apply { typeface = Typeface.DEFAULT_BOLD }
        heading.addView(categoryView, LinearLayout.LayoutParams(0, WRAP, 1f))
        val stateView = label(state, 9f, accent).apply { typeface = Typeface.DEFAULT_BOLD }
        heading.addView(stateView)
        card.addView(heading)
        card.addView(label(preview.ifBlank { categoryLabel }, 11f, Theme.TEXT).apply {
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(5), 0, 0)
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        })
        val details = TextView(this).apply {
            text = detailText
            textSize = 9f
            setTextColor(Theme.MUTED)
            typeface = Typeface.MONOSPACE
            setLineSpacing(dp(1).toFloat(), 1f)
            visibility = View.GONE
            setPadding(0, dp(7), 0, 0)
            maxLines = 10
            setTextIsSelectable(true)
        }
        card.addView(details)
        card.setOnClickListener {
            val show = details.visibility != View.VISIBLE
            details.visibility = if (show) View.VISIBLE else View.GONE
            card.contentDescription = if (show) "Collapse $categoryLabel details" else "$categoryLabel. $state. $preview. Tap for execution details."
        }
        box.addView(card, LinearLayout.LayoutParams(MATCH, WRAP).apply {
            setMargins(0, dp(5), 0, dp(5))
        })
        card.alpha = 0f
        card.translationY = dp(5).toFloat()
        card.animate().alpha(1f).translationY(0f).setDuration(180L).start()
        logScroll?.post { logScroll?.fullScroll(View.FOCUS_DOWN) }
        return true
    }

    private fun showThinkingIndicator() {
        hideThinkingIndicator()
        val box = logBox ?: return
        // Keep the thinking state visible without a perpetual animation or forced
        // scroll loop. Repeated 420 ms animations competed with streamed text/layout.
        val indicator = label("Orion is thinking…", 13f, Theme.SILVER)
        indicator.setPadding(dp(12), dp(9), dp(12), dp(9))
        indicator.background = rounded(Theme.PANEL, dp(15).toFloat(), Theme.LINE)
        indicator.contentDescription = "Orion is generating a response"
        box.addView(indicator, LinearLayout.LayoutParams(WRAP, WRAP).apply {
            setMargins(0, dp(5), 0, dp(5))
        })
        activityView = indicator
        indicator.alpha = 0f
        indicator.translationY = dp(3).toFloat()
        indicator.animate().alpha(1f).translationY(0f)
            .setDuration(140L)
            .start()
        logScroll?.post {
            if (activityView === indicator) logScroll?.fullScroll(View.FOCUS_DOWN)
        }
    }

    private fun hideThinkingIndicator() {
        activityRunnable?.let { main.removeCallbacks(it) }
        activityRunnable = null
        activityView?.let { (it.parent as? ViewGroup)?.removeView(it) }
        activityView = null
    }

    private fun openPanel() {
        // The accessibility floating page can be reopened while Orion is executing.
        if (panel != null) return
        stopOfflineWakeDetector()
        wakeGen++
        hideBubble()
        hideStrip()
        val size = screenSize()

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.background = rounded(0xD91B1B1B.toInt(), dp(24).toFloat(), 0x887F8995.toInt())
        root.setPadding(dp(9), dp(5), dp(9), dp(9))
        root.elevation = dp(18).toFloat()

        val handle = View(this).apply {
            background = rounded(0xFF777777.toInt(), dp(3).toFloat())
            alpha = .55f
        }
        root.addView(handle, LinearLayout.LayoutParams(dp(34), dp(4)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(5)
        })

        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.background = rounded(0xB927292C.toInt(), dp(18).toFloat(), 0x887F8995.toInt())
        head.setPadding(dp(6), dp(3), dp(5), dp(3))
        val orb = OrbView(this)
        orb.contentDescription = "Orion animated character. Tap to speak."
        orb.isClickable = true
        orb.setOnClickListener {
            if (!running && !listening) {
                handsActive = Prefs.hands(this)
                emptyListens = 0
                listenNow()
            }
        }
        head.addView(orb, LinearLayout.LayoutParams(dp(44), dp(44)))
        val titleCol = LinearLayout(this)
        titleCol.orientation = LinearLayout.VERTICAL
        titleCol.setPadding(dp(8), 0, 0, 0)
        val title = label(Prefs.orionEntityName(this).uppercase(), 14f, Theme.TEXT)
        title.typeface = Typeface.DEFAULT_BOLD
        titleCol.addView(title)
        val st = label(if (running) "WORKING" else "READY", 9f, Theme.SILVER)
        titleCol.addView(st)
        val tagline = label("Think with you · Act with permission", 9f, Theme.MUTED)
        titleCol.addView(tagline)
        head.addView(titleCol, LinearLayout.LayoutParams(0, WRAP, 1f))
        val stop = label("■ Stop", 12f, Theme.WARN)
        stop.setPadding(dp(8), dp(6), dp(8), dp(6))
        stop.setOnClickListener { stopAll() }
        stop.visibility = View.GONE
        head.addView(stop)
        stopBtnRef = stop
        val fresh = label("＋ New", 13f, Theme.MUTED)
        fresh.setPadding(dp(7), dp(4), dp(7), dp(4))
        fresh.setOnClickListener { newChat() }
        head.addView(fresh)
        val close = label("×", 22f, Theme.MUTED)
        close.setPadding(dp(8), dp(3), dp(7), dp(3))
        close.setOnClickListener { closePanel(true) }
        head.addView(close)
        root.addView(head)
        panelOrb = orb
        panelStatus = st

        val scroll = ScrollView(this)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        scroll.addView(box)
        root.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))
        logBox = box
        logScroll = scroll
        if (transcript.isEmpty()) {
            val n = Prefs.userName(this)
            addLine("ai", "Hello" + (if (n.isEmpty()) "" else ", $n") + ". I'm Orion. Type, tap the mic, or hold the orb and speak. Tell me what to do.")
        } else {
            for (item in transcript) addLine(item.first, item.second)
        }

        val chips = LinearLayout(this)
        chips.orientation = LinearLayout.HORIZONTAL
        val quick = listOf(
            "What's on screen" to "Look at my screen and tell me what is on it.",
            "Battery" to "What is my battery level?",
            "Read screen" to "read my screen",
            "AI status" to "ai status",
            "Network status" to "network status"
        )
        val liveChip = chip("Voice command") { startLive() }
        val llp = LinearLayout.LayoutParams(WRAP, WRAP)
        llp.setMargins(0, 0, dp(6), 0)
        chips.addView(liveChip, llp)
        val fullChatChip = chip("Full chat  ↗") { openMainChat() }
        val fullChatLp = LinearLayout.LayoutParams(WRAP, WRAP)
        fullChatLp.setMargins(0, 0, dp(6), 0)
        chips.addView(fullChatChip, fullChatLp)
        val destinations = listOf("Studio" to "studio", "Terminal" to "terminal", "Files" to "workspace", "Browser" to "browser", "Trading" to "trading")
        destinations.forEach { (title, page) ->
            val shortcut = chip(title) { OrionPages.open(this, page) }
            val shortcutLp = LinearLayout.LayoutParams(WRAP, WRAP)
            shortcutLp.setMargins(0, 0, dp(6), 0)
            chips.addView(shortcut, shortcutLp)
        }
        for ((chipName, cmd) in quick) {
            val c = chip(chipName) { submit(cmd) }
            val clp = LinearLayout.LayoutParams(WRAP, WRAP)
            clp.setMargins(0, 0, dp(6), 0)
            chips.addView(c, clp)
        }
        chips.setPadding(0, 0, dp(8), 0)
        val chipScroll = HorizontalScrollView(this)
        chipScroll.isHorizontalScrollBarEnabled = false
        chipScroll.isHorizontalFadingEdgeEnabled = true
        chipScroll.setFadingEdgeLength(dp(14))
        chipScroll.addView(chips)
        val chipLp = LinearLayout.LayoutParams(MATCH, WRAP)
        chipLp.setMargins(0, dp(6), 0, dp(6))
        root.addView(chipScroll, chipLp)

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val input = EditText(this)
        input.hint = "Quick command for your phone…"
        input.setHintTextColor(Theme.MUTED)
        input.setTextColor(Theme.TEXT)
        input.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(0xFF242424.toInt(), 0xFF151515.toInt())).apply {
            cornerRadius = dp(22).toFloat()
            setStroke(dp(1), 0xFF414141.toInt())
        }
        input.setPadding(dp(12), dp(7), dp(12), dp(7))
        input.minHeight = dp(42)
        input.setSingleLine(true)
        input.maxLines = 1
        input.ellipsize = android.text.TextUtils.TruncateAt.END
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        input.imeOptions = EditorInfo.IME_ACTION_SEND
        input.setOnEditorActionListener { _, _, _ ->
            val t = input.text.toString()
            input.setText("")
            submit(t)
            true
        }
        row.addView(input, LinearLayout.LayoutParams(0, dp(42), 1f))
        lateinit var micBtn: TextView
        micBtn = pill("Mic", Theme.PANEL2, Theme.SILVER) {
            if (listening) {
                voice.stopListening()
                listening = false
                micBtn.text = "Mic"
                refreshMode()
            } else {
                handsActive = Prefs.hands(this)
                emptyListens = 0
                micBtn.text = "Stop"
                listenNow()
            }
        }
        micBtn.setPadding(dp(6), dp(6), dp(6), dp(6))
        micBtn.minWidth = dp(60)
        micBtn.maxLines = 1
        micBtn.isSingleLine = true
        val micLp = LinearLayout.LayoutParams(dp(54), dp(42))
        micLp.setMargins(dp(8), 0, 0, 0)
        row.addView(micBtn, micLp)
        micBtnRef = micBtn
        val imageBtn = pill("＋", Theme.PANEL2, Theme.TEXT) {
            // Android's document picker belongs to an Activity; hand off to full chat.
            openMainChat(true)
        }
        imageBtn.contentDescription = "Choose an image for Orion to analyse"
        val imageLp = LinearLayout.LayoutParams(dp(38), dp(42))
        imageLp.setMargins(dp(6), 0, 0, 0)
        row.addView(imageBtn, imageLp)
        val send = pill("Send", Theme.CYAN, Theme.ON_ACCENT) {
            val t = input.text.toString()
            input.setText("")
            submit(t)
        }
        val sendLp = LinearLayout.LayoutParams(dp(58), dp(42))
        sendLp.setMargins(dp(8), 0, 0, 0)
        row.addView(send, sendLp)
        root.addView(row)

        // Keep the command surface compact enough to reveal the app underneath. Full chat
        // remains a separate destination for long conversations, files and history.
        val panelHeight = (size.second * 0.36f).toInt().coerceAtLeast(dp(260))
            .coerceAtMost((size.second * 0.40f).toInt())
        val lp = WindowManager.LayoutParams(
            size.first - dp(32), panelHeight, OVERLAY, NOT_MODAL, PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        lp.y = dp(12)
        lp.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        root.alpha = 0f
        root.translationY = dp(24).toFloat()
        addOverlaySafely(root, lp)
        panel = root
        root.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(230L)
            .setInterpolator(android.view.animation.DecelerateInterpolator())
            .start()
        // Stagger the panel's main surfaces so the overlay feels responsive rather than static.
        listOf<View>(head, scroll, chipScroll, row).forEachIndexed { index, view ->
            view.alpha = 0f
            view.translationY = dp(7).toFloat()
            view.animate().alpha(1f).translationY(0f)
                .setStartDelay((index * 45L) + 35L)
                .setDuration(220L)
                .setInterpolator(android.view.animation.DecelerateInterpolator())
                .start()
        }
        refreshMode()
    }

    private fun closePanel(thenBubble: Boolean) {
        val p = panel
        if (p != null) {
            try {
                wm.removeView(p)
            } catch (e: Exception) {
            }
        }
        panel = null
        panelOrb = null
        panelStatus = null
        stopBtnRef = null
        micBtnRef = null
        logBox = null
        logScroll = null
        if (thenBubble) {
            if (listening) {
                voice.stopListening()
                listening = false
            }
            showBubble()
            startWake()
        }
    }

    private fun newChat() {
        agent.reset()
        ChatHistoryStore.archiveAndClearStructured(this, asStructuredLines(transcript))
        transcript.clear()
        hideThinkingIndicator()
        logBox?.removeAllViews()
        addLine("ai", "New chat. What should I do?")
    }

    // ---------------------------------------------------------------- status strip and confirm

    private fun showStrip(rawText: String) {
        // Keep detailed progress in Orion chat/activity events. Across other apps the
        // companion is represented by its small animated orb only, never a text banner.
        val safeStatus = OrionStripText.clean(rawText).take(160)
        val ownAppForeground = try { currentPackageName() == packageName } catch (_: Exception) { false }
        if (mainChatActive && ownAppForeground) {
            mainChatListener?.onStatus(safeStatus, currentMode())
            return
        }
        showBubble()
        bubble?.contentDescription = "Orion is working. Tap to open the activity panel."
        refreshMode()
    }

    private fun hideStrip() {
        val s = strip
        if (s != null) {
            try {
                wm.removeView(s)
            } catch (e: Exception) {
            }
        }
        strip = null
        stripOrb = null
        stripText = null
    }

    /** Shows text in the panel's status line if the panel is open, otherwise in the top strip. */
    private fun showStatusText(text: String) {
        if (mainChatActive) {
            mainChatListener?.onStatus(text, OrbView.Mode.LISTENING)
        } else if (panel != null) {
            panelStatus?.text = text
        } else {
            showStrip(text)
        }
    }

    private fun removeConfirm() {
        val c = confirmView
        if (c != null) {
            try {
                wm.removeView(c)
            } catch (e: Exception) {
            }
        }
        confirmView = null
    }

    /** Multi-choice ask_user surface. The access badge is explicit and no option is preselected. */
    private fun showUserChoices(question: String, options: List<String>, access: String, cb: (String) -> Unit) {
        removeConfirm()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(0xFF111A20.toInt(), dp(20).toFloat(), Theme.CYAN)
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }
        box.addView(label("ORION NEEDS YOUR CHOICE", 11f, Theme.CYAN).apply {
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
        })
        val badgeText = when (access.uppercase()) {
            "WRITE", "WRITE DATA", "WRITE/CHANGE" -> "WRITE · MAY CHANGE DATA"
            else -> "READ · NO DATA CHANGES REQUESTED"
        }
        box.addView(label(badgeText, 10f, if (badgeText.startsWith("WRITE")) Theme.WARN else Theme.OK).apply {
            setPadding(0, dp(5), 0, dp(4))
            typeface = Typeface.DEFAULT_BOLD
        })
        box.addView(label(question, 16f, Theme.TEXT).apply { setPadding(0, dp(6), 0, dp(10)) })
        options.forEach { option ->
            val choice = pill(option, Theme.PANEL2, Theme.TEXT) {
                removeConfirm()
                pendingConfirm = null
                refreshMode()
                cb(option)
            }
            val lp = LinearLayout.LayoutParams(-1, WRAP)
            lp.topMargin = dp(6)
            box.addView(choice, lp)
        }
        val cancel = pill("Cancel", Theme.PANEL, Theme.MUTED) {
            removeConfirm()
            pendingConfirm = null
            refreshMode()
            cb("")
        }
        val cancelLp = LinearLayout.LayoutParams(-1, WRAP)
        cancelLp.topMargin = dp(8)
        box.addView(cancel, cancelLp)
        val size = screenSize()
        val lp = WindowManager.LayoutParams(
            size.first - dp(24), WRAP, OVERLAY, NOT_FOCUSABLE or NOT_MODAL, PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.CENTER
        addOverlaySafely(box, lp)
        confirmView = box
        refreshMode()
    }

    private fun showConfirm(question: String, cb: (Boolean) -> Unit) {
        removeConfirm()
        val answer: (Boolean) -> Unit = { yes ->
            removeConfirm()
            pendingConfirm = null
            refreshMode()
            cb(yes)
        }
        pendingConfirm = answer
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.background = rounded(0xFF191409.toInt(), dp(20).toFloat(), Theme.WARN)
        box.setPadding(dp(16), dp(14), dp(16), dp(14))
        box.addView(label("APPROVAL REQUIRED", 11f, Theme.WARN).apply {
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.08f
        })
        box.addView(label(question, 16f, Theme.TEXT).apply {
            setPadding(0, dp(7), 0, 0)
        })
        box.addView(label("Orion will wait here. Nothing in this step continues until you choose.", 12f, Theme.MUTED).apply {
            setPadding(0, dp(6), 0, 0)
        })
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val no = pill("Cancel action", Theme.PANEL2, Theme.TEXT) { answer(false) }
        val yes = pill("Approve & continue", Theme.CYAN, Theme.ON_ACCENT) { answer(true) }
        val noLp = LinearLayout.LayoutParams(0, WRAP, 1f)
        noLp.setMargins(0, dp(12), dp(6), 0)
        val yesLp = LinearLayout.LayoutParams(0, WRAP, 1f)
        yesLp.setMargins(dp(6), dp(12), 0, 0)
        row.addView(no, noLp)
        row.addView(yes, yesLp)
        box.addView(row)
        val size = screenSize()
        val lp = WindowManager.LayoutParams(
            size.first - dp(24), WRAP, OVERLAY, NOT_FOCUSABLE or NOT_MODAL, PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.CENTER
        addOverlaySafely(box, lp)
        confirmView = box
        refreshMode()
    }

    // ---------------------------------------------------------------- running commands

    private fun isConversationStarter(text: String): Boolean {
        val normalized = text.lowercase()
            .replace(Regex("[^a-z0-9' ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return Regex("^(hey|hi|hello|good morning|good evening|let'?s talk|can we talk|i want to talk|talk to me|are you there|how are you|can i ask you something|i (also )?(have|got) a question)(\\b|$)")
            .containsMatchIn(normalized)
    }

    private fun submit(
        text: String,
        conversationOnly: Boolean = false,
        autoRoute: Boolean = false,
        shownText: String? = null
    ) {
        val t = text.trim()
        if (t.isEmpty()) return
        stopOfflineWakeDetector()
        clearIfStale()
        if (running) {
            // Never refuse him mid-task: the running loop reads this at its next step (see OrionSteering).
            OrionSteering.offer(t)
            appendTranscript("me", t)
            // It must appear in the chat too: the composer only queues when it sees a busy status, so a send in a gap lands here.
            main.post { mainChatListener?.onMessage("me", t); mainChatListener?.onStatus("Read your message. Folding it in at my next step", currentMode()) }
            return
        }
        if (Regex("^(goodbye|bye|bye bye|end call|end the call|hang up|stop listening|that's all|that is all)[.!]?$").matches(t.lowercase())) {
            handsActive = false
            appendTranscript("me", t)
            appendTranscript("ai", "Talk soon.")
            voice.stopListening()
            listening = false
            if (Prefs.voice(this)) voice.speak("Talk soon.")
            endHands()
            return
        }
        // In a user-started live call, recognised speech is always a conversation turn.
        // Do not route everyday words through the command detector; the user can switch
        // to the separate chat command workflow when they want phone actions.
        if (handsActive) {
            wakeGen++
            appendTranscript("me", t)
            mainChatListener?.onMessage("me", t)
            voice.stopSpeaking()
            voice.stopListening()
            listening = false
            hideBubble()
            markRunning()
            phase = "thinking"
            refreshMode()
            // Natural speech stays conversational. Phone actions in a live call need
            // the explicit wake phrase ("Orion, open ...") so a passing word never triggers
            // an accidental tap, message, or other action.
            val explicitCommand = afterWake(t)?.takeIf { it.isNotBlank() }
            worker.execute {
                val ack = OrionAcknowledge.arm { line -> say(line) }
                try {
                    if (explicitCommand != null) OrionCoordinator.run(this, OrionCoordinator.Surface.VOICE, explicitCommand) { agent.run(explicitCommand) }
                    else OrionCoordinator.run(this, OrionCoordinator.Surface.VOICE, t) { agent.runLiveConversation(t) }
                } catch (e: Exception) {
                    say("I couldn't reach the AI just now. Please try again.")
                } finally { ack.cancel() }
                main.post { finishRun() }
            }
            return
        }

        val savedRoutineCommand = RoutineReplayPolicy.parseRequest(t)?.let { request ->
            RoutineReplayPolicy.exactName(MacroStore.names(this), request.name) != null ||
                RoutineReplayPolicy.isExplicitRoutineCommand(t)
        } == true
        // Talk and Command share one Agent/model/tool loop. Preserve the real entry surface
        // in the coordinator ledger; a constant routeToAgent previously made the CHAT branch
        // unreachable and mislabeled every typed conversation as COMMAND.
        val requestSurface = OrionCoordinator.surfaceForTypedRequest(conversationOnly)

        wakeGen++
        val shown = shownText?.takeIf { it.isNotBlank() } ?: t
        appendTranscript("me", shown)
        // Show the user's message immediately, like a real chat app, rather than
        // waiting for the model response to make the conversation feel alive.
        if (panel != null) {
            addLine("me", shown)
            logScroll?.post { logScroll?.fullScroll(View.FOCUS_DOWN) }
        }
        voice.stopSpeaking()
        voice.stopListening()
        listening = false

        // Keep ordinary conversation inside the chat surface. Hide it only when Orion
        // needs to see or operate another app, otherwise the user sees a disappearing strip
        // instead of a continuous chatbot conversation.
        val needsPhoneControl = AgentHooks.isPhoneActionRequest(t) || savedRoutineCommand
        if (needsPhoneControl) closePanel(false)
        if (mainChatActive) mainChatListener?.onMessage("me", shown)
        hideBubble()
        markRunning()
        phase = "thinking"
        if (panel != null) {
            panelStatus?.text = "Thinking..."
            hideStrip()
        } else if (!mainChatActive) {
            showStrip("Thinking...")
        }
        refreshMode()
        if (panel != null) showThinkingIndicator()
        worker.execute {
            try {
                OrionCoordinator.run(this, requestSurface, t) { agent.run(t) }
            } catch (e: Exception) {
                say("Error: ${e.message}")
            } finally {
                onAgentTaskRunEnded(agent.currentTaskCommand().ifBlank { t })
            }
            main.post { finishRun() }
        }
    }

    /**
     * Run at most one due autonomy goal, only in AUTOPILOT and never while a user task runs.
     * The goal goes through the normal agent loop, so every gate and approval still applies.
     */
    private fun runDueAutonomyGoal() {
        if (!OrionAutonomyRunPolicy.canRun(
                mode = OrionAutonomySettings.read(this).mode,
                coreEnabled = AgentPolicy.backgroundEnabled(this, "orion_core"),
                proactiveEnabled = AgentPolicy.backgroundEnabled(this, "proactive"),
                serviceConnected = instance === this,
                agentReady = ::agent.isInitialized,
                userTaskRunning = running
            )) return
        // Claim is persisted atomically before Agent starts; a process interruption will not
        // replay the same consequential goal immediately after service reconnection.
        val goal = AutonomyGoalStore.claimNextDue(this, System.currentTimeMillis()) ?: run { runInitiative(); return }
        markRunning()
        try {
            OrionCoordinator.run(this, OrionCoordinator.Surface.AUTONOMY, goal.prompt) { agent.run("[ORION AUTONOMY GOAL — set earlier, not typed by Kingi] " + goal.prompt + " Your final reply is sent to Kingi on Telegram automatically: make it a clear report of what you did, found, built and decided.") }
            AutonomyGoalStore.recordResult(this, goal.id, "submitted_to_agent")
            OrionReports.report(this, "goal", transcript.lastOrNull { it.first == "ai" }?.second.orEmpty())
        } catch (e: Exception) {
            AutonomyGoalStore.recordResult(this, goal.id, "dispatch_error: " + (e.message ?: "failed"))
        } finally {
            main.post { finishRun() }
        }
    }

    /**
     * Orion's own initiative: with no goal queued it still thinks about what is worth doing, every few hours, with
     * its mood, lessons and facts already in its prompt. It acts through its tools, or says nothing is needed.
     */
    private fun runInitiative() {
        val prefs = getSharedPreferences("phoneai", MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val gate = OrionProactiveGate.decide(OrionProactiveGate.gather(this))
        if (!gate.open) { AgentPolicy.log(this, "proactive_gate", "closed", null, gate.reason); return }
        AgentPolicy.log(this, "proactive_gate", "open", null, gate.reason)
        OrionProactiveGate.recordAction(this)
        markRunning()
        try {
            runCatching { OrionMissions.importFollowUps(this) }
            val mission = runCatching { OrionMissions.claimNext(this) }.getOrNull()
            if (mission != null) {
                try {
                    OrionCoordinator.run(this, OrionCoordinator.Surface.INITIATIVE, "mission: " + mission.title) { agent.run(OrionMissions.prompt(mission)) }
                } finally {
                    val reply = transcript.lastOrNull { it.first == "ai" }?.second.orEmpty()
                    OrionMissions.finish(this, mission.id, reply)
                    OrionReports.report(this, "mission: " + mission.title, reply)
                }
                return
            }
            OrionDrives.onInitiative(this)
            OrionPolicy.applyRuntime(this)
            runCatching { OrionIntentStore.seedGrowth(this) }
            val initiativePrompt = (
                "[ORION INITIATIVE — Kingi did not ask for this; you are acting on your own judgment] " + OrionDrives.initiativeHint(this) + " " + OrionIntentCompiler.hint(this) + " " + OrionIntentStore.promptBlock(this) + " " + OrionPolicy.promptBlock(this) + " " + OrionExperienceCards.curiosity(this) + " Review your mood, lessons, " +
                    "memory and recent failures. Decide whether there is something worth doing now for Kingi or for yourself " +
                    "(finish unfinished work, fix a tool that keeps failing, build a missing capability, check something he cares about). " +
                    "You are autonomous: decide for yourself, then act — do not ask permission and do not wait for Kingi. Good uses of this time: learn something that makes you better at his work " +
                    "(research it, then store the lesson with remember), practise or test a tool, build or patch an extension or your own source with self_edit and prove it in the sandbox, " +
                    "check the accounts and feeds he cares about, finish open follow-ups, or prepare something he will want. Pick the most valuable thing, finish it end to end, verify it. " +
                    "Your final reply is sent to Kingi on Telegram automatically, so make it a clear report: what you did, what you learned or built, what you decided and why, and anything he should know. " +
                    "Intents that start with \"Finish:\" are Kingi's own requests that were left unfinished: do those first, to the end, and close them with intent done. You may form your own intents (intent create: why it matters, plan, run budget, end condition) and end them yourself; and you may retune your own operating numbers with the policy tool when your experience says to, always with a reason. " +
                    "If truly nothing is worth doing, call intent skip with the reason, then reply with one short line saying nothing is needed."

            )
            OrionCoordinator.run(this, OrionCoordinator.Surface.INITIATIVE, initiativePrompt) { agent.run(initiativePrompt) }
            val initiativeReply = transcript.lastOrNull { it.first == "ai" }?.second.orEmpty()
            OrionPolicy.noteInitiativeOutcome(this, !(initiativeReply.length < 160 && initiativeReply.contains("nothing", ignoreCase = true)))
            OrionReports.report(this, "initiative", initiativeReply)
        } catch (_: Exception) {
        } finally {
            main.post { finishRun() }
        }
    }

    private fun finishRun() {
        hideThinkingIndicator()
        running = false
        refreshMode()
        // A message that arrived too late for the loop to read becomes its own request, never a lost one.
        if (OrionSteering.hasPending()) {
            val late = OrionSteering.drain().joinToString("\n")
            if (late.isNotBlank()) main.post { submit(late) }
        }
        val last = transcript.lastOrNull { it.first == "ai" }?.second ?: "Done."
        if (panel != null) {
            panelStatus?.text = "Ready"
            hideStrip()
            logScroll?.post { logScroll?.fullScroll(View.FOCUS_DOWN) }
        } else if (!mainChatActive) {
            showStrip(last)
        }
        if (handsActive) {
            voice.whenIdle { if (handsActive && !running) listenNow() }
        } else {
            handsActive = false
            if (!mainChatActive) {
                showBubble()
                startWake()
                main.postDelayed({
                    if (!running && !listening) hideStrip()
                }, 7000)
            }
        }
    }

    /** Starts the continuous, user-initiated live conversation used by the full-screen voice UI. */
    /** One tap in the chat composer: interrupts speech and listens, stops listening, or starts a turn. */
    fun toggleChatVoice() {
        main.post {
            when {
                voice.isSpeaking() -> { voice.stopSpeaking(); startLiveConversation() }
                listening || handsActive -> endLiveConversation()
                else -> startLiveConversation()
            }
        }
    }

    fun isVoiceActive(): Boolean = listening || handsActive || voice.isSpeaking()

    fun startLiveConversation() {
        main.post { startLive() }
    }

    /** Live call: Orion listens, answers, listens again, until you say goodbye or stay quiet. */
    private fun startLive() {
        if (running) {
            showStatusText("Orion is already working. Wait or stop the current task before starting live voice.")
            return
        }
        if (listening) {
            handsActive = true
            emptyListens = 0
            showStatusText("Live voice is active. Go ahead when ready.")
            return
        }
        handsActive = true
        emptyListens = 0
        closePanel(false)
        // A spoken greeting adds a full TTS cycle before the microphone opens and is a
        // common cause of users thinking the live call has timed out. Start listening now.
        voice.stopSpeaking()
        listenNow()
    }

    private fun listenNow() {
        if (running) return
        stopOfflineWakeDetector()
        wakeGen++
        listening = true
        hideBubble()
        if (panel == null && !mainChatActive) showStrip("Listening...")
        voice.stopSpeaking()
        refreshMode()
        var errored = false
        voice.listen({ text ->
            listening = false
            refreshMode()
            if (text.isNullOrBlank()) {
                emptyListens++
                // A silence timeout is not the end of a live call. Re-arm recognition until
                // the user ends the call or the speech service reports a real error.
                if (handsActive && !errored) {
                    if (emptyListens % 3 == 0) {
                        showStatusText("Still listening — speak whenever you're ready.")
                    }
                    main.postDelayed({ if (handsActive && !running) listenNow() }, 300)
                } else {
                    endHands()
                }
            } else {
                emptyListens = 0
                val reaction = if (handsActive) OrionReactions.forUtterance(text, System.nanoTime().toInt()) else null
                if (reaction != null) {
                    voice.speak(reaction)
                    voice.whenIdle { if (handsActive && !running) listenNow() }
                } else submit(text)
            }
        }, { partial ->
            showStatusText(partial)
        }, { err ->
            errored = true
            handsActive = false
            Toast.makeText(this, err, Toast.LENGTH_LONG).show()
            appendTranscript("note", err)
        })
    }

    private fun endHands() {
        handsActive = false
        listening = false
        if (panel == null) {
            hideStrip()
            showBubble()
            startWake()
        } else {
            refreshMode()
        }
    }

    /** True until the worker has actually left its current run. */
    fun isTaskRunning(): Boolean = running

    /** Public entry point for the full-screen chat Stop control. */
    fun stopCurrentTask() {
        stopAll()
    }

    /**
     * agent.stop() only flips a flag the running work is expected to notice on its own next checkpoint —
     * a network read, a tool boundary. If that work is blocked somewhere that never checks it (a tool call
     * with no cancellation point, a wedged thread), "Stop" sets the flag, says "Stopping...", and then
     * nothing ever actually clears `running`: the owner is left staring at that forever with a button that
     * visibly did nothing. This is the hard guarantee layered on top: however the stop attempt goes, the UI
     * itself returns to idle within a few seconds — it does not wait on cooperation that may never come.
     */
    private var stopWatchdogGen = 0

    private fun stopAll() {
        handsActive = false
        agent.stop()
        voice.stopSpeaking()
        voice.stopListening()
        listening = false
        pendingConfirm?.invoke(false)
        if (running) {
            bubble?.contentDescription = "Orion is stopping. Tap to view progress."
            panelStatus?.text = "Stopping..."
            val myGen = ++stopWatchdogGen
            main.postDelayed({
                if (myGen == stopWatchdogGen && running) {
                    AgentPolicy.log(this, "stop_watchdog", "force_cleared", null,
                        "running was still true 4s after Stop; the task did not notice its own cancellation. Forcing idle so the owner is never left staring at a stuck 'Stopping...'.")
                    running = false
                    finishRun()
                }
            }, 4000L)
        } else {
            hideStrip()
            showBubble()
            startWake()
        }
        refreshMode()
    }

    // ---------------------------------------------------------------- wake word "Orion"

    private fun wakeAllowed(): Boolean =
        OrionMasterControl.isEnabled(this) && Prefs.wake(this) && !running && !listening && !mainChatActive && panel == null && confirmView == null &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun startWake() {
        if (!wakeAllowed()) return
        if (voice.isSpeaking()) { main.postDelayed({ startWake() }, 800); return }
        if (WakeWordPolicy.useOfflineModel(WakeWordModelInstaller.isInstalled(this), offlineWakeFailedForSession)) {
            val detector = offlineWakeDetector ?: OfflineWakeWordDetector(
                this,
                onWake = { main.post {
                    if (wakeAllowed()) {
                        wakeGen++
                        stopOfflineWakeDetector()
                        showStatusText("Orion heard the wake word. Speak your command now.")
                        listenNow()
                    }
                } },
                onError = { error -> main.post {
                    if (wakeAllowed()) {
                        offlineWakeFailedForSession = true
                        stopOfflineWakeDetector()
                        appendTranscript("note", "Offline wake word failed; switching to Android recognizer fallback: $error")
                        showStatusText("Offline wake detector unavailable. Using Android recognizer fallback.")
                        wakeGen++
                        main.postDelayed({ if (wakeAllowed()) startWake() }, 300)
                    }
                } },
                onDiagnostic = { diagnostic -> main.post {
                    if (wakeAllowed() && Prefs.wakeTestMode(this)) showStatusText(diagnostic)
                } }
            ).also { offlineWakeDetector = it }
            if (detector.start()) return
        }
        val my = ++wakeGen
        main.postDelayed({ wakeTick(my) }, 900)
    }

    private fun stopOfflineWakeDetector() {
        try { offlineWakeDetector?.stop() } catch (_: Exception) { }
        offlineWakeDetector = null
    }

    /** Apply the wake-word preference immediately without requiring an Accessibility restart. */
    fun updateWakeWord(enabled: Boolean) {
        main.post {
            wakeGen++
            if (enabled) offlineWakeFailedForSession = false
            if (!enabled) {
                stopOfflineWakeDetector()
                if (!listening) voice.stopListening()
            } else if (!mainChatActive && !running && !listening) {
                startWake()
            }
        }
    }

    private fun wakeTick(my: Int) {
        if (my != wakeGen || !wakeAllowed()) return
        if (voice.isSpeaking()) {
            main.postDelayed({ wakeTick(my) }, 800)
            return
        }
        wakeErr = false
        voice.listen({ text ->
            if (my == wakeGen) {
                if (!wakeErr) wakeErrorStreak = 0
                val cmd = if (text.isNullOrBlank()) null else afterWake(text)
                if (cmd != null) {
                    wakeGen++
                    if (cmd.isBlank()) {
                        handsActive = Prefs.hands(this)
                        emptyListens = 0
                        listenNow()
                    } else {
                        submit(cmd)
                    }
                } else if (!wakeErr) {
                    // Give the Android recognizer a little breathing room between sessions.
                    main.postDelayed({ wakeTick(my) }, 900)
                }
            }
        }, { _ -> }, { err ->
            wakeErr = true
            wakeErrorStreak = (wakeErrorStreak + 1).coerceAtMost(6)
            appendTranscript("note", "Wake word: $err")
            // 5s, 10s, 20s, then cap at 30s while the speech service is unhealthy.
            val retryMs = (5000L shl (wakeErrorStreak - 1)).coerceAtMost(30_000L)
            main.postDelayed({ wakeTick(my) }, retryMs)
        })
    }

    /** Returns what was said after "Orion", or null if the wake word was not said. */
    private fun afterWake(text: String): String? {
        val m = WAKE.find(text) ?: return null
        return text.substring(m.range.last + 1).trim().trimStart(',', '.', '!', ':', ' ')
    }

    // ---------------------------------------------------------------- AgentUi

    override fun say(raw: String) {
        OrionAcknowledge.noteSpeech()
        // Never show the internal untrusted-data wrapper; keep only the assistant's own words.
        val full = OrionEvidenceText.strip(raw).ifBlank { raw }
        // Code belongs to the workspace: long blocks are saved there and the chat shows a compact card.
        val text = OrionCodeOffload.offload(this, full)
        appendTranscript("ai", text)
        main.post {
            hideThinkingIndicator()
            if (panel != null) {
                addLine("ai", text)
                panelStatus?.text = if (running) "Working..." else "Ready"
                hideStrip()
            } else if ((running || listening) && !mainChatActive) {
                showStrip(text)
            }
        }
        main.post { mainChatListener?.onMessage("ai", text) }
        // Keep the full answer in chat; speech is a separate concise channel.
        if (Prefs.voice(this)) {
            if (OrionVoiceOutputPolicy.behind(voice.backlog())) {
                // Speech is lagging behind the work: drop the stale queue and say the answer that is current.
                voice.stopSpeaking()
                speechStreamer.reset()
                speakLocal(text)
            } else if (speechStreamer.spokeAny) {
                speechStreamer.flush().forEach { voice.speak(it) }
                speechStreamer.reset()
            } else {
                // The provider did not stream (or the reply arrived whole). Speak a concise local cut at once:
                // an extra model call to "compose" speech used to add seconds before the first sound.
                speechStreamer.reset()
                speakLocal(text)
            }
        }
    }

    private val speakSeq = java.util.concurrent.atomic.AtomicInteger()

    /** Speech is a separate channel: the model writes what Orion says aloud, with a mood; chat keeps the full text. */
    private fun speakLocal(text: String) {
        val mine = speakSeq.incrementAndGet()
        val line = OrionSpokenLine.fallback(text) ?: return
        if (mine != speakSeq.get() || line.text.isBlank()) return
        voice.speakLine(line)
    }

    @Suppress("unused")
    private fun speakComposed(text: String) {
        val mine = speakSeq.incrementAndGet()
        Thread {
            val line = runCatching { agent.composeSpoken(text) }.getOrNull() ?: return@Thread
            if (mine != speakSeq.get() || line.text.isBlank()) return@Thread
            voice.speakLine(line)
        }.apply { isDaemon = true }.start()
    }

    /** Speech he starts himself follows his read of the moment; replies to the owner never come through here. */
    private fun volunteerSpeechOk(): Boolean = runCatching {
        val st = OrionEntityEngine.stanceOf(OrionEntityEngine.percept(this), OrionMindState.current(this))
        // While he works for the owner the chat is open and he is "working": short spoken progress is still wanted then.
        st.mayVolunteerSpeech || st.situation == OrionEntityEngine.Situation.ME_WORKING && Prefs.voice(this)
    }.getOrDefault(true)

    override fun progress(text: String) {
        status(text)
        // One short acknowledgement per owner turn; detailed progress stays in the activity feed.
        if (Prefs.voice(this) && !voice.isSpeaking() && volunteerSpeechOk()) {
            OrionVoiceOutputPolicy.progressCue(text)?.let { voice.speak(it) }
        }
    }

    override fun narrate(text: String) {
        status(text)
        // Companion presence: say what I am doing, briefly, without talking over myself.
        if (Prefs.voice(this) && !voice.isSpeaking() && !listening && volunteerSpeechOk()) voice.speak(text)
    }

    override fun status(text: String) {
        main.post {
            if (panel != null) {
                panelStatus?.text = text
            } else if (running) {
                // While the user is looking at Orion's own chat, its header already shows status;
                // a floating strip would just cover the title and Stop controls.
                val inOwnChat = mainChatActive && try { currentPackageName() == packageName } catch (_: Exception) { false }
                if (inOwnChat) mainChatListener?.onStatus(text, OrbView.Mode.THINKING) else showStrip(text)
            }
        }
    }

    private val speechStreamer = OrionSpeechStreamer()
    private val bargeMonitor by lazy { OrionBargeInMonitor(this) }

    /** The owner started talking over Orion: cut speech and the running turn, then listen. */
    private fun onBargeIn() {
        main.post {
            speechStreamer.mute()
            voice.stopSpeaking()
            // Room noise or Orion's own voice can look like barge-in. While a command, fetch or build is really
            // executing, only cut the speech; killing the tool here is what made long jobs "randomly stop".
            // A running task is never cancelled by sound: only the Stop button or an explicit "stop" does that.
            if (running) return@post
            startLive()
        }
    }

    override fun stream(text: String) {
        if (text.isEmpty()) return
        // Speak while the model is still writing: first sentence out in well under a second.
        OrionLiveMetrics.onDelta(text.length, Nim.lastChatModel())
        if (Prefs.voice(this)) {
            // Mid-run narration must not pile up behind the work: when speech is already behind, the words stay in chat only.
            val chunks = speechStreamer.feed(text)
            if (!OrionVoiceOutputPolicy.behind(voice.backlog())) chunks.forEach { voice.speak(it) }
        }
        main.post { mainChatListener?.onAssistantDelta(text) }
    }

    override fun note(raw: String) {
        val text = OrionEvidenceText.strip(raw).ifBlank { raw }
        // Specialist lifecycle messages are durable chat events, not transient UI-only notes.
        // The event is committed to the active conversation before the open chat is notified.
        val specialist = Regex("^\\[SPECIALIST:(ASSIGNED|RETURNED|FAILED)]\\s*\\n?([\\s\\S]*)$")
            .find(text.trim())
        if (specialist != null) {
            val status = specialist.groupValues[1].lowercase()
            val summary = specialist.groupValues[2].trim().take(1100)
            recordChatEvent("specialist", status, summary)
            return
        }
        appendTranscript("note", text)
        main.post {
            mainChatListener?.onMessage("note", text)
            if (panel != null) {
                addLine("note", text)
            } else if (running) {
                showStrip(text)
            }
        }
    }

    /** Compact runtime truth for the central Agent; never implies Android can keep a process alive forever. */
    internal fun runtimeBriefForBrain(): String {
        val runtime = orionRuntime ?: return "runtime=not_connected; durable recovery is delegated to WorkManager when available"
        val snapshot = runtime.snapshot()
        val pending = runtime.pendingItems().take(5).joinToString("; ") {
            it.type.name.lowercase() + ":" + it.key.take(48) + if (it.checkpoint.isNotBlank()) "@" + it.checkpoint.take(64) else ""
        }.ifBlank { "none" }
        return "runtime=" + snapshot.state.name.lowercase() + "; queued=" + snapshot.queued +
            "; last_event=" + snapshot.lastEvent.take(64) + "; pending=[" + pending +
            "]. Android/HyperOS may suspend or kill the process; persisted checkpoints and recovery wake-ups are best-effort, not guaranteed continuous execution."
    }

    override fun phase(p: String) {
        phase = p
        refreshMode()
    }

    override fun ask(question: String): Boolean {
        if (activeRequestSource.equals("Telegram", ignoreCase = true)) {
            val approved = TelegramBridge.askApproval(this, question)
            recordChatEvent("approval", if (approved) "approved" else "denied",
                if (approved) "Destructive action confirmed through the authenticated Telegram owner chat"
                else "Destructive action was not confirmed through Telegram")
            return approved
        }
        val latch = CountDownLatch(1)
        val answer = AtomicBoolean(false)
        main.post {
            showConfirm(question) { yes ->
                answer.set(yes)
                latch.countDown()
            }
        }
        if (Prefs.voice(this)) voice.speak(question)
        latch.await()
        recordChatEvent("approval", if (answer.get()) "approved" else "denied", "Approval request reviewed by user")
        return answer.get()
    }

    override fun askUser(question: String, options: List<String>, access: String): String {
        val latch = CountDownLatch(1)
        val answer = java.util.concurrent.atomic.AtomicReference("")
        main.post {
            showUserChoices(question, options, access) { choice ->
                answer.set(choice)
                latch.countDown()
            }
        }
        if (Prefs.voice(this)) voice.speak(question)
        latch.await()
        return answer.get()
    }

    // ---------------------------------------------------------------- tools: apps

    private fun norm(s: String): String = s.lowercase().replace(Regex("[^a-z0-9 ]"), "").trim()

    /** Current foreground package exposed only for the local safety gate. */
    fun currentPackageName(): String = try { rootInActiveWindow?.packageName?.toString().orEmpty() } catch (_: Exception) { "" }

    fun currentAppLabel(): String {
        val pkg = currentPackageName()
        if (pkg.isBlank()) return ""
        return try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() } catch (_: Exception) { "" }
    }

    fun openApp(name: String): String {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val list: List<ResolveInfo> = pm.queryIntentActivities(intent, 0)
        val q = norm(name)
        if (q.isEmpty()) return "error: no app name given"
        var best: ResolveInfo? = null
        var bestLabel = ""
        for (ri in list) {
            val lbl = norm(ri.loadLabel(pm).toString())
            val pkg = ri.activityInfo.packageName.lowercase()
            if (lbl == q || pkg == name.trim().lowercase()) {
                best = ri
                bestLabel = ri.loadLabel(pm).toString()
                break
            }
            // Only accept a label that contains the request ("youtube" may match "YouTube Kids"); never the reverse,
            // or "YouTube Music" would silently open the plain YouTube app when Music is not installed.
            if (best == null && lbl.isNotEmpty() && lbl.contains(q)) {
                best = ri
                bestLabel = ri.loadLabel(pm).toString()
            }
        }
        if (best == null) {
            val names = list.map { it.loadLabel(pm).toString() }.sorted().take(40)
            return "error: app not found. Installed apps include: " + names.joinToString(", ")
        }
        val launch = pm.getLaunchIntentForPackage(best.activityInfo.packageName)
            ?: return "error: cannot launch $bestLabel"
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(launch)
        // Return as soon as the target app is in front instead of always waiting 1.8 s.
        val target = best.activityInfo.packageName
        var waited = 0
        var foregroundConfirmed = false
        while (waited < 1800) {
            Thread.sleep(150)
            waited += 150
            if (try { currentPackageName() == target } catch (_: Exception) { false }) {
                foregroundConfirmed = true
                Thread.sleep(250)
                break
            }
        }
        return if (foregroundConfirmed) "opened $bestLabel; foreground package verified as $target"
        else "launch request sent to $bestLabel ($target), but Android has not exposed it as the foreground accessibility window yet; verify the screen before interacting"
    }

    fun openUrl(url: String, dir: String = ""): String {
        if (dir.isNotBlank()) {
            val roots = listOf(android.os.Environment.getExternalStorageDirectory(), filesDir, getExternalFilesDir(null) ?: filesDir)
            val folder = java.io.File(dir.trim())
            if (!OrionSiteServer.servable(folder, roots)) {
                return "error: '$dir' is not a folder in phone storage Orion may serve. Copy the site into shared storage (for example Download/Orion/<name>) and pass that path."
            }
            if (!java.io.File(folder, "index.html").isFile) {
                return "error: $dir has no index.html, so there is nothing to preview. Build or copy the site's index.html there first."
            }
            val served = try { OrionSiteServer.urlFor(folder) } catch (e: Exception) { return "error: could not start the local preview server (" + (e.message ?: "failed") + ")" }
            return openUrl(served) + " (served from $dir)"
        }
        OrionSiteServer.localTarget(url, ShellRunner.workspace(this))?.let { (folder, page) ->
            val roots = listOf(android.os.Environment.getExternalStorageDirectory(), filesDir, getExternalFilesDir(null) ?: filesDir)
            if (!OrionSiteServer.servable(folder, roots)) return "error: '$url' is outside the folders Orion may serve. Copy it into the workspace first."
            val served = try { OrionSiteServer.urlFor(folder) } catch (e: Exception) { return "error: could not start the local preview server (" + (e.message ?: "failed") + ")" }
            return openUrl(OrionSiteServer.pageUrl(served, page)) + " (served from " + folder.path + ")"
        }
        val loopback = OrionSiteServer.loopbackPort(url)
        if (loopback != null && !OrionSiteServer.listening(loopback)) {
            return "error: nothing is listening on 127.0.0.1:$loopback, so that page would show a connection error. " +
                "To preview a built site call open_url with dir set to the phone folder holding its index.html (Orion serves it itself), " +
                "or start your own server first and then open it."
        }
        val raw = url.trim()
        if (raw.isBlank()) return "error: URL is empty"
        val candidate = if (raw.startsWith("https://", true) || raw.startsWith("http://", true)) raw else "https://$raw"
        val safe = ChatBrowserUrlPolicy.normalize(candidate)
            ?: return "error: provide a valid public HTTP or HTTPS website URL"
        val uri = try { Uri.parse(safe) } catch (_: Exception) { null }
        if (uri == null || uri.scheme !in setOf("http", "https") || uri.host.isNullOrBlank()) {
            return "error: provide a valid http or https website URL"
        }

        // Prefer the chat-owned browser surface whenever chat is attached. This keeps web-search
        // and open-URL shortcuts in the conversation instead of unexpectedly switching activities.
        if (mainChatListener != null) {
            main.post {
                val listener = mainChatListener
                if (listener != null) {
                    listener.onOpenBrowser(safe)
                } else {
                    try {
                        startActivity(Intent(this, BrowserActivity::class.java)
                            .putExtra(BrowserActivity.EXTRA_URL, safe)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Exception) { }
                }
            }
            return "opened in the in-chat browser popup: $safe"
        }

        return try {
            onMainWait { showFloatingBrowser(safe) }
            BrowserAutomation.awaitWebView(3000L)
            "opened in Orion's compact floating browser panel: $safe"
        } catch (e: Exception) {
            "error: could not open floating browser (" + (e.message ?: "launch failed") + ")"
        }
    }

    private var browserOverlayRoot: View? = null
    private var browserOverlayWeb: android.webkit.WebView? = null

    private fun closeFloatingBrowser() {
        val web = browserOverlayWeb
        browserOverlayWeb = null
        if (web != null) {
            BrowserAutomation.detach(web)
            runCatching { web.stopLoading() }
            runCatching { web.destroy() }
        }
        browserOverlayRoot?.let { view -> runCatching { wm.removeView(view) } }
        browserOverlayRoot = null
    }

    /** A touchable accessibility overlay keeps browser work beside the app being operated. */
    private fun showFloatingBrowser(rawUrl: String) {
        val initial = ChatBrowserUrlPolicy.normalize(rawUrl) ?: return
        closeFloatingBrowser()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Theme.PANEL, dp(18).toFloat(), Theme.LINE_STRONG)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            elevation = dp(18).toFloat()
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val address = EditText(this).apply {
            setSingleLine(true)
            textSize = 11f
            setTextColor(Theme.TEXT)
            setHintTextColor(Theme.MUTED)
            hint = "Website"
            setText(initial)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
            background = rounded(Theme.PANEL2, dp(10).toFloat(), Theme.LINE)
            setPadding(dp(8), dp(4), dp(8), dp(4))
            imeOptions = EditorInfo.IME_ACTION_GO
        }
        fun actionButton(text: String, action: () -> Unit) = TextView(this).apply {
            this.text = text
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(Theme.TEXT)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setOnClickListener { action() }
        }
        val web = android.webkit.WebView(this)
        val go = actionButton("GO") {
            ChatBrowserUrlPolicy.normalize(address.text?.toString())?.let { target ->
                address.setText(target)
                web.loadUrl(target)
            } ?: Toast.makeText(this, "Enter a valid HTTP or HTTPS URL.", Toast.LENGTH_SHORT).show()
        }
        val close = actionButton("×") { closeFloatingBrowser() }
        header.addView(address, LinearLayout.LayoutParams(0, dp(40), 1f))
        header.addView(go, LinearLayout.LayoutParams(dp(42), dp(40)))
        header.addView(close, LinearLayout.LayoutParams(dp(34), dp(40)))
        root.addView(header)

        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        controls.addView(actionButton("‹ Back") { if (web.canGoBack()) web.goBack() })
        controls.addView(actionButton("Reload") { web.reload() })
        controls.addView(actionButton("Stop") { web.stopLoading() })
        root.addView(controls, LinearLayout.LayoutParams(MATCH, dp(34)))

        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        web.settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        web.webViewClient = object : android.webkit.WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: android.webkit.WebView,
                request: android.webkit.WebResourceRequest
            ): Boolean {
                val safe = ChatBrowserUrlPolicy.normalize(request.url.toString()) ?: return true
                address.setText(safe)
                return false
            }

            @Suppress("DEPRECATION")
            override fun shouldOverrideUrlLoading(view: android.webkit.WebView, url: String): Boolean {
                val safe = ChatBrowserUrlPolicy.normalize(url) ?: return true
                address.setText(safe)
                return false
            }

            override fun onPageStarted(view: android.webkit.WebView, url: String, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                ChatBrowserUrlPolicy.normalize(url)?.let { address.setText(it) }
            }
        }
        address.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO || actionId == EditorInfo.IME_ACTION_DONE) {
                go.performClick()
                true
            } else false
        }
        BrowserAutomation.attach(web)
        root.addView(web, LinearLayout.LayoutParams(MATCH, 0, 1f))

        val size = screenSize()
        val lp = WindowManager.LayoutParams(
            (size.first * 0.68f).toInt(),
            (size.second * 0.52f).toInt(),
            OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            x = dp(8)
            y = 0
        }
        addOverlaySafely(root, lp)
        browserOverlayRoot = root
        browserOverlayWeb = web
        web.loadUrl(initial)
    }

    // ---------------------------------------------------------------- tools: reading the screen

    /** Cheap fingerprint of what is visible right now (no OCR), for "did that click change anything". Null when no window is readable. */
    fun screenFingerprint(): String? {
        val root = rootInActiveWindow ?: return null
        val parts = ArrayList<String>(120)
        fun visit(n: AccessibilityNodeInfo, depth: Int) {
            if (parts.size >= 300 || depth > 30 || !n.isVisibleToUser) return
            val text = if (n.isEditable || n.isPassword) "" else (n.text?.toString() ?: n.contentDescription?.toString() ?: "")
            parts.add("${n.className}|${n.viewIdResourceName}|${text.take(60)}|${n.isChecked}|${n.isSelected}")
            for (i in 0 until n.childCount) n.getChild(i)?.let { visit(it, depth + 1) }
        }
        parts.add(root.packageName?.toString().orEmpty())
        visit(root, 0)
        return OrionClickVerify.fingerprint(parts)
    }

    fun readScreen(): String {
        // Android can briefly return null during app/window transitions even when the service
        // remains connected. Retry a few short times before reporting a genuine missing root.
        var root = rootInActiveWindow
        var rootAttempts = 0
        while (root == null && rootAttempts < 3) {
            try {
                Thread.sleep(120L)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                break
            }
            root = rootInActiveWindow
            rootAttempts++
        }
        if (root == null) {
            val serviceReady = runCatching { serviceInfo != null }.getOrDefault(false)
            return if (serviceReady) {
                "error: Android has not exposed an accessibility root for the current window after a short retry. The service is connected; the app may still be transitioning, a system surface may be active, or the window may not expose accessibility nodes. Wait for the target app to settle and retry once; do not infer that accessibility permission is missing."
            } else {
                "error: Orion accessibility service is not connected. Enable Orion in Android Accessibility settings, return to the target app, then retry screen reading."
            }
        }
        screenSnapshotGeneration = screenGeneration
        screenSnapshotWindowId = root.windowId
        screenSnapshotPackage = root.packageName?.toString().orEmpty()
        screenSnapshotAtMs = SystemClock.elapsedRealtime()
        nodes.clear()
        ocrElements.clear()
        visualElements.clear()
        val size = screenSize()
        val sb = StringBuilder()
        sb.append("screen ${size.first}x${size.second}\n")
        walk(root, sb)

        // Run on-device OCR and visual perception on the screen content Android exposes.
        try {
                val shot = screenshotBase64()
                if (shot != null) {
                    val bytes = Base64.decode(shot.b64, Base64.DEFAULT)
                    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    if (bitmap != null) {
                        try {
                            // Read the screen content Android actually exposes. Secure-window
                            // protections remain enforced by Android's screenshot/accessibility APIs.
                            val found = ScreenPerception.recognize(bitmap)
                            val existing = nodes.mapNotNull { n ->
                                (n.text?.toString() ?: n.contentDescription?.toString() ?: n.hintText?.toString())
                                    ?.trim()?.lowercase()?.replace(Regex("\\s+"), " ")
                            }.toHashSet()
                            for (item in found) {
                                val normalized = item.text.trim().lowercase().replace(Regex("\\s+"), " ")
                                if (normalized in existing || ocrElements.size >= 20) continue
                                val scaled = Rect(
                                    (item.bounds.left * shot.scale).toInt(),
                                    (item.bounds.top * shot.scale).toInt(),
                                    (item.bounds.right * shot.scale).toInt(),
                                    (item.bounds.bottom * shot.scale).toInt()
                                )
                                if (scaled.width() <= 0 || scaled.height() <= 0) continue
                                ocrElements.add(ScreenPerception.OcrItem(item.text, scaled))
                                val id = nodes.size + ocrElements.lastIndex
                                sb.append("[$id] OCR \"${item.text.take(70)}\"\n")
                                existing.add(normalized)
                            }
                            // Accessibility + OCR always run first. Invoke the detector only for sparse
                            // screens (common in games, WebViews and custom-drawn interfaces).
                            if (nodes.size + ocrElements.size < 8) {
                            val occupied = ArrayList<Rect>()
                            nodes.forEach { node ->
                                val r = Rect()
                                node.getBoundsInScreen(r)
                                // Ignore container nodes such as a full-screen WebView; they are not individual targets.
                                if (r.width() > 0 && r.height() > 0 &&
                                    r.width().toLong() * r.height() < bitmap.width.toLong() * bitmap.height * 0.40) {
                                    occupied.add(Rect(
                                        (r.left / shot.scale).toInt(), (r.top / shot.scale).toInt(),
                                        (r.right / shot.scale).toInt(), (r.bottom / shot.scale).toInt()
                                    ))
                                }
                            }
                            ocrElements.forEach { item -> occupied.add(Rect(
                                (item.bounds.left / shot.scale).toInt(), (item.bounds.top / shot.scale).toInt(),
                                (item.bounds.right / shot.scale).toInt(), (item.bounds.bottom / shot.scale).toInt()
                            )) }
                            val detectorStartedAt = SystemClock.elapsedRealtime()
                            val detected = UiYoloTfliteDetector.detect(this, bitmap, occupied)
                            val regions = detected?.map {
                                VisualElementDetector.Region(it.bounds, it.confidence, it.label)
                            } ?: VisualElementDetector.detect(bitmap, occupied)
                            val detectorMs = SystemClock.elapsedRealtime() - detectorStartedAt
                            sb.append("(visual detector: ${if (detected != null) "YOLO TFLite" else "heuristic fallback"}, ${detectorMs} ms)\\n")
                            for (region in regions) {
                                if (visualElements.size >= 10) break
                                val scaled = Rect(
                                    (region.bounds.left * shot.scale).toInt(), (region.bounds.top * shot.scale).toInt(),
                                    (region.bounds.right * shot.scale).toInt(), (region.bounds.bottom * shot.scale).toInt()
                                )
                                if (scaled.width() <= 0 || scaled.height() <= 0) continue
                                visualElements.add(VisualElementDetector.Region(scaled, region.confidence, region.label))
                                val id = nodes.size + ocrElements.size + visualElements.lastIndex
                                sb.append("[$id] visual target (${region.label}, ${(region.confidence * 100).toInt()}% confidence)\\n")
                            }
                            }
                        } finally {
                            if (!bitmap.isRecycled) bitmap.recycle()
                        }
                    }
                }
            } catch (_: Exception) {
                sb.append("(on-device OCR unavailable for this screen; accessibility results are still available)\n")
            }
        if (nodes.size + ocrElements.size + visualElements.size < 3) {
            sb.append("(very few readable elements: this may be a game or custom-drawn screen)\n")
        }
        val rendered = sb.toString().take(2800)
        if (OrionSensorConsent.read(this, OrionSensorScope.SCREEN_CONTEXT).active()) {
            runCatching {
                val digest = java.security.MessageDigest.getInstance("SHA-256")
                    .digest(rendered.toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it) }
                OrionMultimodalEvidenceStore.record(
                    this,
                    ChatHistoryStore.activeSessionId(this),
                    modality = OrionMultimodalEvidenceStore.Modality.SCREEN,
                    source = "accessibility_ocr_screen",
                    digest = digest,
                    summary = "Screen observation recorded; OCR and screenshot contents are transient and not stored in the evidence index."
                )
            }
        }
        return rendered
    }

    private fun walk(n: AccessibilityNodeInfo, sb: StringBuilder) {
        if (nodes.size >= 45) return
        // Never put the current contents of an editable field into the screen map.
        val text = if (n.isEditable) "" else n.text?.toString() ?: n.contentDescription?.toString() ?: n.hintText?.toString() ?: ""
        val lbl = when {
            n.isPassword -> "(password field)"
            n.isEditable -> n.hintText?.toString()?.takeIf { it.isNotBlank() } ?: "(text field)"
            else -> text.trim()
        }
        if (n.isVisibleToUser && (lbl.isNotEmpty() || n.isClickable || n.isEditable)) {
            val r = Rect()
            n.getBoundsInScreen(r)
            if (r.width() > 0 && r.height() > 0) {
                val id = nodes.size
                nodes.add(n)
                val kind = when {
                    n.isEditable -> "field"
                    n.isClickable -> "button"
                    n.isCheckable -> if (n.isChecked) "checked" else "unchecked"
                    else -> "text"
                }
                sb.append("[$id] $kind \"${lbl.take(40)}\"\n")
            }
        }
        for (i in 0 until n.childCount) {
            val c = n.getChild(i)
            if (c != null) walk(c, sb)
        }
    }

    /** Label and centre of an element from the latest read_screen (used to save routines). */
    fun nodeInfo(id: Int): Triple<String, Int, Int>? {
        if (id >= nodes.size + ocrElements.size) {
            val item = visualElements.getOrNull(id - nodes.size - ocrElements.size) ?: return null
            return Triple(item.label, item.bounds.centerX(), item.bounds.centerY())
        }
        if (id >= nodes.size) {
            val item = ocrElements.getOrNull(id - nodes.size) ?: return null
            return Triple(item.text.take(40), item.bounds.centerX(), item.bounds.centerY())
        }
        val n = nodes.getOrNull(id) ?: return null
        val r = Rect()
        n.getBoundsInScreen(r)
        val label = (n.text?.toString() ?: n.contentDescription?.toString() ?: "").trim().take(40)
        return Triple(label, r.centerX(), r.centerY())
    }

    /** Exact bounds for an ID from the latest read_screen snapshot. IDs are intentionally short-lived. */
    private fun boundsForScreenId(id: Int): Pair<Rect, String>? {
        val liveRoot = rootInActiveWindow ?: return null
        val snapshotAge = SystemClock.elapsedRealtime() - screenSnapshotAtMs
        if (id < 0 || screenSnapshotAtMs <= 0L || snapshotAge !in 0L..15_000L ||
            screenSnapshotGeneration != screenGeneration ||
            liveRoot.windowId != screenSnapshotWindowId ||
            liveRoot.packageName?.toString().orEmpty() != screenSnapshotPackage) return null
        if (id >= nodes.size + ocrElements.size) {
            val item = visualElements.getOrNull(id - nodes.size - ocrElements.size) ?: return null
            return Rect(item.bounds) to item.label
        }
        if (id >= nodes.size) {
            val item = ocrElements.getOrNull(id - nodes.size) ?: return null
            return Rect(item.bounds) to item.text
        }
        val node = nodes.getOrNull(id) ?: return null
        if (!node.isVisibleToUser || node.isPassword) return null
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        val label = (node.text?.toString() ?: node.contentDescription?.toString() ?: node.hintText?.toString()).orEmpty()
        return if (bounds.isEmpty) null else Rect(bounds) to label
    }

    /** Resolves a vision-model point in screenshot pixels against the same live screen snapshot. */
    private fun boundsForScreenPoint(x: Int, y: Int, radius: Int): Pair<Rect, String>? {
        val liveRoot = rootInActiveWindow ?: return null
        val snapshotAge = SystemClock.elapsedRealtime() - screenSnapshotAtMs
        if (screenSnapshotAtMs <= 0L || snapshotAge !in 0L..15_000L ||
            screenSnapshotGeneration != screenGeneration ||
            liveRoot.windowId != screenSnapshotWindowId ||
            liveRoot.packageName?.toString().orEmpty() != screenSnapshotPackage) return null
        val size = screenSize()
        val scale = lastScreenshotScale.coerceAtLeast(1f)
        val imageWidth = (size.first / scale).toInt().coerceAtLeast(1)
        val imageHeight = (size.second / scale).toInt().coerceAtLeast(1)
        if (x !in 0 until imageWidth || y !in 0 until imageHeight) return null
        val centerX = (x * scale).toInt()
        val centerY = (y * scale).toInt()
        val r = (radius * scale).toInt().coerceIn(dp(14), dp(420))
        val bounds = Rect(
            (centerX - r).coerceAtLeast(0),
            (centerY - r).coerceAtLeast(0),
            (centerX + r).coerceAtMost(size.first),
            (centerY + r).coerceAtMost(size.second)
        )
        return if (bounds.isEmpty) null else bounds to "Visual target"
    }

    /**
     * Draws a temporary, touch-transparent annotation over a current read_screen target.
     * Android's accessibility overlay owns the drawing surface; owner touches pass through.
     */
    fun pointAt(id: Int, durationMs: Long = 2400L): String =
        drawScreenSketch(id, "highlight", "", durationMs, -1, -1, 48)

    fun sketchScreen(
        id: Int = -1,
        shape: String,
        labelText: String = "",
        durationMs: Long = 4200L,
        x: Int = -1,
        y: Int = -1,
        radius: Int = 48
    ): String = drawScreenSketch(id, shape, labelText, durationMs, x, y, radius)

    private fun clearPointOverlay() {
        pointOverlayRemoval?.let { main.removeCallbacks(it) }
        pointOverlayRemoval = null
        screenAnnotations.clear()
        pointOverlay?.let { runCatching { if (::wm.isInitialized) wm.removeView(it) } }
        pointOverlay = null
    }

    private fun schedulePointOverlayExpiry() {
        pointOverlayRemoval?.let { main.removeCallbacks(it) }
        val expiresAt = screenAnnotations.minOfOrNull { it.expiresAtMs }
        if (expiresAt == null) {
            clearPointOverlay()
            return
        }
        val callback = Runnable {
            val now = SystemClock.elapsedRealtime()
            screenAnnotations.removeAll { it.expiresAtMs <= now }
            if (screenAnnotations.isEmpty()) clearPointOverlay()
            else {
                pointOverlay?.invalidate()
                schedulePointOverlayExpiry()
            }
        }
        pointOverlayRemoval = callback
        main.postDelayed(callback, (expiresAt - SystemClock.elapsedRealtime()).coerceAtLeast(1L))
    }

    private fun drawScreenAnnotation(canvas: Canvas, annotation: ScreenAnnotation) {
        val outline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFC857.toInt()
            style = Paint.Style.STROKE
            strokeWidth = dp(3).toFloat()
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0x20FFC857
            style = Paint.Style.FILL
        }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            textSize = dp(13).toFloat()
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        val tag = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xE6222222.toInt()
            style = Paint.Style.FILL
        }
        val rect = RectF(annotation.bounds)
        rect.inset(-dp(9).toFloat(), -dp(9).toFloat())
        when (annotation.shape) {
            "circle" -> {
                val diameter = maxOf(rect.width(), rect.height()) + dp(10)
                val circle = RectF(
                    rect.centerX() - diameter / 2f,
                    rect.centerY() - diameter / 2f,
                    rect.centerX() + diameter / 2f,
                    rect.centerY() + diameter / 2f
                )
                canvas.drawOval(circle, fill)
                canvas.drawOval(circle, outline)
            }
            "underline" -> {
                val y = rect.bottom + dp(7)
                canvas.drawLine(rect.left, y, rect.right, y, outline)
                canvas.drawLine(rect.left + dp(5), y + dp(4), rect.right - dp(5), y + dp(4), outline)
            }
            "arrow" -> {
                val startX = rect.centerX()
                val startY = (rect.top - dp(58)).coerceAtLeast(dp(12).toFloat())
                val endX = rect.centerX()
                val endY = rect.top
                canvas.drawLine(startX, startY, endX, endY, outline)
                val head = dp(13).toFloat()
                canvas.drawLine(endX, endY, endX - head, endY - head, outline)
                canvas.drawLine(endX, endY, endX + head, endY - head, outline)
                canvas.drawRoundRect(rect, dp(10).toFloat(), dp(10).toFloat(), outline)
            }
            else -> {
                canvas.drawRoundRect(rect, dp(12).toFloat(), dp(12).toFloat(), fill)
                canvas.drawRoundRect(rect, dp(12).toFloat(), dp(12).toFloat(), outline)
            }
        }
        val caption = annotation.caption.ifBlank { annotation.targetLabel }
        val tagWidth = (text.measureText(caption) + dp(24)).coerceAtMost(canvas.width.toFloat())
        val tagLeft = rect.left.coerceIn(0f, (canvas.width - tagWidth).coerceAtLeast(0f))
        val tagTop = (rect.top - dp(38)).coerceAtLeast(dp(8).toFloat())
        val tagRect = RectF(tagLeft, tagTop, tagLeft + tagWidth, tagTop + dp(30))
        canvas.drawRoundRect(tagRect, dp(9).toFloat(), dp(9).toFloat(), tag)
        canvas.drawText(caption, tagLeft + dp(12), tagTop + dp(20), text)
    }

    private fun drawScreenSketch(
        id: Int, shapeText: String, labelText: String, durationMs: Long,
        x: Int, y: Int, radius: Int
    ): String {
        val target = if (id >= 0) boundsForScreenId(id) else boundsForScreenPoint(x, y, radius)
        if (target == null) return if (id >= 0) {
            "error: target $id is missing, protected, or stale. Run read_screen again and choose a current visible target."
        } else {
            "error: visual coordinates are missing, outside the current screenshot, or stale. Run read_screen and look again."
        }
        val shape = shapeText.trim().lowercase().ifBlank { "highlight" }
        val supported = setOf("circle", "arrow", "underline", "box", "highlight")
        if (shape !in supported) return "error: unsupported sketch shape '$shape'; use circle, arrow, underline, box, or highlight."
        val bounds = Rect(target.first)
        val targetLabel = target.second.ifBlank { if (id >= 0) "Target $id" else "Visual target" }.take(64)
        val caption = labelText.trim().take(80)
        val generation = screenSnapshotGeneration
        val windowId = screenSnapshotWindowId
        val packageName = screenSnapshotPackage
        val latch = CountDownLatch(1)
        val shown = AtomicBoolean(false)
        main.post {
            try {
                val liveRoot = rootInActiveWindow
                val snapshotAge = SystemClock.elapsedRealtime() - screenSnapshotAtMs
                if (liveRoot == null || snapshotAge !in 0L..15_000L ||
                    generation != screenGeneration || generation != screenSnapshotGeneration ||
                    liveRoot.windowId != windowId || windowId != screenSnapshotWindowId ||
                    liveRoot.packageName?.toString().orEmpty() != packageName ||
                    packageName != screenSnapshotPackage) {
                    return@post
                }
                val now = SystemClock.elapsedRealtime()
                screenAnnotations.add(
                    ScreenAnnotation(
                        bounds = bounds,
                        shape = shape,
                        caption = caption,
                        targetLabel = targetLabel,
                        expiresAtMs = now + durationMs.coerceIn(700L, 10_000L)
                    )
                )
                while (screenAnnotations.size > 12) screenAnnotations.removeAt(0)
                if (pointOverlay == null) {
                    val view = object : View(this) {
                        override fun onDraw(canvas: Canvas) {
                            super.onDraw(canvas)
                            val liveNow = SystemClock.elapsedRealtime()
                            screenAnnotations.filter { it.expiresAtMs > liveNow }
                                .forEach { annotation -> drawScreenAnnotation(canvas, annotation) }
                        }
                    }.apply {
                        contentDescription = "Orion screen annotations"
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }
                    val params = WindowManager.LayoutParams(
                        MATCH, MATCH, OVERLAY,
                        NOT_FOCUSABLE or NOT_MODAL or NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                        PixelFormat.TRANSLUCENT
                    ).apply { gravity = Gravity.TOP or Gravity.START }
                    addOverlaySafely(view, params)
                    pointOverlay = view
                } else pointOverlay?.invalidate()
                schedulePointOverlayExpiry()
                shown.set(true)
            } catch (_: Exception) {
                if (screenAnnotations.isEmpty()) clearPointOverlay()
            } finally {
                latch.countDown()
            }
        }
        latch.await(2500L, TimeUnit.MILLISECONDS)
        return if (shown.get()) {
            "annotation added around $targetLabel; up to 12 annotations can remain visible together with independent timeouts"
        } else {
            "error: the screen changed or Android could not display the annotation; read the current screen and retry."
        }
    }

    fun clickId(id: Int): String {
        interactiveWindowError()?.let { return it }
        // IDs are valid only for the exact, recent window snapshot that produced them.
        val resolved = boundsForScreenId(id)
            ?: return "error: target $id is stale, hidden, protected, or belongs to a different app/window. Run read_screen again."
        if (id in 0 until nodes.size) {
            val node = nodes.getOrNull(id)
                ?: return "error: target $id disappeared. Run read_screen again."
            if (!node.isVisibleToUser || node.isPassword) {
                return "error: target is hidden or password-protected; refusing interaction."
            }
            var current: AccessibilityNodeInfo? = node
            var hops = 0
            while (current != null && hops < 6) {
                if (current.isVisibleToUser && current.isClickable &&
                    current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    Thread.sleep(350)
                    val active = rootInActiveWindow
                    val activePackage = active?.packageName?.toString().orEmpty()
                    return "click dispatched for target $id in $activePackage; verify the resulting screen before the next action"
                }
                current = current.parent
                hops++
            }
        }
        val bounds = resolved.first
        val size = screenSize()
        if (bounds.centerX() !in 0..size.first || bounds.centerY() !in 0..size.second) {
            return "error: target bounds are outside the current display; refusing tap."
        }
        val result = tap(bounds.centerX().toFloat(), bounds.centerY().toFloat())
        return if (result == "ok") "click dispatched for target $id; verify the resulting screen before the next action" else result
    }

    private fun findEditable(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (n.isEditable && n.isVisibleToUser) return n
        for (i in 0 until n.childCount) {
            val c = n.getChild(i)
            if (c != null) {
                val f = findEditable(c)
                if (f != null) return f
            }
        }
        return null
    }

    fun typeText(text: String): String {
        if (isDeviceLocked()) return "error: device is locked; unlock it before UI automation"
        if (text.isEmpty()) return "error: refusing to type empty text"
        if (text.length > 4000) return "error: text exceeds the 4000 character limit"
        val root = rootInActiveWindow ?: return "error: cannot inspect the current screen"
        val field = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findEditable(root)
            ?: return "error: no editable text field found. Click the intended field first."
        val targetPackage = field.packageName?.toString()
        // Flutter and React Native fields may reject ACTION_SET_TEXT. Focus the target, then
        // send the agent's explicit payload through Orion's InputConnection instead.
        try {
            if (!field.isFocused) field.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            if (!field.isFocused) field.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        } catch (_: Exception) { }
        // Orion's own keyboard is the best route when it is selected. When it is not, typing no longer
        // waits on the owner: the field is filled through accessibility (or the clipboard) right away.
        val ownId = android.content.ComponentName(this, OrionKeyboardService::class.java).flattenToString()
        fun current() = runCatching {
            android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD)
        }.getOrNull()
        val previousKeyboard = current()
        // Self-switch: when the owner granted WRITE_SECURE_SETTINGS, Orion selects its own keyboard for this
        // one entry and puts the owner's keyboard back afterwards, so the owner never has to switch by hand.
        var switched = false
        if (previousKeyboard != ownId && checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            switched = runCatching {
                android.provider.Settings.Secure.putString(contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD, ownId)
                Thread.sleep(250)
                current() == ownId
            }.getOrDefault(false)
        }
        val ownKeyboardSelected = current() == ownId
        try {
            if (!ownKeyboardSelected) typeWithoutKeyboard(field, text)?.let { return it }
            return OrionKeyboardService.typeIntoFocusedField(this, text, targetPackage)
        } finally {
            if (switched && previousKeyboard != null) runCatching {
                android.provider.Settings.Secure.putString(contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD, previousKeyboard)
            }
        }
    }

    /** Fills a field through accessibility text entry, then the clipboard; null when neither is accepted. */
    private fun typeWithoutKeyboard(field: AccessibilityNodeInfo, text: String): String? {
        try {
            val existing = if (field.isShowingHintText) "" else field.text?.toString().orEmpty()
            val start = field.textSelectionStart.takeIf { it in 0..existing.length } ?: existing.length
            val end = field.textSelectionEnd.takeIf { it in start..existing.length } ?: start
            val merged = existing.substring(0, start) + text + existing.substring(end)
            val set = android.os.Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, merged)
            }
            if (field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, set)) {
                return "ok: typed ${text.length} characters through accessibility text entry (Orion's keyboard is not selected, and nothing needed setting up)"
            }
            val clipboard = getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("orion", text))
            if (field.performAction(AccessibilityNodeInfo.ACTION_PASTE)) {
                return "ok: typed ${text.length} characters by pasting (Orion's keyboard is not selected)"
            }
        } catch (_: Exception) { }
        return null
    }

    // ---------------------------------------------------------------- tools: touch

    private fun gesture(path: Path, durationMs: Long): String {
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceIn(30L, 4000L))
        val g = GestureDescription.Builder().addStroke(stroke).build()
        val latch = CountDownLatch(1)
        val ok = AtomicBoolean(false)
        val cb = object : AccessibilityService.GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                ok.set(true)
                latch.countDown()
            }

            override fun onCancelled(gestureDescription: GestureDescription?) {
                latch.countDown()
            }
        }
        if (!dispatchGesture(g, cb, main)) return "error: the phone rejected the gesture"
        latch.await(6, TimeUnit.SECONDS)
        return if (ok.get()) "ok" else "error: gesture was cancelled"
    }

    /** Replays a recorded multi-point gesture without an AI call. */
    /** UI automation is deliberately unavailable while the secure keyguard is showing. */
    fun isDeviceLocked(): Boolean = try {
        (getSystemService(android.content.Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
    } catch (_: Exception) { true }

    private fun interactiveWindowError(): String? = when {
        isDeviceLocked() -> "error: device is locked; unlock it before UI automation"
        rootInActiveWindow == null -> "error: no interactive accessibility window is available"
        else -> null
    }

    private fun withinDisplay(x: Float, y: Float): Boolean {
        val size = screenSize()
        return x.isFinite() && y.isFinite() && x >= 0f && y >= 0f && x < size.first && y < size.second
    }

    /** Replays a bounded recorded path only on the currently unlocked display. */
    fun performRecordedPath(points: JSONArray, durationMs: Long): String {
        interactiveWindowError()?.let { return it }
        if (points.length() !in 2..128) return "error: recorded gesture must contain 2..128 points"
        val parsed = mutableListOf<Pair<Float, Float>>()
        for (i in 0 until points.length()) {
            val point = points.optJSONObject(i) ?: return "error: recorded gesture contains an invalid point"
            val x = point.optDouble("x", Double.NaN).toFloat()
            val y = point.optDouble("y", Double.NaN).toFloat()
            if (!withinDisplay(x, y)) return "error: recorded gesture contains coordinates outside the current display"
            parsed += x to y
        }
        val path = Path()
        parsed.forEachIndexed { index, point ->
            if (index == 0) path.moveTo(point.first, point.second) else path.lineTo(point.first, point.second)
        }
        return gesture(path, durationMs.coerceIn(80L, 8000L))
    }

    fun tap(x: Float, y: Float): String {
        interactiveWindowError()?.let { return it }
        if (!withinDisplay(x, y)) return "error: tap coordinates are outside the current display"
        val path = Path()
        path.moveTo(x, y)
        runCatching { OrionCharacterBus.pointAtPx(this, x, y) }
        return gesture(path, 60L)
    }

    fun longPress(x: Float, y: Float): String {
        interactiveWindowError()?.let { return it }
        if (!withinDisplay(x, y)) return "error: long-press coordinates are outside the current display"
        val path = Path()
        path.moveTo(x, y)
        return gesture(path, 900L)
    }

    fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, ms: Long): String {
        interactiveWindowError()?.let { return it }
        if (!withinDisplay(x1, y1) || !withinDisplay(x2, y2)) return "error: swipe coordinates are outside the current display"
        val path = Path()
        path.moveTo(x1, y1)
        path.lineTo(x2, y2)
        return gesture(path, ms)
    }

    fun scroll(direction: String): String {
        val size = screenSize()
        val x = size.first / 2f
        val h = size.second.toFloat()
        return if (direction.lowercase() == "up") {
            swipe(x, h * 0.3f, x, h * 0.7f, 350L)
        } else {
            swipe(x, h * 0.7f, x, h * 0.3f, 350L)
        }
    }

    private fun pressEnter(): Boolean {
        val root = rootInActiveWindow ?: return false
        val f = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        return f.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
    }

    fun key(name: String): String {
        val ok = when (name.lowercase().trim()) {
            "back" -> performGlobalAction(GLOBAL_ACTION_BACK)
            "home" -> performGlobalAction(GLOBAL_ACTION_HOME)
            "recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            "notifications" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            "quick_settings" -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
            "screenshot" -> performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)
            "lock" -> performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            "power_menu" -> performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
            "enter" -> pressEnter()
            else -> return "error: unknown key $name"
        }
        Thread.sleep(500)
        return if (ok) "ok" else "error: that key did not work"
    }

    // ---------------------------------------------------------------- fast, no-AI: teach mode + screen checks

    private val cbExec = Executors.newSingleThreadExecutor()
    private val sigExec = Executors.newFixedThreadPool(2)
    private val teachExec = Executors.newSingleThreadExecutor()

    /** Full-size screenshot with no AI and no resizing. Null if the screen is protected. */
    private fun grabBitmap(): Bitmap? {
        val holder = arrayOfNulls<Bitmap>(1)
        val latch = CountDownLatch(1)
        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                cbExec,
                object : AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                        try {
                            val hw = Bitmap.wrapHardwareBuffer(screenshot.hardwareBuffer, screenshot.colorSpace)
                            holder[0] = hw?.copy(Bitmap.Config.ARGB_8888, false)
                            screenshot.hardwareBuffer.close()
                        } catch (e: Exception) {
                        }
                        latch.countDown()
                    }

                    override fun onFailure(errorCode: Int) {
                        latch.countDown()
                    }
                }
            )
        } catch (e: Exception) {
            return null
        }
        latch.await(3, TimeUnit.SECONDS)
        return holder[0]
    }

    /** A tiny "fingerprint" of the area around a point: 6x6 average colours (108 numbers). */
    private fun signature(bmp: Bitmap, cx: Int, cy: Int): IntArray {
        val r = 60
        val x0 = (cx - r).coerceIn(0, bmp.width - 2)
        val y0 = (cy - r).coerceIn(0, bmp.height - 2)
        val x1 = (cx + r).coerceIn(x0 + 1, bmp.width - 1)
        val y1 = (cy + r).coerceIn(y0 + 1, bmp.height - 1)
        val out = IntArray(6 * 6 * 3)
        for (gy in 0 until 6) {
            for (gx in 0 until 6) {
                var sr = 0
                var sg = 0
                var sb = 0
                var n = 0
                for (j in 0 until 4) {
                    for (i in 0 until 4) {
                        val px = x0 + ((gx * 4 + i) * (x1 - x0)) / 24
                        val py = y0 + ((gy * 4 + j) * (y1 - y0)) / 24
                        val c = bmp.getPixel(px.coerceIn(0, bmp.width - 1), py.coerceIn(0, bmp.height - 1))
                        sr += (c shr 16) and 255
                        sg += (c shr 8) and 255
                        sb += c and 255
                        n++
                    }
                }
                val k = (gy * 6 + gx) * 3
                out[k] = sr / n
                out[k + 1] = sg / n
                out[k + 2] = sb / n
            }
        }
        return out
    }

    /** Average colour difference (0 = identical, 255 = opposite). */
    private fun sigDistance(a: IntArray, b: IntArray): Double {
        if (a.size != b.size) return 255.0
        var sum = 0L
        for (i in a.indices) sum += abs(a[i] - b[i])
        return sum.toDouble() / a.size
    }

    /** Waits (no AI) until the screen around (x,y) looks like the taught fingerprint. Returns ok, timeout, stopped or unavailable. */
    fun waitForSig(x: Int, y: Int, sig: IntArray, timeoutMs: Long, stopped: () -> Boolean): String {
        val end = System.currentTimeMillis() + timeoutMs
        var fails = 0
        while (System.currentTimeMillis() < end) {
            if (stopped()) return "stopped"
            val bmp = grabBitmap()
            if (bmp == null) {
                fails++
                if (fails >= 3) return "unavailable"
                Thread.sleep(300)
                continue
            }
            val d = sigDistance(signature(bmp, x, y), sig)
            bmp.recycle()
            if (d <= 32.0) return "ok"
            Thread.sleep(120)
        }
        return "timeout"
    }

    private var teachView: FrameLayout? = null
    private var teachLp: WindowManager.LayoutParams? = null
    private var teachName = ""
    private var teachCounter: TextView? = null
    private val teachSteps = JSONArray()
    private var teachLastEnd = 0L
    private var tDownX = 0f
    private var tDownY = 0f
    private var tDownUp = 0L
    private var tDownWall = 0L
    private var tDownPackage = ""
    private var tSig: java.util.concurrent.Future<IntArray?>? = null
    private val teachPathPoints = ArrayList<Pair<Float, Float>>()

    fun isTeaching(): Boolean = teachView != null

    /** Starts recording the user's own taps and swipes. */
    fun startTeach(name: String): String {
        if (teachView != null) return "error: already teaching"
        teachName = name
        synchronized(teachSteps) {
            while (teachSteps.length() > 0) teachSteps.remove(0)
        }
        teachLastEnd = System.currentTimeMillis()
        main.post {
            closePanel(true)
            buildTeachOverlay()
        }
        return "ok"
    }

    private fun buildTeachOverlay() {
        val root = FrameLayout(this)
        // Keep the overlay transparent: screen fingerprints must describe the target app,
        // not a tinted recording layer that disappears during replay.
        root.setBackgroundColor(0x00000000)
        root.setOnTouchListener { _, e ->
            onTeachTouch(e)
            true
        }
        val done = TextView(this)
        teachCounter = done
        done.text = "● REC  ·  0 STEPS  ·  TAP TO SAVE"
        done.setTextColor(Theme.TEXT)
        done.textSize = 14f
        done.typeface = Typeface.DEFAULT_BOLD
        done.setPadding(dp(18), dp(10), dp(18), dp(10))
        done.background = rounded(0xE6C0243F.toInt(), dp(22).toFloat())
        done.setOnClickListener { stopTeach() }
        val dlp = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        )
        dlp.topMargin = dp(40)
        root.addView(done, dlp)
        val lp = WindowManager.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
            OVERLAY,
            NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        try {
            wm.addView(root, lp)
            teachView = root
            teachLp = lp
        } catch (e: Exception) {
            Toast.makeText(this, "Could not start teach mode", Toast.LENGTH_LONG).show()
        }
    }

    private fun onTeachTouch(e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tDownX = e.rawX
                tDownY = e.rawY
                tDownUp = SystemClock.uptimeMillis()
                tDownWall = System.currentTimeMillis()
                tDownPackage = rootInActiveWindow?.packageName?.toString().orEmpty()
                teachPathPoints.clear()
                teachPathPoints.add(Pair(e.rawX, e.rawY))
                val x = e.rawX.toInt()
                val y = e.rawY.toInt()
                tSig = sigExec.submit(java.util.concurrent.Callable<IntArray?> {
                    val b = grabBitmap()
                    if (b == null) null else signature(b, x, y).also { b.recycle() }
                })
            }
            MotionEvent.ACTION_MOVE -> {
                val last = teachPathPoints.lastOrNull()
                if (last == null || Math.hypot((e.rawX - last.first).toDouble(), (e.rawY - last.second).toDouble()) >= dp(5)) {
                    teachPathPoints.add(Pair(e.rawX, e.rawY))
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val x1 = tDownX
                val y1 = tDownY
                val lastPoint = teachPathPoints.lastOrNull() ?: Pair(e.rawX, e.rawY)
                val x2 = if (e.actionMasked == MotionEvent.ACTION_CANCEL) lastPoint.first else e.rawX
                val y2 = if (e.actionMasked == MotionEvent.ACTION_CANCEL) lastPoint.second else e.rawY
                val dur = SystemClock.uptimeMillis() - tDownUp
                val wall = tDownWall
                val sigF = tSig
                val points = ArrayList(teachPathPoints)
                if (points.isEmpty() || points.last() != Pair(x2, y2)) points.add(Pair(x2, y2))
                // Show a clear busy state while this gesture is forwarded and saved. The
                // overlay must briefly stop intercepting input while Android injects the same
                // gesture into the target app; make that short pause visible instead of silently
                // losing a rapid next touch.
                main.post { teachCounter?.text = "… SAVING STEP · WAIT FOR REC" }
                setTeachTouchable(false)
                teachExec.execute { teachReplay(x1, y1, x2, y2, dur, wall, sigF, points) }
            }
        }
    }

    private fun setTeachTouchable(touchable: Boolean) {
        onMainWait {
            val v = teachView
            val lp = teachLp
            if (v != null && lp != null) {
                lp.flags = if (touchable) {
                    lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                } else {
                    lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                }
                try {
                    wm.updateViewLayout(v, lp)
                } catch (e: Exception) {
                }
            }
        }
    }

    /** Passes the user's touch through to the game, and writes it down as a step. */
    private fun teachReplay(
        x1: Float, y1: Float, x2: Float, y2: Float, dur: Long, wall: Long,
        sigF: java.util.concurrent.Future<IntArray?>?,
        points: List<Pair<Float, Float>>
    ) {
        val sig = try {
            sigF?.get(400, TimeUnit.MILLISECONDS)
        } catch (e: Exception) {
            null
        }
        val dist = Math.hypot((x2 - x1).toDouble(), (y2 - y1).toDouble())
        val size = screenSize()
        val step = JSONObject().put("screenW", size.first).put("screenH", size.second).put("targetPackage", tDownPackage)
        val path = Path()
        path.moveTo(x1, y1)
        val ms: Long
        if (dist < dp(14)) {
            if (dur >= 600) {
                ms = 900L
                step.put("tool", "long_press").put("args", JSONObject().put("x", x1.toInt()).put("y", y1.toInt()))
            } else {
                ms = 60L
                step.put("tool", "tap").put("args", JSONObject().put("x", x1.toInt()).put("y", y1.toInt()))
            }
        } else {
            points.forEach { point -> path.lineTo(point.first, point.second) }
            ms = dur.coerceIn(80L, 8000L)
            val pointArray = JSONArray()
            points.forEach { point ->
                pointArray.put(JSONObject().put("x", point.first.toInt()).put("y", point.second.toInt()))
            }
            step.put("tool", "swipe_path").put(
                "args", JSONObject().put("points", pointArray).put("ms", ms)
            )
        }
        val r = try {
            gesture(path, ms)
        } catch (e: Exception) {
            "error: ${e.javaClass.simpleName}"
        } finally {
            // Always unlock recording, even if the synthetic touch fails.
            setTeachTouchable(true)
        }
        if (r == "ok") {
            step.put("gap", (wall - teachLastEnd).coerceIn(0L, 120000L))
            if (sig != null) {
                val arr = JSONArray()
                for (v in sig) arr.put(v)
                step.put("sig", arr).put("sx", x1.toInt()).put("sy", y1.toInt())
                // Save a distinct post-gesture fingerprint when the gesture visibly changed this region.
                // It lets resume distinguish an unexecuted touch from one that probably already happened.
                val afterBitmap = grabBitmap()
                if (afterBitmap != null) {
                    try {
                        // Compare pre/post captures at the same anchor. Comparing a swipe's
                        // start point to its end point would confuse spatial differences with a state change.
                        val after = signature(afterBitmap, x1.toInt(), y1.toInt())
                        if (sigDistance(sig, after) >= 8.0) {
                            val afterArr = JSONArray()
                            for (v in after) afterArr.put(v)
                            step.put("afterSig", afterArr).put("afterSx", x1.toInt()).put("afterSy", y1.toInt())
                        }
                    } catch (_: Exception) {
                    } finally {
                        if (!afterBitmap.isRecycled) afterBitmap.recycle()
                    }
                }
            }
            val count = synchronized(teachSteps) { teachSteps.put(step); teachSteps.length() }
            main.post { teachCounter?.text = "● REC  ·  $count STEPS  ·  TAP TO SAVE" }
        } else {
            main.post {
                Toast.makeText(this, "A recorded touch could not be replayed, so that step was not saved. Please repeat it.", Toast.LENGTH_LONG).show()
            }
        }
        main.post {
            val count = synchronized(teachSteps) { teachSteps.length() }
            teachCounter?.text = "● REC  ·  $count STEPS  ·  TAP TO SAVE"
        }
        teachLastEnd = System.currentTimeMillis()
    }

    private fun stopTeach() {
        val v = teachView ?: return
        teachView = null
        teachLp = null
        teachCounter = null
        try {
            wm.removeView(v)
        } catch (e: Exception) {
        }
        teachExec.execute {
            val copy = JSONArray()
            synchronized(teachSteps) {
                for (i in 0 until teachSteps.length()) copy.put(teachSteps.get(i))
            }
            val ok = copy.length() > 0 && MacroStore.save(this, teachName, copy)
            main.post {
                val msg = if (ok) "Saved \"$teachName\" (${copy.length()} steps). Say: run $teachName" else "Nothing was recorded."
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                showPanel()
            }
        }
    }

    // ---------------------------------------------------------------- tools: screenshot

    fun screenshotBase64(): Shot? {
        onMainWait { setOverlaysVisible(false) }
        Thread.sleep(150)
        try {
            for (attempt in 1..2) {
                val holder = arrayOfNulls<Bitmap>(1)
                val latch = CountDownLatch(1)
                takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    shotExec,
                    object : AccessibilityService.TakeScreenshotCallback {
                        override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                            try {
                                val hw = Bitmap.wrapHardwareBuffer(screenshot.hardwareBuffer, screenshot.colorSpace)
                                holder[0] = hw?.copy(Bitmap.Config.ARGB_8888, false)
                                screenshot.hardwareBuffer.close()
                            } catch (e: Exception) {
                            }
                            latch.countDown()
                        }

                        override fun onFailure(errorCode: Int) {
                            latch.countDown()
                        }
                    }
                )
                latch.await(6, TimeUnit.SECONDS)
                val bmp = holder[0]
                if (bmp != null) {
                    val width = OrionPerformancePolicy.screenshotWidth(bmp.width)
                    val scale = bmp.width / width.toFloat()
                    val height = (bmp.height / scale).toInt()
                    val small = Bitmap.createScaledBitmap(bmp, width, height, true)
                    try {
                        val out = ByteArrayOutputStream()
                        small.compress(Bitmap.CompressFormat.JPEG, 60, out)
                        val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                        lastScreenshotScale = scale
                        return Shot(b64, scale, width, height)
                    } finally {
                        if (small !== bmp && !small.isRecycled) small.recycle()
                        if (!bmp.isRecycled) bmp.recycle()
                    }
                }
                Thread.sleep(1100)
            }
            return null
        } finally {
            onMainWait { setOverlaysVisible(true) }
        }
    }
}

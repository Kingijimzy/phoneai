package com.phoneai.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.text.method.LinkMovementMethod
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Last turns per agent, kept on the phone. */
internal object AgentChatStore {
    private fun file(c: Context, id: String) = File(c.filesDir, "orion_agent_chat_$id.json")

    fun load(c: Context, id: String): MutableList<AgentRunner.Turn> = try {
        val a = JSONArray(file(c, id).readText())
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            AgentRunner.Turn(o.getString("role"), o.getString("text"), o.optLong("at", 0L))
        }.toMutableList()
    } catch (_: Exception) { mutableListOf() }

    fun save(c: Context, id: String, turns: List<AgentRunner.Turn>) {
        try {
            val a = JSONArray()
            turns.takeLast(40).forEach { a.put(JSONObject().put("role", it.role).put("text", it.text).put("at", it.at)) }
            file(c, id).writeText(a.toString())
        } catch (_: Exception) { }
    }

    fun clear(c: Context, id: String) { file(c, id).delete() }
}

class AgentChatActivity : Activity() {
    companion object {
        const val EXTRA_AGENT = "agent_id"

        /** The trading workspace: the coach chat is the front door of the desk. */
        private const val LOOKS = 5 // living orb, fox, robot (drawn), alternate orb skin, hologram head
        fun workspaceIntent(c: Context): Intent = Intent(c, AgentChatActivity::class.java).putExtra(EXTRA_AGENT, "coach")
        private const val REQUEST_IMAGE = 7422
    }

    private lateinit var agent: AgentProfile
    private lateinit var messages: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var attachLabel: TextView
    private val turns = mutableListOf<AgentRunner.Turn>()
    private var pendingImage: String? = null
    @Volatile private var busy = false
    @Volatile private var screenDestroyed = false
    private var pillRow: LinearLayout? = null
    private var aiChip: TextView? = null
    private var pendingKind: ChatKinds.Kind? = null
    private lateinit var composer: ComposerView
    private var groupChip: TextView? = null
    private var pnlText: TextView? = null
    private var moodText: TextView? = null
    private var mascot: CompanionView? = null
    private var orb: OrbView? = null
    private var holo: HologramView? = null
    private var look = 0
    private var liveState = CompanionView.Activity.IDLE
    private var lastStrip = "ORION"
    private var lastLine = ""
    private var listeningNow = false
    private var speakingNow = false
    private var wakeOn = false
    private var wake: OfflineWakeWordDetector? = null
    private var voice: Voice? = null
    private var lastMood: CompanionMood.Mood? = null
    private var lastSpokeAt = 0L
    private var prevRealized: Double? = null
    private var greeted = false
    private var handsFree = false
    private var currentGroup = 0
    private var chipRow: LinearLayout? = null
    private var resumed = false
    private val ticker = android.os.Handler(android.os.Looper.getMainLooper())
    private val tick = object : Runnable { override fun run() { if (resumed) { refreshDesk(); startWake(); ticker.postDelayed(this, 20_000L) } } }

    private fun voiceOut(): Voice = voice ?: Voice(applicationContext).also { v ->
        v.onSpeaking = { on ->
            speakingNow = on
            if (!on) postUiIfAlive { orb?.speechAmplitude = 0f }
            postUiIfAlive { setLive(if (on) CompanionView.Activity.SPEAKING else CompanionView.Activity.IDLE) }
        }
        v.onLevel = { l -> postUiIfAlive { orb?.level = l; holo?.mic(l) } }
        v.onAudioAmplitude = { level -> postUiIfAlive { orb?.speechAmplitude = level } }
        v.onWord = { postUiIfAlive { orb?.pulseMouth() } }
        voice = v
    }

    private fun actionPill(label: String, click: () -> Unit) = TextView(this).apply {
        text = label; textSize = Console.SIZE_META; setTextColor(Theme.TEXT); gravity = Gravity.CENTER; maxLines = 1
        typeface = Console.mono()
        ellipsize = android.text.TextUtils.TruncateAt.END
        setPadding(dp(12), dp(8), dp(12), dp(8))
        background = GradientDrawable().apply {
            setColor(Theme.PANEL2)
            cornerRadius = dp(Console.CORNER_DP).toFloat()
            setStroke(Console.HAIRLINE_PX, Theme.LINE)
        }
        setOnClickListener { click() }
        Motion.pressFeedback(this)
    }

    private fun fillPills(parts: List<String>) {
        val row = pillRow ?: return
        row.removeAllViews()
        parts.forEach { p ->
            val danger = p.contains("REAL") || p.contains("KILL")
            row.addView(TextView(this).apply {
                text = p; textSize = Console.SIZE_LABEL; maxLines = 1
                typeface = Console.mono()
                setTextColor(if (danger) Theme.DANGER else Theme.MUTED)
                setPadding(dp(10), dp(4), dp(10), dp(4))
                background = GradientDrawable().apply {
                    setColor(Theme.BG)
                    cornerRadius = dp(Console.CORNER_DP).toFloat()
                    setStroke(Console.HAIRLINE_PX, if (danger) Theme.DANGER else Theme.LINE)
                }
                setOnClickListener { startActivity(TradingDeskActivity.intent(this@AgentChatActivity)) }
            }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(6) })
        }
    }

    /** Shows which AI answers this chat, so a missing provider is never a mystery. */
    private fun updateAiChip() {
        val chip = aiChip ?: return
        val p = Prefs.provider(this, false)
        val ready = Prefs.hasKey(this, p.id) || p.noKey
        if (ready) {
            chip.text = "AI · ${p.label} · ${Prefs.model(this, p, false).substringAfterLast('/')}"
            chip.setTextColor(Theme.TEXT)
        } else {
            chip.text = "No AI provider · tap to set up"
            chip.setTextColor(Theme.DANGER)
        }
    }

    private fun aiDialog() {
        val list = Providers.all
        val labels = list.map { (if (Prefs.hasKey(this, it.id) || it.noKey) "✓  " else "○  ") + it.label }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Choose the AI for this chat")
            .setItems(labels) { _, i ->
                val p = list[i]
                if (Prefs.hasKey(this, p.id) || p.noKey) {
                    Prefs.setProvider(this, false, p.id)
                    if (p.hasVision) Prefs.setProvider(this, true, p.id)
                    updateAiChip()
                    Toast.makeText(this, "Using ${p.label}.", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Add a key for ${p.label} in Settings first.", Toast.LENGTH_LONG).show()
                    startActivity(Intent(this, SettingsActivity::class.java))
                }
            }
            .setNeutralButton("Settings") { _, _ -> startActivity(Intent(this, SettingsActivity::class.java)) }
            .setNegativeButton("Close", null).show()
    }

    /** Everything Orion remembers about you and your trading, in one place, with JSON export and restore. */
    private fun memoryDialog() {
        val notes = AgentLessons.list(this, "coach").size
        val plays = TradingDesk.strategies(this).size
        val journal = TradeHistoryStore.all(this).size
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), dp(4)) }
        col.addView(TextView(this).apply {
            textSize = Console.SIZE_BODY; setTextColor(Theme.TEXT)
            text = "Learned notes: $notes\nPlaybook: $plays strateg${if (plays == 1) "y" else "ies"}\nTrade journal: $journal trades\nThis chat: ${turns.size} messages"
        })
        col.addView(TextView(this).apply {
            textSize = Console.SIZE_META; setTextColor(Theme.MUTED); setPadding(0, dp(8), 0, dp(10))
            text = "The backup is one JSON file with your playbook, practice account, watchlists, journal and learned notes. It never contains API keys or tokens."
        })
        lateinit var dlg: AlertDialog
        fun btn(label: String, click: () -> Unit) = col.addView(smallButton(label) { dlg.dismiss(); click() }, LinearLayout.LayoutParams(-1, dp(42)).apply { topMargin = dp(6) })
        btn("View and edit learned notes") { notesDialog() }
        btn("Export JSON backup") { DeskBackupIO.pickExport(this) }
        btn("Restore from JSON backup") { DeskBackupIO.pickRestore(this) }
        dlg = AlertDialog.Builder(this).setTitle("Memory & files").setView(col).setNegativeButton("Close", null).create()
        dlg.show()
    }

    /** One place that moves every visual (drawn character, dot-matrix orb, hologram) to the same state. */
    private fun setLive(a: CompanionView.Activity) {
        liveState = a
        mascot?.activity = a
        orb?.mode = when (a) {
            CompanionView.Activity.IDLE -> OrbView.Mode.IDLE
            CompanionView.Activity.THINKING -> OrbView.Mode.THINKING
            CompanionView.Activity.LISTENING -> OrbView.Mode.LISTENING
            CompanionView.Activity.SPEAKING -> OrbView.Mode.SPEAKING
            CompanionView.Activity.BROWSING, CompanionView.Activity.WRITING -> OrbView.Mode.THINKING
            CompanionView.Activity.BUILDING, CompanionView.Activity.ACTING, CompanionView.Activity.DRAWING, CompanionView.Activity.RUNNING -> OrbView.Mode.ACTING
        }
        pushHolo()
    }

    private fun pushHolo() {
        val h = holo ?: return
        if (h.visibility == android.view.View.VISIBLE) h.show(h.stateName(liveState), lastStrip, lastLine)
    }

    /** 0 to 2: drawn characters, 3: living point-cloud orb, 4: human-head hologram banner. Tap the character to cycle. */
    private fun applyLook(i: Int) {
        look = i.coerceIn(0, LOOKS - 1)
        Prefs.setCompanionChar(this, look)
        mascot?.visibility = if (look <= 2) android.view.View.VISIBLE else android.view.View.GONE
        if (look <= 2) mascot?.character = look
        orb?.visibility = if (look == 3) android.view.View.VISIBLE else android.view.View.GONE
        holo?.visibility = if (look == 4) android.view.View.VISIBLE else android.view.View.GONE
        mascot?.let { if (look <= 2) Motion.enter(it) }
        pushHolo()
    }

    private fun refreshDesk() {
        val strip = pnlText ?: return
        // paint what is known locally right away, then let the network parts fill in
        fillPills(TradingDesk.statusParts(this)); updateAiChip()
        Thread {
            TradingDesk.warmCalendar()
            val parts = try { TradingDesk.statusParts(this) } catch (_: Exception) { null }
            if (parts != null) runOnUiThread { if (!uiUnavailable()) fillPills(parts) }
        }.start()
        Thread {
            val snap = try { TradingDesk.pnlSnapshot(this) } catch (_: Exception) { null }
            runOnUiThread {
                if (uiUnavailable()) return@runOnUiThread
                if (snap == null) { moodText?.text = "Live numbers are unavailable right now. Open the Desk to check your setup."; return@runOnUiThread }
                if (snap != null) {
                    strip.text = snap.strip; moodText?.text = snap.state.line; mascot?.setMood(snap.state.mood)
                    lastStrip = snap.strip; lastLine = snap.state.line; pushHolo()
                    val now = System.currentTimeMillis()
                    val reaction = CompanionLife.reactionTo(prevRealized, snap.realized, snap.equity, lastMood, snap.state.mood)
                    mascot?.react(reaction)
                    if (reaction != CompanionLife.Reaction.NONE) { holo?.pulse(0.9f); orb?.pulseMouth() }
                    prevRealized = snap.realized
                    if (Prefs.companionVoice(this) && CompanionMood.shouldSpeak(lastMood, snap.state.mood, lastSpokeAt, now)) {
                        lastSpokeAt = now; voiceOut().speak(snap.state.line)
                    }
                    lastMood = snap.state.mood
                    if (!greeted) {
                        greeted = true
                        val seen = Prefs.lastChatSeen(this)
                        val away = if (seen == 0L) 0L else (now - seen) / 60_000L
                        if (seen == 0L || away >= 30L) {
                            val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
                            val g = CompanionLife.greeting(hour, away, snap.positions, snap.state.mood, snap.newsMinutes)
                            addBubble(false, g)
                            if (Prefs.companionVoice(this)) voiceOut().speak(g)
                        }
                    }
                }
            }
        }.start()
    }

    private fun micTap() {
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), 91); return
        }
        if (busy) return
        listeningNow = true
        input.hint = "Listening…"
        setLive(CompanionView.Activity.LISTENING)
        voiceOut().listen(
            onText = { t -> postUiIfAlive {
                input.hint = "Ask, or upload a chart…"
                listeningNow = false
                setLive(CompanionView.Activity.IDLE)
                if (!t.isNullOrBlank()) { input.setText(t); send() }
                else if (handsFree) ticker.postDelayed({ if (handsFree && resumed && !busy && !uiUnavailable()) micTap() }, 700L)
            } },
            onPartial = { partial -> postUiIfAlive { input.setText(partial); input.setSelection(input.text.length) } },
            onProblem = { m -> postUiIfAlive {
                android.widget.Toast.makeText(this, m, android.widget.Toast.LENGTH_LONG).show()
                listeningNow = false
                setLive(CompanionView.Activity.IDLE)
                if (handsFree) { handsFree = false; selectGroup(currentGroup) }
            } }
        )
    }

    /** Hands-free: listen, send, speak the reply, then listen again until switched off. */
    private fun toggleHandsFree() {
        handsFree = !handsFree
        selectGroup(currentGroup)
        if (handsFree) {
            android.widget.Toast.makeText(this, "Hands-free on. Speak after the character starts listening. Tap Talk again to stop.", android.widget.Toast.LENGTH_LONG).show()
            micTap()
        } else {
            voice?.stopSpeaking(); setLive(CompanionView.Activity.IDLE)
        }
    }

    /** In-chat wake word: say "Orion" and the mic opens. Uses the offline model installed in Settings; audio stays on the device until it fires. */
    private fun toggleWake() {
        if (wakeOn) { wakeOn = false; stopWake(); selectGroup(currentGroup); return }
        when {
            Prefs.wake(this) -> android.widget.Toast.makeText(this, "The global wake word is on in Settings and the microphone can only serve one. Turn it off there first.", android.widget.Toast.LENGTH_LONG).show()
            !WakeWordModelInstaller.isInstalled(this) -> android.widget.Toast.makeText(this, "Install the offline wake-word model in Settings first. The wake word is \"Orion\".", android.widget.Toast.LENGTH_LONG).show()
            checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED ->
                requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), 92)
            else -> { wakeOn = true; startWake(); selectGroup(currentGroup)
                android.widget.Toast.makeText(this, "Say \"Orion\", then your request.", android.widget.Toast.LENGTH_LONG).show() }
        }
    }

    private fun startWake() {
        if (!wakeOn || wake != null || listeningNow || speakingNow || busy || !resumed) return
        val d = OfflineWakeWordDetector(applicationContext, onWake = {
            postUiIfAlive { stopWake(); if (wakeOn && resumed) micTap() }
        }, onError = { m -> postUiIfAlive { wakeOn = false; stopWake(); android.widget.Toast.makeText(this, m, android.widget.Toast.LENGTH_LONG).show(); selectGroup(currentGroup) } })
        if (d.start()) wake = d else { wakeOn = false; selectGroup(currentGroup) }
    }

    private fun stopWake() { wake?.stop(); wake = null }

    private fun toggleVoice() {
        val on = !Prefs.companionVoice(this); Prefs.setCompanionVoice(this, on)
        if (!on) voice?.stopSpeaking()
        selectGroup(currentGroup)
    }

    private fun runAction(a: String) {
        when (a) {
            "quote" -> quoteDialog()
            "review" -> { input.setText("Review my trade: pair, side, entry, stop, exit and why I took it: "); input.setSelection(input.text.length) }
            "risk" -> riskDialog()
            "desk" -> startActivity(TradingDeskActivity.intent(this))
            "brain" -> startActivity(Intent(this, SoulEngineActivity::class.java))
            "voice" -> toggleVoice()
            "talk" -> toggleHandsFree()
            "mic" -> micTap()
            "wake" -> toggleWake()
            "caps" -> messages.addView(MessageCards.rows(this, ChatKinds.Kind.GUIDE, "What I can do", DeskCapabilities.items.map { MessageCards.Row("\u2022", Theme.SILVER, it.name, it.does) }), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
            "tour" -> addCardBubble(ChatKinds.Kind.GUIDE, Markdown.render(MarkdownTables.flatten(DeskTour.text)))
            "ai" -> aiDialog()
            "memory" -> memoryDialog()
            "health" -> {
                val wait = addCardBubble(ChatKinds.Kind.SETUP, "Checking your setup\u2026")
                Thread {
                    val items = try { TradingDesk.healthItems(this) } catch (_: Exception) { null }
                    postUiIfAlive {
                        run {
                            (wait.parent.parent as? android.view.View)?.let { messages.removeView(it) }
                            if (items != null) addSetupCard(items) else addBubble(false, "I could not run the setup check.")
                        }
                    }
                }.start()
            }
            "learned" -> notesDialog()
            "clear" -> { turns.clear(); AgentChatStore.clear(this, agent.id); messages.removeAllViews(); greet() }
        }
    }

    private fun chipLabel(c: ChatGroups.Chip): String = when (c.action) {
        "voice" -> "Voice: " + (if (Prefs.companionVoice(this)) "on" else "off")
        "talk" -> if (handsFree) "Talk: on" else "Talk"
        "wake" -> if (wakeOn) "Wake: on" else "Wake"
        else -> c.label
    }

    private fun stripChip(label: String, accent: Boolean, click: (android.view.View) -> Unit) = TextView(this).apply {
        text = label; textSize = Console.SIZE_META; gravity = Gravity.CENTER
        typeface = Console.mono()
        setTextColor(if (accent) Theme.ON_ACCENT else Theme.TEXT)
        background = GradientDrawable().apply {
            cornerRadius = dp(Console.CORNER_DP).toFloat()
            setStroke(Console.HAIRLINE_PX, if (accent) Theme.SILVER else Theme.LINE)
            if (accent) setColor(Theme.SILVER) else { setColor(Theme.PANEL); setStroke(dp(1), Theme.LINE) }
        }
        setPadding(dp(14), 0, dp(14), 0)
        setOnClickListener { click(this) }
        Motion.pressFeedback(this)
    }

    /** Shows one group of quick actions after a group switch chip, with a short staggered entrance. */
    private fun selectGroup(i: Int) {
        currentGroup = i
        val row = chipRow ?: return
        val g = ChatGroups.coach[i]
        row.removeAllViews()
        val sw = stripChip(g.name + "  \u25BE", true) { v ->
            DropMenu.show(v, ChatGroups.coach.mapIndexed { k, grp -> DropMenu.Item(grp.name, grp.chips.take(3).joinToString(", ") { chipLabel(it) }, k == currentGroup) }) { k -> selectGroup(k) }
        }
        groupChip = sw
        row.addView(sw, LinearLayout.LayoutParams(-2, dp(36)).apply { marginEnd = dp(10) })
        g.chips.forEachIndexed { n, c ->
            val b = stripChip(chipLabel(c), false) {
                if (c.prompt != null) { pendingKind = ChatKinds.forChip(c.label); quick(c.prompt) } else runAction(c.action!!)
            }
            row.addView(b, LinearLayout.LayoutParams(-2, dp(36)).apply { marginEnd = dp(8) })
            Motion.enter(b, n)
        }
    }

    private fun fillPlainChips() {
        val row = chipRow ?: return
        fun chip(label: String, click: () -> Unit) = row.addView(stripChip(label, false) { click() }, LinearLayout.LayoutParams(-2, dp(36)).apply { marginEnd = dp(8) })
        if (agent.id == "research") {
            chip("Market news") { quick("What is the latest market news today and what is moving crypto, gold and the dollar?") }
            chip("Quote") { quoteDialog() }
        }
        if (agent.id != "coach") { chip("Learned") { notesDialog() }; chip("Clear") { runAction("clear") } }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val granted = grantResults.firstOrNull() == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (requestCode == 91 && granted) micTap()
        if (requestCode == 92 && granted) toggleWake()
    }

    override fun onPause() {
        resumed = false; ticker.removeCallbacks(tick)
        if (agent.id == "coach") Prefs.setLastChatSeen(this, System.currentTimeMillis())
        if (handsFree) { handsFree = false; voice?.stopSpeaking(); setLive(CompanionView.Activity.IDLE) }
        stopWake()
        super.onPause()
    }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN || ev.actionMasked == android.view.MotionEvent.ACTION_MOVE) mascot?.lookAt(ev.rawX, ev.rawY)
        return super.dispatchTouchEvent(ev)
    }

    override fun onDestroy() { screenDestroyed = true; ticker.removeCallbacks(tick); stopWake(); holo?.destroy(); holo = null; voice?.shutdown(); voice = null; super.onDestroy() }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun uiUnavailable(): Boolean = screenDestroyed || isFinishing || isDestroyed

    private fun postUiIfAlive(action: () -> Unit) {
        runOnUiThread {
            if (uiUnavailable()) return@runOnUiThread
            action()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        agent = intent.getStringExtra(EXTRA_AGENT).let { id -> AgentProfiles.find(id) ?: AgentProfiles.custom(this).firstOrNull { it.id.equals(id?.trim(), true) } } ?: AgentProfiles.all.first()
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Theme.BG) }

        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(18), statusBarPad(), dp(14), dp(8)) }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(TextView(this).apply {
            text = agent.name
            textSize = Console.SIZE_HEADER
            setTextColor(Theme.TEXT)
            typeface = Typeface.create(Console.mono(), Typeface.BOLD)
            letterSpacing = 0.02f
        })
        if (agent.id == "coach") {
            val sub = TextView(this).apply {
                textSize = Console.SIZE_META
                typeface = Console.mono()
                setOnClickListener { aiDialog() }
            }
            aiChip = sub
            titles.addView(sub)
            updateAiChip()
        } else titles.addView(TextView(this).apply {
            text = agent.tagline
            textSize = Console.SIZE_META
            setTextColor(Theme.MUTED)
            typeface = Console.mono()
        })
        header.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        if (agent.id == "coach") {
            val more = IconButtonView(this, IconButtonView.Glyph.MORE, false, true)
            more.contentDescription = "More"
            more.setOnClickListener {
                val labels = listOf("AI provider", "Memory & files", "Open Desk", "Change look")
                DropMenu.show(more, listOf(
                    DropMenu.Item("AI provider", "Model and key"), DropMenu.Item("Memory & files", "JSON backup and restore"),
                    DropMenu.Item("Open Desk", "Playbook, positions, automation"), DropMenu.Item("Change look", "Orb, characters, hologram"))) { i ->
                    when (labels[i]) {
                        "AI provider" -> aiDialog()
                        "Memory & files" -> memoryDialog()
                        "Open Desk" -> startActivity(TradingDeskActivity.intent(this))
                        else -> applyLook((look + 1) % LOOKS)
                    }
                }
            }
            header.addView(more, LinearLayout.LayoutParams(dp(44), dp(44)))
        }
        root.addView(header, -1, -2)
        if (agent.id == "coach") {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    setColor(Theme.PANEL)
                    cornerRadius = dp(Console.CORNER_DP).toFloat()
                    setStroke(Console.HAIRLINE_PX, Theme.LINE)
                }
                clipToOutline = true
            }
            val holoView = HologramView(this).apply { visibility = android.view.View.GONE; setOnClickListener { applyLook((look + 1) % LOOKS) } }
            holo = holoView
            card.addView(holoView, LinearLayout.LayoutParams(-1, dp(190)))
            val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(8), dp(14), dp(8)) }
            card.addView(top, -1, -2)
            val face = CompanionView(this).apply { setOnClickListener { applyLook((look + 1) % LOOKS) } }
            mascot = face
            val orbView = OrbView(this).apply { visibility = android.view.View.GONE; setOnClickListener { applyLook((look + 1) % LOOKS) } }
            orb = orbView
            val holder = android.widget.FrameLayout(this)
            holder.addView(face, android.widget.FrameLayout.LayoutParams(-1, -1))
            holder.addView(orbView, android.widget.FrameLayout.LayoutParams(-1, -1))
            top.addView(holder, LinearLayout.LayoutParams(dp(72), dp(72)))
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0) }
            pnlText = TextView(this).apply {
                textSize = Console.SIZE_HEADER
                setTextColor(Theme.TEXT)
                typeface = Typeface.create(Console.mono(), Typeface.BOLD)
                text = TradingDesk.quickStrip(this@AgentChatActivity)
            }
            moodText = TextView(this).apply {
                textSize = Console.SIZE_META
                setTextColor(Theme.MUTED)
                typeface = Console.mono()
                setPadding(0, dp(3), 0, dp(6))
                text = "Checking your desk…"
            }
            col.addView(pnlText); col.addView(moodText)
            val pills = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            pillRow = pills
            col.addView(android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(pills) }, -1, -2)
            top.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
            fillPills(TradingDesk.statusParts(this))
            root.addView(card, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(14), 0, dp(14), dp(8)) })
            Motion.enter(card)
            applyLook(Prefs.companionChar(this).coerceIn(0, LOOKS - 1))
        }

        scroll = ScrollView(this)
        messages = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(6), dp(14), dp(14)) }
        scroll.addView(messages, -1, -2)
        watchScrollPosition()
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        attachLabel = TextView(this).apply {
            textSize = Console.SIZE_META
            setTextColor(Theme.TEXT)
            typeface = Console.mono()
            setPadding(dp(12), dp(6), dp(12), dp(6))
            visibility = android.view.View.GONE
            background = GradientDrawable().apply {
                setColor(Theme.PANEL2)
                cornerRadius = dp(Console.CORNER_DP).toFloat()
                setStroke(Console.HAIRLINE_PX, Theme.LINE)
            }
        }
        root.addView(attachLabel, LinearLayout.LayoutParams(-2, -2).apply { setMargins(dp(14), dp(4), dp(14), 0) })

        // one suggestion strip above the composer: a group switch, then that group's chips
        val strip = android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(14), dp(6), dp(14), dp(2)) }
        chipRow = row
        strip.addView(row)
        root.addView(strip, -1, -2)
        if (agent.id == "coach") selectGroup(0) else fillPlainChips()

        composer = ComposerView(this, agent.acceptsImages, if (agent.id == "coach") "Message Trading Coach" else "Message ${agent.name}")
        input = composer.input
        composer.onSend = { send() }
        composer.onMic = { if (agent.id == "coach") micTap() }
        composer.onAttach = { pickImage() }
        root.addView(composer, -1, -2)
        setContentView(root)

        turns.addAll(AgentChatStore.load(this, agent.id))
        if (turns.isEmpty()) greet() else turns.forEach { addBubble(it.role == "user", it.text, it.at) }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        if (pnlText != null) { ticker.removeCallbacks(tick); tick.run() }
    }

    private fun statusBarPad(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return (if (id > 0) resources.getDimensionPixelSize(id) else dp(24)) + dp(12)
    }

    private fun field(hint: String) = EditText(this).apply {
        this.hint = hint; inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
        setTextColor(Theme.TEXT); setHintTextColor(Theme.MUTED)
    }

    private fun riskDialog() {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0) }
        val bal = field("Account balance"); val risk = field("Risk % per trade (e.g. 1)")
        val entry = field("Entry price"); val stop = field("Stop price"); val target = field("Target price (optional)")
        listOf(bal, risk, entry, stop, target).forEach { col.addView(it) }
        AlertDialog.Builder(this).setTitle("Position size").setView(col)
            .setPositiveButton("Calculate") { _, _ ->
                fun n(e: EditText) = e.text.toString().trim().toDoubleOrNull()
                val r = RiskCalc.compute(n(bal) ?: 0.0, n(risk) ?: 0.0, n(entry) ?: 0.0, n(stop) ?: 0.0, n(target))
                val msg = if (r == null) "Enter a balance, a risk % and different entry and stop prices." else String.format(java.util.Locale.US,
                    "Size: %.6g units\nRisk: %.2f (%.2f%% stop distance)\nPosition value: %.2f%s",
                    r.units, r.riskAmount, r.stopPct, r.notional, r.rrAtTarget?.let { String.format(java.util.Locale.US, "\nReward:risk %.2f", it) } ?: "")
                AlertDialog.Builder(this).setTitle("Result").setMessage(msg)
                    .setPositiveButton("Ask coach to review") { _, _ -> quick("Check this position plan against my rules:\n$msg") }
                    .setNegativeButton("Close", null).show()
            }.setNegativeButton("Cancel", null).show()
    }

    private fun quoteDialog() {
        val box = EditText(this).apply { hint = "BTCUSDT, USDJPY, XAUUSD, SPX…"; setTextColor(Theme.TEXT); setHintTextColor(Theme.MUTED); setPadding(dp(20), dp(12), dp(20), dp(12)) }
        AlertDialog.Builder(this).setTitle("Live quote").setView(box)
            .setPositiveButton("Get") { _, _ ->
                val sym = box.text.toString().trim()
                Thread {
                    val out = try {
                        val cryptoSym = Bybit.symbolOf(sym)
                        val fx = MarketQuotes.resolve(sym)
                        when {
                            cryptoSym != null -> String.format(java.util.Locale.US, "%s: %s (24h %+.2f%%, Bybit)", cryptoSym, Bybit.price(this, cryptoSym), Bybit.change24h(this, cryptoSym))
                            fx != null -> MarketQuotes.quote(fx.first, fx.second).text()
                            else -> "I don't recognise \"$sym\". Try a Bybit symbol, a forex pair such as EURUSD, or gold, oil, SPX."
                        }
                    } catch (e: Exception) { "Quote failed: " + (e.message ?: e.javaClass.simpleName).take(120) }
                    postUiIfAlive { AlertDialog.Builder(this).setTitle("Quote").setMessage(out).setPositiveButton("OK", null).show() }
                }.start()
            }.setNegativeButton("Cancel", null).show()
    }

    private fun quick(message: String) { input.setText(message); send() }

    private fun smallButton(label: String, click: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; textSize = Console.SIZE_BODY; minWidth = 0; minimumWidth = 0
        setTextColor(Theme.TEXT)
        typeface = Console.mono()
        background = GradientDrawable().apply {
            setColor(Theme.PANEL2)
            cornerRadius = dp(Console.CORNER_DP).toFloat()
            setStroke(Console.HAIRLINE_PX, Theme.LINE)
        }
        setPadding(dp(14), 0, dp(14), 0)
        setOnClickListener { click() }
        Motion.pressFeedback(this)
    }

    private fun greet() {
        val hello = when (agent.id) {
            "coach" -> "Tell me your strategy in your own words, upload a chart, or say \"find me setups\". I'll judge trades against your rules and your journal.\n\nNew here? Open the Start tab for a tour, what I can do, and a setup check."
            "research" -> "Ask me anything that needs current facts. I'll search, answer first, and show sources."
            "coder" -> "Paste code or an error and tell me what you want."
            "planner" -> "Give me a goal and a deadline."
            else -> "What are we writing?"
        }
        addBubble(false, hello)
    }

    /**
     * One transcript line.
     *
     * A mark in a fixed gutter, then the text. No bubble: a bubble needs a fill, and the only fills dark
     * enough for this palette sit within 1.1:1 of the background, so every reply was a dark box on a
     * dark box. On the console the text is the surface, at full contrast, and the gutter — not a
     * coloured pill — is what says who is speaking.
     */
    private fun addBubble(user: Boolean, text: String, at: Long = System.currentTimeMillis()): TextView {
        dayRuleFor(at, lastTurnAt)?.let { label -> addDayRule(label) }
        if (at > 0L) lastTurnAt = at
        val body = TextView(this).apply {
            this.text = if (user) text else Markdown.render(MarkdownTables.flatten(text))
            if (!user) movementMethod = LinkMovementMethod.getInstance()
            textSize = Console.SIZE_BODY
            setTextColor(Theme.TEXT)
            typeface = Console.mono()
            setLineSpacing(Console.LINE_SPACING_EXTRA, Console.LINE_SPACING_MULT)
            setTextIsSelectable(true)
        }
        // A failed result keeps the assistant's column but not its mark: "error:" at the head of a reply is
        // the one line a reader needs to find while scrolling, so it gets a mark of its own.
        val failed = !user && text.trimStart().startsWith("error", ignoreCase = true)
        // A terminal marks what was typed, not what was printed: the prompt is the only speaker signal a
        // transcript needs, and a mark on every line would just be noise in a column read top to bottom.
        val mark = when {
            user -> Console.MARK_USER
            failed -> Console.MARK_ERROR
            else -> ""
        }
        val markColor = when {
            user -> Theme.SILVER
            failed -> Theme.DANGER
            else -> Theme.MUTED
        }
        messages.addView(consoleLine(mark, markColor, body), LinearLayout.LayoutParams(-1, -2))
        Motion.enter(body)
        autoScroll()
        return body
    }

    /** A mark in the gutter beside arbitrary content. */
    private fun consoleLine(mark: String, markColor: Int, content: View): LinearLayout {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(7), 0, dp(7)) }
        row.addView(TextView(this).apply {
            text = mark
            textSize = Console.SIZE_BODY
            setTextColor(markColor)
            typeface = Typeface.create(Console.mono(), Typeface.BOLD)
        }, LinearLayout.LayoutParams(dp(Console.GUTTER_DP), -2))
        row.addView(content, LinearLayout.LayoutParams(0, -2, 1f))
        return row
    }

    /**
     * A day rule: the date in the gutter, a hairline to the margin.
     *
     * Timestamps alone ("21:04") cannot tell a message from this morning apart from one sent yesterday,
     * which is exactly the question someone scrolling back is asking.
     */
    private fun addDayRule(label: String) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(14), 0, dp(6))
        }
        row.addView(TextView(this).apply {
            text = label
            textSize = Console.SIZE_LABEL
            setTextColor(Theme.MUTED)
            typeface = Console.mono()
            letterSpacing = 0.12f
        })
        row.addView(View(this).apply { setBackgroundColor(Theme.LINE) },
            LinearLayout.LayoutParams(0, Console.HAIRLINE_PX, 1f).apply { marginStart = dp(10) })
        messages.addView(row, LinearLayout.LayoutParams(-1, -2))
    }

    /** The day key a turn belongs to, or null when the turn has no recorded time. */
    private fun dayKey(at: Long): String? {
        if (at <= 0L) return null
        return SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(at))
    }

    /** The day key to print for a turn, or null when the previous turn is from the same day. */
    private fun dayRuleFor(at: Long, previous: Long?): String? {
        val key = dayKey(at) ?: return null
        if (previous != null && dayKey(previous) == key) return null
        val today = dayKey(System.currentTimeMillis())
        val yesterday = dayKey(System.currentTimeMillis() - 86_400_000L)
        return when (key) {
            today -> "TODAY"
            yesterday -> "YESTERDAY"
            else -> key.uppercase()
        }
    }

    /**
     * Follow the newest line only when the reader is already at the bottom.
     *
     * Scrolling up to read an earlier answer and being yanked back down on the next token is the
     * behaviour that makes a chat feel like it is fighting you. If the reader has deliberately scrolled
     * away, the transcript stays where they put it.
     */
    private fun autoScroll() {
        if (!following) return
        scroll.post {
            if (uiUnavailable() || !following) return@post
            scroll.fullScroll(android.view.View.FOCUS_DOWN)
        }
    }

    /** True while the view is parked at the bottom; false once the reader scrolls up. */
    private var following = true

    /** The time of the last transcript line, so a day rule is printed only when the day actually changes. */
    private var lastTurnAt: Long? = null

    private fun watchScrollPosition() {
        scroll.setOnScrollChangeListener { _, _, _, _, _ ->
            val child = scroll.getChildAt(0) ?: return@setOnScrollChangeListener
            val distanceFromBottom = child.bottom - (scroll.height + scroll.scrollY)
            following = distanceFromBottom <= dp(48)
        }
    }

    /** A typed assistant card (accent edge, kind label, time). The body is returned so replies can fill it in. */
    private fun addCardBubble(kind: ChatKinds.Kind, text: CharSequence): TextView {
        val (card, body) = MessageCards.typed(this, kind, text)
        messages.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        Motion.enter(card)
        autoScroll()
        return body
    }

    /** The setup check as a checklist card. */
    private fun addSetupCard(items: List<DeskHealth.Item>) {
        val rows = items.map {
            val c = when (it.level) {
                DeskHealth.Level.OK -> Theme.OK
                DeskHealth.Level.TODO -> Theme.WARN
                DeskHealth.Level.OFF -> Theme.MUTED
                DeskHealth.Level.WARN -> Theme.DANGER
            }
            MessageCards.Row(DeskHealth.mark(it.level), c, it.name, it.detail)
        }
        messages.addView(MessageCards.rows(this, ChatKinds.Kind.SETUP, "Setup check \u00B7 " + DeskHealth.summary(items), rows), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        autoScroll()
    }

    /** A proposal only. Nothing is sent to Bybit until the user taps Place and confirms the final risk summary. */
    private fun addTradeCard(t: TradeProposals.Trade) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Gutter on the transcript column, as in every other console block.
            setPadding(0, dp(10), dp(12), dp(12))
            background = GradientDrawable().apply {
                setColor(Theme.PANEL)
                cornerRadius = dp(Console.CORNER_DP).toFloat()
                setStroke(Console.HAIRLINE_PX, Theme.LINE)
            }
        }
        card.addView(RuleRow.heading(this, "TRADE PROPOSAL · " + Bybit.modeText(this@AgentChatActivity), Theme.SILVER, Console.MARK_TOOL))
        card.addView(View(this).apply { setBackgroundColor(Theme.LINE) }, LinearLayout.LayoutParams(-1, Console.HAIRLINE_PX))
        card.addView(TextView(this).apply {
            text = t.summary() + (if (t.note.isNotBlank()) "\n" + t.note else "")
            textSize = Console.SIZE_BODY
            setTextColor(Theme.TEXT)
            typeface = Console.mono()
            setLineSpacing(Console.LINE_SPACING_EXTRA, Console.LINE_SPACING_MULT)
            setPadding(dp(Console.GUTTER_DP), dp(8), 0, dp(8))
        })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val status = TextView(this).apply {
            textSize = Console.SIZE_META
            setTextColor(Theme.MUTED)
            typeface = Console.mono()
            visibility = android.view.View.GONE
        }
        row.addView(smallButton("Place order") {
            status.visibility = android.view.View.VISIBLE; status.text = "Checking limits…"
            Thread {
                val result = Trading.placeProposal(this, t) { question ->
                    val latch = java.util.concurrent.CountDownLatch(1); var ok = false
                    runOnUiThread {
                        if (uiUnavailable()) { latch.countDown(); return@runOnUiThread }
                        AlertDialog.Builder(this).setTitle("Confirm order").setMessage(question)
                            .setPositiveButton("Place") { _, _ -> ok = true; latch.countDown() }
                            .setNegativeButton("Cancel") { _, _ -> latch.countDown() }
                            .setOnCancelListener { latch.countDown() }.show()
                    }
                    latch.await(120, java.util.concurrent.TimeUnit.SECONDS); ok
                }
                if (result.startsWith("Order placed")) AgentLessons.addTagged(this, "coach", "trade", result.take(200))
                postUiIfAlive { status.text = result }
            }.start()
        }, LinearLayout.LayoutParams(-2, dp(Console.TOUCH_MIN_DP)).apply { marginEnd = dp(8) })
        row.addView(smallButton("Dismiss") { messages.removeView(card) }, LinearLayout.LayoutParams(-2, dp(Console.TOUCH_MIN_DP)))
        card.addView(row)
        card.addView(status)
        messages.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        Motion.enter(card)
    }

    private fun deskCard(title: String, body: String): Pair<LinearLayout, TextView> {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Same rule as the console blocks: gutter starts on the transcript column.
            setPadding(0, dp(8), dp(12), dp(12))
            background = GradientDrawable().apply {
                setColor(Theme.PANEL)
                cornerRadius = dp(Console.CORNER_DP).toFloat()
                setStroke(Console.HAIRLINE_PX, Theme.LINE)
            }
        }
        card.addView(RuleRow.heading(this, title, Theme.SILVER, Console.MARK_TOOL))
        card.addView(View(this).apply { setBackgroundColor(Theme.LINE) }, LinearLayout.LayoutParams(-1, Console.HAIRLINE_PX))
        card.addView(TextView(this).apply {
            text = body
            textSize = Console.SIZE_BODY
            setTextColor(Theme.TEXT)
            typeface = Console.mono()
            setLineSpacing(Console.LINE_SPACING_EXTRA, Console.LINE_SPACING_MULT)
            setPadding(dp(Console.GUTTER_DP), dp(8), 0, dp(8))
        })
        val status = TextView(this).apply {
            textSize = Console.SIZE_META
            setTextColor(Theme.MUTED)
            typeface = Console.mono()
            visibility = android.view.View.GONE
        }
        return card to status
    }

    private fun addStrategyCard(st: StrategySpec) {
        val (card, status) = deskCard("STRATEGY PROPOSAL · your playbook",
            "${st.name}\n${st.instruments.ifEmpty { listOf("any instrument") }.joinToString(", ")} · ${st.timeframes.ifEmpty { listOf("any timeframe") }.joinToString(", ")} · " +
                "${st.setupTypes.ifEmpty { listOf("any setup") }.joinToString(", ")} · min R:R ${st.minRewardToRisk}" + (if (st.notes.isNotBlank()) "\n${st.notes}" else ""))
        fun say(t: String) { status.visibility = android.view.View.VISIBLE; status.text = t }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(smallButton("Accept") { TradingDesk.accept(this, st); say("Added to your playbook. I will track results and watch for matches.") }, LinearLayout.LayoutParams(-2, dp(Console.TOUCH_MIN_DP)).apply { marginEnd = dp(8) })
        row.addView(smallButton("Accept & match") {
            TradingDesk.accept(this, st); say("Added. Matching now…")
            Thread { val r = try { TradingDesk.scan(this, st.instruments.ifEmpty { TradingDesk.followSymbols(this) }) } catch (e: Exception) { "Match failed: " + (e.message ?: "") }; postUiIfAlive { say(r) } }.start()
        }, LinearLayout.LayoutParams(-2, dp(Console.TOUCH_MIN_DP)).apply { marginEnd = dp(8) })
        row.addView(smallButton("Dismiss") { TradingDesk.dismissPending(this, st.name); messages.removeView(card) }, LinearLayout.LayoutParams(-2, dp(Console.TOUCH_MIN_DP)))
        card.addView(row); card.addView(status)
        messages.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        Motion.enter(card)
    }

    /** Practice trade (no real money), or the same idea sent to Deriv after the risk gate and a confirmation. */
    private fun addPaperCard(p: DeskProposals.Paper) {
        val (card, status) = deskCard("PRACTICE TRADE · no real money", p.summary() + (if (p.note.isNotBlank()) "\n" + p.note else ""))
        fun say(t: String) { status.visibility = android.view.View.VISIBLE; status.text = t }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(smallButton("Practise it") {
            say("Opening…")
            Thread {
                val args = org.json.JSONObject().put("action", "open").put("symbol", p.symbol).put("side", if (p.long) "buy" else "sell").put("usd", p.usd).put("stop", p.stop).put("setup_type", "coach")
                p.target?.let { args.put("target", it) }
                val r = TradingDesk.run(this, "paper_trade", args)
                postUiIfAlive { say(r) }
            }.start()
        }, LinearLayout.LayoutParams(-2, dp(Console.TOUCH_MIN_DP)).apply { marginEnd = dp(8) })
        if (DerivDesk.hasToken(this) && DerivProtocol.symbolFor(p.symbol) != null) {
            row.addView(smallButton("Send to Deriv") {
                say("Checking limits…")
                Thread {
                    val r = DerivDesk.trade(this, p) { question ->
                        val latch = java.util.concurrent.CountDownLatch(1); var ok = false
                        runOnUiThread {
                            if (uiUnavailable()) { latch.countDown(); return@runOnUiThread }
                            AlertDialog.Builder(this).setTitle("Confirm Deriv trade").setMessage(question)
                                .setPositiveButton("Place") { _, _ -> ok = true; latch.countDown() }
                                .setNegativeButton("Cancel") { _, _ -> latch.countDown() }
                                .setOnCancelListener { latch.countDown() }.show()
                        }
                        latch.await(120, java.util.concurrent.TimeUnit.SECONDS); ok
                    }
                    runOnUiThread { say(r) }
                }.start()
            }, LinearLayout.LayoutParams(-2, dp(Console.TOUCH_MIN_DP)).apply { marginEnd = dp(8) })
        }
        row.addView(smallButton("Dismiss") { messages.removeView(card) }, LinearLayout.LayoutParams(-2, dp(Console.TOUCH_MIN_DP)))
        card.addView(row); card.addView(status)
        messages.addView(card, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        Motion.enter(card)
    }

    private fun pickImage() {
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        try { startActivityForResult(pick, REQUEST_IMAGE) } catch (_: Exception) { Toast.makeText(this, "No image picker is available.", Toast.LENGTH_LONG).show() }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (DeskBackupIO.onResult(this, requestCode, resultCode == RESULT_OK, data?.data) { refreshDesk() }) return
        if (requestCode != REQUEST_IMAGE || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val readGrant = (data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0
        if (readGrant) runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        Thread {
            val encoded = try { encodeImage(uri) } catch (e: Exception) { null }
            postUiIfAlive {
                if (encoded == null) {
                    Toast.makeText(this, "Could not read that image. Try a screenshot or a smaller picture.", Toast.LENGTH_LONG).show()
                } else {
                    pendingImage = encoded
                    attachLabel.text = "Chart attached  \u00D7  (tap to remove)"
                    attachLabel.visibility = android.view.View.VISIBLE
                    composer.hasAttachment = true
                    attachLabel.setOnClickListener { pendingImage = null; composer.hasAttachment = false; attachLabel.visibility = android.view.View.GONE }
                }
            }
        }.start()
    }

    /** Downscale to at most 1400 px and JPEG-compress so uploads stay small. */
    private fun encodeImage(uri: Uri): String? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2800) sample *= 2
        val decoded = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) } ?: return null
        val scale = 1400f / maxOf(decoded.width, decoded.height)
        val bitmap = if (scale < 1f) Bitmap.createScaledBitmap(decoded, (decoded.width * scale).toInt().coerceAtLeast(1), (decoded.height * scale).toInt().coerceAtLeast(1), true) else decoded
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 78, out)
        if (bitmap !== decoded) decoded.recycle()
        bitmap.recycle()
        if (out.size() == 0 || out.size() > 5 * 1024 * 1024) return null
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    /**
     * A direct "run it" in Code Agent must invoke a real runtime, not another text-only AI reply.
     * Only a prior Python code block is eligible; the user must explicitly confirm execution.
     * Termux is not a sandbox, so suspicious filesystem, network, process, and dynamic-execution
     * APIs are refused rather than silently run.
     */
    private fun coderNotice(message: String) {
        addBubble(false, message)
        record("assistant", message)
        AgentChatStore.save(this, agent.id, turns)
    }

    private fun runPreviousPython(code: String) {
        val source = code.trim()
        if (source.isBlank() || source.length > 12000) {
            coderNotice("I couldn't run that: the previous Python block is empty or too large.")
            return
        }
        val risky = Regex("""(?i)\b(import\s+(os|sys|subprocess|socket|requests|urllib|shutil|pathlib|ctypes|pickle)|from\s+(os|sys|subprocess|socket|requests|urllib|shutil|pathlib|ctypes|pickle)\b|open\s*\(|eval\s*\(|exec\s*\(|__import__|os\.|subprocess\.|socket\.|requests\.|urllib\.|shutil\.)""")
        if (risky.containsMatchIn(source)) {
            coderNotice("I stopped before running this code because it uses file, network, process, or dynamic-execution features that need a separate security review. I haven't executed it.")
            return
        }
        if (!ShellRunner.termuxInstalled(this)) {
            coderNotice("I found the Python code, but Python execution needs Termux with Python installed. Nothing was run. Install/open Termux, install Python there, then ask me to run it again.")
            return
        }
        // Safe, bounded Python snippets run automatically. Do not show a per-task
        // approval card: the user has already explicitly asked "run it". Android/Termux's
        // one-time OS permission remains required and cannot be bypassed by an app.
        busy = true
        val waiting = addBubble(false, "Running Python in Termux…")
        val encoded = Base64.encodeToString(source.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        Thread {
            val result = try {
                ShellRunner.runTermux(this, "printf '%s' '$encoded' | base64 -d > orion_agent_run.py && python3 orion_agent_run.py", 60)
            } catch (e: Exception) {
                "error: " + (e.message ?: e.javaClass.simpleName).take(180)
            }
            runOnUiThread {
                val shown = if (result.startsWith("error", true)) "Execution failed; no success is claimed.\n$result" else "Execution result:\n$result"
                waiting.text = Markdown.render(MarkdownTables.flatten(shown))
                record("assistant", shown)
                AgentChatStore.save(this, agent.id, turns)
                busy = false
                autoScroll()
            }
        }.start()
    }

    /** Cross-fades the live assistant status into its final response so long-running tool calls feel connected, not frozen. */
    private fun transitionReply(view: TextView, value: String) {
        Thinking.stop(view)
        view.animate().cancel()
        view.animate().alpha(0.35f).setDuration(100).withEndAction {
            view.text = Markdown.render(MarkdownTables.flatten(value))
            view.alpha = 0.35f
            view.animate().alpha(1f).setDuration(190)
                .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        }.start()
    }

    /** Append a turn with the moment it happened, so the transcript can rule off a new day. */
    private fun record(role: String, text: String) = turns.add(AgentRunner.Turn(role, text, System.currentTimeMillis()))

    private fun send() {
        if (busy) return
        val text = input.text.toString().trim()
        val image = pendingImage
        if (text.isEmpty() && image == null) return
        if (agent.id == "coder" && image == null &&
            Regex("""(?i)^\s*(run it|run this|execute it|execute this|test it|test this|run the code|execute the code)\s*[.!]?\s*$""").matches(text)) {
            val previous = turns.lastOrNull { it.role == "assistant" }?.text.orEmpty()
            val code = Regex("""(?s)\x60\x60\x60(?:python|py)\s*\n(.*?)\x60\x60\x60""", RegexOption.IGNORE_CASE)
                .find(previous)?.groupValues?.getOrNull(1)
            input.setText("")
            (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(input.windowToken, 0)
            addBubble(true, text)
            record("user", text)
            AgentChatStore.save(this, agent.id, turns)
            if (code != null) runPreviousPython(code)
            else coderNotice("I couldn't find a Python code block in my previous reply, so I haven't run anything. Ask me to write or correct the code first.")
            return
        }
        if (image == null && SharedToolSurfacePolicy.shouldDelegate(text)) {
            val service = PhoneAiService.instance
            input.setText("")
            (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(input.windowToken, 0)
            addBubble(true, text)
            record("user", text)
            val waiting = addBubble(false, "Handing this request to Orion's shared tool executor…")
            busy = true
            AgentChatStore.save(this, agent.id, turns)
            if (service == null) {
                val message = "I can't run this request from the specialist chat because Orion's accessibility service is not connected. Enable Orion's service and try again. No action was performed."
                transitionReply(waiting, message)
                record("assistant", message)
                AgentChatStore.save(this, agent.id, turns)
                busy = false
                return
            }
            service.executeSharedToolRequest(text, "specialist agent " + agent.name) { result ->
                val shownResult = result.ifBlank { "The tool executor returned no final response. Check Orion's task transcript." }
                runOnUiThread {
                    if (uiUnavailable()) {
                        val recovered = turns.toMutableList().apply {
                            add(AgentRunner.Turn("assistant", shownResult, System.currentTimeMillis()))
                        }
                        AgentChatStore.save(applicationContext, agent.id, recovered)
                        return@runOnUiThread
                    }
                    transitionReply(waiting, shownResult)
                    record("assistant", shownResult)
                    AgentChatStore.save(this, agent.id, turns)
                    busy = false
                    autoScroll()
                }
            }
            return
        }

        input.setText("")
        pendingImage = null
        composer.hasAttachment = false
        attachLabel.visibility = android.view.View.GONE
        (getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager)?.hideSoftInputFromWindow(input.windowToken, 0)
        val shown = if (image != null) "[chart attached] $text" else text
        addBubble(true, shown.trim())
        val kind = pendingKind ?: ChatKinds.forText(text) ?: (if (image != null) ChatKinds.Kind.CHART else null)
        pendingKind = null
        val waiting = if (kind != null) addCardBubble(kind, "Thinking") else addBubble(false, "Thinking")
        Thinking.start(waiting)
        busy = true
        setLive(CompanionView.Activity.THINKING)
        val history = turns.toList()
        Thread {
            var trades: List<TradeProposals.Trade> = emptyList()
            var strategies: List<StrategySpec> = emptyList()
            var papers: List<DeskProposals.Paper> = emptyList()
            val reply = try { (OrionCoordinator.run(this, if (agent.id == "coach") OrionCoordinator.Surface.TRADING else OrionCoordinator.Surface.SPECIALIST, text) { AgentRunner.runFull(this, agent, history, text, image).also { trades = it.trades; strategies = it.strategies; papers = it.papers }.text } ?: "Orion is shut down. Start the brain from the Soul Engine command center first.") }
                catch (e: Exception) { "I couldn't answer: " + (e.message ?: e.javaClass.simpleName).take(220) }
            runOnUiThread {
                val finalReply = reply.ifBlank { "No answer came back. Check your AI provider in Settings." }
                if (uiUnavailable()) {
                    val recovered = history.toMutableList().apply {
                        add(AgentRunner.Turn("user", shown.trim()))
                        add(AgentRunner.Turn("assistant", finalReply))
                    }
                    AgentChatStore.save(applicationContext, agent.id, recovered)
                    return@runOnUiThread
                }
                trades.forEach { addTradeCard(it) }
                strategies.forEach { addStrategyCard(it) }
                papers.forEach { addPaperCard(it) }
                transitionReply(waiting, finalReply)
                setLive(CompanionView.Activity.IDLE)
                val talk = agent.id == "coach" && (Prefs.companionVoice(this) || handsFree) && reply.isNotBlank()
                if (talk) voiceOut().speak(reply.take(400)) { postUiIfAlive { if (handsFree && resumed) micTap() } }
                else if (handsFree && resumed) ticker.postDelayed({ if (handsFree && resumed && !busy) micTap() }, 600L)
                else ticker.postDelayed({ startWake() }, 1500L)
                // The image is not stored in history; only the text turn is.
                record("user", shown.trim())
                record("assistant", reply.ifBlank { "No answer came back." })
                AgentChatStore.save(this, agent.id, turns)
                busy = false
                autoScroll()
            }
        }.start()
    }

    private fun notesDialog() {
        val notes = AgentLessons.list(this, agent.id)
        if (notes.isEmpty()) {
            AlertDialog.Builder(this).setTitle("Nothing learned yet")
                .setMessage("When you state a rule or preference (\"I never trade during news\", \"always give me the stop first\"), ${agent.name} keeps it here. You can delete any note.")
                .setPositiveButton("OK", null).show()
            return
        }
        AlertDialog.Builder(this).setTitle("${agent.name} has learned (tap to delete)")
            .setItems(notes.toTypedArray()) { _, which ->
                AlertDialog.Builder(this).setTitle("Delete this note?").setMessage(notes[which])
                    .setPositiveButton("Delete") { _, _ -> AgentLessons.delete(this, agent.id, which); notesDialog() }
                    .setNegativeButton("Cancel", null).show()
            }.setNegativeButton("Close", null).show()
    }
}

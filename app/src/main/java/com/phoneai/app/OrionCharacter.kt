package com.phoneai.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.graphics.Color as AColor
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Which face Orion wears: the silver orb or his 3D character, plus where the character stands and how big she is.
 * One switch (chat menu or the `character` tool), remembered, and the same everywhere the character can appear.
 */
internal object OrionAppearance {
    private const val PREFS = "orion_character"
    private var loaded = false
    var character by mutableStateOf(false); private set
    var widthDp by mutableStateOf(150); private set
    var fx by mutableStateOf(0.84f); private set
    var fy by mutableStateOf(0.74f); private set
    var frame by mutableStateOf("full"); private set
    /** Keep her on screen over other apps when Orion's own screens are closed. */
    var floating by mutableStateOf(true); private set
    /** True while the live call is open: she is on screen there whatever the switch says (in chat she follows the switch, on by default). */
    @Volatile var inCall = false
    val alive: Boolean get() = character || inCall
    /** Stage mode: the chat is hidden, so she stands large in the middle of her own scene. */
    var stage by mutableStateOf(false)
    /** Bumped when the model file changes so every view reloads it. */
    var modelVersion by mutableStateOf(0); private set

    val frames = listOf("bust", "full", "face", "wide")

    fun clampWidth(dp: Int): Int = dp.coerceIn(48, 800)

    /** Window height over width for a framing, so the whole of what the camera shows fits (full body is tall). */
    fun aspect(f: String = frame): Float = when (f) { "full" -> 1.7f; "wide" -> 1.3f; "face" -> 1.0f; else -> 1.32f }

    /** Pure: the width in pixels she is drawn at: the chosen size, never wider than the screen. */
    fun widthPx(widthDp: Int, density: Float, screenW: Int): Int = (clampWidth(widthDp) * density).toInt().coerceAtMost(screenW).coerceAtLeast(1)

    @Volatile var appCtx: Context? = null
    fun clampFraction(f: Float): Float = if (f.isNaN()) 0.5f else f.coerceIn(0.05f, 0.95f)

    /** Pure: direction from the character to a point on screen, x to the right and y up, largest component 1. */
    fun direction(dxPx: Float, dyPxDown: Float): Pair<Float, Float> {
        val dx = dxPx
        val dy = -dyPxDown
        val m = max(abs(dx), abs(dy))
        if (m < 1f) return 0f to 0.35f
        return (dx / m) to (dy / m)
    }

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun ensure(c: Context) {
        appCtx = c.applicationContext
        if (loaded) return
        loaded = true
        runCatching {
            val p = prefs(c)
            character = p.getBoolean("on", false)
            widthDp = clampWidth(p.getInt("w", 150))
            fx = clampFraction(p.getFloat("fx", 0.84f))
            fy = clampFraction(p.getFloat("fy", 0.74f))
            frame = p.getString("frame", "full")?.takeIf { it in frames } ?: "full"
            // She used to be cropped at the waist; everyone starts again from the full body once.
            if (!p.getBoolean("frame_v2", false)) { frame = "full"; p.edit().putString("frame", "full").putBoolean("frame_v2", true).apply() }
            floating = p.getBoolean("float", true)
            // She now lives in the live call only; chat and the home screen keep the orb. Once.
            if (!p.getBoolean("live_only_v1", false)) {
                character = false; floating = false
                p.edit().putBoolean("on", false).putBoolean("float", false).putBoolean("live_only_v1", true).apply()
            }
            // Kingi wants her in the chat too, not only on the call: on by default, once (the switch still turns her off).
            if (!p.getBoolean("chat_char_v2", false)) {
                character = true
                p.edit().putBoolean("on", true).putBoolean("chat_char_v2", true).apply()
            }
        }
    }

    fun setCharacter(c: Context, on: Boolean) { ensure(c); character = on; prefs(c).edit().putBoolean("on", on).apply(); OrionSystemOverlay.refresh() }
    fun setFloating(c: Context, on: Boolean) { ensure(c); floating = on; prefs(c).edit().putBoolean("float", on).apply(); OrionSystemOverlay.refresh() }

    private fun userModel(c: Context) = java.io.File(c.applicationContext.filesDir, "orion_character/user.vrm")
    fun hasOwnModel(c: Context): Boolean = userModel(c).let { it.isFile && it.length() > 1024 }

    /** Pure: null when the bytes look like a binary glTF/VRM file small enough to use, else why not. */
    fun modelError(head: ByteArray, size: Long): String? = when {
        size < 1024 -> "that file is too small to be a character model"
        size > 60L * 1024 * 1024 -> "that model is over 60 MB; export it with smaller textures"
        head.size < 12 || String(head, 0, 4, Charsets.ISO_8859_1) != "glTF" -> "that is not a .vrm file (it must be a binary glTF)"
        else -> null
    }

    /** Copies a picked .vrm in as her body. Returns an error text or null. Runs off the main thread. */
    fun importModel(c: Context, uri: android.net.Uri): String? = runCatching {
        val app = c.applicationContext
        val dir = java.io.File(app.filesDir, "orion_character").apply { mkdirs() }
        val tmp = java.io.File(dir, "incoming.vrm")
        app.contentResolver.openInputStream(uri)?.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } } ?: return@runCatching "could not open that file"
        val head = ByteArray(12).also { b -> tmp.inputStream().use { it.read(b) } }
        modelError(head, tmp.length())?.let { tmp.delete(); return@runCatching it }
        if (!tmp.renameTo(userModel(app))) { userModel(app).delete(); tmp.renameTo(userModel(app)) }
        modelVersion++; OrionSystemOverlay.rebuild()
        null
    }.getOrElse { "import failed: ${(it.message ?: it.javaClass.simpleName).take(100)}" }

    fun useDefaultModel(c: Context) { userModel(c).delete(); modelVersion++; OrionSystemOverlay.rebuild() }
    fun toggle(c: Context) = setCharacter(c, !character.also { ensure(c) })
    fun setWidthLive(dp: Int) { widthDp = clampWidth(dp) }
    fun setPlaceLive(x: Float, y: Float) { fx = clampFraction(x); fy = clampFraction(y) }
    fun setFrame(c: Context, f: String) {
        ensure(c); frame = if (f in frames) f else "bust"
        prefs(c).edit().putString("frame", frame).apply()
        OrionCharacterBus.frame(frame)
        OrionSystemOverlay.relayout()
    }
    fun persist(c: Context) { prefs(c).edit().putInt("w", widthDp).putFloat("fx", fx).putFloat("fy", fy).apply() }
    fun reset(c: Context) { widthDp = 150; fx = 0.84f; fy = 0.74f; persist(c); setFrame(c, "full") }
    fun nextFrame(): String = frames[(frames.indexOf(frame) + 1) % frames.size]
}

/**
 * The line between Orion and the character. The app, his tools and his voice all talk to this; every character view
 * attached listens. State is replayed to a view that attaches late, so she always matches what he is doing now.
 */
internal object OrionCharacterBus {
    interface Sink { fun send(json: String) }

    val builtin = listOf("hair", "glance", "sway", "idle", "talk", "listen", "think", "work", "wait", "worry", "wave", "laugh", "celebrate", "dance", "dance2", "shy", "shrug", "nod", "shake", "bow", "surprised", "sad", "cheer",
        "openPalm", "present", "chop", "pointUp", "toChest", "flick", "count", "rockPalm", "reach", "circle", "fistPump", "tuckHair", "fidget", "yawn", "openBoth", "presentBoth", "bigBoth", "hugSelf", "stretch", "headTilt", "nodSmall", "nodDeep", "shakeSmall", "leanIn", "leanBack", "sigh", "shrugLight", "thinkAway", "smileGlance", "lookAround", "waveSmall")
    val moods = listOf("neutral", "happy", "joyful", "sad", "angry", "surprised", "relaxed", "calm", "focused", "shy")

    private val sinks = java.util.concurrent.CopyOnWriteArraySet<Sink>()
    @Volatile private var lastMode = "idle"
    @Volatile private var lastMood = "neutral"
    @Volatile private var lastFrame = ""
    @Volatile private var lastMouth = 0f
    @Volatile private var lastMouthAt = 0L
    @Volatile private var ctx: Context? = null

    fun modeName(m: OrbView.Mode): String = when (m) {
        OrbView.Mode.IDLE -> "idle"
        OrbView.Mode.LISTENING -> "listening"
        OrbView.Mode.THINKING -> "thinking"
        OrbView.Mode.SPEAKING -> "speaking"
        OrbView.Mode.ACTING -> "acting"
        OrbView.Mode.WAITING_APPROVAL -> "waiting"
        OrbView.Mode.ERROR -> "error"
    }

    /** Pure: null when the clip is acceptable, else why not. Keeps authored motions small and sane. */
    fun clipError(name: String, clip: JSONObject): String? {
        if (!Regex("[a-z][a-z0-9_]{1,23}").matches(name)) return "name must be 2 to 24 characters: lowercase letters, digits, underscore"
        if (name in builtin) return "'$name' is a built-in motion; pick another name"
        val d = clip.optDouble("duration", 0.0)
        if (d.isNaN() || d < 0.3 || d > 60.0) return "duration must be 0.3 to 60 seconds"
        val tracks = clip.optJSONObject("tracks")
        val hips = clip.optJSONArray("hips")
        val expr = clip.optJSONObject("expr")
        if (tracks == null && hips == null && expr == null) return "clip needs tracks, hips or expr"
        if ((tracks?.length() ?: 0) > 30) return "at most 30 bones"
        tracks?.keys()?.forEach { k ->
            val a = tracks.optJSONArray(k) ?: return "track $k must be an array of [time,x,y,z]"
            if (a.length() > 64) return "track $k has too many keys (64 max)"
            for (i in 0 until a.length()) { val key = a.optJSONArray(i); if (key == null || key.length() != 4) return "track $k key $i must be [time,x,y,z]" }
        }
        return null
    }

    fun attach(s: Sink, c: Context? = null) {
        if (c != null) ctx = c.applicationContext
        sinks.add(s)
        runCatching {
            val i = ctx?.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
            if (i != null) {
                val level = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) * 100 / i.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                val charging = i.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0
                if (level in 0..15 && !charging) handler.postDelayed({ signal("battery_low") }, 4000)
                else if (charging) handler.postDelayed({ signal("charging") }, 4000)
            }
        }
        s.send(JSONObject().put("a", "mood").put("v", lastMood).toString())
        s.send(JSONObject().put("a", "state").put("mode", lastMode).toString())
        if (OrionAppearance.frame.isNotEmpty()) s.send(JSONObject().put("a", "frame").put("v", OrionAppearance.frame).toString())
        runCatching {
            val saved = JSONObject(ctx?.getSharedPreferences("orion_character", Context.MODE_PRIVATE)?.getString("clips", "{}") ?: "{}")
            saved.keys().forEach { k -> s.send(JSONObject().put("a", "define").put("name", k).put("clip", saved.getJSONObject(k)).toString()) }
        }
    }
    fun detach(s: Sink) { sinks.remove(s) }
    val attached: Boolean get() = sinks.isNotEmpty()

    private fun emit(o: JSONObject) { val j = o.toString(); sinks.forEach { runCatching { it.send(j) } } }

    fun moodNow(): String = lastMood
    fun modeNow(): String = lastMode

    fun state(mode: OrbView.Mode) {
        val n = modeName(mode)
        if (n == lastMode) return
        lastMode = n; emit(JSONObject().put("a", "state").put("mode", n))
        when (n) {
            "listening" -> note("Listening\u2026", 0)
            "thinking" -> note("Thinking it through\u2026", 0)
            "acting" -> note("Working on it\u2026", 0)
            "waiting" -> note("Waiting for your OK", 0)
            "error" -> note("Paused: a step failed", 0)
            "speaking" -> note("Speaking", 0)
            else -> note("", 0)
        }
    }

    // ---- a live caption of what Orion is doing, shown under her
    @Volatile var caption: String = ""
    private val captionSinks = java.util.concurrent.CopyOnWriteArraySet<(String) -> Unit>()
    private var captionGen = 0
    fun onCaption(f: (String) -> Unit): () -> Unit { captionSinks.add(f); f(caption); return { captionSinks.remove(f) } }
    /** [ttlMs] 0 keeps the line until the next one. */
    fun note(text: String, ttlMs: Long = 4000) {
        runCatching { handler.post {
            caption = text; val g = ++captionGen
            captionSinks.forEach { runCatching { it(text) } }
            if (ttlMs > 0 && text.isNotEmpty()) handler.postDelayed({ if (g == captionGen) { caption = if (lastMode == "idle") "" else caption; if (lastMode == "idle") captionSinks.forEach { runCatching { it("") } } } }, ttlMs)
        } }
    }
    fun mood(m: String, ttlMs: Int = 0) { val v = if (m in moods) m else "neutral"; lastMood = v; emit(JSONObject().put("a", "mood").put("v", v).apply { if (ttlMs > 0) put("ttl", ttlMs) }) }
    fun scene(on: Boolean) { emit(JSONObject().put("a", "scene").put("v", if (on) "room" else "none")) }
    fun frame(v: String) { lastFrame = v; emit(JSONObject().put("a", "frame").put("v", v)) }
    fun mouth(level: Float, now: Long = System.currentTimeMillis()) {
        val l = level.coerceIn(0f, 1f)
        val closing = l == 0f && lastMouth != 0f
        if (!closing && (abs(l - lastMouth) < 0.04f || now - lastMouthAt < 45L)) return
        lastMouth = l; lastMouthAt = now
        emit(JSONObject().put("a", "mouth").put("v", l.toDouble()))
    }
    /** The words she is saying: her hands and head follow the sentences (a question tilts the head, "I" goes to the chest, "no" chops). */
    fun said(text: String) {
        if (!OrionAppearance.alive || sinks.isEmpty() || text.isBlank()) return
        val t = text.take(900)
        emit(JSONObject().put("a", "say").put("text", t).put("ms", (t.length * 66).coerceAtMost(60_000)))
    }
    @Volatile private var lastSignalAt = HashMap<String, Long>()
    /** Something happened around her (typing, a picture, another app, the battery): she notices it. */
    fun signal(kind: String, detail: String = "") {
        if (!OrionAppearance.alive || sinks.isEmpty()) return
        val now = System.currentTimeMillis()
        val gap = if (kind == "typing") 700L else 4000L
        synchronized(lastSignalAt) { if (now - (lastSignalAt[kind] ?: 0L) < gap) return; lastSignalAt[kind] = now }
        emit(JSONObject().put("a", "signal").put("kind", kind).put("detail", detail.take(60)))
    }
    fun gesture(name: String, side: String = "", k: Double = 1.0) { emit(JSONObject().put("a", "gesture").put("name", name).apply { if (side.isNotEmpty()) put("side", side); put("k", k) }) }
    fun speak(text: String, ms: Int = 0) { emit(JSONObject().put("a", "speak").put("text", text.take(400)).put("ms", ms)) }
    /** Plays a .vrma mocap clip from filesDir/orion_character/anim/<name>.vrma over her body. */
    fun vrma(name: String, loop: Boolean = false, speed: Double = 1.0) { emit(JSONObject().put("a", "vrma").put("url", "https://orion.local/anim/" + name.filter { it.isLetterOrDigit() || it in "-_" } + ".vrma").put("loop", loop).put("speed", speed)) }
    /** Tints clothing: top, bottom, shoes, hair as #rrggbb; reset restores the originals. */
    fun outfit(top: String = "", bottom: String = "", shoes: String = "", hair: String = "", reset: Boolean = false) {
        val ok = Regex("#[0-9a-fA-F]{6}")
        emit(JSONObject().put("a", "outfit").apply {
            if (reset) put("reset", 1)
            if (ok.matches(top)) put("top", top); if (ok.matches(bottom)) put("bottom", bottom)
            if (ok.matches(shoes)) put("shoes", shoes); if (ok.matches(hair)) put("hair", hair)
        })
    }
    fun play(name: String, seconds: Float = 0f) { emit(JSONObject().put("a", "play").put("v", name).apply { if (seconds > 0f) put("seconds", seconds.toDouble()) }) }
    @Volatile private var perfGen = 0
    fun stop() { perfGen++; emit(JSONObject().put("a", "stop")) }
    fun look(x: Float, y: Float) { emit(JSONObject().put("a", "look").put("x", x.toDouble()).put("y", y.toDouble())) }
    fun point(x: Float, y: Float, ms: Int = 3500) { emit(JSONObject().put("a", "point").put("x", x.toDouble()).put("y", y.toDouble()).put("ms", ms)) }

    /** She points at a spot on the screen, measured in pixels from the top-left. */
    fun pointAtPx(c: Context, xPx: Float, yPx: Float, ms: Int = 2500) {
        if (!OrionAppearance.alive || sinks.isEmpty()) return
        val m = c.resources.displayMetrics
        val (dx, dy) = OrionAppearance.direction(xPx - OrionAppearance.fx * m.widthPixels, yPx - OrionAppearance.fy * m.heightPixels)
        point(dx, dy, ms)
    }

    /** She reacts to words: mood and a motion judged from the text, fading back to calm. Orion's own `character` choices override. */
    fun feel(text: String) {
        if (!OrionAppearance.alive || sinks.isEmpty()) return
        val key = text.hashCode(); val now = System.currentTimeMillis()
        if (key == lastFeelKey && now - lastFeelAt < 6000L) return // spoken and shown at once: react once
        lastFeelKey = key; lastFeelAt = now
        OrionAppearance.appCtx?.let { c -> runCatching { OrionCharacterDirector.maybeDirect(c, text) } }
        // No clip is played: the words go to her inner state and her body follows the feeling continuously.
        emit(JSONObject().put("a", "affect").put("role", "say").put("text", text.take(600)))
        val f = OrionCharacterMind.read(text)
        if (f.motion != null) { emit(JSONObject().put("a", "mood").put("v", f.mood).put("ttl", 14_000)); lastMood = f.mood }
    }

    private val handler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    @Volatile private var lastHeardAt = 0L
    @Volatile private var lastFeelKey = 0
    @Volatile private var lastFeelAt = 0L
    @Volatile private var lastHeardKey = 0
    @Volatile private var lastHeardTextAt = 0L
    @Volatile private var lastActAt = 0L
    @Volatile private var lastFailAt = 0L

    /** Orion starts a tool: she glances at what he looks at, and shows the kind of work (typing for code, thinking for research). */
    fun activity(tool: String) {
        if (!OrionAppearance.alive || sinks.isEmpty()) return
        seeing(tool)
        note("Using " + tool.replace('_', ' ').take(28), 6000)
        val t = tool.lowercase(); val now = System.currentTimeMillis()
        if (now - lastActAt < 4000L) return
        val clip = when {
            Regex("shell|exec|python|code|dev_|write|edit|build|git|apk|install").containsMatchIn(t) -> "work"
            Regex("search|research|fetch|web|browse|read|recall|memory").containsMatchIn(t) -> "think"
            else -> null
        } ?: return
        lastActAt = now
        play(clip, 4f)
    }

    /** A tool came back failed: a short worried beat, at most every ten seconds. */
    fun toolDone(failed: Boolean) {
        if (!failed || !OrionAppearance.alive || sinks.isEmpty()) return
        val now = System.currentTimeMillis()
        if (now - lastFailAt < 10_000L) return
        lastFailAt = now
        note("That step failed, trying another way", 4000)
        play("worry", 2.5f)
    }

    /** While the person is talking she leans in and listens; partial words only keep that pose alive. */
    fun hearing() {
        if (!OrionAppearance.alive || sinks.isEmpty()) return
        val now = System.currentTimeMillis()
        if (now - lastHeardAt < 2500L) return
        lastHeardAt = now
        play("listen", 3f)
    }

    /** What the person said: she reacts to their words the way a person listening would (a nod, then the feeling). */
    fun heard(text: String) {
        if (!OrionAppearance.alive || sinks.isEmpty() || text.isBlank()) return
        val key = text.hashCode(); val now = System.currentTimeMillis()
        if (key == lastHeardKey && now - lastHeardTextAt < 6000L) return // spoken and typed into the chat: react once
        lastHeardKey = key; lastHeardTextAt = now
        val f = OrionCharacterMind.read(text)
        handler.post {
            emit(JSONObject().put("a", "affect").put("role", "hear").put("text", text.take(300)))
            if (f.motion != null) { emit(JSONObject().put("a", "mood").put("v", f.mood).put("ttl", 8_000)); lastMood = f.mood }
        }
    }

    /** What Orion is doing with his eyes: she glances at the screen when he looks at it, or toward the person for the camera. */
    fun seeing(tool: String) {
        if (!OrionAppearance.alive || sinks.isEmpty()) return
        val t = tool.lowercase()
        when {
            t.contains("camera") || t.contains("photo") || t.contains("selfie") -> { look(0f, 0.1f); mood("surprised", 2500) }
            t.contains("screenshot") || t.contains("screen_read") || t.contains("read_screen") || t.contains("ocr") || t.contains("vision") || t.contains("look") -> { look(0f, -0.3f); mood("focused", 4000) }
        }
    }

    /** A choreography: [{play, seconds, mood, point:{x,y}, look:{x,y}, frame, say, sketch:[...], after:seconds}] run in order. */
    fun perform(c: Context, steps: JSONArray): String {
        if (steps.length() == 0 || steps.length() > 40) return "error: steps must hold 1 to 40 entries"
        var at = 0L
        val gen = ++perfGen
        for (i in 0 until steps.length()) {
            val s = steps.optJSONObject(i) ?: return "error: step $i is not an object"
            val delay = at
            handler.postDelayed({
                if (gen != perfGen || sinks.isEmpty()) return@postDelayed
                s.optString("mood").takeIf { it.isNotEmpty() }?.let { mood(it) }
                s.optString("frame").takeIf { it.isNotEmpty() }?.let { OrionAppearance.setFrame(c, it) }
                s.optJSONObject("look")?.let { look(it.optDouble("x").toFloat(), it.optDouble("y").toFloat()) }
                s.optJSONObject("point")?.let { p ->
                    val m = c.resources.displayMetrics
                    pointAtPx(c, p.optDouble("x", 0.5).toFloat() * m.widthPixels, p.optDouble("y", 0.5).toFloat() * m.heightPixels, 3000)
                }
                s.optString("say").takeIf { it.isNotEmpty() }?.let { speak(it) }
                s.optJSONArray("sketch")?.let { OrionSketch.draw(it, 8000L) }
                s.optString("play").takeIf { it.isNotEmpty() && (it in builtin || it in customNames(c)) }?.let { play(it, s.optDouble("seconds", 0.0).toFloat()) }
            }, delay)
            at += (s.optDouble("after", s.optDouble("seconds", 1.5)) * 1000).toLong().coerceIn(100L, 30_000L)
            if (at > 120_000L) return "error: choreography is longer than 120 seconds"
        }
        return "performing ${steps.length()} steps over ${at / 1000} seconds"
    }

    fun react(kind: String) {
        when (kind) {
            "success" -> { play("celebrate", 2.6f); mood("happy") }
            "fail" -> { play("surprised", 1.6f); mood("sad") }
            "greet" -> play("wave", 2.6f)
            "nod" -> play("nod", 1.4f)
            "tap" -> play(listOf("wave", "shy", "nod", "cheer").random(), 2.2f)
            else -> {}
        }
    }

    fun define(c: Context, name: String, clip: JSONObject): String {
        clipError(name, clip)?.let { return "error: $it" }
        val p = c.applicationContext.getSharedPreferences("orion_character", Context.MODE_PRIVATE)
        val all = runCatching { JSONObject(p.getString("clips", "{}") ?: "{}") }.getOrDefault(JSONObject())
        if (!all.has(name) && all.length() >= 24) return "error: 24 authored motions already; remove one first"
        all.put(name, clip)
        p.edit().putString("clips", all.toString()).apply()
        emit(JSONObject().put("a", "define").put("name", name).put("clip", clip))
        return "motion '$name' saved (${clip.optDouble("duration")}s). Play it with character play $name."
    }

    fun customNames(c: Context): List<String> =
        runCatching { JSONObject(c.applicationContext.getSharedPreferences("orion_character", Context.MODE_PRIVATE).getString("clips", "{}") ?: "{}").keys().asSequence().toList() }.getOrDefault(emptyList())

    /** The `character` tool. */
    fun tool(c: Context, a: JSONObject): String {
        OrionAppearance.ensure(c)
        fun need(): String? = if (!OrionAppearance.alive) "note: the character is hidden; use action show first so it can be seen" else null
        return when (a.optString("action", "list").lowercase()) {
            "show" -> { OrionAppearance.setCharacter(c, true); "character shown" }
            "hide" -> { OrionAppearance.setCharacter(c, false); "character hidden; the orb is back" }
            "mood" -> { mood(a.optString("value", a.optString("mood"))); "mood ${a.optString("value", a.optString("mood"))}" + (need()?.let { "; $it" } ?: "") }
            "play" -> {
                val n = a.optString("name", a.optString("value"))
                if (n !in builtin && n !in customNames(c)) "error: unknown motion '$n'. Motions: ${(builtin + customNames(c)).joinToString()}"
                else { play(n, a.optDouble("seconds", 0.0).toFloat()); "playing $n" + (need()?.let { "; $it" } ?: "") }
            }
            "clip" -> {
                // A real motion-capture move (wave, laugh, shrug, nod, think, talk, listen, idle). She plays it once and goes back to her own motion.
                val n = a.optString("name", a.optString("value")).lowercase().trim()
                if (n.isBlank()) "clip needs {name}: wave, laugh, shrug, nod, think, talk, listen or idle" else { emit(JSONObject().put("a", "clip").put("name", n).put("speed", a.optDouble("speed", 1.0))); "playing the $n capture" }
            }
            "intent" -> {
                // Orion sets how she feels right now (valence -1..1, arousal/engagement/curiosity 0..1); her body follows continuously, nothing is played.
                val o = JSONObject().put("a", "intent")
                for ((from, to) in listOf("v" to "v", "a" to "ar", "e" to "e", "q" to "q")) if (a.has(from)) o.put(to, a.optDouble(from).coerceIn(-1.0, 1.0))
                if (a.optBoolean("surprise", false)) o.put("surprise", 1)
                emit(o); "her state set; her body follows it"
            }
            "gesture" -> {
                val n = a.optString("name", a.optString("value"))
                if (n !in builtin && n !in customNames(c)) "error: unknown gesture '$n'. Gestures: ${builtin.filter { it.first().isLowerCase() && it !in setOf("idle", "talk", "listen", "work", "wait") }.joinToString()}"
                else { gesture(n, a.optString("side").uppercase().take(1), a.optDouble("intensity", 1.0).coerceIn(0.3, 1.4)); "gesturing $n" }
            }
            "vrma" -> {
                val dir = java.io.File(c.applicationContext.filesDir, "orion_character/anim")
                val have = dir.listFiles { f -> f.extension.equals("vrma", true) }?.map { it.nameWithoutExtension }.orEmpty().sorted()
                val n = a.optString("name", a.optString("value"))
                if (n.isBlank() || n !in have) "vrma clips available: ${if (have.isEmpty()) "none yet; save .vrma files into ${dir.absolutePath} (download or write them there) then call again" else have.joinToString()}"
                else { vrma(n, a.optBoolean("loop", false), a.optDouble("speed", 1.0)); "playing clip $n" }
            }
            "outfit" -> {
                outfit(a.optString("top"), a.optString("bottom"), a.optString("shoes"), a.optString("hair"), a.optBoolean("reset", false))
                "outfit changed (top, bottom, shoes, hair as #rrggbb; reset:true restores)"
            }
            "say" -> { said(a.optString("text", a.optString("value"))); "her body follows those words" }
            "stop" -> { stop(); "stopped" }
            "react" -> { react(a.optString("value", "tap")); "reacted" }
            "look" -> { look(a.optDouble("x", 0.0).toFloat(), a.optDouble("y", 0.0).toFloat()); "looking" }
            "point" -> {
                val m = c.resources.displayMetrics
                pointAtPx(c, a.optDouble("x", 0.5).toFloat().coerceIn(0f, 1f) * m.widthPixels, a.optDouble("y", 0.5).toFloat().coerceIn(0f, 1f) * m.heightPixels, a.optInt("ms", 3500))
                "pointing at (${a.optDouble("x", 0.5)}, ${a.optDouble("y", 0.5)}) of the screen" + (need()?.let { "; $it" } ?: "")
            }
            "frame" -> { OrionAppearance.setFrame(c, a.optString("value", OrionAppearance.frame)); "framing ${OrionAppearance.frame}" }
            "size" -> { OrionAppearance.setWidthLive(a.optInt("value", 150)); OrionAppearance.persist(c); OrionSystemOverlay.relayout(); "width ${OrionAppearance.widthDp} dp (the screen width is the largest she can be)" }
            "move" -> { OrionAppearance.setPlaceLive(a.optDouble("x", 0.84).toFloat(), a.optDouble("y", 0.74).toFloat()); OrionAppearance.persist(c); OrionSystemOverlay.relayout(); "moved to (${OrionAppearance.fx}, ${OrionAppearance.fy}) of the screen" }
            "reset" -> { OrionAppearance.reset(c); "size and place reset" }
            "float" -> { val on = a.optString("value", "on").lowercase() !in setOf("off", "false", "no", "0"); OrionAppearance.setFloating(c, on); if (on) "she floats over other apps while Orion's own screens are closed (needs the accessibility service on)" else "she stays inside Orion's screens" }
            "model" -> if (a.optString("value") == "default") { OrionAppearance.useDefaultModel(c); "back to the default model" } else "the person picks their own .vrm from the chat menu (Use my own model); value=default returns to the bundled one. Now: ${if (OrionAppearance.hasOwnModel(c)) "their own model" else "default model"}"
            "hear" -> { heard(a.optString("text", a.optString("value"))); "she listened and reacted" }
            "feel" -> { feel(a.optString("text", a.optString("value"))); "she read the words and reacted" }
            "perform" -> perform(c, a.optJSONArray("steps") ?: JSONArray())
            "sketch" -> {
                if (a.optBoolean("clear", false) || a.optString("value") == "clear") { OrionSketch.clear(); "sketch cleared" }
                else {
                    val err = OrionSketch.draw(a.optJSONArray("items") ?: JSONArray(), a.optLong("hold_ms", 9000L))
                    if (err != null) "error: $err" else {
                        OrionSketch.firstPoint()?.let { (x, y) -> val m = c.resources.displayMetrics; pointAtPx(c, x * m.widthPixels, y * m.heightPixels, 3500) }
                        mood("focused"); "drawing ${OrionSketch.current.strokes.size} strokes and ${OrionSketch.current.labels.size} labels on the screen (the Orion app; coordinates are 0..1 of the screen)"
                    }
                }
            }
            "animate" -> {
                val clip = a.optJSONObject("clip") ?: return "error: clip is required: {duration, loop, tracks:{bone:[[t,x,y,z]]}, hips:[[t,y]], expr:{name:[[t,v]]}} with angles in degrees added to her relaxed pose"
                define(c, a.optString("name"), clip)
            }
            "list" -> "character ${if (OrionAppearance.character) "shown" else "hidden"}; frame ${OrionAppearance.frame}; width ${OrionAppearance.widthDp} dp at (${"%.2f".format(OrionAppearance.fx)}, ${"%.2f".format(OrionAppearance.fy)}). " +
                "Motions: ${builtin.joinToString()}; authored: ${customNames(c).joinToString().ifBlank { "none" }}. Moods: ${moods.joinToString()}. Frames: ${OrionAppearance.frames.joinToString()}. " +
                "Bones for animate: hips spine chest upperChest neck head leftShoulder rightShoulder leftUpperArm rightUpperArm leftLowerArm rightLowerArm leftHand rightHand leftUpperLeg rightUpperLeg leftLowerLeg rightLowerLeg leftFoot rightFoot; arms hang at -68/+68 on z; expressions: happy sad angry surprised relaxed."
            else -> "error: action must be show, hide, mood, play, gesture, say, stop, react, feel, hear, perform, sketch, look, point, frame, size, move, reset, float, model, animate or list"
        }
    }
}

/** The character as a view: a bundled local page (three.js + three-vrm) that never touches the network. */
@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
internal class OrionCharacterView(context: Context) : WebView(context), OrionCharacterBus.Sink {
    private var ready = false
    private val queued = ArrayList<String>()
    private var released = false

    init {
        setBackgroundColor(AColor.TRANSPARENT)
        with(settings) {
            javaScriptEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            domStorageEnabled = false
            mediaPlaybackRequiresUserGesture = true
        }
        isHorizontalScrollBarEnabled = false
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        isLongClickable = false
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? = serve(request?.url?.host, request?.url?.path)
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true
        }
        addJavascriptInterface(Host(), "OrionHost")
        loadUrl("https://$HOST/index.html")
        OrionCharacterBus.attach(this, context)
    }

    inner class Host {
        @JavascriptInterface fun onReady(info: String?) { post { ready = true; queued.forEach { run(it) }; queued.clear() } }
        @JavascriptInterface fun onTap() {}
        @JavascriptInterface fun onError(message: String?) { android.util.Log.w("OrionCharacter", message.orEmpty().take(300)) }
        @JavascriptInterface fun onClip(names: String?) {}
    }

    private fun serve(host: String?, path: String?): WebResourceResponse {
        if (host != HOST) return WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), java.io.ByteArrayInputStream(ByteArray(0)))
        val headers = mapOf("Access-Control-Allow-Origin" to "*", "Cache-Control" to "no-store")
        return try {
            when (path) {
                "/", "/index.html" -> WebResourceResponse("text/html", "utf-8", 200, "OK", headers, context.assets.open("orion_character/index.html"))
                "/character.js" -> WebResourceResponse("application/javascript", "utf-8", 200, "OK", headers, context.assets.open("orion_character/character.js"))
                "/model.vrm" -> {
                    val own = java.io.File(context.filesDir, "orion_character/user.vrm")
                    val stream = if (own.isFile && own.length() > 1024) own.inputStream() else context.assets.open("orion_character/model.vrm")
                    WebResourceResponse("model/gltf-binary", null, 200, "OK", headers, stream)
                }
                else -> {
                    val m = Regex("^/anim/([A-Za-z0-9_-]+)\\.vrma$").find(path.orEmpty())
                    val f = m?.let { java.io.File(context.filesDir, "orion_character/anim/" + it.groupValues[1] + ".vrma") }
                    if (f != null && f.isFile) WebResourceResponse("model/gltf-binary", null, 200, "OK", headers, f.inputStream())
                    else WebResourceResponse("text/plain", "utf-8", 404, "Not found", headers, java.io.ByteArrayInputStream(ByteArray(0)))
                }
            }
        } catch (e: Exception) {
            WebResourceResponse("text/plain", "utf-8", 500, "Error", headers, java.io.ByteArrayInputStream(ByteArray(0)))
        }
    }

    private fun run(json: String) { evaluateJavascript("window.OrionChar&&OrionChar.cmd($json)", null) }

    override fun send(json: String) {
        post {
            if (released) return@post
            if (ready) run(json) else if (queued.size < 60) queued.add(json)
        }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (released) return
        if (visibility == View.VISIBLE) { onResume(); if (ready) run("""{"a":"resume"}""") } else { if (ready) run("""{"a":"pause"}"""); onPause() }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        if (!released && parent == null) release()
    }

    fun release() {
        if (released) return
        released = true
        OrionCharacterBus.detach(this)
        runCatching { removeJavascriptInterface("OrionHost") }
        runCatching { stopLoading(); loadUrl("about:blank"); (parent as? ViewGroup)?.removeView(this); destroy() }
    }

    companion object { const val HOST = "orion.local" }
}

/** The floating character inside a Compose screen: drag to move, pinch to resize, tap to greet, long-press for controls. */
@Composable
internal fun OrionCharacterOverlay(mode: OrbView.Mode, speech: Float) {
    val ctx = LocalContext.current
    remember { OrionAppearance.ensure(ctx); 0 }
    if (!OrionAppearance.character) return
    LaunchedEffect(mode) { OrionCharacterBus.state(mode) }
    LaunchedEffect(speech) { OrionCharacterBus.mouth(speech) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val screenW = constraints.maxWidth.toFloat()
        val screenH = constraints.maxHeight.toFloat()
        val stage = OrionAppearance.stage
        val w = if (stage) minOf(screenW * 0.96f, screenH * 0.66f / OrionAppearance.aspect()) else OrionAppearance.widthPx(OrionAppearance.widthDp, density.density, screenW.toInt()).toFloat()
        val h = w * OrionAppearance.aspect()
        var controls by remember { mutableStateOf(false) }
        val cx = if (stage) screenW / 2f else (OrionAppearance.fx * screenW).coerceIn(w * 0.35f, screenW - w * 0.35f)
        val cy = if (stage) screenH * 0.5f else (OrionAppearance.fy * screenH).coerceIn(h * 0.35f, screenH - h * 0.35f)
        LaunchedEffect(OrionAppearance.fx, OrionAppearance.fy, OrionAppearance.widthDp) { delay(500); if (!OrionAppearance.stage) OrionAppearance.persist(ctx) }
        LaunchedEffect(controls) { if (controls) { delay(4500); controls = false } }
        Box(
            Modifier.offset { IntOffset((cx - w / 2f).roundToInt(), (cy - h / 2f).roundToInt()) }
                .size(with(density) { w.toDp() }, with(density) { h.toDp() })
        ) {
            val holder = remember { arrayOfNulls<OrionCharacterView>(1) }
            androidx.compose.runtime.key(OrionAppearance.modelVersion) {
                AndroidView(
                    factory = { c -> OrionCharacterView(c).also { holder[0]?.release(); holder[0] = it } },
                    modifier = Modifier.fillMaxSize()
                )
            }
            DisposableEffect(Unit) { onDispose { holder[0]?.release(); holder[0] = null } }
            var caption by remember { mutableStateOf("") }
            DisposableEffect(Unit) { val off = OrionCharacterBus.onCaption { caption = it }; onDispose { off() } }
            if (caption.isNotEmpty()) {
                androidx.compose.material3.Text(
                    caption, color = Color(0xFFE6E8F2), fontSize = 11.sp, maxLines = 1,
                    modifier = Modifier.align(Alignment.BottomCenter).clip(RoundedCornerShape(12.dp)).background(Color(0xB3101118)).padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            Box(
                Modifier.fillMaxSize()
                    .semantics { contentDescription = "Orion character. Drag to move, pinch to resize, double tap to change framing, long press for controls." }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { OrionCharacterBus.react("tap") },
                            onDoubleTap = { OrionAppearance.setFrame(ctx, OrionAppearance.nextFrame()) },
                            onLongPress = { controls = !controls }
                        )
                    }
                    .pointerInput(screenW, screenH, stage) {
                        if (!stage) detectTransformGestures { _, pan, zoom, _ ->
                            val nx = (OrionAppearance.fx * screenW + pan.x) / screenW
                            val ny = (OrionAppearance.fy * screenH + pan.y) / screenH
                            OrionAppearance.setPlaceLive(nx, ny)
                            if (abs(zoom - 1f) > 0.002f) OrionAppearance.setWidthLive((OrionAppearance.widthDp * zoom).roundToInt())
                        }
                    }
            )
            if (controls) {
                Row(
                    Modifier.align(Alignment.TopCenter).clip(RoundedCornerShape(22.dp)).background(Color(0xE6101118)).padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CharacterControl(Icons.Rounded.Remove, "Smaller") { OrionAppearance.setWidthLive(OrionAppearance.widthDp - 24) }
                    CharacterControl(Icons.Rounded.Add, "Bigger") { OrionAppearance.setWidthLive(OrionAppearance.widthDp + 24) }
                    CharacterControl(Icons.Rounded.CenterFocusStrong, "Change framing") { OrionAppearance.setFrame(ctx, OrionAppearance.nextFrame()) }
                    CharacterControl(Icons.Rounded.MusicNote, "Dance") { OrionCharacterBus.play(listOf("dance", "dance2").random(), 8f) }
                    CharacterControl(Icons.Rounded.Close, "Show the orb instead") { OrionAppearance.setCharacter(ctx, false) }
                }
            }
        }
    }
}

@Composable
private fun CharacterControl(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = Color(0xFFE6E8F2), modifier = Modifier.size(18.dp)) }
}

/** The same floating character for the classic (non-Compose) screens such as the live call. Drag and pinch work too. */
internal object OrionCharacterDock {
    private const val TAG = "orion-character-dock"

    /** [big] is the live call: she fills the middle of the screen instead of sitting in a corner, and her saved place is left alone. */
    @SuppressLint("ClickableViewAccessibility")
    fun attach(a: Activity, big: Boolean = false) {
        OrionAppearance.ensure(a)
        if (!OrionAppearance.character && !big) return
        val root = a.findViewById<ViewGroup>(android.R.id.content) ?: return
        if (root.findViewWithTag<View>(TAG) != null) return
        val density = a.resources.displayMetrics.density
        val screenW = a.resources.displayMetrics.widthPixels.toFloat()
        val screenH = a.resources.displayMetrics.heightPixels.toFloat()
        val asp = if (big) screenH / screenW else OrionAppearance.aspect()
        // On the call her room fills the whole screen; the camera frames her inside it.
        var wPx = if (big) screenW else OrionAppearance.widthPx(OrionAppearance.widthDp, density, screenW.toInt()).toFloat()
        var cx = if (big) screenW * 0.5f else OrionAppearance.fx * screenW
        var cy = if (big) screenH * 0.5f else OrionAppearance.fy * screenH
        val view = OrionCharacterView(a)
        view.tag = TAG
        // On the call she sits under the controls (index 1, above only her stage backdrop) so every button stays tappable.
        val activityRoot = if (big) root.getChildAt(0) else null
        if (big) root.addView(view, 0, FrameLayout.LayoutParams(wPx.roundToInt(), (wPx * asp).roundToInt(), Gravity.TOP or Gravity.START))
        else root.addView(view, FrameLayout.LayoutParams(wPx.roundToInt(), (wPx * asp).roundToInt(), Gravity.TOP or Gravity.START))
        if (big) {
            OrionAppearance.inCall = true
            // Her room sits behind everything else on the call screen.
            activityRoot?.setBackgroundColor(android.graphics.Color.TRANSPARENT)
            root.addView(OrionLiveStageView(a), 0, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            OrionCharacterBus.frame("full"); OrionCharacterBus.scene(true)
            view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}
                override fun onViewDetachedFromWindow(v: View) { OrionAppearance.inCall = false; OrionCharacterBus.scene(false); OrionCharacterBus.frame(OrionAppearance.frame) }
            })
        }
        fun place() {
            val h = wPx * asp
            view.layoutParams = (view.layoutParams as FrameLayout.LayoutParams).also { it.width = wPx.roundToInt(); it.height = h.roundToInt() }
            view.translationX = cx - wPx / 2f; view.translationY = cy - h / 2f
        }
        place()
        var lastX = 0f
        var lastY = 0f
        var moved = 0f
        val scale = ScaleGestureDetector(a, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                wPx = (wPx * d.scaleFactor).coerceIn(OrionAppearance.clampWidth(0) * density, screenW)
                if (!big) OrionAppearance.setWidthLive((wPx / density).roundToInt())
                place()
                return true
            }
        })
        if (big) return
        view.setOnTouchListener { _, e ->
            scale.onTouchEvent(e)
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { lastX = e.rawX; lastY = e.rawY; moved = 0f }
                MotionEvent.ACTION_MOVE -> if (e.pointerCount == 1 && !scale.isInProgress) {
                    moved += abs(e.rawX - lastX) + abs(e.rawY - lastY)
                    cx = (cx + e.rawX - lastX).coerceIn(0f, screenW); cy = (cy + e.rawY - lastY).coerceIn(0f, screenH)
                    if (!big) OrionAppearance.setPlaceLive(cx / screenW, cy / screenH)
                    lastX = e.rawX; lastY = e.rawY
                    place()
                }
                MotionEvent.ACTION_UP -> { if (!big) OrionAppearance.persist(a); if (moved < 16f * density) OrionCharacterBus.react("tap") }
            }
            true
        }
    }
}

/** The pen: Orion\'s sketch drawn live over the chat, stroke by stroke, then fading away. Touches pass through it. */
@Composable
internal fun OrionSketchOverlay() {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    val r = OrionSketch.current
    LaunchedEffect(r.startedAt) {
        while (r.startedAt > 0 && OrionSketch.active(System.currentTimeMillis())) { now = System.currentTimeMillis(); delay(33) }
        now = System.currentTimeMillis()
    }
    if (r.startedAt == 0L || !OrionSketch.active(now)) return
    val a = OrionSketch.alpha(r, now)
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        r.strokes.forEachIndexed { i, s ->
            val k = OrionSketch.reveal(r, i, now)
            if (k <= 0f || s.points.size < 2) return@forEachIndexed
            val count = (1 + ((s.points.size - 1) * k)).toInt().coerceIn(2, s.points.size)
            val path = androidx.compose.ui.graphics.Path()
            s.points.take(count).forEachIndexed { j, p -> val x = p.first * size.width; val y = p.second * size.height; if (j == 0) path.moveTo(x, y) else path.lineTo(x, y) }
            drawPath(path, Color(s.color).copy(alpha = a), style = androidx.compose.ui.graphics.drawscope.Stroke(width = s.widthDp.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth; val h = constraints.maxHeight
        r.labels.forEach { l ->
            androidx.compose.material3.Text(
                l.text, color = Color(l.color).copy(alpha = a), fontSize = 15.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                modifier = Modifier.offset { IntOffset((l.x * w).roundToInt(), (l.y * h).roundToInt()) }
                    .background(Color(0xCC0B0C12).copy(alpha = 0.8f * a), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

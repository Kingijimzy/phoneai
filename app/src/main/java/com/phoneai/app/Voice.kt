package com.phoneai.app

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioFocusRequest
import android.media.AudioTrack
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.getOfflineTtsConfig
import android.os.Bundle
import android.os.Build
import android.os.Handler
import android.os.SystemClock
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.Executors

/** Android speech recognition with optional sentence-streamed on-device neural TTS and Android TTS fallback. */
class Voice(private val ctx: Context) {
    companion object {
        @Volatile private var lastKokoroPerformance = "Kokoro synthesis: not measured in this app session (select the installed English Kokoro voice and speak a response)."
        @Volatile private var lastKokoroPerformanceAtMs: Long? = null

        /** Latest real generation result; remains explicitly unmeasured until Kokoro has actually synthesized audio. */
        fun kokoroPerformanceSummary(): String {
            val value = lastKokoroPerformance
            val at = lastKokoroPerformanceAtMs ?: return value
            val ageSeconds = ((SystemClock.elapsedRealtime() - at).coerceAtLeast(0L)) / 1000L
            return "$value Last sample: $ageSeconds second(s) ago."
        }

        /** Backward-compatible name retained for existing diagnostics integrations. */
        fun piperPerformanceSummary(): String = kokoroPerformanceSummary()

        private fun setKokoroPerformance(value: String) {
            lastKokoroPerformance = value
            lastKokoroPerformanceAtMs = SystemClock.elapsedRealtime()
        }

        /**
         * Whether a neural speak job should wait for its own audio to finish playing before it reports done and
         * frees the shared worker. A streamed reply reaches the voice one sentence per speak() call, and the single
         * worker thread only starts synthesising the next call after the current one returns. Draining playback
         * first therefore left a synthesis-length silence between every sentence: it read a line, stopped, read the
         * next line. When more speech is already queued behind this job (and nothing is waiting on its completion
         * callback) it hands over straight away, so the next sentence is synthesised while this one is still playing
         * out of the audio buffer. [pendingChunks] still counts this job's own last chunk.
         */
        internal fun shouldDrainPlaybackBeforeFinishing(pendingChunks: Int, hasCompletion: Boolean): Boolean =
            hasCompletion || pendingChunks <= 1

        /** Returns audio samples not already delivered through Sherpa's streaming callback. */
        internal fun pcmNotDeliveredByCallback(samples: FloatArray, callbackFrames: Int): FloatArray {
            val delivered = callbackFrames.coerceIn(0, samples.size)
            return if (delivered == samples.size) FloatArray(0) else samples.copyOfRange(delivered, samples.size)
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    @Volatile private var ttsReady = false
    @Volatile private var ttsInitFinished = false
    private val queuedSpeech = java.util.concurrent.ConcurrentLinkedQueue<Pair<List<String>, (() -> Unit)?>>()
    private var rec: SpeechRecognizer? = null
    @Volatile private var listeningOnDevice = false
    private val callbacks = ConcurrentHashMap<String, () -> Unit>()
    private val pending = AtomicInteger(0)
    // Prevent duplicate or late platform callbacks from decrementing a newer speech turn.
    private val pendingIds = ConcurrentHashMap.newKeySet<String>()
    private val playbackGeneration = AtomicInteger(0)
    private val neuralWorker = Executors.newSingleThreadExecutor { task ->
        Thread(task, "Orion-Neural-TTS").apply { isDaemon = true }
    }
    @Volatile private var neuralTrack: AudioTrack? = null
    @Volatile private var neuralAudioFocusRequest: AudioFocusRequest? = null
    @Volatile private var neuralAudioFocusListener: AudioManager.OnAudioFocusChangeListener? = null
    @Volatile private var legacyAudioFocusListener: AudioManager.OnAudioFocusChangeListener? = null
    private var neuralTrackSampleRate = 0
    private var neuralFramesWritten = 0L
    // Accessed only by neuralWorker so native inference and release are serialized.
    private var neuralEngine: OfflineTts? = null
    private var neuralEnginePath: String? = null

    @Volatile
    private var gen = 0

    /** true when Orion starts talking, false when it finishes. Runs on the main thread. */
    @Volatile
    var onSpeaking: ((Boolean) -> Unit)? = null

    /** Microphone loudness 0..1 while listening. Runs on the main thread. */
    @Volatile
    var onLevel: ((Float) -> Unit)? = null

    /** Fires for every spoken word (used to move the avatar's mouth). Runs on the main thread. */
    @Volatile
    var onWord: (() -> Unit)? = null
    /** Real RMS amplitude from each generated Kokoro PCM block; zero is not synthesized into fallback audio. */
    @Volatile var onAudioAmplitude: ((Float) -> Unit)? = null

    /** Reports real playback/engine failures instead of silently dropping speech. */
    @Volatile var onProblem: ((String) -> Unit)? = null

    init {
        tts = TextToSpeech(ctx) { status ->
            ttsInitFinished = true
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                tts?.language = Locale.getDefault()
                refreshVoice()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}

                    override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                        main.post { onWord?.invoke() }
                    }

                    override fun onDone(utteranceId: String?) {
                        finished(utteranceId)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        finished(utteranceId)
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        main.post {
                            onProblem?.invoke("Android speech engine failed (error $errorCode). Check Text-to-speech settings and installed voice data.")
                        }
                        finished(utteranceId)
                    }
                })
                main.post {
                    while (true) {
                        val queued = queuedSpeech.poll() ?: break
                        speakWithAndroidTts(queued.first, queued.second)
                    }
                }
            } else {
                main.post {
                    onProblem?.invoke("Android Text-to-speech could not initialize. Check Settings → System → Text-to-speech output and install a voice.")
                    while (true) {
                        val queued = queuedSpeech.poll() ?: break
                        queued.second?.invoke()
                    }
                }
            }
        }
    }

    /** Every voice the engine reports as installed, for any language. */
    private fun installedVoices(): List<android.speech.tts.Voice> = try {
        (tts?.voices ?: emptySet<android.speech.tts.Voice>()).filter { !it.features.contains("notInstalled") }
    } catch (e: Exception) {
        emptyList()
    }

    /** Installed voices of the phone's language, best first. */
    fun voiceList(): List<android.speech.tts.Voice> {
        val lang = Locale.getDefault().language
        return installedVoices()
            .filter { it.locale.language == lang }
            .sortedWith(compareBy<android.speech.tts.Voice> { it.features.contains("networkTts") }.thenByDescending { it.quality }.thenBy { it.latency })
    }

    /** Installed voices that speak without a network. Phone-language voices first, then any other local voice. */
    private fun localVoices(): List<android.speech.tts.Voice> {
        val loc = Locale.getDefault()
        return installedVoices()
            .filter { !it.features.contains("networkTts") }
            .sortedWith(compareBy<android.speech.tts.Voice> { it.locale.language != loc.language }
                .thenBy { it.locale.country != loc.country }.thenByDescending { it.quality })
    }

    private fun hasLocalVoice(): Boolean = localVoices().isNotEmpty()

    /** Applies the voice picked in settings, or the best local one the phone has. */
    fun refreshVoice() {
        val engine = tts ?: return
        try {
            val loc = Locale.getDefault()
            val wanted = Prefs.voiceName(ctx)
            val local = localVoices()
            val all = installedVoices().sortedWith(compareBy<android.speech.tts.Voice> { it.locale.language != loc.language }.thenBy { it.features.contains("networkTts") })
            // A phone whose UI language has no installed voice used to fall through to silence even when an
            // English (or other) local voice was present. Any installed local voice is better than no voice.
            val pick = local.firstOrNull { it.name == wanted }
                ?: local.firstOrNull()
                ?: if (Prefs.offlineVoiceOnly(ctx)) null else all.firstOrNull { it.name == wanted } ?: all.firstOrNull()
            if (pick != null) engine.voice = pick
        } catch (e: Exception) {
        }
    }

    private fun finished(id: String?) {
        // TTS may deliver both an error and a late completion. Only the first owns
        // this utterance's pending count; stopSpeaking clears the set before new turns.
        if (id == null || !pendingIds.remove(id)) return
        val callback = callbacks.remove(id)
        val remaining = pending.updateAndGet { current -> (current - 1).coerceAtLeast(0) }
        if (remaining == 0) {
            main.post { if (pending.get() == 0) onSpeaking?.invoke(false) }
        }
        callback?.let { cb -> main.post { cb() } }
    }

    private fun clean(s: String): String = OrionSpeechTextPolicy.spoken(s)

    /** Split long replies on sentence boundaries, preserving conversational flow. */
    /** Keep split logic isolated so queue boundaries can be tested without a TTS engine. */
    private fun splitForSpeech(text: String, limit: Int = 420): List<String> =
        SpeechChunker.split(text, limit)

    /** Loads Kokoro and runs one silent-length generation so the first real sentence starts without model-load delay. */
    fun warmUp() {
        if (!Prefs.neuralVoice(ctx) || Locale.getDefault().language != "en" || !NeuralVoiceInstaller.isInstalled(ctx)) return
        neuralWorker.execute {
            try {
                val engine = obtainNeuralEngine(NeuralVoiceInstaller.modelFile(ctx))
                engine.generate(text = "Hm.", sid = Prefs.kokoroSpeakerId(ctx), speed = 1.0f)
            } catch (_: Throwable) { }
        }
    }

    fun isSpeaking(): Boolean = pending.get() > 0 || tts?.isSpeaking == true

    fun speak(text: String, onDone: (() -> Unit)? = null) {
        val cleaned = clean(text)
        if (cleaned.isEmpty()) {
            onDone?.invoke()
            return
        }
        val chunks = splitForSpeech(cleaned)
        if (chunks.isEmpty()) {
            onDone?.invoke()
            return
        }
        runCatching { OrionCharacterBus.feel(cleaned); OrionCharacterBus.said(cleaned) }

        if (OrionGeminiVoice.available(ctx)) {
            speakGemini(chunks, onDone)
            return
        }

        // The installed Kokoro voice is British English. Other phone languages
        // retain Android TTS rather than being read with an inappropriate English model.
        if (Prefs.neuralVoice(ctx) &&
            Locale.getDefault().language == "en" &&
            NeuralVoiceInstaller.isInstalled(ctx)
        ) {
            speakNeural(chunks, onDone)
            return
        }

        // Offline-only mode fails closed if the Android engine has no local voice,
        // but never fail silently: tell the user exactly why speech was skipped.
        if (Prefs.offlineVoiceOnly(ctx) && !hasLocalVoice()) {
            main.post {
                onProblem?.invoke("Orion cannot speak offline because no installed local voice is available. Install voice data in Android Text-to-speech settings, or turn off Offline-only voice.")
                onSpeaking?.invoke(false)
            }
            onDone?.invoke()
            return
        }
        speakWithAndroidTts(chunks, onDone)
    }

    /**
     * Speaks a composed line with per-sentence pace and breathing room. Engines without per-sentence control
     * (Android TTS) speak the same words at the owner's chosen rate.
     */
    fun speakLine(line: OrionSpokenLine.Line, onDone: (() -> Unit)? = null) {
        val chunks = OrionSpokenLine.plan(line, Prefs.rate(ctx).coerceIn(0.85f, 1.15f))
            .map { it.copy(text = clean(it.text)) }.filter { it.text.isNotEmpty() }
        if (chunks.isEmpty()) { onDone?.invoke(); return }
        if (Prefs.neuralVoice(ctx) && Locale.getDefault().language == "en" && NeuralVoiceInstaller.isInstalled(ctx)) {
            speakNeural(chunks.map { it.text }, onDone, chunks.map { it.speed }, chunks.map { it.pauseAfterMs })
            return
        }
        // Joining the planned sentences back into one string before speaking threw away every pause
        // OrionSpokenLine.plan computed: splitForSpeech only splits on raw length, so a short composed
        // line (almost always under its limit) went out as one TTS utterance with no gap between
        // sentences at all — it sounded like the whole reply dumped out at once instead of someone talking.
        if (Prefs.offlineVoiceOnly(ctx) && !hasLocalVoice()) {
            main.post {
                onProblem?.invoke("Orion cannot speak offline because no installed local voice is available. Install voice data in Android Text-to-speech settings, or turn off Offline-only voice.")
                onSpeaking?.invoke(false)
            }
            onDone?.invoke()
            return
        }
        speakWithAndroidTts(chunks.map { it.text }, onDone, chunks.map { it.pauseAfterMs })
    }

    /** Compatibility path if Kokoro is not installed or native initialization fails. */
    private fun speakWithAndroidTts(chunks: List<String>, onDone: (() -> Unit)?, pausesMs: List<Int>? = null) {
        // Kokoro-engine failure must not bypass the explicit no-network-TTS preference.
        // Report the missing local voice instead of silently dropping the assistant reply.
        if (Prefs.offlineVoiceOnly(ctx) && !hasLocalVoice()) {
            main.post {
                onProblem?.invoke("Orion cannot speak offline because no installed local voice is available. Install voice data in Android Text-to-speech settings, or turn off Offline-only voice.")
                onSpeaking?.invoke(false)
            }
            onDone?.invoke()
            return
        }
        if (chunks.isEmpty()) {
            onDone?.invoke()
            return
        }
        if (!ttsReady) {
            if (!ttsInitFinished) {
                // TextToSpeech initializes asynchronously. Preserve early replies rather than
                // silently discarding them if the provider responds before the engine is ready.
                queuedSpeech.add(Pair(chunks, onDone))
            } else {
                onProblem?.invoke("Orion could not speak: Android Text-to-speech is unavailable. Check the phone's Text-to-speech output and installed voice data.")
                onDone?.invoke()
            }
            return
        }
        val engine = tts
        if (engine == null) {
            onDone?.invoke()
            return
        }
        engine.setSpeechRate(Prefs.rate(ctx).coerceIn(0.75f, 1.25f))
        engine.setPitch(if (Prefs.deepVoice(ctx)) 0.92f else 1.0f)
        for ((idx, part) in chunks.withIndex()) {
            if (idx > 0) {
                // An explicit per-sentence plan (speakLine) carries real breathing room between
                // sentences; without one, estimate it from how the previous sentence ended so a
                // plain speak() call still sounds like someone talking, not one run-on utterance.
                val previous = chunks[idx - 1]
                val pauseMs = pausesMs?.getOrNull(idx - 1)?.toLong()
                    ?: if (previous.endsWith("?") || previous.endsWith("!")) 210L
                    else if (previous.endsWith(".")) 170L else 90L
                if (pauseMs > 0) engine.playSilentUtterance(pauseMs, TextToSpeech.QUEUE_ADD, "pause_" + System.nanoTime())
            }
            val id = "u" + System.nanoTime()
            if (onDone != null && idx == chunks.lastIndex) callbacks[id] = onDone
            if (pendingIds.add(id) && pending.getAndIncrement() == 0) {
                main.post { onSpeaking?.invoke(true) }
            }
            val result = engine.speak(part, TextToSpeech.QUEUE_ADD, null, id)
            if (result != TextToSpeech.SUCCESS) finished(id)
        }
    }

    /**
     * Each sentence is inferred separately, while sherpa-onnx's native callback feeds
     * PCM blocks directly into AudioTrack. Blocking writes add back-pressure; synthesis
     * of the next sentence overlaps playback of the current sentence.
     */
    private fun speakNeural(chunks: List<String>, onDone: (() -> Unit)?, speeds: List<Float>? = null, pausesMs: List<Int>? = null) {
        val token = playbackGeneration.get()
        val ids = chunks.mapIndexed { index, _ -> "n" + System.nanoTime() + "_" + index }
        ids.forEach { pendingIds.add(it) }
        if (onDone != null) callbacks[ids.last()] = onDone
        if (pending.getAndAdd(chunks.size) == 0) {
            main.post { if (token == playbackGeneration.get() && pending.get() > 0) onSpeaking?.invoke(true) }
        }

        neuralWorker.execute {
            var track: AudioTrack? = null
            var fallbackStart = 0
            var completedBeforeFallback = 0
            var peakSampleAmplitude = 0f
            var kokoroMetricsRecorded = false
            try {
                if (token != playbackGeneration.get()) return@execute
                val model = NeuralVoiceInstaller.modelFile(ctx)
                if (!NeuralVoiceInstaller.isInstalled(ctx)) {
                    throw IllegalStateException("Neural voice files are incomplete.")
                }
                requestNeuralAudioFocus()
                val engine = obtainNeuralEngine(model)
                track = obtainNeuralTrack(engine.sampleRate())
                val generationStartedAtMs = SystemClock.elapsedRealtime()
                val framesBeforeGeneration = neuralFramesWritten
                var slowStreak = 0
                var lastUnderruns = runCatching { track?.underrunCount ?: 0 }.getOrDefault(0)
                for (index in chunks.indices) {
                    if (token != playbackGeneration.get()) return@execute
                    fallbackStart = index
                    val chunkStartedAtMs = SystemClock.elapsedRealtime()
                    val generation = GenerationConfig(
                        sid = Prefs.kokoroSpeakerId(ctx),
                        speed = (speeds?.getOrNull(index) ?: Prefs.rate(ctx)).coerceIn(0.75f, 1.25f)
                    )
                    var callbackFrames = 0
                    val generatedAudio = engine.generateWithConfigAndCallback(
                        text = chunks[index],
                        config = generation,
                        callback = { samples ->
                            if (token != playbackGeneration.get()) {
                                0
                            } else {
                                val activeTrack = track
                                if (activeTrack == null || !writeNeuralSamples(activeTrack, samples, token)) 0
                                else {
                                    if (samples.isNotEmpty()) OrionSpeedTrace.mark("audio")
                                    callbackFrames += samples.size
                                    if (samples.isNotEmpty()) {
                                        for (sample in samples) peakSampleAmplitude = maxOf(peakSampleAmplitude, kotlin.math.abs(sample))
                                        var sumSquares = 0.0
                                        for (sample in samples) sumSquares += sample.toDouble() * sample.toDouble()
                                        val rms = kotlin.math.sqrt(sumSquares / samples.size).toFloat().coerceIn(0f, 1f)
                                        main.post {
                                            if (token == playbackGeneration.get()) {
                                                onAudioAmplitude?.invoke(rms)
                                                onWord?.invoke()
                                            }
                                        }
                                    }
                                    1
                                }
                            }
                        }
                    )
                    if (token != playbackGeneration.get()) return@execute

                    // Sherpa returns the complete GeneratedAudio even when its streaming
                    // callback delivers no PCM (or only a partial stream on some JNI builds).
                    // Recover only the missing tail so callback audio is never duplicated.
                    check(generatedAudio.sampleRate == engine.sampleRate()) {
                        "Kokoro returned audio at an unexpected sample rate."
                    }
                    val missingPcm = pcmNotDeliveredByCallback(generatedAudio.samples, callbackFrames)
                    if (missingPcm.isNotEmpty()) {
                        val activeTrack = track
                            ?: throw IllegalStateException("Neural audio output was not initialized.")
                        check(writeNeuralSamples(activeTrack, missingPcm, token)) {
                            "Kokoro PCM recovery was interrupted."
                        }
                        for (sample in missingPcm) peakSampleAmplitude = maxOf(peakSampleAmplitude, kotlin.math.abs(sample))
                        var sumSquares = 0.0
                        for (sample in missingPcm) sumSquares += sample.toDouble() * sample.toDouble()
                        val rms = kotlin.math.sqrt(sumSquares / missingPcm.size).toFloat().coerceIn(0f, 1f)
                        main.post {
                            if (token == playbackGeneration.get()) {
                                onAudioAmplitude?.invoke(rms)
                                onWord?.invoke()
                            }
                        }
                    }
                    fallbackStart = index + 1
                    // Synthesis slower than speech makes the voice stop and start after every sentence, so a long reply takes
                    // many times its own length. Two slow sentences in a row hand the rest to the fast system voice.
                    run {
                        val under = runCatching { track?.underrunCount ?: 0 }.getOrDefault(0)
                        val audioMs = generatedAudio.samples.size * 1000L / engine.sampleRate().coerceAtLeast(1)
                        val wallMs = SystemClock.elapsedRealtime() - chunkStartedAtMs
                        slowStreak = if (under > lastUnderruns && wallMs > audioMs) slowStreak + 1 else 0
                        lastUnderruns = under
                        if (slowStreak >= 2 && index < chunks.lastIndex) {
                            if (index < chunks.lastIndex) { finished(ids[index]); completedBeforeFallback++ }
                            throw IllegalStateException("Neural voice is slower than speech on this phone; the rest is read by the fast voice.")
                        }
                    }
                    if (index < chunks.lastIndex) {
                        val gapMs = pausesMs?.getOrNull(index) ?: 0
                        val gapTrack = track
                        if (gapMs > 0 && gapTrack != null) {
                            // A breath between sentences: silence the orb can relax into.
                            writeNeuralSamples(gapTrack, FloatArray(engine.sampleRate() * gapMs / 1000), token)
                            main.post { if (token == playbackGeneration.get()) onAudioAmplitude?.invoke(0f) }
                        }
                        finished(ids[index])
                        completedBeforeFallback++
                    }
                }

                val generationElapsedMs = (SystemClock.elapsedRealtime() - generationStartedAtMs).coerceAtLeast(1L)
                val generatedFrames = (neuralFramesWritten - framesBeforeGeneration).coerceAtLeast(0L)
                val generatedAudioSeconds = generatedFrames.toDouble() / engine.sampleRate().coerceAtLeast(1)
                if (generatedFrames > 0L) {
                    setKokoroPerformance(String.format(
                        Locale.US,
                        "Kokoro synthesis: %.2f seconds of audio, %.1f seconds wall time including playback (synthesis stays ahead of playback when this is close to the audio length); %d characters across %d chunk(s).",
                        generatedAudioSeconds,
                        generationElapsedMs / 1000.0,
                        chunks.sumOf { it.length },
                        chunks.size
                    ))
                    kokoroMetricsRecorded = true
                } else {
                    setKokoroPerformance("Kokoro synthesis: no audio frames were produced; Android TTS fallback will be used.")
                    kokoroMetricsRecorded = true
                    fallbackStart = 0
                    throw IllegalStateException("Kokoro generated no PCM audio frames.")
                }
                if (peakSampleAmplitude < 0.0001f) {
                    setKokoroPerformance("Kokoro synthesis: PCM output was silent; Android TTS fallback will be used.")
                    kokoroMetricsRecorded = true
                    fallbackStart = 0
                    throw IllegalStateException("Kokoro generated silent PCM audio.")
                }
                val activeTrack = track
                if (activeTrack != null && shouldDrainPlaybackBeforeFinishing(pending.get(), onDone != null)) {
                    awaitNeuralPlayback(activeTrack, neuralFramesWritten, token)
                }
                if (token != playbackGeneration.get()) return@execute
                finished(ids.last())
            } catch (error: Throwable) {
                // Never fail silently: say why the neural voice did not speak.
                main.post { onProblem?.invoke("Neural voice failed (" + error.javaClass.simpleName + (error.message?.let { ": " + it.take(120) } ?: "") + "). Try Reinstall / repair neural voice in Settings.") }
                if (!kokoroMetricsRecorded) {
                    setKokoroPerformance("Kokoro synthesis: failed (${error.javaClass.simpleName}); Android TTS fallback may be used. No successful Kokoro speed measurement was recorded.")
                }
                // Drain any already-written sentence before switching engines so the
                // fallback doesn't overlap neural playback. A stopped turn never falls back.
                if (token != playbackGeneration.get()) return@execute
                try {
                    val activeTrack = track
                    if (activeTrack != null) awaitNeuralPlayback(activeTrack, neuralFramesWritten, token)
                } catch (_: Exception) {
                }
                if (token != playbackGeneration.get()) return@execute
                val startIndex = fallbackStart.coerceIn(0, chunks.size)
                if (startIndex < chunks.size) {
                    val completion = callbacks.remove(ids.last())
                    speakWithAndroidTts(chunks.subList(startIndex, chunks.size), completion)
                    for (index in startIndex until chunks.size) finished(ids[index])
                } else {
                    // This covers a playback-drain failure after every sentence was generated.
                    for (index in completedBeforeFallback until chunks.size) finished(ids[index])
                }
            } finally {
                // Only the last job in the queue hands audio focus back. A job with more speech queued behind it
                // keeps it, so the next sentence of the same reply does not renegotiate focus (and let other audio
                // swell back in) between lines. stopSpeaking() zeroes pending, so a stopped turn still releases it.
                if (pending.get() == 0) abandonNeuralAudioFocus()
            }
        }
    }

    /** Gemini's voice for chat replies. Plays through the shared track; on any failure the rest is spoken by the local voice. */
    private fun speakGemini(chunks: List<String>, onDone: (() -> Unit)?) {
        val token = playbackGeneration.get()
        val ids = chunks.mapIndexed { index, _ -> "g" + System.nanoTime() + "_" + index }
        ids.forEach { pendingIds.add(it) }
        if (onDone != null) callbacks[ids.last()] = onDone
        if (pending.getAndAdd(chunks.size) == 0) {
            main.post { if (token == playbackGeneration.get() && pending.get() > 0) onSpeaking?.invoke(true) }
        }
        neuralWorker.execute {
            var track: AudioTrack? = null
            var next = 0
            try {
                requestNeuralAudioFocus()
                // A few requests, not one per sentence, and the next group is fetched while the current one plays.
                val groups = OrionGeminiVoice.group(chunks)
                fun fetch(i: Int) = java.util.concurrent.FutureTask { OrionGeminiVoice.synthesize(ctx, groups[i].text) }.also { Thread(it, "gemini-voice").start() }
                var upcoming: java.util.concurrent.FutureTask<FloatArray?>? = if (groups.isNotEmpty()) fetch(0) else null
                for (g in groups.indices) {
                    if (token != playbackGeneration.get()) return@execute
                    val samples = upcoming?.get() ?: break
                    upcoming = if (g < groups.lastIndex) fetch(g + 1) else null
                    val out = track ?: obtainNeuralTrack(OrionGeminiVoice.SAMPLE_RATE).also { track = it }
                    if (!writeNeuralSamples(out, samples, token)) return@execute
                    next = groups[g].end + 1
                    for (index in groups[g].start..groups[g].end) if (index < chunks.lastIndex) finished(ids[index])
                }
                val active = track
                if (active != null) awaitNeuralPlayback(active, neuralFramesWritten, token)
                if (token != playbackGeneration.get()) return@execute
                if (next >= chunks.size) { finished(ids.last()); return@execute }
                // Gemini stopped answering partway: the local voice finishes the reply, so Orion is never silent.
                val completion = callbacks.remove(ids.last())
                val rest = chunks.subList(next, chunks.size)
                if (Prefs.neuralVoice(ctx) && Locale.getDefault().language == "en" && NeuralVoiceInstaller.isInstalled(ctx)) speakNeural(rest, completion) else speakWithAndroidTts(rest, completion)
                for (index in next until chunks.size) finished(ids[index])
            } catch (error: Throwable) {
                if (token != playbackGeneration.get()) return@execute
                val completion = callbacks.remove(ids.last())
                speakWithAndroidTts(chunks.subList(next.coerceIn(0, chunks.size), chunks.size), completion)
                for (index in next until chunks.size) finished(ids[index])
            } finally {
                abandonNeuralAudioFocus()
            }
        }
    }

    /** Acquire transient speech focus before opening AudioTrack; stop on a competing exclusive focus owner. */
    private fun requestNeuralAudioFocus() {
        // Already held from the previous sentence of this reply (see the finally block in speakNeural). A second,
        // separate request would leave the first one on Android's focus stack with nothing ever abandoning it.
        val holding = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) neuralAudioFocusRequest != null else legacyAudioFocusListener != null
        if (holding) return
        val manager = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val listener = AudioManager.OnAudioFocusChangeListener { change ->
            if (change == AudioManager.AUDIOFOCUS_LOSS ||
                change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                stopSpeaking()
            } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                neuralTrack?.setVolume(0.25f)
            } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
                neuralTrack?.setVolume(1.0f)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener(listener)
                .setWillPauseWhenDucked(false)
                .build()
            val result = manager.requestAudioFocus(request)
            if (result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                throw IllegalStateException("Android audio focus is unavailable for neural voice playback.")
            }
            neuralAudioFocusRequest = request
        } else {
            @Suppress("DEPRECATION")
            val result = manager.requestAudioFocus(listener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            if (result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                throw IllegalStateException("Android audio focus is unavailable for neural voice playback.")
            }
            legacyAudioFocusListener = listener
        }
        neuralAudioFocusListener = listener
    }

    private fun abandonNeuralAudioFocus() {
        val manager = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            neuralAudioFocusRequest?.let { request ->
                runCatching { manager.abandonAudioFocusRequest(request) }
            }
            neuralAudioFocusRequest = null
        } else {
            legacyAudioFocusListener?.let { listener ->
                @Suppress("DEPRECATION")
                runCatching { manager.abandonAudioFocus(listener) }
            }
            legacyAudioFocusListener = null
        }
        neuralAudioFocusListener = null
    }

    private fun obtainNeuralEngine(model: java.io.File): OfflineTts {
        val current = neuralEngine
        if (current != null && neuralEnginePath == model.absolutePath) return current
        try { current?.release() } catch (_: Exception) {}
        val config = getOfflineTtsConfig(
            modelDir = model.parentFile?.absolutePath
                ?: throw IllegalStateException("Kokoro model folder is missing."),
            modelName = model.name,
            acousticModelName = "",
            vocoder = "",
            voices = "voices.bin",
            lexicon = "",
            dataDir = NeuralVoiceInstaller.espeakDataDirectory(ctx).absolutePath,
            dictDir = "",
            ruleFsts = "",
            ruleFars = "",
            numThreads = 4
        )
        // The installed kokoro-en-v0_19 model is single-language English.
        // Its British accent is selected by the verified speaker ID (7/8);
        // sherpa's lang option applies to Kokoro v1.0+ models only.
        return OfflineTts(assetManager = null, config = config).also {
            neuralEngine = it
            neuralEnginePath = model.absolutePath
        }
    }

    private fun obtainNeuralTrack(sampleRate: Int): AudioTrack {
        val current = neuralTrack
        if (current != null && current.state == AudioTrack.STATE_INITIALIZED && neuralTrackSampleRate == sampleRate) {
            if (current.playState != AudioTrack.PLAYSTATE_PLAYING) current.play()
            return current
        }
        try { current?.release() } catch (_: Exception) {}
        val minimum = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_FLOAT
        )
        // Float PCM is 4 bytes a frame. Six seconds of buffer lets synthesis of the next sentence run well ahead of playback,
        // so there is no audible gap between lines (the old half-second buffer made every long sentence wait for synthesis).
        val bufferBytes = maxOf(minimum, sampleRate * 4 * 6)
        val created = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .build()
            )
            .setBufferSizeInBytes(bufferBytes)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        if (created.state != AudioTrack.STATE_INITIALIZED) {
            created.release()
            throw IllegalStateException("Android could not open audio output for the neural voice.")
        }
        // The streaming start threshold defaults to the whole buffer on Android 12+: with a 6 s buffer nothing is heard
        // until 6 s of audio is queued, so short replies stayed silent. Start after a quarter second instead.
        if (Build.VERSION.SDK_INT >= 31) runCatching { created.setStartThresholdInFrames((sampleRate / 4).coerceAtLeast(1)) }
        neuralTrack = created
        neuralTrackSampleRate = sampleRate
        neuralFramesWritten = 0L
        created.play()
        return created
    }

    private fun writeNeuralSamples(track: AudioTrack, samples: FloatArray, token: Int): Boolean {
        var offset = 0
        while (offset < samples.size) {
            if (token != playbackGeneration.get()) return false
            val written = track.write(samples, offset, samples.size - offset, AudioTrack.WRITE_BLOCKING)
            if (written <= 0) {
                if (token != playbackGeneration.get()) return false
                throw IllegalStateException("AudioTrack could not accept neural voice audio (code " + written + ").")
            }
            offset += written
            neuralFramesWritten += written.toLong()
        }
        return token == playbackGeneration.get()
    }

    private fun awaitNeuralPlayback(track: AudioTrack, targetFrames: Long, token: Int) {
        while (token == playbackGeneration.get()) {
            val played = track.playbackHeadPosition.toLong() and 0xffffffffL
            if (played >= targetFrames) return
            Thread.sleep(12L)
        }
    }

    fun stopSpeaking() {
        playbackGeneration.incrementAndGet()
        queuedSpeech.clear()
        callbacks.clear()
        pendingIds.clear()
        try { tts?.stop() } catch (_: Exception) {}
        val activeTrack = neuralTrack
        neuralTrack = null
        neuralTrackSampleRate = 0
        if (activeTrack != null) {
            try { activeTrack.pause() } catch (_: Exception) {}
            try { activeTrack.flush() } catch (_: Exception) {}
            try { activeTrack.stop() } catch (_: Exception) {}
            try { activeTrack.release() } catch (_: Exception) {}
        }
        if (pending.getAndSet(0) > 0) main.post { onSpeaking?.invoke(false) }
    }

    /** Calls cb once nothing is being spoken (or after a timeout). Runs on the main thread. */
    fun whenIdle(cb: () -> Unit) {
        var tries = 0
        val r = object : Runnable {
            override fun run() {
                tries++
                if (isSpeaking() && tries < 120) main.postDelayed(this, 250) else cb()
            }
        }
        main.postDelayed(r, 400)
    }

    /**
     * Must be called on the main thread. onText gets null when nothing was heard or on error.
     * onProblem gets a readable message for real problems (not for plain silence).
     */
    fun listen(
        onText: (String?) -> Unit,
        onPartial: (String) -> Unit,
        onProblem: ((String) -> Unit)? = null
    ) {
        // Treat an explicit new listen request as barge-in: stop playback before
        // opening the recognizer so Orion does not transcribe its own voice.
        // SpeechRecognizer owns the recording pipeline, so app-level AcousticEchoCanceler
        // cannot be attached here; stopping playback is the reliable platform-safe guard.
        stopSpeaking()
        stopListening()
        if (ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            onProblem?.invoke("Android has not granted microphone permission. Open Orion's app settings, allow Microphone, then try listening again.")
            onText(null)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) {
            onProblem?.invoke("No speech recognition on this phone. Install or enable Google voice typing.")
            onText(null)
            return
        }
        val my = ++gen
        val onDeviceAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            try { SpeechRecognizer.isOnDeviceRecognitionAvailable(ctx) } catch (_: Exception) { false }
        // Privacy mode is fail-closed: never silently send microphone audio to a
        // network recognizer when the user explicitly chose offline-only input.
        if (Prefs.offlineSpeechOnly(ctx) && !onDeviceAvailable) {
            onProblem?.invoke("Offline speech recognition is unavailable. Android 12 or newer and an installed on-device speech model are required. Turn off Offline-only speech in Settings to allow the phone's speech service.")
            onText(null)
            return
        }
        // Track the recognizer that was actually created, not just whether Android
        // advertised on-device support. Only fall back to a service when privacy mode
        // is off; strict offline mode must never switch to a network recognizer.
        var usingOnDevice = false
        val offlineOnly = Prefs.offlineSpeechOnly(ctx)
        // Use Android's normal recognizer by default: on-device availability can be reported
        // before its language model is downloaded, which leaves the microphone apparently active
        // but never produces a transcript. Strict offline mode remains on-device-only.
        val r = try {
            if (offlineOnly) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(ctx).also { usingOnDevice = true }
            } else {
                SpeechRecognizer.createSpeechRecognizer(ctx)
            }
        } catch (e: Exception) {
            if (offlineOnly) {
                onProblem?.invoke("Could not start Android's on-device speech recognizer. Check the offline speech model in system settings.")
                onText(null)
                return
            }
            usingOnDevice = false
            SpeechRecognizer.createSpeechRecognizer(ctx)
        }
        listeningOnDevice = usingOnDevice
        rec = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {
                if (my != gen) return
                onLevel?.invoke(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            }

            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {
                if (my == gen) onLevel?.invoke(0f)
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onError(error: Int) {
                if (my != gen) return
                cleanup()
                onLevel?.invoke(0f)
                val msg = when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is missing. Open Orion AI > Allow microphone."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                    SpeechRecognizer.ERROR_SERVER -> if (usingOnDevice) {
                        "On-device speech recognition failed. Check that an offline speech model is installed, then try again."
                    } else {
                        "Speech service needs internet."
                    }
                    SpeechRecognizer.ERROR_AUDIO -> "Microphone is busy or unavailable."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech service is busy. Try again."
                    else -> null
                }
                if (msg != null) onProblem?.invoke(msg)
                onText(null)
            }

            override fun onResults(results: Bundle?) {
                if (my != gen) return
                val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                cleanup()
                onLevel?.invoke(0f)
                if (!t.isNullOrBlank()) runCatching { OrionCharacterBus.heard(t) }
                onText(t)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                if (my != gen) return
                val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (t != null) { runCatching { OrionCharacterBus.hearing() }; onPartial(t) }
            }
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
        // Prefer offline recognition only when the user explicitly enabled strict offline mode.
        // Otherwise, allow the installed speech service to use its configured online fallback.
        i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, Prefs.offlineSpeechOnly(ctx))
        // Android's default end-of-speech silence can feel like a timeout in a live call.
        // Shorten turn detection without making it so aggressive that normal pauses cut users off.
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1300L)
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 250L)
        try {
            r.startListening(i)
        } catch (e: SecurityException) {
            if (my == gen) {
                cleanup()
                onLevel?.invoke(0f)
                onProblem?.invoke("Microphone permission is missing. Open Orion AI and allow microphone access.")
                onText(null)
            }
        } catch (e: RuntimeException) {
            if (my == gen) {
                cleanup()
                onLevel?.invoke(0f)
                onProblem?.invoke("Speech recognition could not start. Check the speech service and try again.")
                onText(null)
            }
        }
    }

    private fun cleanup() {
        try {
            rec?.destroy()
        } catch (e: Exception) {
        }
        rec = null
    }

    fun stopListening() {
        gen++
        listeningOnDevice = false
        try {
            rec?.cancel()
        } catch (e: Exception) {
        }
        cleanup()
        main.post { onLevel?.invoke(0f) }
    }

    /**
     * Ends THIS instance's own listening/speaking. neuralWorker and the loaded neural engine live in
     * the companion object — shared by every Voice() the app creates, because loading the on-device
     * engine is expensive and screens come and go constantly (chat closed, settings dismissed, a voice
     * preview cancelled, the floating bubble recreated). Shutting that shared executor down here used
     * to kill it for the whole process the first time ANY screen tore down its Voice: every later
     * instance's neuralWorker.execute(...) then threw RejectedExecutionException forever ("I couldn't
     * reach the AI just now ... rejected from java.util.concurrent.ThreadPoolExecutor ... Shutting
     * down"), which is what made Orion stop answering until the app was killed and restarted. The
     * shared engine is simply left loaded; the OS reclaims it when the process actually dies.
     */
    fun shutdown() {
        stopListening()
        stopSpeaking()
        tts?.shutdown()
        tts = null
    }
}

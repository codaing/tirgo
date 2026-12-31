package app.tirgo.engine

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.util.Log
import java.io.File
import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

enum class Phase { Welcome, Loading, NeedsModels, Downloading, Ready, Failed }

/** One sentence. [mine]: spoken by the phone's owner; otherwise by the other side. */
data class Line(val id: Long, val mine: Boolean, val source: String, val target: String = "", val done: Boolean = false)

data class UiState(
    val pair: Pair,
    val voice: String,
    val liveHear: Boolean,
    val liveTalk: Boolean,
    val phase: Phase = Phase.Loading,
    val canGoBack: Boolean = false, // the previous languages are still on the phone
    val downloadMb: Int = 0,
    val progress: Float = 0f,
    val error: String? = null,
    val spaceMb: Int = 0, // how much must be freed before the download can finish
    val listening: Boolean = false,
    val talking: Boolean = false,
    val speaking: Boolean = false,
    val headphones: Boolean = false,
    val level: Float = 0f,
    val lines: List<Line> = emptyList(),
    val quality: Boolean = false,
    val qualityError: Boolean = false,
    val qualityFallback: Boolean = false,
    val qualityMode: String = "auto",
    val chineseVoice: Boolean = false,
    val ramGiB: Float = 0f,
    val availableGiB: Float = 0f,
)

/**
 * microphone -> recognition -> translation -> speech -> output, one thread each, so a slow stage never drops audio.
 * Listening (theirs -> mine) goes to the headphones when there are any; push-to-talk (mine -> theirs) always goes to
 * the speaker, after the button is released. Live: a sentence is spoken in parts while it is still being said.
 */
class Engine private constructor(private val context: Context) {
    companion object {
        private const val TAG = "Tirgo"
        private const val RATE = 16000
        private const val KEEP = 60
        @SuppressLint("StaticFieldLeak") // the application context
        private var instance: Engine? = null
        @Synchronized fun get(c: Context) = instance ?: Engine(c.applicationContext).also { instance = it }
    }

    private sealed interface Input {
        class Pcm(val data: FloatArray) : Input
        class Open(val mine: Boolean) : Input
        data object Close : Input
        class Load(val pair: Pair, val done: () -> Unit) : Input
    }
    private sealed interface Work { class Load(val pair: Pair, val quality: Boolean = false, val done: () -> Unit) : Work }
    private class Job(val from: Lang, val to: Lang, val id: Long, val mine: Boolean, val text: String, val final: Boolean, val aloud: Boolean, val live: Boolean, val epoch: Int, val at: Long) : Work
    private class Clip(val mine: Boolean, val live: Boolean, val pcm: FloatArray, val epoch: Int, val at: Long)

    private val settings = Settings(context)
    private val recoveredQualityLoad = settings.recoverInterruptedQualityLoad()
    private val ui = MutableStateFlow(settings.let { UiState(it.pair, it.voice, it.liveHear, it.liveTalk, if (it.welcomed) Phase.Loading else Phase.Welcome, qualityMode = it.qualityMode, qualityError = recoveredQualityLoad) })
    val state: StateFlow<UiState> = ui

    private val store = ModelStore(context)
    private val speaker = Speaker(context) { h -> ui.update { it.copy(headphones = h) } }
    private val input = LinkedBlockingQueue<Input>()
    private val toTranslate = LinkedBlockingDeque<Work>()
    private val toSpeak = LinkedBlockingQueue<Work>()
    private val toPlay = LinkedBlockingQueue<Clip>(2)
    private val epoch = AtomicInteger() // raised to drop speech that is no longer wanted
    @Volatile private var capturing = false
    @Volatile private var muted = false // the speaker is on: don't translate ourselves

    @Volatile private var heardAt = 0L // when the last new word or loud moment came in

    /** Debug builds feed recorded audio through here instead of the microphone. */
    @Volatile var testInput: ((FloatArray) -> Unit)? = null
    /** Debug builds: behave as if headphones were connected. */
    fun pretendHeadphones() = ui.update { it.copy(headphones = true) }

    /** Listening starts by itself, unless the user paused it. */
    @Volatile var autoListen = true

    private val loader = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var started = false
    private val memory = context.getSystemService(ActivityManager::class.java)
    private fun ram() = ActivityManager.MemoryInfo().also(memory::getMemoryInfo)
    private fun chooseQuality(): Boolean {
        val m = ram()
        val selected = DeviceQuality.choose(settings.qualityMode, settings.pair.isChineseEnglish(), m.totalMem, m.availMem, m.threshold, m.lowMemory, memory.isLowRamDevice)
        ui.update { it.copy(quality = selected, qualityMode = settings.qualityMode, ramGiB = m.totalMem.toFloat() / DeviceQuality.GIB, availableGiB = m.availMem.toFloat() / DeviceQuality.GIB) }
        return selected
    }
    private var working: Pair? = null // the last languages that loaded

    init { if (settings.welcomed) loader.execute { prepare() } }

    private fun missing() = settings.pair.let { store.missing(setOf(it.mine.code, it.theirs.code), ui.value.quality) }
    fun downloadMb(lang: Lang) = store.downloadMb(lang.code)

    /** Main thread. Listening goes on in the new languages by itself (see [autoListen]). */
    fun setPair(pair: Pair) {
        if (pair.mine == pair.theirs || (pair == settings.pair && settings.welcomed)) return
        release()
        setListening(false)
        epoch.incrementAndGet()
        settings.pair = pair
        settings.welcomed = true
        ui.update { it.copy(pair = pair, phase = Phase.Loading, quality = false, qualityError = false, qualityFallback = false) }
        loader.execute { prepare() }
    }

    fun goBack() {
        val old = working ?: run { setQuality("fast"); return }
        if (old == settings.pair) setQuality("fast") else setPair(old)
    }

    fun setQuality(mode: String) {
        if (mode !in setOf("auto", "fast", "force") || !settings.pair.isChineseEnglish() || (mode == settings.qualityMode && !(mode == "force" && !ui.value.quality)) ||
            ui.value.phase !in setOf(Phase.Ready, Phase.NeedsModels)) return
        release()
        setListening(false)
        epoch.incrementAndGet()
        settings.qualityMode = mode
        ui.update { it.copy(qualityMode = mode, qualityError = false, qualityFallback = false, phase = Phase.Loading) }
        loader.execute { prepare() }
    }

    fun setVoice(voice: String) {
        settings.voice = voice
        ui.update { it.copy(voice = voice) }
    }

    fun setLiveHear(on: Boolean) {
        settings.liveHear = on
        ui.update { it.copy(liveHear = on) }
    }

    fun setLiveTalk(on: Boolean) {
        settings.liveTalk = on
        ui.update { it.copy(liveTalk = on) }
    }

    private fun prepare() {
        try {
            chooseQuality()
            val missing = missing()
            if (missing.isEmpty()) load()
            else ui.update { it.copy(phase = Phase.NeedsModels, canGoBack = working != null || ui.value.quality, error = null, spaceMb = 0, downloadMb = (missing.sumOf { m -> m.download } / 1_000_000).toInt()) }
        } catch (e: Exception) { failed(e) }
    }

    fun download() {
        if (ui.value.phase == Phase.Downloading) return
        ui.update { it.copy(phase = Phase.Downloading, progress = 0f, error = null, spaceMb = 0) }
        loader.execute {
            try {
                val models = missing()
                val lacking = store.lacking(models)
                if (lacking > 0) {
                    ui.update { it.copy(phase = Phase.NeedsModels, spaceMb = (lacking / 1_000_000).toInt() + 1) }
                    return@execute
                }
                store.download(models) { p -> ui.update { it.copy(progress = p) } }
                ui.update { it.copy(phase = Phase.Loading) }
                load()
            } catch (e: Exception) {
                Log.e(TAG, "download", e)
                ui.update { it.copy(phase = Phase.NeedsModels, error = e.message,
                    downloadMb = (missing().sumOf { m -> m.download } / 1_000_000).toInt()) }
            }
        }
    }

    /** After an update of the app. [begun] runs once the download has. */
    fun downloadMissing(begun: () -> Unit) = loader.execute {
        // The optional 1.35 GB model requires explicit approval, even after app updates.
        if (ui.value.phase == Phase.NeedsModels && !ui.value.quality) {
            download()
            try { begun() } catch (e: RuntimeException) { Log.w(TAG, "cannot download in the background", e) }
        }
    }

    private fun failed(e: Exception) {
        Log.e(TAG, "engine", e)
        ui.update { it.copy(phase = Phase.Failed, error = e.message ?: e.toString()) }
    }

    private fun load() {
        val dir = store.dir
        val ready = java.util.concurrent.CountDownLatch(2)
        fun stage(name: String, body: (Int) -> Unit) = thread(name = name) {
            try { body(if (name == "translate") Native.pinTranslationCores() else Native.pinBigCores()) } catch (e: Exception) { failed(e) }
        }
        if (!started) {
            started = true
            stage("recognize") { recognize(dir, it) }
            stage("translate") { translate(dir, it) }
            stage("speak") { speak(dir, it) }
            thread(name = "play") { play() }
        }
        val pair = settings.pair
        val quality = ui.value.quality && pair.isChineseEnglish()
        toTranslate.clear()
        input += Input.Load(pair) { ready.countDown() }
        toTranslate += Work.Load(pair, quality) { ready.countDown() }
        toSpeak += Work.Load(pair) {} // the voice takes longer; what it should say waits for it
        ready.await()
        working = pair
        store.removeOld()
        if (pair == settings.pair) ui.update { it.copy(phase = Phase.Ready, error = null, headphones = speaker.headphones() != null) }
    }

    // ---- controls (main thread)

    private fun micAllowed() = context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED

    fun setListening(on: Boolean) {
        if (ui.value.phase != Phase.Ready || ui.value.listening == on || (on && !micAllowed())) return
        ui.update { it.copy(listening = on) }
        if (ui.value.talking) return
        if (on) { input += Input.Open(false); capture() } else { epoch.incrementAndGet(); capturing = false; input += Input.Close }
    }

    fun press() {
        if (ui.value.phase != Phase.Ready || ui.value.talking || !micAllowed()) return
        epoch.incrementAndGet() // whatever is playing stops: the user wants to speak
        muted = false
        ui.update { it.copy(talking = true) }
        input += Input.Open(true)
        capture()
    }

    fun release() {
        if (!ui.value.talking) return
        val listening = ui.value.listening
        ui.update { it.copy(talking = false, level = 0f) }
        if (listening) input += Input.Open(false) else { capturing = false; input += Input.Close }
    }

    // ---- microphone

    @SuppressLint("MissingPermission") // the screen asks before enabling the controls
    @Synchronized private fun capture() {
        if (capturing) return
        capturing = true
        thread(name = "microphone", priority = Thread.MAX_PRIORITY) {
            val test = testInput
            var floor = 1f // the room's noise: falls at once, rises about 13% a second
            val buf = FloatArray(RATE / 25) // 40 ms, the recognizer's own step
            var rec: AudioRecord? = null
            var echo = false // the phone speaks while the user does: its own voice is taken out of the recording
            try {
                fun open() {
                    rec?.release()
                    rec = AudioRecord(if (echo) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_FLOAT, RATE * 4).apply {
                        // the phone's own microphone: a Bluetooth one would drop the headphones to call quality
                        preferredDevice = context.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_INPUTS)
                            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }
                        if (echo && AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(audioSessionId)?.enabled = true
                        startRecording()
                    }
                }
                while (capturing) {
                    if (test != null) test(buf) else {
                        val both = ui.value.let { it.talking && it.liveTalk }
                        if (rec == null || both != echo) { echo = both; open() }
                        val n = rec!!.read(buf, 0, buf.size, AudioRecord.READ_BLOCKING)
                        if (n < 0) throw IllegalStateException("microphone error $n")
                        if (n < buf.size) buf.fill(0f, n)
                    }
                    val quiet = muted && !ui.value.talking
                    if (quiet) buf.fill(0f)
                    var sum = 0f
                    for (v in buf) sum += v * v
                    val rms = sqrt(sum / buf.size)
                    if (!quiet) {
                        floor = minOf(rms, floor * 1.005f).coerceAtLeast(1e-4f)
                        if (rms > maxOf(.006f, floor * 3)) heardAt = System.nanoTime()
                    }
                    val level = (rms * 9f).coerceIn(0f, 1f)
                    ui.update { it.copy(level = level) }
                    input += Input.Pcm(buf.copyOf())
                }
            } catch (e: Exception) {
                Log.e(TAG, "microphone", e)
                capturing = false
                ui.update { it.copy(listening = false, talking = false, error = e.message) }
            } finally {
                rec?.release()
                ui.update { it.copy(level = 0f) }
            }
        }
    }

    // ---- speech -> text

    private fun recognize(dir: File, threads: Int) {
        val vad = File(dir, "silero_vad.onnx").path
        val models = HashMap<String, Long>() // by file: some have several languages
        var pair = settings.pair
        var session = 0L
        var mine = false
        var id = System.currentTimeMillis()

        fun handle(events: String, aloud: Boolean) {
            // on the speaker the microphone is off while the phone talks: live, the other side's next words would be lost
            val live = !ui.value.quality && aloud && (if (mine) pair.theirs else pair.mine).voice != null && ui.value.let { if (mine) it.liveTalk else it.liveHear && it.headphones }
            for (e in events.lineSequence()) {
                val text = e.drop(2).trim()
                if (text.none { it.isLetterOrDigit() }) continue
                val final = e[0] == 'C'
                if (!final) heardAt = System.nanoTime()
                show(id, mine) { it.copy(source = text) }
                if (final) toTranslate.removeIf { it is Job && !it.final }
                else if (toTranslate.isNotEmpty()) continue // busy: a newer one follows shortly
                toTranslate += Job(if (mine) pair.mine else pair.theirs, if (mine) pair.theirs else pair.mine, id, mine, text, final, aloud && (final || live), live, epoch.get(), System.nanoTime())
                if (final) id++
            }
        }
        fun close(aloud: Boolean) {
            if (session != 0L) handle(Native.asrFinish(session), aloud)
            session = 0L
            ui.update { s -> s.copy(lines = s.lines.filter { it.done || it.id < id }) }
        }
        while (true) when (val m: Input = input.take()) {
            is Input.Pcm -> if (session != 0L) handle(Native.asrPush(session, m.data, m.data.size), true)
            is Input.Open -> {
                close(aloud = mine) // what the other side was saying is shown, but not read over the user
                mine = m.mine
                val lang = if (mine) pair.mine else pair.theirs
                session = Native.asrOpen(models.getValue(lang.asr), lang.code, 4)
            }
            Input.Close -> close(aloud = mine)
            is Input.Load -> {
                close(aloud = false)
                pair = m.pair
                val files = setOf(pair.mine.asr, pair.theirs.asr)
                (models.keys - files).forEach { Native.asrFree(models.remove(it)!!) }
                for (f in files) models.getOrPut(f) { Native.asrLoad(File(dir, "$f.tzf").path, vad, threads) }
                m.done()
            }
        }
    }

    private fun show(id: Long, mine: Boolean, change: (Line) -> Line) = ui.update { s ->
        val old = s.lines.firstOrNull { it.id == id }
        val lines = if (old == null) s.lines + change(Line(id, mine, "")) else s.lines.map { if (it.id == id) change(it) else it }
        s.copy(lines = lines.takeLast(KEEP))
    }

    // ---- text -> text

    private fun translate(dir: File, threads: Int) {
        val core = Native.mtCore(File(dir, "core.ttpack").path)
        var pair: Pair? = null
        val loaded = HashMap<Lang, Long>() // by the language translated from
        var live = 0L // the sentence being spoken in parts
        var quality: QualityTranslator? = null
        while (true) {
            val j = when (val w: Work = toTranslate.take()) {
                is Work.Load -> {
                    if (w.pair != pair) {
                        loaded.values.forEach(Native::mtFree)
                        loaded.clear()
                        pair = w.pair
                        loaded[pair.mine] = Native.mtLoad(core, dir.path, pair.mine.code, pair.theirs.code, threads)
                        loaded[pair.theirs] = Native.mtLoad(core, dir.path, pair.theirs.code, pair.mine.code, threads)
                    }
                    live = 0L
                    if (!w.quality) {
                        quality?.close()
                        quality = null
                    } else if (quality == null) {
                        try {
                            settings.beginQualityLoad()
                            val m = ram()
                            check(DeviceQuality.choose(settings.qualityMode, true, m.totalMem, m.availMem, m.threshold, m.lowMemory, memory.isLowRamDevice)) { "Not enough RAM for quality model" }
                            quality = QualityTranslator(File(dir, "Hy-MT3-1.8B-Q4_K_M.gguf"), threads)
                        } catch (e: Exception) {
                            Log.w(TAG, "quality backend unavailable; using tinytranslate", e)
                            ui.update { it.copy(quality = false, qualityError = true) }
                        } catch (e: LinkageError) {
                            Log.w(TAG, "quality backend unavailable; using tinytranslate", e)
                            ui.update { it.copy(quality = false, qualityError = true) }
                        } finally {
                            settings.finishQualityLoad()
                        }
                    }
                    w.done()
                    continue
                }
                is Job -> w
            }
            if (setOf(j.from, j.to) != setOf(pair?.mine, pair?.theirs)) continue // said before the languages changed
            val tr = loaded.getValue(j.from)
            val t: String
            val say: String
            if (!j.final && j.epoch != epoch.get()) continue
            if (quality != null && j.final) {
                val m = ram()
                if (if (settings.qualityMode == "force") m.lowMemory else DeviceQuality.underPressure(m.availMem, m.threshold, m.lowMemory)) {
                    quality.close()
                    quality = null
                    ui.update { it.copy(quality = false, qualityError = true, availableGiB = m.availMem.toFloat() / DeviceQuality.GIB) }
                }
            }
            if (quality != null && j.final && !j.live && j.id != live) {
                val budget = DeviceQuality.remainingMs((System.nanoTime() - j.at) / 1_000_000, settings.qualityMode == "force")
                val began = System.nanoTime()
                val better = try { if (budget < 300 || j.epoch != epoch.get()) "" else quality.translate(j.text, j.to.code, budget) } catch (e: Exception) {
                    Log.w(TAG, "quality translation failed; using tinytranslate", e)
                    ""
                }
                ui.update { it.copy(qualityFallback = better.isBlank()) }
                Log.i(TAG, "quality final: ${(System.nanoTime() - began) / 1_000_000} ms; fallback=${better.isBlank()}")
                t = better.ifBlank { Native.mtTranslate(tr, j.text, 4, 0) }
                say = t
            } else if (j.live || j.id == live) { // what was already said stays, whatever changed since
                val r = Native.mtLive(tr, j.text, j.id != live, j.final, 0).split('\n')
                live = if (j.final) 0 else j.id
                t = r[0]
                say = r[1].let { if (!j.final && it.lastOrNull()?.isLetterOrDigit() == true) "$it," else it } // the voice stays up
            } else {
                t = Native.mtTranslate(tr, j.text, if (j.final) 4 else 1, 0)
                say = t
            }
            ui.update { s -> s.copy(lines = s.lines.map { if (it.id == j.id && !it.done) it.copy(target = t, done = j.final) else it }) }
            if (j.aloud && j.epoch == epoch.get() && (j.to.voice != null || j.to.code == "zh") && say.any { it.isLetterOrDigit() }) for (p in split(say, ui.value.quality)) toSpeak += Job(j.from, j.to, j.id, j.mine, p, true, true, j.live, j.epoch, j.at)
        }
    }

    /** The voices take about 300 letters at a time (Supertonic 120 of Japanese or Korean); shorter pieces are also heard sooner. */
    private fun split(text: String, responsive: Boolean = false): List<String> {
        val out = ArrayList<String>()
        for (s in text.split(Regex("(?<=[.!?…؟।])\\s+|(?<=[。！？])"))) {
            var rest = s.trim()
            val max = if (responsive && rest.length > 90) 90 else if (rest.any { it in '\u3040'..'\u30ff' || it in '\uac00'..'\ud7a3' }) 100 else 160
            while (rest.length > max) {
                val cut = rest.take(max).indexOfLast { it in ",、،" }.takeIf { it > max / 4 } ?: rest.lastIndexOf(' ', max).takeIf { it > 0 } ?: max
                out += rest.take(cut + 1).trim(); rest = rest.drop(cut + 1).trim()
            }
            if (rest.isNotEmpty()) out += rest
        }
        return out
    }

    // ---- text -> speech -> output

    private fun speak(dir: File, threads: Int) {
        val voices = HashMap<Voice, Tts>()
        var mandarin: OfflineMandarinVoice? = null
        while (true) {
            val j = when (val w: Work = toSpeak.take()) {
                is Work.Load -> {
                    if (listOf(w.pair.mine, w.pair.theirs).any { it.code == "zh" }) {
                        if (mandarin == null) mandarin = OfflineMandarinVoice(context)
                        ui.update { it.copy(chineseVoice = mandarin?.available == true) }
                    } else { mandarin?.close(); mandarin = null; ui.update { it.copy(chineseVoice = false) } }
                    val languages = listOf(w.pair.mine, w.pair.theirs).filter { it.voice != null }.distinctBy { it.voice }
                    (voices.keys - languages.map { it.voice }.toSet()).forEach { voices.remove(it)!!.close() }
                    for (l in languages) voices.getOrPut(l.voice!!) {
                        (if (l.voice == Voice.Blue) BlueTts(dir, threads) else SupertonicTts(dir, threads)).also {
                            it.voice = settings.voice
                            it.synthesize("1, 2.", l.code) // the first run is slow
                        }
                    }
                    continue
                }
                is Job -> w
            }
            if (j.epoch != epoch.get()) continue
            if (j.to.code == "zh") {
                try {
                    val pcm = mandarin?.synthesize(j.text) { j.epoch != epoch.get() }
                    ui.update { it.copy(chineseVoice = mandarin?.available == true) }
                    if (pcm != null && pcm.isNotEmpty() && j.epoch == epoch.get())
                        toPlay.put(Clip(j.mine, false, pcm, j.epoch, j.at))
                } catch (ex: Exception) { Log.w(TAG, "offline Mandarin voice unavailable", ex) }
                continue
            }
            val tts = voices[j.to.voice] ?: continue // said before the languages changed
            try {
                tts.voice = ui.value.voice
                val speed = 1f + .08f * minOf(toSpeak.size, 3) // catch up with a fast speaker
                val began = System.nanoTime()
                val whole = tts.synthesize(j.text, j.to.code, speed = speed) { j.epoch != epoch.get() } ?: continue
                val pcm = if (j.live) trim(whole) else whole
                Log.i(TAG, "voice: ${whole.size * 10 / Tts.RATE / 10f} s, ${pcm.size * 10 / Tts.RATE / 10f} s without silence, made in ${(System.nanoTime() - began) / 1_000_000} ms")
                if (pcm.isNotEmpty()) toPlay.put(Clip(j.mine, j.live, pcm, j.epoch, j.at))
            } catch (e: Exception) { Log.e(TAG, "speech for '${j.text}'", e) }
        }
    }

    /** The parts of one sentence follow each other closely: without the silence the voice puts around each. */
    private fun trim(pcm: FloatArray): FloatArray {
        val first = pcm.indexOfFirst { abs(it) > .01f }
        if (first < 0) return FloatArray(0)
        val last = pcm.indexOfLast { abs(it) > .01f }
        return pcm.copyOfRange(maxOf(0, first - Tts.RATE / 50), minOf(pcm.size, last + Tts.RATE / 20))
    }

    private fun play() {
        while (true) {
            val c = toPlay.take()
            while (ui.value.talking && !(c.mine && c.live) && c.epoch == epoch.get()) Thread.sleep(10) // the translation waits for the release
            val loud = c.mine || !ui.value.headphones
            // on the speaker we cannot hear while we talk: let the other side finish first
            val patience = System.nanoTime() + 12_000_000_000L
            while (loud && !c.mine && c.epoch == epoch.get() && System.nanoTime() - heardAt < 700_000_000L && System.nanoTime() < patience) Thread.sleep(20)
            if (c.epoch != epoch.get()) continue
            Log.i(TAG, "first sound ${(System.nanoTime() - c.at) / 1_000_000} ms after the sentence, ${if (loud) "speaker" else "headphones"}")
            if (loud) muted = true
            ui.update { it.copy(speaking = true) }
            try { speaker.play(c.pcm, loud = c.mine) { c.epoch != epoch.get() } } catch (e: Exception) { Log.e(TAG, "playback", e) }
            if (toPlay.isEmpty()) {
                if (muted) Thread.sleep(150) // the room's echo
                muted = false
                ui.update { it.copy(speaking = false) }
            }
        }
    }
}

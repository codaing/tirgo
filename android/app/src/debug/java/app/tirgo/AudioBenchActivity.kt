package app.tirgo

import android.app.Activity
import android.os.Bundle
import android.os.Debug
import android.util.Log
import android.view.WindowManager
import app.tirgo.engine.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlin.math.max

/** Debug-only replay of 16 kHz mono signed little-endian PCM, paced in real time.
 * Uses the app's actual ASR, translation and English TTS; no microphone/playback.
 * Records TTS-ready latency, not acoustic playback latency. No transcript leaves device.
 */
class AudioBenchActivity : Activity() {
    private data class Turn(val id: Int, val audioMs: Long, val commitNs: Long, val text: String)
    private data class Result(val turn: Turn, val text: String, val model: String, val mtMs: Long, val queueMs: Long)
    private fun ms(ns: Long) = (System.nanoTime() - ns) / 1_000_000
    private fun pss() = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss / 1024
    private fun clean(s: String) = s.replace(Regex("[\\t\\r\\n]"), " ")
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        thread {
            try { runBenchmark() } catch (e: Throwable) { Log.e("TirgoAudioBench", "FAILED", e) }
            finally { Log.i("TirgoAudioBench", "DONE"); runOnUiThread { finish() } }
        }
    }
    private fun runBenchmark() {
        val dir = File(filesDir, "models")
        val bench = File(filesDir, "bench").apply { mkdirs() }
        val source = File(bench, "input.pcm")
        require(source.isFile && source.length() > 0 && source.length() % 2 == 0L)
        val high = intent.getBooleanExtra("high", false)
        val unlimited = intent.getBooleanExtra("unlimited", false)
        val limitSeconds = intent.getIntExtra("seconds", 0).coerceAtLeast(0)
        val output = File(bench, if (high) "high.tsv" else "fast.tsv")
        val asrThreads = Native.pinBigCores()
        val recognizer = Native.asrLoad(File(dir, "zh.tzf").path, File(dir, "silero_vad.onnx").path, asrThreads)
        check(recognizer != 0L)
        val session = Native.asrOpen(recognizer, "zh", 4)
        check(session != 0L)
        val mtQueue = LinkedBlockingQueue<Turn>()
        val voiceQueue = LinkedBlockingQueue<Result>()
        val stop = Turn(-1, 0, 0, "")
        val failure = AtomicReference<Throwable?>(null)
        val ready = java.util.concurrent.CountDownLatch(2)
        var maxMtQueue = 0
        var count = 0
        val mt = thread(name = "bench-translate") {
            var translator = 0L
            var quality: QualityTranslator? = null
            try {
                val n = Native.pinTranslationCores()
                val core = Native.mtCore(File(dir, "core.ttpack").path)
                translator = Native.mtLoad(core, dir.path, "zh", "en", n)
                check(translator != 0L)
                if (high) quality = QualityTranslator(File(dir, "Hy-MT3-1.8B-Q4_K_M.gguf"), n)
                Log.i("TirgoAudioBench", "MT ready threads=$n high=$high PSS=${pss()} MB")
                ready.countDown()
                while (true) {
                    val turn = mtQueue.take()
                    if (turn.id < 0) break
                    val queueMs = ms(turn.commitNs)
                    val began = System.nanoTime()
                    val budget = if (unlimited) 0 else DeviceQuality.remainingMs(queueMs, high)
                    val better = if (quality != null && (unlimited || budget >= 300)) quality.translate(turn.text, "en", budget) else ""
                    val text = better.ifBlank { Native.mtTranslate(translator, turn.text, 4, 0) }
                    voiceQueue.put(Result(turn, text, if (better.isNotBlank()) "Q4" else "tiny", ms(began), queueMs))
                }
            } catch (e: Throwable) { failure.compareAndSet(null, e) }
            finally {
                quality?.close()
                if (translator != 0L) Native.mtFree(translator)
                ready.countDown()
                voiceQueue.offer(Result(stop, "", "", 0, 0))
            }
        }
        val voice = thread(name = "bench-voice") {
            try {
                val n = Native.pinBigCores()
                BlueTts(dir, n).use { tts ->
                    tts.voice = "noa"
                    tts.synthesize("One, two.", "en")
                    output.bufferedWriter().use { out ->
                        out.appendLine("id\taudio_ms\tqueue_ms\tmt_ms\ttts_ms\ttts_ready_ms\tvoice_audio_ms\tmodel\tpss_mb\tsource\ttranslation")
                        ready.countDown()
                        while (true) {
                            val r = voiceQueue.take()
                            if (r.turn.id < 0) break
                            val began = System.nanoTime()
                            var samples = 0L
                            var firstReady = -1L
                            // Match app sentence boundaries, limit long pieces for responsive speech.
                            val chunks = r.text.split(Regex("(?<=[.!?…])\\s+")).flatMap { sentence ->
                                val pieces = mutableListOf<String>()
                                var s = sentence.trim()
                                val max = if (high) 90 else 160
                                while (s.length > max) {
                                    val k = s.lastIndexOf(' ', max).takeIf { it > 0 } ?: max
                                    pieces.add(s.take(k).trim()); s = s.drop(k).trim()
                                }
                                if (s.isNotBlank()) pieces.add(s)
                                pieces
                            }
                            for (chunk in chunks) {
                                val pcm = tts.synthesize(chunk, "en") ?: continue
                                if (pcm.isNotEmpty() && firstReady < 0) firstReady = ms(r.turn.commitNs)
                                samples += pcm.size
                            }
                            out.appendLine(listOf(r.turn.id, r.turn.audioMs, r.queueMs, r.mtMs, ms(began), firstReady, samples*1000/Tts.RATE, r.model, pss(), clean(r.turn.text), clean(r.text)).joinToString("\t"))
                            out.flush()
                        }
                    }
                }
            } catch (e: Throwable) { failure.compareAndSet(null, e) }
            finally { ready.countDown() }
        }
        try {
            check(ready.await(120, java.util.concurrent.TimeUnit.SECONDS)) { "Model warmup timed out" }
            failure.get()?.let { throw it }
            val start = System.nanoTime()
            var samples = 0L
            var asrNs = 0L
            fun events(s: String) {
                s.lineSequence().filter { it.startsWith("C\t") }.forEach {
                    val text = it.drop(2).trim()
                    if (text.isNotBlank()) {
                        mtQueue.put(Turn(++count, samples / 16, System.nanoTime(), text))
                        maxMtQueue = max(maxMtQueue, mtQueue.size)
                    }
                }
            }
            source.inputStream().buffered().use { input ->
                val bytes = ByteArray(1280)
                val pcm = FloatArray(640)
                while (limitSeconds == 0 || samples < limitSeconds * 16000L) {
                    failure.get()?.let { throw it }
                    var size = 0
                    while (size < bytes.size) {
                        val read = input.read(bytes, size, bytes.size - size)
                        if (read < 0) break
                        if (read == 0) continue
                        size += read
                    }
                    if (size == 0) break
                    val n = size / 2
                    if (n == 0) break
                    val b = ByteBuffer.wrap(bytes, 0, n*2).order(ByteOrder.LITTLE_ENDIAN)
                    for (i in 0 until n) pcm[i] = b.short / 32768f
                    samples += n
                    val sleep = samples / 16 - ms(start)
                    if (sleep > 0) Thread.sleep(sleep)
                    val at = System.nanoTime()
                    events(Native.asrPush(session, pcm, n))
                    asrNs += System.nanoTime() - at
                }
            }
            events(Native.asrFinish(session))
            Log.i("TirgoAudioBench", "audio_ms=${samples/16} asr_compute_ms=${asrNs/1000000} commits=$count max_mt_queue=$maxMtQueue wall_ms=${ms(start)}")
        } finally {
            mtQueue.offer(stop)
            mt.join()
            voice.join()
            Native.asrFree(recognizer)
        }
        failure.get()?.let { throw it }
        Log.i("TirgoAudioBench", "results=${output.name}")
    }
}

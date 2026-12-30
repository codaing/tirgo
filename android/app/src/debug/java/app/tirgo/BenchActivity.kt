package app.tirgo

import android.app.Activity
import android.os.Bundle
import android.os.Debug
import android.util.Log
import android.view.WindowManager
import app.tirgo.engine.BlueTts
import app.tirgo.engine.Tts
import app.tirgo.engine.Native
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

/** Speed and memory of every stage on the phone: adb shell am start -n app.tirgo/.BenchActivity */
class BenchActivity : Activity() {
    private fun log(s: String) = Log.i("TirgoBench", s)
    private fun <T> time(name: String, f: () -> T): T {
        val t = System.nanoTime()
        return f().also { log("$name: ${(System.nanoTime() - t) / 1_000_000} ms") }
    }
    private fun pss() = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss / 1024

    internal fun wav(f: File): FloatArray {
        val b = f.readBytes()
        var at = 12 // walk the chunks to "data"
        while (String(b, at, 4) != "data") at += 8 + ByteBuffer.wrap(b, at + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
        val s = ByteBuffer.wrap(b, at + 8, b.size - at - 8).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return FloatArray(s.remaining()) { s.get(it) / 32768f }
    }
    private fun save(f: File, a: FloatArray) {
        val b = ByteBuffer.allocate(44 + a.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + a.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(Tts.RATE).putInt(Tts.RATE * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(a.size * 2)
        a.forEach { b.putShort((it * 32767).toInt().toShort()) }
        f.writeBytes(b.array())
    }

    private fun asr(name: String, models: Long, lang: String, pcm: FloatArray): String {
        val s = Native.asrOpen(models, lang, 4)
        val t = System.nanoTime()
        val out = StringBuilder()
        var at = 0
        while (at < pcm.size) {
            val n = minOf(1600, pcm.size - at)
            Native.asrPush(s, pcm.copyOfRange(at, at + n), n).lines().filter { it.startsWith("C") }
                .forEach { log("  commit at ${(at + n) / 16} ms: ${it.drop(2)}"); out.append(it.drop(2)).append(' ') }
            at += n
        }
        Native.asrFinish(s).lines().filter { it.startsWith("C") }.forEach { log("  commit at end: ${it.drop(2)}"); out.append(it.drop(2)) }
        val ms = (System.nanoTime() - t) / 1e6
        log("$name: %.0f ms for %.1f s audio, RTF %.3f".format(ms, pcm.size / 16000.0, ms / (pcm.size / 16.0)))
        return out.toString().trim()
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        thread {
            try { run() } catch (e: Throwable) { Log.e("TirgoBench", "failed", e) }
            log("DONE"); finish()
        }
    }

    private fun run() {
        val dir = File(filesDir, "models")
        val bench = File(filesDir, "bench").apply { mkdirs() }
        val big = Native.pinBigCores()
        log("big cores $big, start ${pss()} MB")
        val vad = File(dir, "silero_vad.onnx").path
        val en = time("load asr en") { Native.asrLoad(File(dir, "en-es-it-pt.tzf").path, vad, big) }
        val he = time("load asr he") { Native.asrLoad(File(dir, "he.tzf").path, vad, big) }
        log("after asr ${pss()} MB")
        val core = Native.mtCore(File(dir, "core.ttpack").path)
        val enHe = time("load mt") { Native.mtLoad(core, dir.path, "en", "he", big) }
        val heEn = Native.mtLoad(core, dir.path, "he", "en", big)
        log("after mt ${pss()} MB")
        val enText = asr("asr en", en, "en", wav(File(bench, "en.wav")))
        val heText = asr("asr he", he, "he", wav(File(bench, "he.wav")))
        for (beam in listOf(1, 4)) {
            log("  " + time("mt en-he beam $beam") { Native.mtTranslate(enHe, enText, beam, 0) })
            log("  " + time("mt he-en beam $beam") { Native.mtTranslate(heEn, heText, beam, 0) })
        }
        log("  " + time("mt short") { Native.mtTranslate(enHe, "Go straight until the big square.", 4, 0) })
        val tts = time("load tts") { BlueTts(dir, big).apply { voice = "noa" } }
        log("after tts ${pss()} MB")
        val heS = "לך ישר עד הכיכר הגדולה, ואז פנה שמאלה בבית המרקחת."
        val enS = "Do you know how to get there on foot? I have an important meeting in twenty minutes."
        time("g2p he") { log("  " + tts.phonemes(heS, "he")) }
        time("g2p en") { log("  " + tts.phonemes(enS, "en")) }
        for ((lang, s) in listOf("he" to heS, "en" to enS)) for (steps in listOf(8, 8, 5, 4)) {
            val t = System.nanoTime()
            val a = tts.synthesize(s, lang, steps)!!
            val ms = (System.nanoTime() - t) / 1e6
            log("tts $lang $steps steps: %.0f ms for %.2f s audio, RTF %.2f".format(ms, a.size / 44100.0, ms / (a.size / 44.1)))
            save(File(bench, "tts_${lang}_$steps.wav"), a)
            if (steps == 8) { // is it intelligible? listen to it with the recognizer
                val low = FloatArray((a.size / 2.75625).toInt()) { i -> val x = i * 2.75625; val k = x.toInt(); ((k - 1)..(k + 1)).map { a.getOrElse(it) { 0f } }.average().toFloat() }
                asr("round trip $lang", if (lang == "he") he else en, lang, low + FloatArray(16000))
            }
        }
        log("end ${pss()} MB")
    }
}

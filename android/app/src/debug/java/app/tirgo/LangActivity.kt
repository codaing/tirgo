package app.tirgo

import android.app.Activity
import android.os.Bundle
import android.util.Log
import app.tirgo.engine.BlueTts
import app.tirgo.engine.SupertonicTts
import app.tirgo.engine.Voice
import app.tirgo.engine.Lang
import app.tirgo.engine.Native
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

/**
 * Every language: translate English sentences into it, speak them, and recognize the speech again.
 * `--es text "One.|Two."` replaces the sentences, `--es voice noa` the voice. The audio is saved as files/bench/out/<n>-<language>.wav.
 */
class LangActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        thread { try { run() } catch (e: Throwable) { Log.e("TirgoBench", "failed", e) }; Log.i("TirgoBench", "DONE"); finish() }
    }

    private fun run() {
        val dir = File(filesDir, "models")
        val n = Native.pinBigCores()
        val core = Native.mtCore(File(dir, "core.ttpack").path)
        val who = intent.getStringExtra("voice") ?: "adam"
        val blue by lazy { BlueTts(dir, n).apply { voice = who } }
        val supertonic by lazy { SupertonicTts(dir, n).apply { voice = who } }
        val only = intent.getStringExtra("langs")?.split(",")
        val out = File(filesDir, "bench/out").apply { mkdirs() }
        for ((i, text) in (intent.getStringExtra("text") ?: "I have a meeting at 10 and I need 25 euros.").split("|").withIndex()) for (l in Lang.all.filter { it.voice != null && (only == null || it.code in only) && File(dir, "${it.code}.ttpack").exists() }) {
            val said = if (l == Lang.English) text else {
                val t = Native.mtLoad(core, dir.path, "en", l.code, n)
                Native.mtTranslate(t, text, 4, 0).also { Native.mtFree(t) }
            }
            val began = System.nanoTime()
            val a = (if (l.voice == Voice.Blue) blue else supertonic).synthesize(said, l.code)!!
            val ms = (System.nanoTime() - began) / 1_000_000
            save(File(out, "$i-${l.code}.wav"), a)
            val low = FloatArray((a.size / 2.75625).toInt()) { i -> val k = (i * 2.75625).toInt(); ((k - 1)..(k + 1)).map { a.getOrElse(it) { 0f } }.average().toFloat() }
            val m = Native.asrLoad(File(dir, "${l.asr}.tzf").path, File(dir, "silero_vad.onnx").path, n)
            val s = Native.asrOpen(m, l.code, 4)
            Native.asrFree(m)
            val heard = (Native.asrPush(s, low, low.size) + Native.asrFinish(s)).lines().filter { it.startsWith("C") }.joinToString(" ") { it.drop(2) }
            Log.i("TirgoBench", "${l.code} %.1fs made in $ms ms".format(a.size / 44100f))
            Log.i("TirgoBench", "  said:  $said")
            Log.i("TirgoBench", "  heard: $heard")
        }
    }

    private fun save(f: File, pcm: FloatArray) {
        val b = ByteBuffer.allocate(44 + pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + pcm.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(44100).putInt(88200).putShort(2).putShort(16).put("data".toByteArray()).putInt(pcm.size * 2)
        for (v in pcm) b.putShort((v.coerceIn(-1f, 1f) * 32767).toInt().toShort())
        f.writeBytes(b.array())
    }
}

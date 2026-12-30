package app.tirgo.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.text.Normalizer
import java.util.Random
import kotlin.math.abs
import kotlin.math.ceil
import org.json.JSONArray
import org.json.JSONObject

/** BlueTTS V3 on ONNX Runtime: text -> 44.1 kHz mono audio. */
class BlueTts(private val dir: File, voice: String, threads: Int = 4) {
    companion object {
        const val RATE = 44100
        private const val FRAME = 3072 // samples per latent frame
        private const val LATIN = """[A-Za-z][A-Za-z0-9'’.\-]*(?:\s+[A-Za-z][A-Za-z0-9'’.\-]*)*"""
    }

    private val env = OrtEnvironment.getEnvironment()
    private val options = ortOptions(threads)
    private fun open(dir: File, name: String) = env.createSession(File(dir, name).path, options)
    private val duration = open(dir, "duration_predictor_style.onnx")
    private val encoder = open(dir, "text_encoder.onnx")
    private val flow = open(dir, "vector_estimator.int8.onnx")
    private val vocoder = open(dir, "vocoder.onnx")
    private val hebrew by lazy { HebrewG2p(env, File(dir, "renikud.onnx").path) }
    private val others = Native.g2pLoad(dir.path) // reads each language's files when it is first spoken
    private val ids = JSONObject(File(dir, "vocab.json").readText()).getJSONObject("char_to_id").let { o ->
        o.keys().asSequence().filter { it.length == 1 }.associate { it[0] to o.getLong(it) }
    }
    private lateinit var style: JSONObject
    private lateinit var ttl: OnnxTensor
    private lateinit var dp: OnnxTensor
    var voice = ""
        set(name) {
            if (name == field) return
            style = JSONObject(File(dir, "$name.json").readText())
            ttl = tensor(floats(style.getJSONObject("style_ttl")), 1, 50, 256)
            dp = tensor(floats(style.getJSONObject("style_dp")), 1, 8, 16)
            field = name
        }

    init { this.voice = voice }

    private fun floats(o: JSONObject): FloatArray {
        val out = ArrayList<Float>()
        fun walk(a: JSONArray) { for (i in 0 until a.length()) when (val x = a.get(i)) { is JSONArray -> walk(x); else -> out += (x as Number).toFloat() } }
        walk(o.getJSONArray("data"))
        return out.toFloatArray()
    }

    private fun tensor(a: FloatArray, vararg shape: Long) = OnnxTensor.createTensor(env, FloatBuffer.wrap(a), shape)

    fun phonemes(text: String, lang: String): String {
        if (lang != "he") return Native.g2p(others, text, lang)
        // Latin words inside Hebrew are read by the English G2P
        val s = HebrewNumbers.expand(text)
        val out = StringBuilder()
        var at = 0
        for (m in Regex(LATIN).findAll(s)) {
            out.append(hebrew.phonemize(s.substring(at, m.range.first))).append(Native.g2p(others, m.value, "en"))
            at = m.range.last + 1
        }
        return out.append(hebrew.phonemize(s.substring(at))).toString()
    }

    /** What the model was trained on: a port of blue_onnx/ipa_text.py. */
    private fun encode(ipa: String, lang: String): LongArray {
        var t = Normalizer.normalize(ipa.trim(), Normalizer.Form.NFD)
        for ((a, b) in listOf("“" to "\"", "”" to "\"", "‘" to "'", "’" to "'", "–" to "-", "—" to "-", "_" to " ")) t = t.replace(a, b)
        t = t.replace(Regex(" ([,.!?;:'])"), "$1")
        if (lang == "he") t = t.replace('r', 'ʁ').replace('g', 'ɡ')
        t = t.replace("t͡s", "ʦ").replace("t͡ʃ", "ʧ").replace("tʃ", "ʧ").replace("d͡ʒ", "ʤ").replace("dʒ", "ʤ").replace("d͡z", "ʣ").replace("dz", "ʣ")
        t = if (lang == "he") t.replace("ʦ", "ts") else t.replace(Regex("""ts(?=\W|$)"""), "ʦ")
        t = t.replace(Regex("\\s+"), " ").trim()
        if (t.isNotEmpty() && t.last() !in ".!?;:,'\")]}…") t += "."
        return "<$lang>$t</$lang>".map { ids[it] ?: 0L }.toLongArray()
    }

    /** One sentence (up to about 300 phonemes). [cancelled] is checked between steps; null when it stopped. */
    fun synthesize(text: String, lang: String, steps: Int = 8, speed: Float = 1f, cancelled: () -> Boolean = { false }): FloatArray? {
        val ipa = phonemes(text, lang)
        if (ipa.none { it.isLetter() }) return FloatArray(0)
        val tokens = encode(ipa, lang)
        val n = tokens.size.toLong()
        val open = ArrayList<AutoCloseable>()
        fun <T : AutoCloseable> T.keep() = also { open += it }
        try {
            val textIds = OnnxTensor.createTensor(env, LongBuffer.wrap(tokens), longArrayOf(1, n)).keep()
            val textMask = tensor(FloatArray(tokens.size) { 1f }, 1, 1, n).keep()
            val seconds = duration.run(mapOf("text_ids" to textIds, "style_dp" to dp, "text_mask" to textMask))
                .use { (it[0] as OnnxTensor).floatBuffer.get(0) } /
                (speed * style.optJSONObject("speed_scale")?.optDouble(lang, 1.0).let { it ?: 1.0 }.toFloat())
            val emb = encoder.run(mapOf("text_ids" to textIds, "style_ttl" to ttl, "text_mask" to textMask)).keep()[0] as OnnxTensor
            val frames = ceil(seconds * RATE / FRAME).toInt().coerceAtLeast(1)
            val rnd = Random()
            var x = FloatArray(144 * frames) { rnd.nextGaussian().toFloat() }
            val latentMask = tensor(FloatArray(frames) { 1f }, 1, 1, frames.toLong()).keep()
            val total = tensor(floatArrayOf(steps.toFloat()), 1).keep()
            val cfg = tensor(floatArrayOf(4f), 1).keep()
            for (step in 0 until steps) {
                if (cancelled()) return null
                tensor(x, 1, 144, frames.toLong()).use { latent ->
                    tensor(floatArrayOf(step.toFloat()), 1).use { now ->
                        flow.run(mapOf("noisy_latent" to latent, "text_emb" to emb, "style_ttl" to ttl, "latent_mask" to latentMask,
                            "text_mask" to textMask, "current_step" to now, "total_step" to total, "cfg_scale" to cfg))
                            .use { r -> x = (r[0] as OnnxTensor).floatBuffer.let { b -> FloatArray(b.remaining()).also(b::get) } }
                    }
                }
            }
            if (cancelled()) return null
            val wav = tensor(x, 1, 144, frames.toLong()).use { z ->
                vocoder.run(mapOf("latent" to z)).use { r -> (r[0] as OnnxTensor).floatBuffer.let { b -> FloatArray(b.remaining()).also(b::get) } }
            }
            val peak = wav.maxOf { abs(it) }
            if (peak > .95f) for (i in wav.indices) wav[i] *= .95f / peak
            return wav
        } finally { open.asReversed().forEach(AutoCloseable::close) }
    }
}

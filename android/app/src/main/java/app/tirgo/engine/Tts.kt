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

/**
 * Text -> 44.1 kHz mono audio on ONNX Runtime. BlueTTS V3 and Supertonic 3 have the same four stages; they differ in how
 * text becomes token ids, and in the files.
 */
abstract class Tts(private val dir: File, prefix: String, durationFile: String, flowFile: String, threads: Int) : AutoCloseable {
    companion object {
        const val RATE = 44100
        private const val FRAME = 3072 // samples per latent frame
    }

    protected val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private val options = ortOptions(threads)
    private fun open(name: String) = env.createSession(File(dir, name).path, options)
    private val duration = open(durationFile)
    private val encoder = open("${prefix}_text_encoder.onnx")
    private val flow = open(flowFile)
    private val vocoder = open("${prefix}_vocoder.onnx")

    /** Null when there is nothing to say. */
    protected abstract fun tokens(text: String, lang: String): LongArray?
    protected open fun voiceFile(name: String) = name

    private lateinit var style: JSONObject
    private lateinit var ttl: OnnxTensor
    private lateinit var dp: OnnxTensor
    /** "noa" or "adam": a woman or a man. */
    var voice = ""
        set(name) {
            if (name == field) return
            style = JSONObject(File(dir, "${voiceFile(name)}.json").readText())
            ttl = tensor(floats(style.getJSONObject("style_ttl")), 1, 50, 256)
            dp = tensor(floats(style.getJSONObject("style_dp")), 1, 8, 16)
            field = name
        }

    private fun floats(o: JSONObject): FloatArray {
        val out = ArrayList<Float>()
        fun walk(a: JSONArray) { for (i in 0 until a.length()) when (val x = a.get(i)) { is JSONArray -> walk(x); else -> out += (x as Number).toFloat() } }
        walk(o.getJSONArray("data"))
        return out.toFloatArray()
    }

    private fun tensor(a: FloatArray, vararg shape: Long) = OnnxTensor.createTensor(env, FloatBuffer.wrap(a), shape)

    /** One sentence (up to about 300 letters). [cancelled] is checked between steps; null when it stopped. */
    fun synthesize(text: String, lang: String, steps: Int = 8, speed: Float = 1f, cancelled: () -> Boolean = { false }): FloatArray? {
        val tokens = tokens(text, lang) ?: return FloatArray(0)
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
                            "text_mask" to textMask, "current_step" to now, "total_step" to total) + if ("cfg_scale" in flow.inputNames) mapOf("cfg_scale" to cfg) else emptyMap())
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

    override fun close() {
        listOf(duration, encoder, flow, vocoder).forEach(OrtSession::close)
        if (voice != "") { ttl.close(); dp.close() }
    }
}

/** Hebrew, English, Spanish, Italian, German and Russian, from phonemes. */
class BlueTts(dir: File, threads: Int) : Tts(dir, "blue", "duration_predictor_style.onnx", "vector_estimator.int8.onnx", threads) {
    private companion object {
        private const val LATIN = """[A-Za-z][A-Za-z0-9'’.\-]*(?:\s+[A-Za-z][A-Za-z0-9'’.\-]*)*"""
    }

    private val hebrew by lazy { HebrewG2p(env, File(dir, "renikud.onnx").path) }
    private val others = Native.g2pLoad(dir.path) // reads each language's files when it is first spoken
    private val ids = JSONObject(File(dir, "vocab.json").readText()).getJSONObject("char_to_id").let { o ->
        o.keys().asSequence().filter { it.length == 1 }.associate { it[0] to o.getLong(it) }
    }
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

    override fun tokens(text: String, lang: String): LongArray? = phonemes(text, lang).takeIf { p -> p.any { it.isLetter() } }?.let { encode(it, lang) }
}

/** The other languages, straight from their letters. A port of the text part of supertonic/py/helper.py. */
class SupertonicTts(dir: File, threads: Int) : Tts(dir, "super", "super_duration_predictor.onnx", "super_vector_estimator.onnx", threads) {
    private val ids = JSONArray(File(dir, "unicode_indexer.json").readText()).let { a -> IntArray(a.length(), a::getInt) }
    override fun voiceFile(name: String) = if (name == "adam") "M1" else "F1"

    override fun tokens(text: String, lang: String): LongArray? {
        if (text.none { it.isLetterOrDigit() }) return null
        var t = Normalizer.normalize(text, Normalizer.Form.NFKD)
        for ((a, b) in listOf("“" to "\"", "”" to "\"", "‘" to "'", "’" to "'", "´" to "'", "`" to "'", "–" to "-", "‑" to "-", "—" to "-")) t = t.replace(a, b)
        t = t.replace(Regex("[_\\[\\]|/#→←]"), " ").replace(Regex(" ([,.!?;:'])"), "$1").replace(Regex("\\s+"), " ").trim()
        if (t.last() !in ".!?;:,'\")]}…。」』】〉》›»") t += "."
        return "<$lang>$t</$lang>".map { ids[it.code] }.filter { it >= 0 }.map { it.toLong() }.toLongArray()
    }
}

package app.tirgo.engine

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.LongBuffer
import java.text.Normalizer
import org.json.JSONArray
import org.json.JSONObject

internal fun ortOptions(threads: Int) = OrtSession.SessionOptions().apply {
    setIntraOpNumThreads(threads)
    // the emulator on a Mac reports SME2 but cannot run it
    if (android.os.Build.HARDWARE == "ranchu") addConfigEntry("mlas.disable_kleidiai", "1")
}

/** ReNikud: unpointed Hebrew -> IPA. A port of renikud-rs (CC BY 4.0). */
class HebrewG2p(private val env: OrtEnvironment, path: String) {
    private val session = env.createSession(path, ortOptions(2))
    private val meta = session.metadata.customMetadata
    private val vocab = JSONObject(meta.getValue("vocab")).let { o ->
        o.keys().asSequence().filter { it.length == 1 }.associate { it[0] to o.getLong(it) }
    }
    private val consonants = strings("consonant_vocab")
    private val vowels = strings("vowel_vocab")
    private val allowed = JSONObject(meta.getValue("letter_consonant_mask")).let { o ->
        o.keys().asSequence().associate { it[0] to o.getJSONArray(it).ints() }
    }
    private val geresh = JSONObject(meta["geresh_map"] ?: "{}").let { o ->
        o.keys().asSequence().associate { it[0] to o.getString(it) }
    }
    private val cls = meta.getValue("cls_token_id").toLong()
    private val sep = meta.getValue("sep_token_id").toLong()

    private fun strings(key: String) = JSONObject(meta.getValue(key)).let { o ->
        o.keys().asSequence().associate { it.toInt() to o.getString(it) }
    }

    private fun JSONArray.ints() = IntArray(length()) { getInt(it) }

    fun phonemize(input: String): String {
        val text = Normalizer.normalize(input, Normalizer.Form.NFD)
            .map { when (it) { '׳', '`', '´', '’', '‘' -> '\''; '״', '“', '”' -> '"'; else -> it } }
            .filterNot { it in '\u0591'..'\u05C7' && it != '־' } // points and accents
            .joinToString("").replace('־', ' ')
        if (text.none { it in 'א'..'ת' }) return text
        val n = text.length + 2
        val ids = LongArray(n) { if (it == 0) cls else if (it == n - 1) sep else vocab[text[it - 1]] ?: 0L }
        val shape = longArrayOf(1, n.toLong())
        OnnxTensor.createTensor(env, LongBuffer.wrap(ids), shape).use { idT ->
            OnnxTensor.createTensor(env, LongBuffer.wrap(LongArray(n) { 1 }), shape).use { maskT ->
                session.run(mapOf("input_ids" to idT, "attention_mask" to maskT)).use { r ->
                    fun logits(name: String): Array<FloatArray> {
                        @Suppress("UNCHECKED_CAST")
                        return (r.get(name).get().value as Array<Array<FloatArray>>)[0]
                    }
                    return decode(text, logits("consonant_logits"), logits("vowel_logits"), logits("stress_logits"))
                }
            }
        }
    }

    private fun decode(t: String, con: Array<FloatArray>, vow: Array<FloatArray>, str: Array<FloatArray>): String {
        // one stress per word: its most likely letter
        val stressed = HashSet<Int>()
        var i = 0
        while (i < t.length) {
            if (t[i].isWhitespace()) { i++; continue }
            var end = i
            while (end < t.length && !t[end].isWhitespace()) end++
            stressed += (i until end).maxBy { str[it + 1][1] }
            i = end
        }
        val out = StringBuilder()
        for ((k, c) in t.withIndex()) {
            if (c !in 'א'..'ת') { if (c != '\'' && c != '"') out.append(c); continue }
            val cl = con[k + 1]
            val cid = allowed[c]?.maxBy { cl[it] } ?: cl.indices.maxBy { cl[it] }
            val next = t.getOrNull(k + 1)
            val consonant = if (next == '\'' && c in geresh) geresh.getValue(c) else consonants[cid] ?: "∅"
            val vowel = vowels[vow[k + 1].let { v -> v.indices.maxBy { v[it] } }] ?: "∅"
            val stress = if (k in stressed) "ˈ" else ""
            if (c == 'ח' && vowel == "a" && (next == null || !next.isLetter())) out.append(stress).append("aχ")
            else {
                if (consonant != "∅") out.append(consonant)
                out.append(stress)
                if (vowel != "∅") out.append(vowel)
            }
        }
        return out.toString()
    }
}

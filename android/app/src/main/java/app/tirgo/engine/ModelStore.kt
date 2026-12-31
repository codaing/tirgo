package app.tirgo.engine

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import org.json.JSONArray

/** The model files: uses what is already on the phone and downloads only what is missing or damaged. */
class ModelStore(context: Context) {
    class Model(val name: String, val url: String, val gzip: Boolean, val download: Long, val size: Long, val sha256: String,
        /** The languages that need it; empty: always needed. */
        val langs: Set<String>)

    val dir = File(context.filesDir, "models").apply { mkdirs() }
    private val verified = context.getSharedPreferences("models", Context.MODE_PRIVATE)
    private val all = JSONArray(context.assets.open("models.json").bufferedReader().readText()).let { a ->
        List(a.length()) { a.getJSONObject(it) }.map {
            Model(it.getString("name"), it.getString("url"), it.getBoolean("gzip"), it.getLong("download"), it.getLong("size"), it.getString("sha256"),
                it.getJSONArray("langs").let { l -> List(l.length()) { i -> l.getString(i) }.toSet() })
        }
    }

    private val qualityModel = Model(
        "Hy-MT3-1.8B-Q4_K_M.gguf",
        "https://huggingface.co/tencent/Hy-MT3-1.8B-GGUF/resolve/02969629feae5b30a9c084179517a5de188f8862/Hy-MT3-1.8B-Q4_K_M.gguf",
        false, 1348432160L, 1348432160L,
        "bae6e591103654ff43ef0de7d1492f6e6df1f955505f6bb2cc52e86fc399a942", setOf("en", "zh")
    )

    /** Hashes each file once; after that its size is enough. */
    fun missing(langs: Set<String>, quality: Boolean = false): List<Model> = (all.filter { it.langs.isEmpty() || it.langs.any(langs::contains) } + if (quality && langs == setOf("en", "zh")) listOf(qualityModel) else emptyList()).filterNot { m ->
        val f = File(dir, m.name)
        f.length() == m.size && (verified.getString(m.name, null) == m.sha256 || (hash(f) == m.sha256).also { if (it) markVerified(m) })
    }

    /** MB still to download for [lang] itself. */
    fun downloadMb(lang: String): Int = (all.filter { lang in it.langs && File(dir, it.name).length() != it.size }.sumOf { it.download } / 1_000_000).toInt()

    private fun markVerified(m: Model) = verified.edit().putString(m.name, m.sha256).apply()

    private fun hash(f: File): String {
        val d = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { s -> val b = ByteArray(1 shl 18); while (true) { val n = s.read(b); if (n < 0) break; d.update(b, 0, n) } }
        return d.digest().joinToString("") { "%02x".format(it) }
    }

    /** Files that an earlier version of the app used. */
    fun removeOld() {
        val names = all.map { it.name }.toSet() + qualityModel.name
        dir.listFiles()?.filter { it.name.removeSuffix(".part") !in names }?.forEach(File::delete)
    }

    /** Bytes still to be freed for [models]: the files, plus the packed copy of the largest while it is unpacked. */
    fun lacking(models: List<Model>): Long {
        val have = models.sumOf { File(dir, it.name + ".part").length() }
        return models.sumOf { it.size } + (models.filter { it.gzip }.maxOfOrNull { it.download } ?: 0) - have + 50_000_000 - dir.usableSpace
    }

    fun download(models: List<Model>, progress: (Float) -> Unit) {
        val total = models.sumOf { it.download }.toFloat()
        var before = 0L
        var received = false
        for (m in models) {
            val part = File(dir, m.name + ".part")
            var failures = 0
            while (true) {
                val had = part.length()
                try { fetch(m, part) { progress((before + it) / total) }; break } catch (e: IOException) {
                    if (part.length() > had) { failures = 0; received = true }
                    // a short loss of the network should not stop it; without any network say so soon
                    if (++failures > (if (received) 6 else 1)) throw e
                    Thread.sleep(minOf(2000L shl failures, 30_000L))
                }
            }
            received = true
            val tmp = File(dir, m.name + ".tmp")
            if (m.gzip) { GZIPInputStream(part.inputStream()).use { i -> tmp.outputStream().use { i.copyTo(it, 1 shl 18) } }; part.delete() }
            else part.renameTo(tmp)
            if (hash(tmp) != m.sha256) { tmp.delete(); throw IOException("${m.name}: checksum mismatch") }
            if (!tmp.renameTo(File(dir, m.name))) throw IOException("${m.name}: cannot save")
            markVerified(m)
            before += m.download
        }
    }

    /** Continues a partial download. */
    private fun fetch(m: Model, part: File, progress: (Long) -> Unit) {
        if (part.length() > m.download) part.delete()
        if (part.length() == m.download) return
        val c = URL(m.url).openConnection() as HttpURLConnection
        c.connectTimeout = 15_000; c.readTimeout = 30_000
        c.setRequestProperty("Accept-Encoding", "identity")
        if (part.length() > 0) c.setRequestProperty("Range", "bytes=${part.length()}-")
        try {
            if (c.responseCode !in 200..299) throw IOException("${m.name}: HTTP ${c.responseCode}")
            val append = c.responseCode == HttpURLConnection.HTTP_PARTIAL
            var at = if (append) part.length() else 0L
            c.inputStream.use { i -> FileOutputStream(part, append).use { o ->
                val b = ByteArray(1 shl 16)
                while (true) { val n = i.read(b); if (n < 0) break; o.write(b, 0, n); at += n; progress(at) }
            } }
        } finally { c.disconnect() }
        if (part.length() != m.download) throw IOException("${m.name}: incomplete download")
    }
}

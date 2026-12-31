package app.tirgo.engine

import java.io.File

internal fun Pair.isChineseEnglish() = setOf(mine.code, theirs.code) == setOf("en", "zh")

/** Only accessed by the translation thread. UTF-8 bytes preserve supplementary Unicode. */
internal object QualityNative {
    init { System.loadLibrary("tirgo_quality") }
    external fun load(path: ByteArray, threads: Int): Long
    external fun translate(handle: Long, text: ByteArray, toChinese: Boolean, budgetMs: Int): ByteArray
    external fun free(handle: Long)
}

internal class QualityTranslator(file: File, threads: Int) : AutoCloseable {
    private var handle = QualityNative.load(file.path.toByteArray(Charsets.UTF_8), threads.coerceIn(1, 4))
    init { check(handle != 0L) { "Cannot load high-quality translation model" } }
    fun translate(text: String, target: String, budgetMs: Int): String {
        check(handle != 0L)
        val result = QualityNative.translate(handle, text.toByteArray(Charsets.UTF_8), target == "zh", budgetMs)
            .toString(Charsets.UTF_8).trim()
        return result.takeUnless { it.contains('\uFFFD') || it.contains("<｜hy_") }.orEmpty()
    }
    override fun close() {
        if (handle != 0L) { QualityNative.free(handle); handle = 0L }
    }
}

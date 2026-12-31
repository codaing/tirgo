package app.tirgo.engine

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** Bounded RIFF WAV parser for PCM Android synthesis output; downmix and resample. */
internal object MandarinWave {
    fun decode(bytes: ByteArray, targetRate: Int): FloatArray? {
        if (bytes.size < 44 || bytes.size > 8_000_000 || targetRate !in 8000..48000) return null
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        fun tag(at: Int) = String(bytes, at, 4, Charsets.US_ASCII)
        if (tag(0) != "RIFF" || tag(8) != "WAVE") return null
        var at = 12
        var rate = 0; var channels = 0; var format = 0; var bits = 0
        var data = 0; var len = 0
        while (at <= bytes.size - 8) {
            val n = b.getInt(at + 4)
            if (n < 0 || n > bytes.size - at - 8) return null
            val start = at + 8
            when (tag(at)) {
                "fmt " -> if (n >= 16) {
                    format = b.getShort(start).toInt()
                    channels = b.getShort(start + 2).toInt()
                    rate = b.getInt(start + 4)
                    bits = b.getShort(start + 14).toInt()
                }
                "data" -> { data = start; len = n }
            }
            at = start + n + (n and 1)
        }
        val width = when {
            format == 1 && bits == 16 -> 2
            format == 1 && bits == 8 -> 1
            format == 3 && bits == 32 -> 4
            else -> return null
        }
        if (channels !in 1..2 || rate !in 8000..48000 || data == 0) return null
        val count = len / (channels * width)
        if (count <= 0 || count.toLong() * targetRate / rate > 2_000_000) return null
        val mono = FloatArray(count) { i ->
            var sum = 0f
            for (c in 0 until channels) {
                val offset = data + (i * channels + c) * width
                sum += when (width) {
                    1 -> ((bytes[offset].toInt() and 255) - 128) / 128f
                    2 -> b.getShort(offset).toInt() / 32768f
                    else -> b.getFloat(offset).takeIf { it.isFinite() }?.coerceIn(-1f,1f) ?: 0f
                }
            }
            sum / channels
        }
        if (rate == targetRate) return mono
        val size = (count.toDouble() * targetRate / rate).roundToInt().coerceAtLeast(1)
        return FloatArray(size) { i ->
            val pos = i.toDouble() * rate / targetRate
            val lo = pos.toInt().coerceAtMost(count - 1)
            val hi = (lo + 1).coerceAtMost(count - 1)
            val frac = (pos - lo).toFloat()
            mono[lo] + (mono[hi] - mono[lo]) * frac
        }
    }
}

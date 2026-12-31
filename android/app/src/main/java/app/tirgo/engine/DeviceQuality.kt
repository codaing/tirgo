package app.tirgo.engine

internal object DeviceQuality {
    const val GIB = 1073741824L
    fun choose(auto: Boolean, chineseEnglish: Boolean, total: Long, available: Long, threshold: Long,
               lowMemory: Boolean, lowRam: Boolean): Boolean =
        auto && chineseEnglish && !lowMemory && !lowRam && total >= 6 * GIB &&
            available >= maxOf(3 * GIB, threshold + 2 * GIB)
    fun underPressure(available: Long, threshold: Long, lowMemory: Boolean): Boolean =
        lowMemory || available < maxOf(GIB, threshold + GIB / 2)
    fun remainingMs(ageMs: Long): Int = (4000L - ageMs.coerceAtLeast(0)).coerceIn(0, 4000).toInt()
}

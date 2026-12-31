package app.tirgo.engine

internal object DeviceQuality {
    const val GIB = 1073741824L
    fun choose(mode: String, chineseEnglish: Boolean, total: Long, available: Long, threshold: Long,
               lowMemory: Boolean, lowRam: Boolean): Boolean =
        chineseEnglish && (mode == "force" || (mode == "auto" && !lowMemory && !lowRam && total >= 6 * GIB &&
            available >= maxOf(3 * GIB, threshold + 2 * GIB)))
    fun underPressure(available: Long, threshold: Long, lowMemory: Boolean): Boolean =
        lowMemory || available < maxOf(GIB, threshold + GIB / 2)
    fun remainingMs(ageMs: Long, force: Boolean = false): Int {
        val limit = if (force) 12_000L else 4_000L
        return (limit - ageMs.coerceAtLeast(0)).coerceIn(0, limit).toInt()
    }
}

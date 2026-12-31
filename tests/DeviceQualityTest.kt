package app.tirgo.engine
import java.nio.ByteBuffer
import java.nio.ByteOrder
fun main() {
    val g = DeviceQuality.GIB
    check(!DeviceQuality.choose("auto", true, 4*g, 3*g, g/4, false, false))
    check(!DeviceQuality.choose("auto", true, 8*g, 2*g, g/4, false, false))
    check(DeviceQuality.choose("auto", true, 8*g, 4*g, g/4, false, false))
    check(!DeviceQuality.choose("fast", true, 12*g, 8*g, g/4, false, false))
    check(!DeviceQuality.choose("auto", false, 12*g, 8*g, g/4, false, false))
    check(!DeviceQuality.choose("auto", true, 12*g, 8*g, g/4, true, false))
    check(!DeviceQuality.choose("auto", true, 12*g, 8*g, g/4, false, true))
    check(DeviceQuality.underPressure(g/2, g/4, false))
    check(!DeviceQuality.underPressure(2*g, g/4, false))
    check(DeviceQuality.remainingMs(3000) == 1000)
    check(DeviceQuality.remainingMs(5000) == 0)
    val b=ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN)
    b.put("RIFF".toByteArray()).putInt(40).put("WAVEfmt ".toByteArray()).putInt(16)
        .putShort(1).putShort(1).putInt(22050).putInt(44100).putShort(2).putShort(16)
        .put("data".toByteArray()).putInt(4).putShort(0).putShort(16384)
    check(MandarinWave.decode(b.array(), 44100)?.size == 4)
    check(MandarinWave.decode(ByteArray(48), 44100) == null)
    check(DeviceQuality.choose("force", true, 4*g, 3*g/2, g/4, false, true))
    check(!DeviceQuality.choose("force", false, 4*g, 3*g/2, g/4, false, true))
    check(DeviceQuality.remainingMs(5000, true) == 7000)
    println("16 RAM, timeout and WAV checks passed")
}

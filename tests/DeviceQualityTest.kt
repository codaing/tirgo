package app.tirgo.engine
fun main() {
    val g = DeviceQuality.GIB
    check(!DeviceQuality.choose(true, true, 4*g, 3*g, g/4, false, false))
    check(!DeviceQuality.choose(true, true, 8*g, 2*g, g/4, false, false))
    check(DeviceQuality.choose(true, true, 8*g, 4*g, g/4, false, false))
    check(!DeviceQuality.choose(false, true, 12*g, 8*g, g/4, false, false))
    check(!DeviceQuality.choose(true, false, 12*g, 8*g, g/4, false, false))
    check(!DeviceQuality.choose(true, true, 12*g, 8*g, g/4, true, false))
    check(!DeviceQuality.choose(true, true, 12*g, 8*g, g/4, false, true))
    check(DeviceQuality.underPressure(g/2, g/4, false))
    check(!DeviceQuality.underPressure(2*g, g/4, false))
    check(DeviceQuality.remainingMs(3000) == 1000)
    check(DeviceQuality.remainingMs(5000) == 0)
    println("11 RAM and timeout checks passed")
}

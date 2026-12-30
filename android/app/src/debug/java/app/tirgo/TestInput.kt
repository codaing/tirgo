package app.tirgo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.tirgo.engine.Engine
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Plays files/bench/<file>.wav (16 kHz mono) into the engine in real time in place of the microphone; no file: microphone. */
class TestInput : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        i.getStringExtra("updates")?.let { app.tirgo.update.Updater.get(c).run { source = it; look() }; return }
        val name = i.getStringExtra("file")
        if (name == null) { Engine.get(c).testInput = null; return }
        if (i.getBooleanExtra("headphones", false)) Engine.get(c).pretendHeadphones()
        val b = File(c.filesDir, "bench/$name.wav").readBytes()
        val from = (12 until b.size - 4).first { String(b, it, 4) == "data" } + 8
        val s = ByteBuffer.wrap(b, from, b.size - from).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        Engine.get(c).testInput = { buf ->
            Thread.sleep(buf.size / 16L)
            for (k in buf.indices) buf[k] = if (s.hasRemaining()) s.get() / 32768f else 0f
        }
    }
}

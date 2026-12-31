package app.tirgo.engine

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Uses only an installed, non-network Mandarin voice; PCM follows existing audio routing. */
internal class OfflineMandarinVoice(private val context: Context) : AutoCloseable {
    private val initialized = CountDownLatch(1)
    private val ok = AtomicBoolean(false)
    private val tts = TextToSpeech(context.applicationContext) { status ->
        ok.set(status == TextToSpeech.SUCCESS)
        initialized.countDown()
    }
    val available: Boolean
        get() = try {
            initialized.await(2, TimeUnit.SECONDS) && ok.get() && select()
        } catch (_: Exception) { false }
    private fun select(): Boolean {
        val voice = tts.voices?.filter { it.locale.language == "zh" && !it.isNetworkConnectionRequired &&
            "notInstalled" !in it.features.orEmpty() }
            ?.sortedWith(compareByDescending<android.speech.tts.Voice> { it.locale.country == "CN" }
                .thenByDescending { it.quality })?.firstOrNull() ?: return false
        return tts.setVoice(voice) == TextToSpeech.SUCCESS
    }
    fun synthesize(text: String, cancelled: () -> Boolean): FloatArray? {
        if (!available || cancelled()) return null
        val file = File.createTempFile("mandarin-", ".wav", context.cacheDir)
        val id = UUID.randomUUID().toString()
        val done = CountDownLatch(1)
        val success = AtomicBoolean(false)
        try {
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) { if (utteranceId == id) { success.set(true); done.countDown() } }
                @Deprecated("Deprecated in Android")
                override fun onError(utteranceId: String?) { if (utteranceId == id) done.countDown() }
            })
            if (tts.synthesizeToFile(text, null, file, id) != TextToSpeech.SUCCESS) return null
            val deadline = System.nanoTime() + 8_000_000_000L
            while (!done.await(50, TimeUnit.MILLISECONDS)) {
                if (cancelled() || System.nanoTime() >= deadline) { tts.stop(); return null }
            }
            if (!success.get() || cancelled() || file.length() !in 44L..8_000_000L) return null
            return MandarinWave.decode(file.readBytes(), Tts.RATE)
        } finally { file.delete() }
    }
    override fun close() { tts.stop(); tts.shutdown() }
}

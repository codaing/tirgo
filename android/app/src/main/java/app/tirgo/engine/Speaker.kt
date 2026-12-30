package app.tirgo.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack

/** Plays speech to the headphones, or to the phone's speaker even while headphones are connected. */
class Speaker(context: Context, private val onRoute: (headphones: Boolean) -> Unit) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributes).build()
    private val headphoneTypes = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_USB_HEADSET)

    private var quietSince = 0L

    init {
        audio.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(d: Array<AudioDeviceInfo>) = onRoute(headphones() != null)
            override fun onAudioDevicesRemoved(d: Array<AudioDeviceInfo>) = onRoute(headphones() != null)
        }, null)
    }

    private fun outputs() = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    fun headphones(): AudioDeviceInfo? = outputs().firstOrNull { it.type in headphoneTypes }

    /** Blocks until everything was heard, or [cancelled]. */
    fun play(pcm: FloatArray, loud: Boolean, cancelled: () -> Boolean) {
        val device = (if (loud) null else headphones()) ?: outputs().firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        val format = AudioFormat.Builder().setSampleRate(BlueTts.RATE).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
        val track = AudioTrack.Builder().setAudioAttributes(attributes).setAudioFormat(format).setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(BlueTts.RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT), BlueTts.RATE)).build()
        audio.requestAudioFocus(focus)
        try {
            track.preferredDevice = device
            track.play()
            // Bluetooth links swallow the first moments after silence
            val asleep = System.nanoTime() - quietSince > 1_000_000_000L
            val lead = FloatArray(BlueTts.RATE * (if (device?.type in headphoneTypes && asleep) 200 else 40) / 1000)
            val all = lead + pcm + FloatArray(BlueTts.RATE / 10)
            var at = 0
            while (at < all.size && !cancelled()) {
                val n = track.write(all, at, minOf(BlueTts.RATE / 20, all.size - at), AudioTrack.WRITE_BLOCKING)
                if (n <= 0) break
                at += n
            }
            val deadline = System.nanoTime() + 2_000_000_000L
            while (!cancelled() && track.playbackHeadPosition < at && System.nanoTime() < deadline) Thread.sleep(10)
            if (cancelled()) { track.pause(); track.flush() }
        } finally {
            track.release()
            quietSince = System.nanoTime()
            audio.abandonAudioFocusRequest(focus)
        }
    }
}

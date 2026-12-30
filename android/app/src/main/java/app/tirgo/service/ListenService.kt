package app.tirgo.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.PowerManager
import android.util.Log
import app.tirgo.MainActivity
import app.tirgo.R
import app.tirgo.engine.Engine
import app.tirgo.inAppLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Keeps listening while the screen is off or another app is in front. */
class ListenService : Service() {
    companion object {
        private const val STOP = "stop"
        fun start(c: Context) { c.startForegroundService(Intent(c, ListenService::class.java)) }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val wake by lazy { getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tirgo:listen") }

    override fun attachBaseContext(c: Context) = super.attachBaseContext(c.inAppLanguage())

    override fun onBind(i: Intent?) = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        val engine = Engine.get(this)
        if (i?.action == STOP) { engine.autoListen = false; engine.setListening(false); stopSelf(); return START_NOT_STICKY }
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("listen", getString(R.string.listening), NotificationManager.IMPORTANCE_LOW))
        try {
            startForeground(1, notification(null), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (e: RuntimeException) { // the screen was closed in the meantime
            Log.w("Tirgo", "cannot listen in the background", e)
            engine.setListening(false)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!wake.isHeld) {
            @Suppress("WakelockTimeout") wake.acquire() // released with the service
            scope.launch {
                engine.state.map { s -> s.lines.lastOrNull { it.done }?.target }.distinctUntilChanged()
                    .collect { getSystemService(NotificationManager::class.java).notify(1, notification(it)) }
            }
            scope.launch { engine.state.map { it.listening }.distinctUntilChanged().collect { if (!it) stopSelf() } }
        }
        return START_NOT_STICKY
    }

    private fun notification(text: String?): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, ListenService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, "listen").setSmallIcon(R.drawable.ic_notification).setContentTitle(text ?: getString(R.string.listening))
            .setContentIntent(open).setOngoing(true).setShowWhen(false)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(Notification.Action.Builder(null, getString(R.string.stop), stop).build()).build()
    }

    /** Swiped away from the recent apps: that means stop. Only the screen or another app in front keeps it going. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        Engine.get(this).run { release(); setListening(false) }
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        if (wake.isHeld) wake.release()
        super.onDestroy()
    }
}

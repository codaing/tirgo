package app.tirgo.service

import android.app.ActivityManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.util.Log
import app.tirgo.MainActivity
import app.tirgo.R
import app.tirgo.engine.Engine
import app.tirgo.engine.Phase
import app.tirgo.engine.UiState
import app.tirgo.inAppLanguage
import app.tirgo.ui.languageName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Keeps the model download alive outside the app, with its progress in a notification. The engine does the downloading. */
class DownloadService : Service() {
    companion object {
        private const val PROGRESS = 2
        const val RESULT = 3 // also "updated": opening the app clears it
        fun start(c: Context) { c.startForegroundService(Intent(c, DownloadService::class.java)) }
        fun clearResult(c: Context) = c.getSystemService(NotificationManager::class.java).cancel(RESULT)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val wake by lazy { getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "tirgo:download") }
    private val manager by lazy { getSystemService(NotificationManager::class.java) }

    override fun attachBaseContext(c: Context) = super.attachBaseContext(c.inAppLanguage())

    override fun onBind(i: Intent?) = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        manager.createNotificationChannel(NotificationChannel("download", getString(R.string.download), NotificationManager.IMPORTANCE_LOW))
        manager.createNotificationChannel(NotificationChannel("ready", getString(R.string.ready_title), NotificationManager.IMPORTANCE_DEFAULT))
        val state = Engine.get(this).state
        try {
            startForeground(PROGRESS, progress(state.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } catch (e: RuntimeException) { // the download still runs while the app is open
            Log.w("Tirgo", "cannot download in the background", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (wake.isHeld) return START_NOT_STICKY
        wake.acquire(6 * 3600_000L)
        fun busy(s: UiState) = s.phase == Phase.Downloading || s.phase == Phase.Loading
        scope.launch {
            state.takeWhile(::busy).map { it.phase to (it.progress * 100).toInt() }.distinctUntilChanged().conflate().collect {
                manager.notify(PROGRESS, progress(state.value))
                delay(400) // Android drops notifications that change too often
            }
            val end = state.first { !busy(it) }
            stopForeground(STOP_FOREGROUND_REMOVE)
            if (!onScreen()) manager.notify(RESULT, result(end.phase == Phase.Ready))
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun onScreen() = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState).importance ==
        ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND

    private fun builder(channel: String) = Notification.Builder(this, channel).setSmallIcon(R.drawable.ic_notification).setShowWhen(false)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))

    private fun progress(s: UiState): Notification {
        val percent = if (s.phase == Phase.Loading) 100 else (s.progress * 100).toInt()
        val b = builder("download").setOngoing(true).setOnlyAlertOnce(true)
            .setContentTitle(getString(R.string.download_notification, languageName(s.pair.mine), languageName(s.pair.theirs)))
            .setContentText(if (s.phase == Phase.Loading) getString(R.string.almost_ready) else "$percent%")
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        if (Build.VERSION.SDK_INT >= 36) {
            // a Live Update: the progress is also in the status bar and on the lock screen
            b.setStyle(Notification.ProgressStyle().setProgress(percent)
                .setProgressSegments(listOf(Notification.ProgressStyle.Segment(100).setColor(0xFF4A74FF.toInt()))))
                .setShortCriticalText("$percent%")
            b.extras.putBoolean("android.requestPromotedOngoing", true)
        } else b.setProgress(100, percent, false)
        return b.build()
    }

    private fun result(ok: Boolean) = builder("ready").setAutoCancel(true)
        .setContentTitle(getString(if (ok) R.string.ready_title else R.string.stopped_title))
        .setContentText(getString(if (ok) R.string.ready_body else R.string.stopped_body)).build()

    /** Android allows this kind of service six hours a day. */
    override fun onTimeout(startId: Int, type: Int) = stopSelf()

    override fun onDestroy() {
        scope.cancel()
        if (wake.isHeld) wake.release()
        super.onDestroy()
    }
}

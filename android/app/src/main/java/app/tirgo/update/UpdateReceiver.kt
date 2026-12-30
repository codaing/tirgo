package app.tirgo.update

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import app.tirgo.BuildConfig
import app.tirgo.MainActivity
import app.tirgo.R
import app.tirgo.engine.Engine
import app.tirgo.engine.ModelStore
import app.tirgo.engine.Settings
import app.tirgo.inAppLanguage
import app.tirgo.service.DownloadService
import kotlin.concurrent.thread

class UpdateReceiver : BroadcastReceiver() {
    companion object { const val RESULT = "app.tirgo.UPDATE_RESULT" }

    override fun onReceive(context: Context, i: Intent) {
        val updater = Updater.get(context)
        when (i.action) {
            RESULT -> when (i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_SUCCESS -> Unit
                PackageInstaller.STATUS_PENDING_USER_ACTION -> { // Android wants to ask first
                    updater.failed("needs a confirmation")
                    @Suppress("DEPRECATION") val ask = i.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                    if (updater.visible && ask != null) context.startActivity(ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                else -> updater.failed(i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
            }
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                if (updater.installed()) notifyUpdated(context.inAppLanguage())
                // a version with new models gets them now, not when the user is already without internet
                val s = Settings(context)
                val wait = goAsync()
                thread {
                    try {
                        if (updater.state.value.on == true && s.welcomed && ModelStore(context).missing(setOf(s.pair.mine.code, s.pair.theirs.code)).isNotEmpty())
                            Engine.get(context).downloadMissing { DownloadService.start(context) }
                    } finally { wait.finish() }
                }
            }
        }
    }

    private fun notifyUpdated(c: Context) {
        val m = c.getSystemService(NotificationManager::class.java)
        m.createNotificationChannel(NotificationChannel("updates", c.getString(R.string.updates), NotificationManager.IMPORTANCE_DEFAULT))
        m.notify(DownloadService.RESULT, Notification.Builder(c, "updates").setSmallIcon(R.drawable.ic_notification).setAutoCancel(true)
            .setContentTitle(c.getString(R.string.updated_title, BuildConfig.VERSION_NAME)).setContentText(c.getString(R.string.updated_body))
            .setContentIntent(PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build())
    }
}

package com.yogeshpaliyal.hisab

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.yogeshpaliyal.hisab.platform.BackgroundSync
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps Hisab syncing with roommates' phones when the app isn't on screen. Android only allows
 * that from a foreground service, which must show a notification; it's silent and low priority.
 * Type "connectedDevice": the service exists to stay connected to nearby phones.
 */
class SyncService : Service() {
    private val scope = MainScope()
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = AppHolder.get(this)
        createChannel()
        // Must call startForeground soon after startForegroundService, even if we then stop.
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, notification(app.syncingGroup.value?.name),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0,
        )
        if (!app.backgroundSync.value || app.device.value == null || app.groups.value.isEmpty()) {
            stopSelf()
            return START_NOT_STICKY
        }
        app.resumeSync()
        if (!watching) {
            watching = true
            scope.launch {
                app.syncingGroup.collect { group ->
                    getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification(group?.name))
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun createChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "Background sync", NotificationManager.IMPORTANCE_MIN).apply {
            description = "Shown while Hisab keeps your group in sync with roommates' phones"
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun notification(groupName: String?) = NotificationCompat.Builder(this, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_stat_hisab)
        .setContentTitle(groupName?.let { "Syncing $it" } ?: "Hisab sync is on")
        .setContentText("Swapping updates with roommates nearby. Turn off on the Sync tab.")
        .setOngoing(true)
        .setSilent(true)
        .setPriority(NotificationCompat.PRIORITY_MIN)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
        .setContentIntent(
            PendingIntent.getActivity(
                this, 0, Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )
        .build()

    companion object {
        private const val CHANNEL_ID = "sync"
        private const val NOTIFICATION_ID = 1
    }
}

class AndroidBackgroundSync(context: Context) : BackgroundSync {
    private val context = context.applicationContext

    override fun start() {
        runCatching { ContextCompat.startForegroundService(context, Intent(context, SyncService::class.java)) }
    }

    override fun stop() {
        context.stopService(Intent(context, SyncService::class.java))
    }
}

/** Starts background sync again after the phone restarts or Hisab updates. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            AppHolder.get(context).ensureBackgroundSync()
        }
    }
}

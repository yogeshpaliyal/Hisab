package com.yogeshpaliyal.hisab

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.yogeshpaliyal.hisab.platform.ChangeNotifier

/**
 * "Bala edited Dinner: amount ₹900.00 → ₹1,200.00": what roommates changed, after a sync.
 * One notification per group, updated as more changes arrive, cleared when the group opens.
 */
class AndroidChangeNotifier(context: Context) : ChangeNotifier {
    private val context = context.applicationContext
    private val manager = this.context.getSystemService(NotificationManager::class.java)

    init {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Changes from roommates", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Expenses your roommates added, edited or deleted, after a sync"
            },
        )
    }

    override fun show(groupId: String, groupName: String, lines: List<String>) {
        val title = if (lines.size == 1) groupName else "$groupName · ${lines.size} changes"
        val style = NotificationCompat.InboxStyle().setBigContentTitle(title)
        lines.takeLast(MAX_LINES).forEach { style.addLine(it) }
        if (lines.size > MAX_LINES) style.setSummaryText("+${lines.size - MAX_LINES} earlier")
        val open = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPEN_GROUP, groupId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_hisab)
            .setContentTitle(title)
            .setContentText(lines.last())
            .setStyle(style)
            .setNumber(lines.size)
            .setAutoCancel(true)
            .setOnlyAlertOnce(false)
            .setContentIntent(
                PendingIntent.getActivity(
                    context, groupId.hashCode(), open,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                ),
            )
            .build()
        // Without the notification permission (Android 13+, declined) this is a no-op.
        runCatching { manager.notify(NOTIFICATION_TAG, groupId.hashCode(), notification) }
    }

    override fun clear(groupId: String) {
        manager.cancel(NOTIFICATION_TAG, groupId.hashCode())
    }

    private companion object {
        const val CHANNEL_ID = "changes"
        const val NOTIFICATION_TAG = "changes"
        const val MAX_LINES = 6
    }
}

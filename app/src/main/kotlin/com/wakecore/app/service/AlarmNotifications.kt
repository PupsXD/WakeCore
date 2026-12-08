package com.wakecore.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import com.wakecore.app.R
import com.wakecore.app.ui.ringing.AlarmRingingActivity
import com.wakecore.app.ui.ringing.WakeUpCheckActivity

internal object AlarmNotifications {
    private const val CHANNEL_ID = "wakecore_alarm_v1"
    const val RINGING_ID = 101
    private const val CHECK_ID = 102

    fun ringingIntent(context: Context, alarmId: String): Intent =
        Intent(context, AlarmRingingActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)

    fun ringing(context: Context, alarmId: String, label: String): Notification =
        notification(
            context, ringingIntent(context, alarmId), label.ifBlank { context.getString(R.string.ringing_title) },
            context.getString(R.string.ringing_notification_body),
        )

    fun check(context: Context, alarmId: String, token: Long) {
        val intent = Intent(context, WakeUpCheckActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .setData(Uri.Builder().scheme("wakecore").authority("wake-up-check").appendPath(alarmId).build())
            .putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
            .putExtra(AlarmReceiver.EXTRA_TOKEN, token)
        manager(context).notify(
            alarmId, CHECK_ID,
            notification(
                context, intent, context.getString(R.string.wake_up_check_title),
                context.getString(R.string.wake_up_check_body),
            ),
        )
    }

    fun dismissCheck(context: Context, alarmId: String) = manager(context).cancel(alarmId, CHECK_ID)

    private fun notification(context: Context, intent: Intent, title: String, body: String): Notification {
        val channel = NotificationChannel(
            CHANNEL_ID, context.getString(R.string.alarm_channel_name), NotificationManager.IMPORTANCE_HIGH,
        )
        channel.setSound(null, null)
        channel.enableVibration(false)
        manager(context).createNotificationChannel(channel)
        val activity = PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(body)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setFullScreenIntent(activity, true)
            .setContentIntent(activity)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build()
    }

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)
}

package com.wakecore.app.domain.scheduler

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import com.wakecore.app.MainActivity
import com.wakecore.app.data.prefs.AlarmFollowUp
import com.wakecore.app.data.prefs.FollowUpKind
import com.wakecore.app.data.prefs.WakeCoreStore
import com.wakecore.app.domain.model.Alarm
import com.wakecore.app.service.AlarmReceiver
import java.time.ZonedDateTime

class AlarmScheduler(context: Context) {
    private val context = context.applicationContext
    private val manager = this.context.getSystemService(AlarmManager::class.java)
    private val store by lazy { WakeCoreStore.getInstance(this.context) }

    fun scheduleAlarm(alarm: Alarm) {
        if (!alarm.enabled) {
            cancelRegularAlarm(alarm.id)
            return
        }
        val trigger = NextTriggerCalculator.computeNextTriggerMillis(alarm, ZonedDateTime.now())
        schedule(trigger, operation(AlarmReceiver.ACTION_ALARM_TRIGGER, alarm.id, trigger))
    }

    fun cancelAlarm(alarmId: String) {
        cancelRegularAlarm(alarmId)
        cancelFollowUp(alarmId, FollowUpKind.QUEUED)
        cancelFollowUp(alarmId, FollowUpKind.SNOOZE)
        cancelWakeUpCheck(alarmId)
    }

    internal fun cancelRegularAlarm(alarmId: String) = cancel(AlarmReceiver.ACTION_ALARM_TRIGGER, alarmId)

    fun rescheduleAll(alarms: List<Alarm>) {
        alarms.forEach { alarm ->
            if (alarm.hour !in 0..23 || alarm.minute !in 0..59 || alarm.repeatDays.any { it !in 1..7 }) {
                Log.w(TAG, "Ignoring invalid schedule for alarm " + alarm.id)
                cancelRegularAlarm(alarm.id)
            } else {
                scheduleAlarm(alarm)
            }
        }
        val alarmIds = alarms.mapTo(mutableSetOf()) { it.id }
        store.followUps().forEach { timer ->
            if (timer.alarmId !in alarmIds) {
                cancelFollowUp(timer.alarmId, timer.kind)
                return@forEach
            }
            schedule(timer)
            if (timer.kind == FollowUpKind.WAKE_UP_TIMEOUT &&
                timer.triggerMillis > System.currentTimeMillis() &&
                store.activeRinging.value == null
            ) {
                AlarmReceiver.showWakeUpNotification(context, timer)
            }
        }
    }

    fun scheduleSnooze(alarm: Alarm, minutes: Int) {
        val used = store.activeRinging.value?.takeIf { it.alarmId == alarm.id }?.snoozeUsed ?: 0
        saveAndSchedule(AlarmFollowUp(alarm.id, FollowUpKind.SNOOZE, deadline(minutes), used + 1))
    }

    fun scheduleWakeUpCheck(alarmId: String, delayMinutes: Int) {
        val logId = store.wakeLogs.value.lastOrNull { it.alarmId == alarmId }?.id
        saveAndSchedule(AlarmFollowUp(alarmId, FollowUpKind.WAKE_UP_CHECK, deadline(delayMinutes), logId = logId))
    }

    fun cancelWakeUpCheck(alarmId: String) {
        cancelFollowUp(alarmId, FollowUpKind.WAKE_UP_CHECK)
        cancelFollowUp(alarmId, FollowUpKind.WAKE_UP_TIMEOUT)
        AlarmReceiver.dismissWakeUpNotification(context, alarmId)
    }

    internal fun beginWakeUpCheck(timer: AlarmFollowUp) {
        val timeout = timer.copy(
            kind = FollowUpKind.WAKE_UP_TIMEOUT,
            triggerMillis = System.currentTimeMillis() + 60_000,
        )
        saveAndSchedule(timeout)
        cancelFollowUp(timer.alarmId, timer.kind)
        AlarmReceiver.showWakeUpNotification(context, timeout)
    }

    internal fun cancelFollowUp(alarmId: String, kind: FollowUpKind) {
        store.removeFollowUp(alarmId, kind)
        cancel(action(kind), alarmId)
    }

    internal fun queueAlarm(alarmId: String) {
        saveAndSchedule(AlarmFollowUp(alarmId, FollowUpKind.QUEUED, deadline(1)))
    }

    internal fun defer(timer: AlarmFollowUp) {
        schedule(deadline(1), operation(action(timer.kind), timer.alarmId, timer.triggerMillis))
    }

    internal fun scheduleRecovery(alarmId: String, startedAtMillis: Long) {
        schedule(
            System.currentTimeMillis() + 1_000,
            operation(AlarmReceiver.ACTION_RESUME_RINGING, alarmId, startedAtMillis),
        )
    }

    private fun saveAndSchedule(timer: AlarmFollowUp) {
        store.saveFollowUp(timer)
        schedule(timer)
    }

    private fun schedule(timer: AlarmFollowUp) = schedule(
        timer.triggerMillis.coerceAtLeast(System.currentTimeMillis() + 1_000),
        operation(action(timer.kind), timer.alarmId, timer.triggerMillis),
    )

    private fun schedule(trigger: Long, operation: PendingIntent) {
        if (Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()) {
            val showIntent = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
            )
            try {
                manager.setAlarmClock(AlarmManager.AlarmClockInfo(trigger, showIntent), operation)
                return
            } catch (revoked: SecurityException) {
                Log.w(TAG, "Exact alarm authorization changed", revoked)
            }
        }
        Log.w(TAG, "Exact alarm unavailable, scheduling an inexact idle alarm")
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, operation)
    }

    private fun cancel(action: String, alarmId: String) {
        val operation = PendingIntent.getBroadcast(
            context, 0, intent(action, alarmId), PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        manager.cancel(operation)
        operation.cancel()
    }

    private fun operation(action: String, alarmId: String, token: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context, 0, intent(action, alarmId).putExtra(AlarmReceiver.EXTRA_TOKEN, token),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun intent(action: String, alarmId: String): Intent =
        Intent(context, AlarmReceiver::class.java).setAction(action)
            .setData(Uri.Builder().scheme("wakecore").authority("alarm").appendPath(alarmId).build())
            .putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)

    private fun deadline(minutes: Int) = System.currentTimeMillis() + minutes.coerceAtLeast(1) * 60_000L

    private fun action(kind: FollowUpKind): String = when (kind) {
        FollowUpKind.QUEUED -> AlarmReceiver.ACTION_QUEUED_TRIGGER
        FollowUpKind.SNOOZE -> AlarmReceiver.ACTION_SNOOZE_TRIGGER
        FollowUpKind.WAKE_UP_CHECK -> AlarmReceiver.ACTION_WAKE_UP_CHECK
        FollowUpKind.WAKE_UP_TIMEOUT -> AlarmReceiver.ACTION_WAKE_UP_TIMEOUT
    }

    private companion object {
        const val TAG = "WakeCoreScheduler"
    }
}

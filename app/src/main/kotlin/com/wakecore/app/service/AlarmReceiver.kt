package com.wakecore.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.wakecore.app.data.prefs.AlarmFollowUp
import com.wakecore.app.data.prefs.FollowUpKind
import com.wakecore.app.data.prefs.WakeCoreStore
import com.wakecore.app.domain.scheduler.AlarmScheduler

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra(EXTRA_ALARM_ID) ?: return
        val token = intent.getLongExtra(EXTRA_TOKEN, Long.MIN_VALUE)
        val store = WakeCoreStore.getInstance(context)
        val alarm = store.alarms.value.firstOrNull { it.id == id } ?: return
        val scheduler = AlarmScheduler(context)
        val active = store.activeRinging.value?.takeUnless { it.isTest }

        when (intent.action) {
            ACTION_ALARM_TRIGGER -> {
                if (!alarm.enabled) return
                if (alarm.repeatDays.isNotEmpty()) scheduler.scheduleAlarm(alarm)
                if (active?.alarmId == id) return
                // Keep a retry until the service has persisted the live ringing state.
                scheduler.queueAlarm(id)
                if (active == null) AlarmRingingService.dispatch(context, id)
            }
            ACTION_RESUME_RINGING -> {
                if (active?.alarmId == id && active.startedAtMillis == token) {
                    AlarmRingingService.dispatch(context, id, resume = true)
                }
            }
            ACTION_QUEUED_TRIGGER, ACTION_SNOOZE_TRIGGER, ACTION_WAKE_UP_CHECK, ACTION_WAKE_UP_TIMEOUT -> {
                val kind = when (intent.action) {
                    ACTION_QUEUED_TRIGGER -> FollowUpKind.QUEUED
                    ACTION_SNOOZE_TRIGGER -> FollowUpKind.SNOOZE
                    ACTION_WAKE_UP_CHECK -> FollowUpKind.WAKE_UP_CHECK
                    else -> FollowUpKind.WAKE_UP_TIMEOUT
                }
                val timer = store.followUps().firstOrNull {
                    it.alarmId == id && it.kind == kind && it.triggerMillis == token
                } ?: return
                if (kind == FollowUpKind.WAKE_UP_CHECK) {
                    if (active != null) scheduler.defer(timer) else scheduler.beginWakeUpCheck(timer)
                    return
                }
                if (kind == FollowUpKind.QUEUED && !alarm.enabled) {
                    scheduler.cancelFollowUp(id, kind)
                    return
                }
                if (active != null) {
                    scheduler.defer(timer)
                    return
                }
                scheduler.defer(timer)
                if (AlarmRingingService.dispatch(context, id, snoozeUsed = timer.snoozeUsed)) {
                    if (kind == FollowUpKind.WAKE_UP_TIMEOUT) updateCheckLog(store, timer, false)
                    // The service consumes the timer after persisting its new ringing state.
                }
            }
        }
    }

    companion object {
        const val ACTION_ALARM_TRIGGER = "com.wakecore.app.action.ALARM_TRIGGER"
        const val ACTION_WAKE_UP_CHECK = "com.wakecore.app.action.WAKE_UP_CHECK"
        internal const val ACTION_SNOOZE_TRIGGER = "com.wakecore.app.action.SNOOZE_TRIGGER"
        internal const val ACTION_QUEUED_TRIGGER = "com.wakecore.app.action.QUEUED_TRIGGER"
        internal const val ACTION_WAKE_UP_TIMEOUT = "com.wakecore.app.action.WAKE_UP_TIMEOUT"
        internal const val ACTION_RESUME_RINGING = "com.wakecore.app.action.RESUME_RINGING"
        const val EXTRA_ALARM_ID = "alarmId"
        internal const val EXTRA_TOKEN = "alarmToken"

        fun confirmWakeUpCheck(context: Context, alarmId: String, token: Long): Boolean {
            val store = WakeCoreStore.getInstance(context)
            val timer = store.followUps().firstOrNull {
                it.alarmId == alarmId && it.kind == FollowUpKind.WAKE_UP_TIMEOUT && it.triggerMillis == token
            } ?: return false
            if (System.currentTimeMillis() >= timer.triggerMillis) return false
            updateCheckLog(store, timer, true)
            AlarmScheduler(context).cancelWakeUpCheck(alarmId)
            return true
        }

        internal fun showWakeUpNotification(context: Context, timer: AlarmFollowUp) {
            try {
                AlarmNotifications.check(context, timer.alarmId, timer.triggerMillis)
            } catch (failure: SecurityException) {
                Log.w("WakeCoreReceiver", "Wake-up check notification denied", failure)
            }
        }

        internal fun dismissWakeUpNotification(context: Context, alarmId: String) =
            AlarmNotifications.dismissCheck(context, alarmId)

        private fun updateCheckLog(store: WakeCoreStore, timer: AlarmFollowUp, passed: Boolean) {
            val log = store.wakeLogs.value.firstOrNull { it.id == timer.logId } ?: return
            store.recordWakeLog(log.copy(wakeUpCheckPassed = passed))
        }
    }
}

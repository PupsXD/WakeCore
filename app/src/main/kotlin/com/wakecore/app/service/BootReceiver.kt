package com.wakecore.app.service

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.wakecore.app.data.prefs.WakeCoreStore
import com.wakecore.app.domain.scheduler.AlarmScheduler

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action !in RESCHEDULE_ACTIONS) return
        val store = WakeCoreStore.getInstance(context)
        val scheduler = AlarmScheduler(context)
        scheduler.rescheduleAll(store.alarms.value)
        val active = store.activeRinging.value ?: return
        if (AlarmRingingService.isRinging.value) return
        if (active.isTest || store.alarms.value.none { it.id == active.alarmId }) {
            store.setActiveRinging(null)
            return
        }
        // Android 15 restricts media playback foreground starts from boot broadcasts.
        val bootRestricted = Build.VERSION.SDK_INT >= 35 &&
            (action == Intent.ACTION_LOCKED_BOOT_COMPLETED || action == Intent.ACTION_BOOT_COMPLETED)
        if (bootRestricted || !AlarmRingingService.dispatch(context, active.alarmId, resume = true)) {
            scheduler.scheduleRecovery(active.alarmId, active.startedAtMillis)
        }
    }

    private companion object {
        val RESCHEDULE_ACTIONS = setOf(
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
        )
    }
}

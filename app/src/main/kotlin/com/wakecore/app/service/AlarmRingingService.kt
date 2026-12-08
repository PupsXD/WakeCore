package com.wakecore.app.service

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.wakecore.app.data.prefs.FollowUpKind
import com.wakecore.app.data.prefs.WakeCoreStore
import com.wakecore.app.domain.model.ActiveRingingState
import com.wakecore.app.domain.model.Alarm
import com.wakecore.app.domain.model.SoundItem
import com.wakecore.app.domain.model.WakeLog
import com.wakecore.app.domain.scheduler.AlarmScheduler
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AlarmRingingService : Service() {
    private val store by lazy { WakeCoreStore.getInstance(this) }
    private val scheduler by lazy { AlarmScheduler(this) }
    private val audio by lazy { AlarmAudioEngine(this) }
    private val power by lazy { getSystemService(PowerManager::class.java) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var wakeLock: PowerManager.WakeLock? = null
    private var snapBack: Job? = null
    private var soundObserver: Job? = null
    private var session: ActiveRingingState? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_COMPLETE_ALARM -> complete(
                intent.getIntExtra(EXTRA_SQUATS, 0), intent.getIntExtra(EXTRA_STEPS, 0),
                intent.getStringExtra(EXTRA_EXPECTED_ALARM_ID),
                intent.getStringExtra(EXTRA_EXPECTED_SESSION_ID),
                intent.getLongExtra(EXTRA_EXPECTED_SESSION_STARTED_AT, Long.MIN_VALUE),
                intent.getBooleanExtra(EXTRA_EXPECTED_TEST, false),
            )
            ACTION_SNOOZE_ALARM -> snooze(
                intent.getStringExtra(EXTRA_EXPECTED_ALARM_ID),
                intent.getStringExtra(EXTRA_EXPECTED_SESSION_ID),
                intent.getLongExtra(EXTRA_EXPECTED_SESSION_STARTED_AT, Long.MIN_VALUE),
            )
            ACTION_MISSION_ADVANCED -> advance(intent.getIntExtra(EXTRA_MISSION_INDEX, 0))
            ACTION_MISSION_COMPLETED -> recordMissionCompletion(
                intent.getStringExtra(EXTRA_EXPECTED_ALARM_ID),
                intent.getStringExtra(EXTRA_EXPECTED_SESSION_ID),
                intent.getLongExtra(EXTRA_EXPECTED_SESSION_STARTED_AT, Long.MIN_VALUE),
                intent.getIntExtra(EXTRA_MISSION_INDEX, -1),
                intent.getStringExtra(EXTRA_MISSION_ID).orEmpty(),
                intent.getIntExtra(EXTRA_SQUATS, 0), intent.getIntExtra(EXTRA_STEPS, 0),
            )
            ACTION_ENFORCE_VOLUME -> audio.enforceVolume()
            ACTION_START_RINGING, null -> {
                try {
                    begin(intent)
                } finally {
                    if (intent != null) startInFlight.set(false)
                }
            }
        }
        if (session == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun begin(intent: Intent?) {
        val stored = store.activeRinging.value
        val resume = intent == null || intent.getBooleanExtra(EXTRA_RESUME, false)
        val isTest = intent?.getBooleanExtra(EXTRA_TEST, false) == true
        if (isTest && !resume && stored?.isTest == false) return
        val id = if (resume) stored?.alarmId else intent.getStringExtra(AlarmReceiver.EXTRA_ALARM_ID)
        val alarm = store.alarms.value.firstOrNull { it.id == id } ?: return
        val previous = session
        if (previous != null && (!previous.isTest || isTest)) return
        val next = if (resume) {
            stored?.takeUnless { it.isTest } ?: return
        } else {
            ActiveRingingState(
                alarmId = alarm.id, isTest = isTest,
                startedAtMillis = maxOf(System.currentTimeMillis(), (stored?.startedAtMillis ?: 0L) + 1L),
                snoozeUsed = intent.getIntExtra(EXTRA_SNOOZE_USED, 0),
            )
        }

        startForeground(AlarmNotifications.RINGING_ID, AlarmNotifications.ringing(this, alarm.id, alarm.label))
        store.setActiveRinging(next)
        session = next
        if (!next.isTest) {
            scheduler.cancelFollowUp(alarm.id, FollowUpKind.SNOOZE)
            scheduler.cancelFollowUp(alarm.id, FollowUpKind.QUEUED)
            scheduler.cancelWakeUpCheck(alarm.id)
        }
        if (wakeLock == null) {
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WakeCore:Ringing").apply {
                setReferenceCounted(false)
                acquire()
            }
        }
        mutableActiveAlarm.value = alarm
        mutableIsRinging.value = true
        audio.start(alarm, next.currentMissionIndex)
        soundObserver?.cancel()
        soundObserver = scope.launch { audio.currentSound.collect { mutableCurrentSound.value = it } }
        snapBack?.cancel()
        snapBack = scope.launch {
            while (isActive) {
                delay(2_000)
                val settings = store.settings.value
                if (settings.homeSnapBackEnabled && !isActivityForeground.get() && power.isInteractive) {
                    val guard = WakeCoreAccessibilityService.connectedGuard.takeIf { settings.accessibilityGuardEnabled }
                    bringRingingActivityForward(guard ?: this@AlarmRingingService, alarm.id)
                }
            }
        }
    }

    private fun advance(index: Int) {
        val current = session ?: return
        val alarm = activeAlarm.value ?: return
        if (index !in (current.currentMissionIndex + 1)..alarm.missions.size) return
        store.updateActiveMissionIndex(index)
        session = current.copy(currentMissionIndex = index)
        audio.advanceForMission(index)
    }

    private fun recordMissionCompletion(
        expectedAlarmId: String?, expectedSessionId: String?, expectedStartedAtMillis: Long,
        index: Int, missionId: String, squats: Int, steps: Int,
    ) {
        val current = session ?: return
        if (expectedAlarmId != current.alarmId || expectedSessionId != current.sessionId || expectedStartedAtMillis != current.startedAtMillis) return
        val alarm = activeAlarm.value ?: return
        val expected = alarm.missions.getOrNull(current.currentMissionIndex) ?: return
        if (index != current.currentMissionIndex || missionId != expected.id) return
        val updated = if (current.isTest) {
            store.updateActiveMissionIndex(index + 1)
            store.activeRinging.value ?: return
        } else {
            if (!store.recordMissionCompletion(index, missionId, squats, steps)) return
            store.activeRinging.value ?: return
        }
        session = updated
        audio.advanceForMission(updated.currentMissionIndex)
    }

    private fun complete(
        squats: Int, steps: Int, expectedAlarmId: String?, expectedSessionId: String?,
        expectedStartedAtMillis: Long, expectedTest: Boolean,
    ) {
        val current = session ?: return
        if (expectedAlarmId != current.alarmId || expectedSessionId != current.sessionId || expectedStartedAtMillis != current.startedAtMillis || expectedTest != current.isTest) return
        val alarm = activeAlarm.value ?: return
        if (!current.isTest && alarm.missions.isNotEmpty() && current.currentMissionIndex < alarm.missions.size) return
        if (!current.isTest) {
            val dismissed = System.currentTimeMillis()
            store.recordWakeLog(
                WakeLog(
                    id = alarm.id + ":" + current.startedAtMillis,
                    alarmId = alarm.id, alarmLabel = alarm.label,
                    triggeredAtMillis = current.startedAtMillis, dismissedAtMillis = dismissed,
                    solveDurationSeconds = ((dismissed - current.startedAtMillis) / 1_000).coerceAtLeast(0),
                    missionsCompleted = current.completedMissionIds.size.coerceAtMost(alarm.missions.size),
                    squatsLogged = (current.squatsLogged + squats).coerceAtLeast(0),
                    stepsLogged = (current.stepsLogged + steps).coerceAtLeast(0),
                ),
            )
            val savedAlarm = store.alarms.value.firstOrNull { it.id == alarm.id }
            if (savedAlarm != null) {
                if (savedAlarm.repeatDays.isEmpty()) {
                    store.toggleAlarm(alarm.id, false)
                    scheduler.cancelRegularAlarm(alarm.id)
                } else {
                    scheduler.scheduleAlarm(savedAlarm)
                }
                if (savedAlarm.wakeUpCheckMinutes > 0) {
                    scheduler.scheduleWakeUpCheck(alarm.id, savedAlarm.wakeUpCheckMinutes)
                }
            }
        }
        finishRinging()
    }

    private fun snooze(expectedAlarmId: String?, expectedSessionId: String?, expectedStartedAtMillis: Long) {
        val current = session ?: return
        if (expectedAlarmId != current.alarmId || expectedSessionId != current.sessionId || expectedStartedAtMillis != current.startedAtMillis || current.isTest) return
        val alarm = activeAlarm.value ?: return
        if (current.isTest || current.snoozeUsed >= alarm.maxSnoozes) return
        if (store.alarms.value.none { it.id == alarm.id }) return
        scheduler.scheduleSnooze(alarm, alarm.snoozeMinutes)
        if (alarm.repeatDays.isEmpty()) scheduler.cancelRegularAlarm(alarm.id)
        finishRinging()
    }

    private fun finishRinging() {
        store.setActiveRinging(null)
        session = null
        releaseRinging()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseRinging() {
        soundObserver?.cancel()
        snapBack?.cancel()
        audio.release()
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        mutableCurrentSound.value = null
        mutableActiveAlarm.value = null
        mutableIsRinging.value = false
    }

    override fun onDestroy() {
        releaseRinging()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_COMPLETE_ALARM = "com.wakecore.app.action.COMPLETE_ALARM"
        const val ACTION_SNOOZE_ALARM = "com.wakecore.app.action.SNOOZE_ALARM"
        internal const val EXTRA_SNAP_BACK = "snapBack"
        private const val ACTION_START_RINGING = "com.wakecore.app.action.START_RINGING"
        private const val ACTION_MISSION_ADVANCED = "com.wakecore.app.action.MISSION_ADVANCED"
        private const val ACTION_MISSION_COMPLETED = "com.wakecore.app.action.MISSION_COMPLETED"
        private const val ACTION_ENFORCE_VOLUME = "com.wakecore.app.action.ENFORCE_VOLUME"
        private const val EXTRA_TEST = "isTest"
        private const val EXTRA_RESUME = "resume"
        private const val EXTRA_SNOOZE_USED = "snoozeUsed"
        private const val EXTRA_MISSION_INDEX = "missionIndex"
        private const val EXTRA_MISSION_ID = "missionId"
        private const val EXTRA_SQUATS = "squatsLogged"
        private const val EXTRA_STEPS = "stepsLogged"
        private const val EXTRA_EXPECTED_ALARM_ID = "expectedAlarmId"
        private const val EXTRA_EXPECTED_SESSION_ID = "expectedSessionId"
        private const val EXTRA_EXPECTED_SESSION_STARTED_AT = "expectedSessionStartedAt"
        private const val EXTRA_EXPECTED_TEST = "expectedTest"
        private const val TAG = "WakeCoreRinging"

        private val mutableIsRinging = MutableStateFlow(false)
        private val mutableCurrentSound = MutableStateFlow<SoundItem?>(null)
        private val mutableActiveAlarm = MutableStateFlow<Alarm?>(null)
        private val startInFlight = AtomicBoolean()
        val isRinging = mutableIsRinging.asStateFlow()
        val currentSound = mutableCurrentSound.asStateFlow()
        val activeAlarm = mutableActiveAlarm.asStateFlow()
        val isActivityForeground = AtomicBoolean()

        fun startRinging(context: Context, alarmId: String, isTest: Boolean = false) {
            dispatch(context, alarmId, isTest = isTest)
        }

        fun completeAlarm(context: Context, alarmId: String, sessionId: String, startedAtMillis: Long, isTest: Boolean) {
            command(
                context, ACTION_COMPLETE_ALARM,
                Intent().putExtra(EXTRA_EXPECTED_ALARM_ID, alarmId)
                    .putExtra(EXTRA_EXPECTED_SESSION_ID, sessionId)
                    .putExtra(EXTRA_EXPECTED_SESSION_STARTED_AT, startedAtMillis)
                    .putExtra(EXTRA_EXPECTED_TEST, isTest),
            )
        }

        fun snoozeAlarm(context: Context, alarmId: String, sessionId: String, startedAtMillis: Long) = command(
            context, ACTION_SNOOZE_ALARM,
            Intent().putExtra(EXTRA_EXPECTED_ALARM_ID, alarmId)
                .putExtra(EXTRA_EXPECTED_SESSION_ID, sessionId)
                .putExtra(EXTRA_EXPECTED_SESSION_STARTED_AT, startedAtMillis),
        )

        fun onMissionAdvanced(context: Context, missionIndex: Int) =
            command(context, ACTION_MISSION_ADVANCED, Intent().putExtra(EXTRA_MISSION_INDEX, missionIndex))

        fun onMissionCompleted(
            context: Context, alarmId: String, sessionId: String, startedAtMillis: Long,
            missionIndex: Int, missionId: String, squats: Int, steps: Int,
        ) =
            command(
                context, ACTION_MISSION_COMPLETED,
                Intent().putExtra(EXTRA_EXPECTED_ALARM_ID, alarmId)
                    .putExtra(EXTRA_EXPECTED_SESSION_ID, sessionId)
                    .putExtra(EXTRA_EXPECTED_SESSION_STARTED_AT, startedAtMillis)
                    .putExtra(EXTRA_MISSION_INDEX, missionIndex).putExtra(EXTRA_MISSION_ID, missionId)
                    .putExtra(EXTRA_SQUATS, squats).putExtra(EXTRA_STEPS, steps),
            )

        fun enforceVolume(context: Context) = command(context, ACTION_ENFORCE_VOLUME)

        internal fun bringRingingActivityForward(context: Context, id: String) {
            try {
                context.startActivity(
                    AlarmNotifications.ringingIntent(context, id).putExtra(EXTRA_SNAP_BACK, true),
                )
            } catch (failure: SecurityException) {
                Log.w(TAG, "Activity launch denied", failure)
            }
        }

        internal fun dispatch(
            context: Context,
            id: String,
            isTest: Boolean = false,
            resume: Boolean = false,
            snoozeUsed: Int = 0,
        ): Boolean {
            if (WakeCoreStore.getInstance(context).alarms.value.none { it.id == id }) return false
            if (!startInFlight.compareAndSet(false, true)) return false
            val intent = Intent(context, AlarmRingingService::class.java).setAction(ACTION_START_RINGING)
                .putExtra(AlarmReceiver.EXTRA_ALARM_ID, id)
                .putExtra(EXTRA_TEST, isTest)
                .putExtra(EXTRA_RESUME, resume)
                .putExtra(EXTRA_SNOOZE_USED, snoozeUsed)
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (failure: IllegalStateException) {
                startInFlight.set(false)
                Log.w(TAG, "Foreground start denied", failure)
                false
            } catch (failure: SecurityException) {
                startInFlight.set(false)
                Log.w(TAG, "Foreground start permission denied", failure)
                false
            }
        }

        private fun command(context: Context, action: String, intent: Intent = Intent()) {
            if (!isRinging.value) return
            try {
                context.startService(intent.setClass(context, AlarmRingingService::class.java).setAction(action))
            } catch (failure: IllegalStateException) {
                Log.w(TAG, "Ringing command could not reach service", failure)
            }
        }
    }
}

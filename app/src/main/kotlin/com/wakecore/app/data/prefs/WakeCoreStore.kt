package com.wakecore.app.data.prefs

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import com.wakecore.app.domain.model.ActiveRingingState
import com.wakecore.app.domain.model.Alarm
import com.wakecore.app.domain.model.AppSettings
import com.wakecore.app.domain.model.Difficulty
import com.wakecore.app.domain.model.MissionConfig
import com.wakecore.app.domain.model.MissionType
import com.wakecore.app.domain.model.SoundItem
import com.wakecore.app.domain.model.SoundSourceType
import com.wakecore.app.domain.model.WakeLog
import java.io.File
import java.io.FileNotFoundException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.json.Json

class WakeCoreStore private constructor(context: Context) {
    private val directory = context.createDeviceProtectedStorageContext().filesDir
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private val alarmData = Entry("alarms.json", ListSerializer(Alarm.serializer()), ::defaultAlarms, true)
    private val soundData = Entry("saved_sounds.json", ListSerializer(SoundItem.serializer()), { emptyList() })
    private val logData = Entry("wake_logs.json", ListSerializer(WakeLog.serializer()), { emptyList() })
    private val ringingData = Entry("active_ringing.json", ActiveRingingState.serializer().nullable, { null })
    private val settingsData = Entry("settings.json", AppSettings.serializer(), { AppSettings() })
    private val timerData = Entry("alarm_follow_ups.json", ListSerializer(AlarmFollowUp.serializer()), { emptyList() })

    val alarms = alarmData.state.asStateFlow()
    val savedSounds = soundData.state.asStateFlow()
    val wakeLogs = logData.state.asStateFlow()
    val activeRinging = ringingData.state.asStateFlow()
    val settings = settingsData.state.asStateFlow()

    fun upsertAlarm(alarm: Alarm) = alarmData.update { alarms ->
        val snapshot = alarm.copy(
            repeatDays = alarm.repeatDays.toSet(),
            sounds = alarm.sounds.toList(),
            missions = alarm.missions.toList(),
        )
        alarms.upsert(snapshot) { it.id }
    }
    fun deleteAlarm(alarmId: String) = alarmData.update { alarms -> alarms.filterNot { it.id == alarmId } }
    fun toggleAlarm(alarmId: String, enabled: Boolean? = null) = alarmData.update { alarms ->
        alarms.map { if (it.id == alarmId) it.copy(enabled = enabled ?: !it.enabled) else it }
    }

    fun saveSound(sound: SoundItem) = soundData.update { it.upsert(sound) { item -> item.id } }
    fun deleteSound(soundId: String) = soundData.update { sounds -> sounds.filterNot { it.id == soundId } }
    fun recordWakeLog(log: WakeLog) = logData.update { it.upsert(log) { item -> item.id } }
    fun setActiveRinging(state: ActiveRingingState?) = ringingData.update { state }
    fun updateActiveMissionIndex(missionIndex: Int) = ringingData.update {
        it?.copy(currentMissionIndex = missionIndex.coerceAtLeast(it.currentMissionIndex))
    }
    @Synchronized
    fun recordMissionCompletion(
        missionIndex: Int,
        missionId: String,
        squats: Int,
        steps: Int,
    ): Boolean {
        val current = ringingData.state.value ?: return false
        if (current.isTest || current.currentMissionIndex != missionIndex || missionId in current.completedMissionIds) return false
        ringingData.update {
            val latest = it ?: return@update it
            if (latest.currentMissionIndex != missionIndex || missionId in latest.completedMissionIds) latest
            else latest.copy(
                currentMissionIndex = missionIndex + 1,
                completedMissionIds = latest.completedMissionIds + missionId,
                squatsLogged = (latest.squatsLogged + squats.coerceAtLeast(0)).coerceAtLeast(0),
                stepsLogged = (latest.stepsLogged + steps.coerceAtLeast(0)).coerceAtLeast(0),
            )
        }
        return ringingData.state.value?.completedMissionIds?.contains(missionId) == true
    }
    fun updateSettings(settings: AppSettings) = settingsData.update { settings }
    fun updateSettings(transform: (AppSettings) -> AppSettings) = settingsData.update(transform)

    internal fun followUps(): List<AlarmFollowUp> = timerData.state.value
    internal fun saveFollowUp(timer: AlarmFollowUp) = timerData.update { it.upsert(timer) { item -> item.key } }
    internal fun removeFollowUp(alarmId: String, kind: FollowUpKind) = timerData.update { timers ->
        timers.filterNot { it.alarmId == alarmId && it.kind == kind }
    }

    private inner class Entry<T>(
        name: String,
        private val serializer: KSerializer<T>,
        default: () -> T,
        seed: Boolean = false,
    ) {
        private val file = AtomicFile(File(directory, name))
        val state = MutableStateFlow(
            try {
                json.decodeFromString(serializer, file.readFully().decodeToString())
            } catch (missing: FileNotFoundException) {
                if (file.baseFile.exists()) throw missing
                default().also { if (seed) write(it) }
            } catch (invalid: IllegalArgumentException) {
                Log.e("WakeCoreStore", "Invalid JSON in " + name, invalid)
                default()
            },
        )

        @Synchronized
        fun update(transform: (T) -> T) {
            val value = transform(state.value)
            if (value == state.value) return
            write(value)
            state.value = value
        }

        private fun write(value: T) {
            val bytes = json.encodeToString(serializer, value).encodeToByteArray()
            val stream = file.startWrite()
            try {
                stream.write(bytes)
                file.finishWrite(stream)
            } catch (failure: Exception) {
                file.failWrite(stream)
                throw failure
            }
        }
    }

    companion object {
        @Volatile private var instance: WakeCoreStore? = null

        fun getInstance(context: Context): WakeCoreStore = instance ?: synchronized(this) {
            instance ?: WakeCoreStore(context.applicationContext).also { instance = it }
        }

        private fun defaultAlarms(): List<Alarm> = listOf(
            Alarm(
                id = "default_wakeup", hour = 7, minute = 0, enabled = false, label = "Подъём",
                sounds = listOf(
                    raw("meme_vine_boom", "Vine Boom"),
                    raw("meme_mlg_airhorn", "MLG Airhorn"),
                    raw("meme_metal_clang", "Metal Clang"),
                ),
                missions = listOf(
                    MissionConfig("default_shake", MissionType.SHAKE, count = 20),
                    MissionConfig("default_math", MissionType.MATH),
                ),
            ),
            Alarm(
                id = "default_workout", hour = 8, minute = 30, enabled = false,
                label = "Тренировка / Зарядка",
                sounds = listOf(raw("clean_tactical_beep", "Tactical Beep", isMeme = false)),
                missions = listOf(
                    MissionConfig("default_squats", MissionType.SQUATS, Difficulty.EASY, 15),
                    MissionConfig("default_stroop", MissionType.STROOP, count = 5),
                ),
            ),
        )

        private fun raw(name: String, title: String, isMeme: Boolean = true) = SoundItem(
            name, title, if (isMeme) "Meme" else "Clean", SoundSourceType.BUILTIN_RAW,
            rawResName = name, isMeme = isMeme,
        )

        private fun <T> List<T>.upsert(item: T, key: (T) -> String): List<T> {
            val id = key(item)
            return if (none { key(it) == id }) this + item else map { if (key(it) == id) item else it }
        }
    }
}

@Serializable
internal enum class FollowUpKind { SNOOZE, WAKE_UP_CHECK, WAKE_UP_TIMEOUT, QUEUED }

@Serializable
internal data class AlarmFollowUp(
    val alarmId: String,
    val kind: FollowUpKind,
    val triggerMillis: Long,
    val snoozeUsed: Int = 0,
    val logId: String? = null,
) {
    val key: String get() = kind.name + ":" + alarmId
}

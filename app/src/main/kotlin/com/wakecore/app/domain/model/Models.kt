package com.wakecore.app.domain.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class Difficulty { EASY, MEDIUM, HARD, BRUTAL }

@Serializable
enum class MissionType { MATH, MEMORY_TILES, SHAKE, SQUATS, TYPING, BARCODE, STROOP, SCHULTE }

@Serializable
enum class SoundSourceType { BUILTIN_RAW, CACHED_ONLINE, LOCAL_URI }

@Serializable
enum class RotationMode { ROTATE_INTERVAL, SHUFFLE_INTERVAL, SINGLE_LOOP, ESCALATE_ON_MISSION }

@Serializable
enum class ThemeMode { SYSTEM, OLED_DARK, MINIMAL_LIGHT }

@Serializable
data class MissionConfig(
    val id: String,
    val type: MissionType,
    val difficulty: Difficulty = Difficulty.MEDIUM,
    val count: Int = 3,
    val barcodeValue: String? = null,
    val customPhrase: String? = null,
)

@Serializable
data class SoundItem(
    val id: String,
    val title: String,
    val category: String,
    val sourceType: SoundSourceType,
    val rawResName: String? = null,
    val localPath: String? = null,
    val contentUri: String? = null,
    val remoteUrl: String? = null,
    val isMeme: Boolean = true,
)

@Serializable
data class Alarm(
    val id: String,
    val hour: Int,
    val minute: Int,
    val enabled: Boolean = true,
    val label: String = "",
    val repeatDays: Set<Int> = emptySet(), // ISO-8601: 1 = Monday, 7 = Sunday.
    val sounds: List<SoundItem>,
    val rotationMode: RotationMode = RotationMode.ROTATE_INTERVAL,
    val rotationSeconds: Int = 20,
    val missions: List<MissionConfig>,
    val vibrate: Boolean = true,
    val volumePercent: Int = 95,
    val volumeLock: Boolean = true,
    val gradualRampSeconds: Int = 0,
    val maxSnoozes: Int = 0,
    val snoozeMinutes: Int = 5,
    val wakeUpCheckMinutes: Int = 5,
    val preventPowerOff: Boolean = true,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

@Serializable
data class ActiveRingingState(
    val alarmId: String,
    val isTest: Boolean = false,
    val startedAtMillis: Long,
    val currentMissionIndex: Int = 0,
    val snoozeUsed: Int = 0,
    val pendingWakeUpCheck: Boolean = false,
    val completedMissionIds: Set<String> = emptySet(),
    val squatsLogged: Int = 0,
    val stepsLogged: Int = 0,
    val sessionId: String = UUID.randomUUID().toString(),
)

@Serializable
data class WakeLog(
    val id: String,
    val alarmId: String,
    val alarmLabel: String,
    val triggeredAtMillis: Long,
    val dismissedAtMillis: Long,
    val solveDurationSeconds: Long,
    val missionsCompleted: Int,
    val squatsLogged: Int = 0,
    val stepsLogged: Int = 0,
    val wakeUpCheckPassed: Boolean? = null,
)

@Serializable
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.OLED_DARK,
    val accessibilityGuardEnabled: Boolean = true,
    val homeSnapBackEnabled: Boolean = true,
    val defaultRegion: String = "ru",
    val setupWizardDismissed: Boolean = false,
    val samsungBatteryReviewed: Boolean = false,
)

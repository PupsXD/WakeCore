package com.wakecore.app.domain.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class ModelsSerializationTest {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    @Test
    fun alarmRoundTripPreservesAllSourcesAndMissionOptions() {
        val alarm = Alarm(
            id = "alarm", hour = 6, minute = 42, enabled = false, label = "Подъём",
            repeatDays = setOf(1, 3, 5), sounds = listOf(
                SoundItem("raw", "Built-in", "Meme", SoundSourceType.BUILTIN_RAW, rawResName = "meme_vine_boom"),
                SoundItem("cache", "Cached", "Meme", SoundSourceType.CACHED_ONLINE, localPath = "/test/cache.mp3", remoteUrl = "https://example.test/clip.mp3"),
                SoundItem("local", "Local", "Clean", SoundSourceType.LOCAL_URI, contentUri = "content://test/song", isMeme = false),
            ),
            rotationMode = RotationMode.ESCALATE_ON_MISSION, rotationSeconds = 12,
            missions = listOf(
                MissionConfig("barcode", MissionType.BARCODE, Difficulty.HARD, 1, barcodeValue = "42"),
                MissionConfig("phrase", MissionType.TYPING, Difficulty.BRUTAL, 4, customPhrase = "Я бодрствую"),
            ),
            vibrate = false, volumePercent = 80, volumeLock = false, gradualRampSeconds = 10,
            maxSnoozes = 2, snoozeMinutes = 7, wakeUpCheckMinutes = 10, preventPowerOff = false,
            createdAtMillis = 123,
        )
        assertEquals(alarm, roundTrip(alarm))
    }

    @Test
    fun activeRingingStateRoundTrip() {
        val state = ActiveRingingState("alarm", true, 10, 2, 1, true)
        assertEquals(state, roundTrip(state))
    }

    @Test
    fun wakeLogRoundTripPreservesCheckOutcome() {
        val log = WakeLog("log", "alarm", "Подъём", 1_000, 60_000, 59, 2, 15, 20, false)
        assertEquals(log, roundTrip(log))
        assertEquals(log.copy(wakeUpCheckPassed = null), roundTrip(log.copy(wakeUpCheckPassed = null)))
    }

    @Test
    fun settingsRoundTripAndDefaults() {
        val settings = AppSettings(ThemeMode.MINIMAL_LIGHT, false, false, "global")
        assertEquals(settings, roundTrip(settings))
        assertEquals(AppSettings(), json.decodeFromString<AppSettings>("{}"))
        assertEquals(false, json.decodeFromString<AppSettings>("{\"themeMode\":\"MINIMAL_LIGHT\",\"accessibilityGuardEnabled\":false,\"homeSnapBackEnabled\":false,\"defaultRegion\":\"global\"}").setupWizardDismissed)
        assertEquals(false, json.decodeFromString<AppSettings>("{\"themeMode\":\"MINIMAL_LIGHT\",\"accessibilityGuardEnabled\":false,\"homeSnapBackEnabled\":false,\"defaultRegion\":\"global\"}").samsungBatteryReviewed)
    }

    private inline fun <reified T> roundTrip(value: T): T = json.decodeFromString(json.encodeToString(value))
}

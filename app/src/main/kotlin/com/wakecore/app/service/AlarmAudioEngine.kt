package com.wakecore.app.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.Log
import androidx.annotation.MainThread
import com.wakecore.app.R
import com.wakecore.app.domain.model.Alarm
import com.wakecore.app.domain.model.RotationMode
import com.wakecore.app.domain.model.SoundItem
import com.wakecore.app.domain.model.SoundSourceType
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.ceil

@MainThread
class AlarmAudioEngine(context: Context) {
    private val context = context.applicationContext
    private val audioManager = this.context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val playing = MutableStateFlow<SoundItem?>(null)
    val currentSound = playing.asStateFlow()

    private var currentAlarm: Alarm? = null
    private var selector: SoundPlaylistSelector? = null
    private var player: MediaPlayer? = null
    private var preparing: MediaPlayer? = null
    private var enhancer: LoudnessEnhancer? = null
    private var vibrator: Vibrator? = null
    private var rotation: Job? = null
    private var volumeMonitor: Job? = null
    private var prepareTimeout: Job? = null
    private var fallbackRetry: Job? = null
    private var startedAt = 0L
    private var originalVolume: Int? = null
    private var lastWrittenVolume: Int? = null
    private var loudnessBoostMillibels = 0

    fun start(alarm: Alarm, missionIndex: Int = 0, loudnessBoostMillibels: Int = 0) {
        release()
        currentAlarm = alarm
        this.loudnessBoostMillibels = loudnessBoostMillibels.coerceIn(0, 1000)
        startedAt = SystemClock.elapsedRealtime()
        originalVolume = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
        applyStreamVolume(initial = true)
        val playlist = SoundPlaylistSelector(alarm.sounds, alarm.rotationMode)
        selector = playlist
        prepare(playlist.advanceForMission(missionIndex))
        if (alarm.vibrate) startVibration()

        if (alarm.rotationMode == RotationMode.ROTATE_INTERVAL || alarm.rotationMode == RotationMode.SHUFFLE_INTERVAL) {
            rotation = scope.launch {
                while (isActive) {
                    delay(alarm.rotationSeconds.coerceAtLeast(1) * 1_000L)
                    if (preparing == null) {
                        val previous = playlist.current
                        val next = playlist.next()
                        if (next != previous || playing.value != next) prepare(next)
                    }
                }
            }
        }
        if (alarm.volumeLock || alarm.gradualRampSeconds > 0) {
            volumeMonitor = scope.launch {
                while (isActive) {
                    delay(600)
                    enforceVolume()
                    if (!alarm.volumeLock && gain() >= 1f) break
                }
            }
        }
    }

    fun enforceVolume() {
        applyStreamVolume(initial = false)
        val gain = gain()
        player?.let { safely("Cannot update player gain") { it.setVolume(gain, gain) } }
    }

    fun advanceForMission(missionIndex: Int) {
        if (currentAlarm?.rotationMode != RotationMode.ESCALATE_ON_MISSION) return
        val playlist = selector ?: return
        val previous = playlist.current
        val next = playlist.advanceForMission(missionIndex)
        if (previous != next) prepare(next)
    }

    fun release() {
        rotation?.cancel()
        volumeMonitor?.cancel()
        prepareTimeout?.cancel()
        fallbackRetry?.cancel()
        rotation = null
        volumeMonitor = null
        prepareTimeout = null
        fallbackRetry = null
        preparing?.release()
        preparing = null
        releasePlayer()
        vibrator?.cancel()
        vibrator = null
        val original = originalVolume
        if (original != null && audioManager.getStreamVolume(AudioManager.STREAM_ALARM) == lastWrittenVolume) {
            safely("Cannot restore alarm volume") { audioManager.setStreamVolume(AudioManager.STREAM_ALARM, original, 0) }
        }
        originalVolume = null
        lastWrittenVolume = null
        selector = null
        currentAlarm = null
    }

    private fun prepare(sound: SoundItem, fallback: Boolean = sound == SoundPlaylistSelector.fallbackSound) {
        fallbackRetry?.cancel()
        prepareTimeout?.cancel()
        preparing?.release()
        preparing = null
        val candidate = MediaPlayer()
        preparing = candidate
        try {
            candidate.setAudioAttributes(attributes)
            when (sound.sourceType) {
                SoundSourceType.BUILTIN_RAW -> {
                    val id = if (fallback) R.raw.meme_nuclear_siren else context.resources.getIdentifier(
                        sound.rawResName.orEmpty(), "raw", context.packageName,
                    )
                    context.resources.openRawResourceFd(id).use { descriptor ->
                        candidate.setDataSource(descriptor.fileDescriptor, descriptor.startOffset, descriptor.length)
                    }
                }
                SoundSourceType.CACHED_ONLINE -> candidate.setDataSource(File(requireNotNull(sound.localPath)).absolutePath)
                SoundSourceType.LOCAL_URI -> candidate.setDataSource(context, Uri.parse(requireNotNull(sound.contentUri)))
            }
            candidate.isLooping = true
            candidate.setOnErrorListener { _, what, extra ->
                failed(candidate, fallback, IllegalStateException("MediaPlayer error " + what + "/" + extra))
                true
            }
            candidate.setOnPreparedListener {
                if (preparing !== candidate) return@setOnPreparedListener
                try {
                    val gain = gain()
                    candidate.setVolume(gain, gain)
                    candidate.start()
                } catch (failure: Exception) {
                    failed(candidate, fallback, failure)
                    return@setOnPreparedListener
                }
                prepareTimeout?.cancel()
                preparing = null
                releasePlayer(clearSound = false)
                player = candidate
                playing.value = sound
                if (loudnessBoostMillibels > 0) safely("Loudness enhancer unavailable") {
                    LoudnessEnhancer(candidate.audioSessionId).also { effect ->
                        enhancer = effect
                        effect.setTargetGain(loudnessBoostMillibels)
                        effect.enabled = true
                    }
                }
            }
            candidate.prepareAsync()
            prepareTimeout = scope.launch {
                delay(5_000)
                failed(candidate, fallback, IllegalStateException("MediaPlayer prepare timed out"))
            }
        } catch (failure: Exception) {
            failed(candidate, fallback, failure)
        }
    }

    private fun failed(candidate: MediaPlayer, fallback: Boolean, failure: Exception) {
        when (candidate) {
            preparing -> {
                prepareTimeout?.cancel()
                preparing = null
                candidate.release()
            }
            player -> {
                releasePlayer()
                if (preparing != null) return
            }
            else -> return
        }
        Log.w(TAG, "Cannot play selected alarm audio", failure)
        if (!fallback) {
            prepare(SoundPlaylistSelector.fallbackSound)
        } else if (player == null && currentAlarm != null) {
            fallbackRetry = scope.launch {
                delay(2_000)
                fallbackRetry = null
                prepare(SoundPlaylistSelector.fallbackSound)
            }
        }
    }

    private fun releasePlayer(clearSound: Boolean = true) {
        enhancer?.release()
        enhancer = null
        player?.release()
        player = null
        if (clearSound) playing.value = null
    }

    private fun applyStreamVolume(initial: Boolean) {
        val alarm = currentAlarm ?: return
        if (!initial && !alarm.volumeLock) return
        val stream = AudioManager.STREAM_ALARM
        val target = ceil(audioManager.getStreamMaxVolume(stream) * alarm.volumePercent.coerceIn(0, 100) / 100.0).toInt()
        val actual = audioManager.getStreamVolume(stream)
        val desired = if (alarm.volumeLock) maxOf(target, actual) else target
        if (actual != desired) safely("Cannot set alarm stream volume") {
            audioManager.setStreamVolume(stream, desired, 0)
            lastWrittenVolume = audioManager.getStreamVolume(stream)
        }
    }

    private fun gain(): Float {
        val seconds = currentAlarm?.gradualRampSeconds ?: 0
        if (seconds <= 0) return 1f
        val elapsed = SystemClock.elapsedRealtime() - startedAt
        return (elapsed / (seconds * 1_000f)).coerceIn(0.05f, 1f)
    }

    @Suppress("DEPRECATION")
    private fun startVibration() = safely("Cannot start alarm vibration") {
        vibrator = if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            context.getSystemService(Vibrator::class.java)
        }
        vibrator?.vibrate(
            VibrationEffect.createWaveform(longArrayOf(0, 420, 120, 420, 160, 750, 450), 0),
            attributes,
        )
    }

    private inline fun safely(message: String, action: () -> Unit) {
        try {
            action()
        } catch (failure: Exception) {
            Log.w(TAG, message, failure)
        }
    }

    private companion object {
        const val TAG = "WakeCoreAudio"
    }
}

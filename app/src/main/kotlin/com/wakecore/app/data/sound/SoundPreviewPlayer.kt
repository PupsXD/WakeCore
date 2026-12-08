package com.wakecore.app.data.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import androidx.annotation.MainThread
import com.wakecore.app.domain.model.SoundItem
import com.wakecore.app.domain.model.SoundSourceType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface PreviewState {
    data object Idle : PreviewState
    data class Loading(val soundId: String) : PreviewState
    data class Playing(val soundId: String) : PreviewState
    data class Error(val soundId: String, val message: String) : PreviewState
}

@MainThread
class SoundPreviewPlayer {
    private val current = MutableStateFlow<PreviewState>(PreviewState.Idle)
    val state: StateFlow<PreviewState> = current.asStateFlow()
    private var active: MediaPlayer? = null

    fun togglePreview(context: Context, sound: SoundItem) = toggle(sound.id) { player ->
        when (sound.sourceType) {
            SoundSourceType.BUILTIN_RAW -> {
                val id = context.resources.getIdentifier(sound.rawResName, "raw", context.packageName)
                context.resources.openRawResourceFd(id).use {
                    player.setDataSource(it.fileDescriptor, it.startOffset, it.length)
                }
            }
            SoundSourceType.CACHED_ONLINE -> player.setDataSource(requireNotNull(sound.localPath))
            SoundSourceType.LOCAL_URI -> player.setDataSource(context, Uri.parse(requireNotNull(sound.contentUri)))
        }
    }

    fun toggleOnlinePreview(sound: OnlineMemeSound) = toggle(sound.id) { it.setDataSource(sound.mp3Url) }

    private fun toggle(id: String, source: (MediaPlayer) -> Unit) {
        val same = current.value == PreviewState.Loading(id) || current.value == PreviewState.Playing(id)
        stop()
        if (same) return
        current.value = PreviewState.Loading(id)
        try {
            val player = MediaPlayer()
            active = player
            player.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            player.setOnPreparedListener {
                if (active === it) {
                    try {
                        it.start()
                        current.value = PreviewState.Playing(id)
                    } catch (e: IllegalStateException) { fail(id) }
                }
            }
            player.setOnCompletionListener { if (active === it) stop() }
            player.setOnErrorListener { failed, _, _ ->
                if (active === failed) fail(id)
                true
            }
            source(player)
            player.prepareAsync()
        } catch (e: Exception) { fail(id) }
    }

    private fun fail(id: String) {
        stop()
        current.value = PreviewState.Error(id, "Не удалось воспроизвести звук")
    }

    fun stop() {
        val old = active
        active = null
        old?.release()
        current.value = PreviewState.Idle
    }

    fun release() = stop()
}

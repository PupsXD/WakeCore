package com.wakecore.app.service

import com.wakecore.app.domain.model.RotationMode
import com.wakecore.app.domain.model.SoundItem
import com.wakecore.app.domain.model.SoundSourceType
import kotlin.random.Random

class SoundPlaylistSelector(
    sounds: List<SoundItem>,
    private val mode: RotationMode,
    private val random: Random = Random.Default,
) {
    private val playlist = (if (mode == RotationMode.SHUFFLE_INTERVAL) sounds.distinctBy { it.id } else sounds)
        .ifEmpty { listOf(fallbackSound) }
    private var index = if (mode == RotationMode.SHUFFLE_INTERVAL) random.nextInt(playlist.size) else 0
    val current: SoundItem get() = playlist[index]

    fun next(): SoundItem {
        index = when (mode) {
            RotationMode.ROTATE_INTERVAL -> (index + 1) % playlist.size
            RotationMode.SHUFFLE_INTERVAL -> {
                if (playlist.size == 1) 0 else (index + 1 + random.nextInt(playlist.size - 1)) % playlist.size
            }
            RotationMode.SINGLE_LOOP, RotationMode.ESCALATE_ON_MISSION -> index
        }
        return current
    }

    fun advanceForMission(missionIndex: Int): SoundItem {
        if (mode == RotationMode.ESCALATE_ON_MISSION) index = missionIndex.coerceIn(0, playlist.lastIndex)
        return current
    }

    companion object {
        val fallbackSound = SoundItem(
            id = "meme_nuclear_siren",
            title = "Nuclear Siren",
            category = "Meme",
            sourceType = SoundSourceType.BUILTIN_RAW,
            rawResName = "meme_nuclear_siren",
        )
    }
}

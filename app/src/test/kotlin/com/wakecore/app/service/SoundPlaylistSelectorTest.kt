package com.wakecore.app.service

import com.wakecore.app.domain.model.RotationMode
import com.wakecore.app.domain.model.SoundItem
import com.wakecore.app.domain.model.SoundSourceType
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SoundPlaylistSelectorTest {
    private val tracks = listOf("a", "b", "c").map {
        SoundItem(it, it, "Meme", SoundSourceType.BUILTIN_RAW, rawResName = it)
    }

    @Test
    fun rotateIntervalCyclesThroughThePlaylist() {
        val selector = SoundPlaylistSelector(tracks, RotationMode.ROTATE_INTERVAL)
        assertEquals(tracks[0], selector.current)
        assertEquals(listOf(tracks[1], tracks[2], tracks[0], tracks[1]), List(4) { selector.next() })
    }

    @Test
    fun shuffleNeverRepeatsThePreviousSoundEvenWithDuplicateEntries() {
        val selector = SoundPlaylistSelector(tracks + tracks[0], RotationMode.SHUFFLE_INTERVAL, Random(42))
        val heard = mutableSetOf(selector.current)
        repeat(200) {
            val previous = selector.current
            val next = selector.next()
            assertNotEquals(previous.id, next.id)
            heard.add(next)
        }
        assertEquals(tracks.toSet(), heard)
    }

    @Test
    fun shuffleCanLoopASingleSound() {
        val selector = SoundPlaylistSelector(tracks.take(1), RotationMode.SHUFFLE_INTERVAL)
        assertEquals(tracks[0], selector.next())
    }

    @Test
    fun singleLoopIgnoresTimerAndMissionAdvances() {
        val selector = SoundPlaylistSelector(tracks, RotationMode.SINGLE_LOOP)
        assertEquals(tracks[0], selector.next())
        assertEquals(tracks[0], selector.advanceForMission(2))
    }

    @Test
    fun missionEscalationHoldsTheLastTrackAndIgnoresTimer() {
        val selector = SoundPlaylistSelector(tracks, RotationMode.ESCALATE_ON_MISSION)
        assertEquals(tracks[0], selector.advanceForMission(-1))
        assertEquals(tracks[1], selector.advanceForMission(1))
        assertEquals(tracks[1], selector.next())
        assertEquals(tracks[2], selector.advanceForMission(8))
    }

    @Test
    fun emptyPlaylistFallsBackInEveryMode() {
        for (mode in RotationMode.entries) {
            val selector = SoundPlaylistSelector(emptyList(), mode)
            assertEquals("meme_nuclear_siren", selector.current.rawResName)
            assertEquals(SoundPlaylistSelector.fallbackSound, selector.next())
            assertEquals(SoundPlaylistSelector.fallbackSound, selector.advanceForMission(1))
        }
    }
}

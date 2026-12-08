package com.wakecore.app.ui.main

import com.wakecore.app.domain.model.WakeLog
import com.wakecore.app.ui.fitness.calculateStreak
import com.wakecore.app.ui.fitness.duration
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

/** Focused regression coverage for the real, log-derived home metrics replacing the sample view model. */
class MainScreenViewModelTest {
    private val today = LocalDate.of(2026, 12, 8)

    @Test fun noLogsMeansNoStreak() {
        assertEquals(0, calculateStreak(emptyList(), today))
    }

    @Test fun streakIncludesTodayOrYesterdayAndStopsAtGap() {
        assertEquals(2, calculateStreak(listOf(log(today), log(today.minusDays(1)), log(today.minusDays(3))), today))
        assertEquals(2, calculateStreak(listOf(log(today.minusDays(1)), log(today.minusDays(2))), today))
        assertEquals(0, calculateStreak(listOf(log(today.minusDays(2))), today))
    }

    @Test fun durationFormattingUsesFixedWidthSeconds() {
        assertEquals("0:07", duration(7))
        assertEquals("2:03", duration(123))
    }

    private fun log(day: LocalDate): WakeLog {
        val instant = day.atTime(8, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return WakeLog("${day}", "alarm", "", instant, instant, 0, 0)
    }
}

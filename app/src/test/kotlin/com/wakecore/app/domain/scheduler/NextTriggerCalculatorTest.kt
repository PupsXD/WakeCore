package com.wakecore.app.domain.scheduler

import com.wakecore.app.domain.model.Alarm
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class NextTriggerCalculatorTest {
    @Test
    fun oneShotUsesTodayWhenTimeIsInFuture() {
        assertTrigger("2026-12-07T06:59:59Z", "2026-12-07T07:00Z")
    }

    @Test
    fun oneShotUsesTomorrowWhenTimeHasPassed() {
        assertTrigger("2026-12-07T07:01Z", "2026-12-08T07:00Z")
    }

    @Test
    fun oneShotUsesTomorrowAtExactBoundary() {
        assertTrigger("2026-12-07T07:00Z", "2026-12-08T07:00Z")
    }

    @Test
    fun repeatingAlarmUsesSelectedDayAndWrapsAroundTheWeek() {
        val repeat = setOf(1, 5)
        assertTrigger("2026-12-04T06:30Z", "2026-12-04T07:00Z", repeat)
        assertTrigger("2026-12-04T07:00Z", "2026-12-07T07:00Z", repeat)
        assertTrigger("2026-12-08T08:00Z", "2026-12-11T07:00Z", repeat)
    }

    @Test
    fun repeatingAlarmCanScheduleSevenDaysAhead() {
        assertTrigger("2026-12-07T07:00Z", "2026-12-14T07:00Z", setOf(1))
    }

    @Test
    fun springDstGapShiftsTheOccurrenceForward() {
        val now = ZonedDateTime.parse("2026-03-29T01:00+01:00[Europe/Berlin]")
        val next = NextTriggerCalculator.computeNextTriggerMillis(alarm.copy(hour = 2, minute = 30), now)
        assertEquals(epoch("2026-03-29T03:30+02:00[Europe/Berlin]"), next)
    }

    @Test
    fun autumnDstOverlapUsesEarlierOffsetAndOnlyOneOccurrencePerDate() {
        val scheduled = alarm.copy(hour = 2, minute = 30)
        val before = ZonedDateTime.parse("2026-10-25T01:00+02:00[Europe/Berlin]")
        val between = ZonedDateTime.parse("2026-10-25T02:45+02:00[Europe/Berlin]")
        assertEquals(epoch("2026-10-25T02:30+02:00[Europe/Berlin]"), NextTriggerCalculator.computeNextTriggerMillis(scheduled, before))
        assertEquals(epoch("2026-10-26T02:30+01:00[Europe/Berlin]"), NextTriggerCalculator.computeNextTriggerMillis(scheduled, between))
    }

    @Test
    fun formatsRussianHoursMinutesAndElapsedTimes() {
        assertEquals("через 6 ч 42 мин", NextTriggerCalculator.formatTimeUntil(402 * 60_000L, 0))
        assertEquals("через 2 ч", NextTriggerCalculator.formatTimeUntil(120 * 60_000L, 0))
        assertEquals("через 1 мин", NextTriggerCalculator.formatTimeUntil(60_000, 0))
        assertEquals("меньше минуты", NextTriggerCalculator.formatTimeUntil(59_999, 0))
        assertEquals("меньше минуты", NextTriggerCalculator.formatTimeUntil(0, 60_000))
    }

    private fun assertTrigger(now: String, expected: String, repeat: Set<Int> = emptySet()) {
        val actual = NextTriggerCalculator.computeNextTriggerMillis(
            alarm.copy(repeatDays = repeat), ZonedDateTime.parse(now),
        )
        assertEquals(epoch(expected), actual)
    }

    private fun epoch(value: String) = ZonedDateTime.parse(value).toInstant().toEpochMilli()

    private val alarm = Alarm("alarm", 7, 0, sounds = emptyList(), missions = emptyList())
}

package com.wakecore.app.domain.scheduler

import com.wakecore.app.domain.model.Alarm
import java.time.LocalTime
import java.time.ZonedDateTime

object NextTriggerCalculator {
    fun computeNextTriggerMillis(alarm: Alarm, now: ZonedDateTime): Long {
        val time = LocalTime.of(alarm.hour, alarm.minute)
        require(alarm.repeatDays.all { it in 1..7 }) { "Repeat days must be ISO weekdays (1..7)" }
        for (offset in 0L..7L) {
            val day = now.toLocalDate().plusDays(offset)
            if (alarm.repeatDays.isNotEmpty() && day.dayOfWeek.value !in alarm.repeatDays) continue
            // Resolve gaps forward and use the earlier offset on overlap so each date rings once.
            val occurrence = day.atTime(time).atZone(now.zone)
            if (occurrence.isAfter(now)) return occurrence.toInstant().toEpochMilli()
        }
        error("No eligible alarm date")
    }

    fun formatTimeUntil(triggerMillis: Long, nowMillis: Long): String {
        val minutes = (triggerMillis - nowMillis) / 60_000
        if (minutes < 1) return "меньше минуты"
        val hours = minutes / 60
        val remaining = minutes % 60
        return when {
            hours == 0L -> "через ${remaining} мин"
            remaining == 0L -> "через ${hours} ч"
            else -> "через ${hours} ч ${remaining} мин"
        }
    }
}

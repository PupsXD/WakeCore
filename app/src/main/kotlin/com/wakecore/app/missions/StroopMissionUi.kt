package com.wakecore.app.missions

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wakecore.app.domain.model.MissionConfig
import kotlinx.coroutines.delay

@Composable
fun StroopMissionUi(
    config: MissionConfig,
    onMissionCompleted: (MissionCompletionStats) -> Unit,
    modifier: Modifier = Modifier,
) {
    val target = config.targetCount
    var completed by remember(config) { mutableIntStateOf(0) }
    var round by remember(config) { mutableStateOf(generateStroopRound(config.difficulty)) }
    var roundId by remember(config) { mutableIntStateOf(0) }
    var deadline by remember(config) { mutableStateOf(SystemClock.elapsedRealtime() + round.timeLimitMs) }
    var countdown by remember(config) { mutableFloatStateOf(1f) }
    var error by remember(config) { mutableStateOf<String?>(null) }
    val haptic = LocalHapticFeedback.current

    fun nextRound() {
        round = generateStroopRound(config.difficulty)
        deadline = SystemClock.elapsedRealtime() + round.timeLimitMs
        countdown = 1f
        error = null
        roundId++
    }

    fun fail(message: String) {
        completed = 0
        error = message
        haptic.performHapticFeedback(HapticFeedbackType.Reject)
    }

    LaunchedEffect(roundId, error, completed == target) {
        if (completed == target) return@LaunchedEffect
        if (error != null) {
            delay(550)
            nextRound()
            return@LaunchedEffect
        }
        runMissionCountdown(deadline, round.timeLimitMs) { countdown = it }
        fail("Время вышло")
    }

    MissionContent(modifier) {
        MissionProgress(completed, target)
        Text(
            error ?: if (round.askInkColor) "НАЖМИ ЦВЕТ ТЕКСТА" else "НАЖМИ СЛОВО",
            style = MaterialTheme.typography.titleMedium,
            color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Text(
            round.wordText,
            color = Color(round.inkColor.colorArgb),
            style = MaterialTheme.typography.displaySmall,
            textAlign = TextAlign.Center,
        )
        LinearProgressIndicator(
            progress = { countdown },
            modifier = Modifier.fillMaxWidth(),
            color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        )
        val displayedRoundId = roundId
        round.options.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { option ->
                    FilledTonalButton(
                        enabled = error == null && completed < target,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                        onClick = tap@{
                            if (displayedRoundId != roundId || error != null || completed == target) return@tap
                            when {
                                SystemClock.elapsedRealtime() >= deadline -> fail("Время вышло")
                                option != round.correctOption -> fail("Ошибка. Серия сброшена")
                                else -> {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    completed++
                                    if (completed == target) onMissionCompleted(MissionCompletionStats())
                                    else nextRound()
                                }
                            }
                        },
                    ) {
                        Text(option.labelRu, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}


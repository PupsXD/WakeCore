package com.wakecore.app.missions

import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wakecore.app.domain.model.MissionConfig
import kotlinx.coroutines.delay

private const val PREVIEW_MS = 2_400L

@Composable
fun MemoryTilesMissionUi(
    config: MissionConfig,
    onMissionCompleted: (MissionCompletionStats) -> Unit,
    modifier: Modifier = Modifier,
) {
    val target = config.targetCount
    var completed by remember(config) { mutableIntStateOf(0) }
    var round by remember(config) { mutableStateOf(generateMemoryRound(config.difficulty)) }
    var roundId by remember(config) { mutableIntStateOf(0) }
    var selected by remember(config) { mutableStateOf(emptySet<Int>()) }
    var wrong by remember(config) { mutableStateOf<Int?>(null) }
    var preview by remember(config) { mutableStateOf(true) }
    var countdown by remember(config) { mutableFloatStateOf(1f) }
    val haptic = LocalHapticFeedback.current

    fun nextRound() {
        var next = generateMemoryRound(config.difficulty)
        while (next == round) next = generateMemoryRound(config.difficulty)
        round = next
        roundId++
        selected = emptySet()
        wrong = null
        countdown = 1f
        preview = true
    }

    LaunchedEffect(roundId) {
        runMissionCountdown(SystemClock.elapsedRealtime() + PREVIEW_MS, PREVIEW_MS) { countdown = it }
        preview = false
    }
    LaunchedEffect(wrong, selected.size == round.targetIndices.size) {
        if (wrong != null) {
            delay(300)
            nextRound()
        } else if (selected.size == round.targetIndices.size && completed < target) {
            delay(220)
            nextRound()
        }
    }

    MissionContent(modifier) {
        MissionProgress(completed, target)
        Text(
            when {
                wrong != null -> "Новая раскладка"
                preview -> "Запомните плитки"
                else -> "Отметьте запомненные плитки"
            },
            style = MaterialTheme.typography.titleMedium,
        )
        LinearProgressIndicator(progress = { countdown }, modifier = Modifier.fillMaxWidth())
        repeat(round.rows) { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(round.cols) { col ->
                    val index = row * round.cols + col
                    val marked = index in selected || (preview && index in round.targetIndices)
                    val color by animateColorAsState(
                        when {
                            index == wrong -> MaterialTheme.colorScheme.error
                            marked -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        label = "Плитка",
                    )
                    Surface(
                        onClick = tap@{
                            if (preview || wrong != null || index in selected ||
                                selected.size == round.targetIndices.size || completed == target
                            ) return@tap
                            if (index in round.targetIndices) {
                                selected = selected + index
                                if (selected.size == round.targetIndices.size) {
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    completed++
                                    if (completed == target) onMissionCompleted(MissionCompletionStats())
                                } else haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            } else {
                                haptic.performHapticFeedback(HapticFeedbackType.Reject)
                                wrong = index
                            }
                        },
                        enabled = !preview && wrong == null && index !in selected &&
                            selected.size < round.targetIndices.size && completed < target,
                        modifier = Modifier.weight(1f).aspectRatio(1f).semantics {
                            contentDescription = "Строка ${row + 1}, столбец ${col + 1}" +
                                if (marked) ", выделена" else ""
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = color,
                    ) {}
                }
            }
        }
    }
}


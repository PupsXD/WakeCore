package com.wakecore.app.missions

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.wakecore.app.domain.model.Difficulty
import com.wakecore.app.domain.model.MissionConfig
import kotlinx.coroutines.delay

@Composable
fun SchulteMissionUi(
    config: MissionConfig,
    onMissionCompleted: (MissionCompletionStats) -> Unit,
    modifier: Modifier = Modifier,
) {
    val target = config.targetCount
    var completed by remember(config) { mutableIntStateOf(0) }
    var nextNumber by remember(config) { mutableIntStateOf(1) }
    var grid by remember(config) { mutableStateOf(generateSchulteGrid(config.difficulty)) }
    var wrong by remember(config) { mutableStateOf<Int?>(null) }
    val haptic = LocalHapticFeedback.current
    val palette = MaterialTheme.colorScheme

    fun shuffle() {
        var next = generateSchulteGrid(config.difficulty)
        while (next == grid) next = generateSchulteGrid(config.difficulty)
        grid = next
    }

    LaunchedEffect(wrong) {
        if (wrong == null) return@LaunchedEffect
        delay(300)
        if (config.difficulty == Difficulty.HARD) shuffle()
        wrong = null
    }

    MissionContent(modifier) {
        MissionProgress(completed, target)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Нажмите число", style = MaterialTheme.typography.titleMedium)
            Text(
                nextNumber.coerceAtMost(grid.numbers.size).toString(),
                style = MaterialTheme.typography.headlineLarge.copy(fontFeatureSettings = "tnum"),
                color = palette.primary,
            )
        }
        val displayedGrid = grid
        displayedGrid.numbers.chunked(displayedGrid.size).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { number ->
                    val done = number < nextNumber
                    val color by animateColorAsState(
                        when {
                            number == wrong -> palette.errorContainer
                            done -> palette.surfaceContainerLow
                            else -> palette.surfaceContainerHigh
                        },
                        label = "Число",
                    )
                    Surface(
                        onClick = tap@{
                            if (grid != displayedGrid || wrong != null || completed == target ||
                                number < nextNumber
                            ) return@tap
                            if (number != nextNumber) {
                                wrong = number
                                haptic.performHapticFeedback(HapticFeedbackType.Reject)
                            } else {
                                nextNumber++
                                if (nextNumber > grid.numbers.size) {
                                    completed++
                                    haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                    if (completed == target) onMissionCompleted(MissionCompletionStats())
                                    else {
                                        nextNumber = 1
                                        shuffle()
                                    }
                                } else haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                            }
                        },
                        enabled = !done && wrong == null && completed < target,
                        modifier = Modifier.weight(1f).aspectRatio(1f),
                        shape = RoundedCornerShape(14.dp),
                        color = color,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                number.toString(),
                                color = when {
                                    number == wrong -> palette.onErrorContainer
                                    done -> palette.onSurfaceVariant.copy(alpha = 0.5f)
                                    else -> palette.onSurface
                                },
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontFeatureSettings = "tnum",
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}


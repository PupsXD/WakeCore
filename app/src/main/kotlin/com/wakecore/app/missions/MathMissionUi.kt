package com.wakecore.app.missions

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wakecore.app.domain.model.MissionConfig

@Composable
fun MathMissionUi(
    config: MissionConfig,
    onMissionCompleted: (MissionCompletionStats) -> Unit,
    modifier: Modifier = Modifier,
) {
    val target = config.targetCount
    var completed by remember(config) { mutableIntStateOf(0) }
    var problem by remember(config) { mutableStateOf(generateMathProblem(config.difficulty)) }
    var answer by remember(config) { mutableStateOf("") }
    var errors by remember(config) { mutableIntStateOf(0) }
    var error by remember(config) { mutableStateOf(false) }
    val shake = remember(config) { Animatable(0f) }
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(errors) {
        if (errors == 0) return@LaunchedEffect
        shake.snapTo(0f)
        shake.animateTo(0f, keyframes {
            durationMillis = 300
            -10f at 45
            10f at 90
            -7f at 145
            5f at 200
        })
        error = false
    }

    MissionContent(modifier) {
        MissionProgress(completed, target)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val face = if (maxWidth < 360.dp) MaterialTheme.typography.headlineMedium
                else MaterialTheme.typography.displaySmall
            Text(
                problem.expression,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                style = face.copy(fontFeatureSettings = "tnum"),
            )
        }
        Text(
            answer.ifEmpty { "?" }.replace('-', '−'),
            modifier = Modifier.graphicsLayer { translationX = shake.value }
                .semantics { contentDescription = "Ответ" },
            color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
        )
        if (problem.answer < 0) {
            TextButton(
                enabled = completed < target,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                    answer = if (answer.startsWith('-')) answer.drop(1) else "-$answer"
                },
                modifier = Modifier.semantics { contentDescription = "Изменить знак ответа" },
            ) {
                Text("±", style = MaterialTheme.typography.titleLarge)
            }
        }
        listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("⌫", "0", "✓"),
        ).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { label ->
                    val actionLabel = when (label) {
                        "⌫" -> "Удалить цифру"
                        "✓" -> "Проверить ответ"
                        else -> label
                    }
                    FilledTonalButton(
                        enabled = completed < target,
                        modifier = Modifier.weight(1f).heightIn(min = 52.dp)
                            .semantics { contentDescription = actionLabel },
                        onClick = {
                            when (label) {
                                "✓" -> {
                                    if (answer.toIntOrNull() == problem.answer) {
                                        haptic.performHapticFeedback(HapticFeedbackType.Confirm)
                                        completed++
                                        answer = ""
                                        if (completed == target) onMissionCompleted(MissionCompletionStats())
                                        else problem = generateMathProblem(config.difficulty)
                                    } else {
                                        haptic.performHapticFeedback(HapticFeedbackType.Reject)
                                        error = true
                                        errors++
                                        answer = ""
                                    }
                                }
                                "⌫" -> {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    answer = answer.dropLast(1)
                                }
                                else -> {
                                    haptic.performHapticFeedback(HapticFeedbackType.VirtualKey)
                                    if (answer.length < 6) answer += label
                                }
                            }
                        },
                    ) {
                        Text(label, style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"))
                    }
                }
            }
        }
    }
}


package com.wakecore.app.missions

import android.Manifest
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import com.wakecore.app.domain.model.MissionConfig

@Composable
fun SquatsMissionUi(
    config: MissionConfig,
    onMissionCompleted: (MissionCompletionStats) -> Unit,
    modifier: Modifier = Modifier,
) {
    val target = config.targetCount
    val context = LocalContext.current
    var completed by remember(config) { mutableIntStateOf(0) }
    var steps by remember(config) { mutableIntStateOf(0) }
    var expectsUp by remember(config) { mutableStateOf(false) }
    val detector = remember(config) { SquatStepDetector(config.difficulty) }
    val haptic = LocalHapticFeedback.current

    val canTrackSteps = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
        context.checkSelfPermission(Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED
    ObserveMissionSensor(Sensor.TYPE_STEP_DETECTOR, canTrackSteps && completed < target) {
        if (completed < target) steps++
    }
    val hasAccelerometer = ObserveMissionSensor(Sensor.TYPE_ACCELEROMETER, completed < target) { event ->
        if (completed < target) {
            val rep = detector.onSample(
                event.values[0], event.values[1], event.values[2], event.timestamp / 1_000_000L,
            )
            expectsUp = detector.expectsUp
            if (rep) {
                completed++
                haptic.performHapticFeedback(
                    if (completed == target) HapticFeedbackType.Confirm else HapticFeedbackType.SegmentTick,
                )
                if (completed == target) {
                    onMissionCompleted(MissionCompletionStats(squatsLogged = target, stepsLogged = steps))
                }
            }
        }
    }

    MissionContent(modifier) {
        Text(
            if (hasAccelerometer) "Держите телефон перед собой" else "Акселерометр недоступен",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        MissionProgress(completed, target, large = true)
        if (hasAccelerometer) {
            Text(
                if (expectsUp) "ВВЕРХ" else "ВНИЗ",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.headlineMedium,
            )
        }
    }
}


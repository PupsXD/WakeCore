package com.wakecore.app.missions

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.wakecore.app.domain.model.MissionConfig

@Composable
fun ShakeMissionUi(
    config: MissionConfig,
    onMissionCompleted: (MissionCompletionStats) -> Unit,
    modifier: Modifier = Modifier,
) {
    val target = config.targetCount
    var completed by remember(config) { mutableIntStateOf(0) }
    val detector = remember(config) { ShakeDetector(config.difficulty) }
    val haptic = LocalHapticFeedback.current
    val hasAccelerometer = ObserveMissionSensor(Sensor.TYPE_ACCELEROMETER, completed < target) { event ->
        if (completed < target && detector.onSample(
                event.values[0], event.values[1], event.values[2], event.timestamp / 1_000_000L,
            )
        ) {
            completed++
            haptic.performHapticFeedback(
                if (completed == target) HapticFeedbackType.Confirm else HapticFeedbackType.SegmentTick,
            )
            if (completed == target) onMissionCompleted(MissionCompletionStats())
        }
    }

    MissionContent(modifier) {
        Text(
            if (hasAccelerometer) "Встряхивайте телефон" else "Акселерометр недоступен",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        MissionProgress(completed, target, large = true)
    }
}

@Composable
internal fun ObserveMissionSensor(
    type: Int,
    enabled: Boolean,
    onSample: (SensorEvent) -> Unit,
): Boolean {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager }
    val sensor = remember(manager, type) { manager?.getDefaultSensor(type) }
    val owner = LocalLifecycleOwner.current
    val callback by rememberUpdatedState(onSample)
    DisposableEffect(manager, sensor, owner, enabled) {
        if (manager == null || sensor == null || !enabled) return@DisposableEffect onDispose {}
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) = callback(event)
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    try {
                        manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
                    } catch (_: SecurityException) {
                        // Optional sensors can lose their permission while this screen is stopped.
                    }
                }
                Lifecycle.Event.ON_STOP -> manager.unregisterListener(listener)
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            manager.unregisterListener(listener)
        }
    }
    return sensor != null
}


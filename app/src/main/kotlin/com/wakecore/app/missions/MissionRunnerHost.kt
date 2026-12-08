package com.wakecore.app.missions

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wakecore.app.domain.model.MissionConfig
import com.wakecore.app.domain.model.MissionType

@Composable
fun MissionRunnerHost(
    mission: MissionConfig,
    missionIndex: Int,
    totalMissions: Int,
    onMissionCompleted: (MissionCompletionStats) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scroll = rememberScrollState()
    LaunchedEffect(mission.id, missionIndex) { scroll.scrollTo(0) }
    Column(
        modifier = modifier.fillMaxWidth().imePadding().verticalScroll(scroll).padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Text(
                text = "МИССИЯ ${missionIndex + 1} ИЗ $totalMissions • " +
                    "${mission.type.titleRu.uppercase()} • ${mission.difficulty.labelRu.uppercase()}",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                textAlign = TextAlign.Center,
            )
        }
        key(mission.id, missionIndex) {
            var delivered by remember { mutableStateOf(false) }
            val complete: (MissionCompletionStats) -> Unit = { stats ->
                if (!delivered) {
                    delivered = true
                    onMissionCompleted(stats)
                }
            }
            when (mission.type) {
                MissionType.MATH -> MathMissionUi(mission, complete)
                MissionType.MEMORY_TILES -> MemoryTilesMissionUi(mission, complete)
                MissionType.SHAKE -> ShakeMissionUi(mission, complete)
                MissionType.SQUATS -> SquatsMissionUi(mission, complete)
                MissionType.TYPING -> TypingMissionUi(mission, complete)
                MissionType.BARCODE -> BarcodeMissionUi(mission, complete)
                MissionType.STROOP -> StroopMissionUi(mission, complete)
                MissionType.SCHULTE -> SchulteMissionUi(mission, complete)
            }
        }
    }
}

internal val MissionConfig.targetCount: Int get() = count.coerceAtLeast(1)

@Composable
internal fun MissionContent(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier.widthIn(max = 480.dp).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

@Composable
internal fun MissionProgress(completed: Int, total: Int, large: Boolean = false) {
    val style = if (large) MaterialTheme.typography.displayLarge else MaterialTheme.typography.labelLarge
    Text(
        "$completed / $total",
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        style = style.copy(fontFeatureSettings = "tnum"),
    )
    LinearProgressIndicator(
        progress = { (completed.toFloat() / total).coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth(),
    )
}

internal suspend fun runMissionCountdown(deadlineMs: Long, durationMs: Long, onProgress: (Float) -> Unit) {
    do {
        val remaining = (deadlineMs - SystemClock.elapsedRealtime()).coerceAtLeast(0)
        onProgress((remaining.toFloat() / durationMs).coerceAtMost(1f))
        if (remaining > 0) withFrameNanos { }
    } while (remaining > 0)
}


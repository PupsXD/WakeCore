package com.wakecore.app.ui.ringing

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Bundle
import android.os.PowerManager
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.core.content.ContextCompat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.wakecore.app.data.prefs.WakeCoreStore
import com.wakecore.app.domain.model.ActiveRingingState
import com.wakecore.app.domain.model.Alarm
import com.wakecore.app.domain.model.SoundItem
import com.wakecore.app.domain.model.RotationMode
import com.wakecore.app.domain.model.ThemeMode
import com.wakecore.app.missions.MissionCompletionStats
import com.wakecore.app.missions.MissionRunnerHost
import com.wakecore.app.service.AlarmRingingService
import com.wakecore.app.ui.theme.WakeCoreTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AlarmRingingActivity : ComponentActivity() {
    private val power by lazy { getSystemService(PowerManager::class.java) }
    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = updateKeepScreenOn()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        configureScreenWake(intent)
        volumeControlStream = AudioManager.STREAM_ALARM
        ContextCompat.registerReceiver(
            this,
            screenStateReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        val store = WakeCoreStore.getInstance(this)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(store.activeRinging, AlarmRingingService.isRinging, ::Pair)
                    .collect { (state, ringing) ->
                        updateKeepScreenOn()
                        if (state == null && !ringing) finish()
                    }
            }
        }
        setContent {
            WakeCoreTheme(mode = ThemeMode.OLED_DARK) {
                val alarm by AlarmRingingService.activeAlarm.collectAsState()
                val ringing by store.activeRinging.collectAsState()
                val sound by AlarmRingingService.currentSound.collectAsState()
                val ringingNow by AlarmRingingService.isRinging.collectAsState()
                BackHandler(enabled = ringingNow) { }
                val currentAlarm = alarm
                val currentRinging = ringing
                if (currentAlarm != null && currentRinging != null && currentAlarm.id == currentRinging.alarmId) {
                    RingingScreen(
                        alarm = currentAlarm,
                        state = currentRinging,
                        sound = sound,
                        onMissionCompleted = { ownerSession, missionIndex, stats ->
                            AlarmRingingService.onMissionCompleted(
                                this, ownerSession.alarmId, ownerSession.sessionId, ownerSession.startedAtMillis,
                                missionIndex, currentAlarm.missions[missionIndex].id,
                                stats.squatsLogged, stats.stepsLogged,
                            )
                        },
                        onDismiss = {
                            AlarmRingingService.completeAlarm(
                                this, currentRinging.alarmId, currentRinging.sessionId,
                                currentRinging.startedAtMillis, currentRinging.isTest,
                            )
                        },
                        onSnooze = {
                            AlarmRingingService.snoozeAlarm(
                                this, currentRinging.alarmId, currentRinging.sessionId, currentRinging.startedAtMillis,
                            )
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        setShowWhenLocked(true)
        configureScreenWake(intent)
    }

    private fun configureScreenWake(intent: Intent) {
        setTurnScreenOn(!intent.getBooleanExtra(AlarmRingingService.EXTRA_SNAP_BACK, false))
    }

    override fun onResume() {
        super.onResume()
        AlarmRingingService.isActivityForeground.set(true)
        updateKeepScreenOn()
    }

    override fun onPause() {
        AlarmRingingService.isActivityForeground.set(false)
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onPause()
    }

    override fun onDestroy() {
        unregisterReceiver(screenStateReceiver)
        window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onDestroy()
    }

    private fun updateKeepScreenOn() {
        val active = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
            AlarmRingingService.isRinging.value && power.isInteractive
        if (active) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (AlarmRingingService.activeAlarm.value?.volumeLock == true && event.keyCode in VOLUME_KEYS) {
            if (event.action == KeyEvent.ACTION_DOWN) AlarmRingingService.enforceVolume(this)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    private companion object {
        val VOLUME_KEYS = setOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE)
    }
}

@Composable
private fun RingingScreen(
    alarm: Alarm,
    state: ActiveRingingState,
    sound: SoundItem?,
    onMissionCompleted: (ActiveRingingState, Int, MissionCompletionStats) -> Unit,
    onDismiss: () -> Unit,
    onSnooze: () -> Unit,
) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) { now = System.currentTimeMillis(); delay(1_000) }
    }
    val pulse by rememberInfiniteTransition(label = "alarm-pulse").animateFloat(
        initialValue = 0.35f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "alarm-pulse-alpha",
    )
    val missionIndex = state.currentMissionIndex.coerceIn(0, alarm.missions.size)
    val noMissions = alarm.missions.isEmpty()
    val snoozesLeft = (alarm.maxSnoozes - state.snoozeUsed).coerceAtLeast(0)
    val rotationLabel = when (alarm.rotationMode) {
        RotationMode.ROTATE_INTERVAL -> "ротация ${alarm.rotationSeconds}с"
        RotationMode.SHUFFLE_INTERVAL -> "случайная ротация ${alarm.rotationSeconds}с"
        RotationMode.SINGLE_LOOP -> "один звук"
        RotationMode.ESCALATE_ON_MISSION -> "смена по миссиям"
    }
    val time = remember(now) { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(now)) }
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color.Black,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val missionRunnerMaxHeight = (maxHeight * 0.55f)
                .coerceAtMost(520.dp)
                .coerceAtLeast(minOf(180.dp, maxHeight))
            Column(
                modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("WAKECORE", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp)
                Box(Modifier.size(9.dp).alpha(pulse).background(Color(0xFFFF3B30), CircleShape))
        }
        Text(time, style = MaterialTheme.typography.displayLarge.copy(fontSize = 74.sp, fontFeatureSettings = "tnum"), fontWeight = FontWeight.Light, textAlign = TextAlign.Center)
        Text(alarm.label.ifBlank { "Будильник" }, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Surface(color = Color(0xFF171719), contentColor = Color.White, shape = RoundedCornerShape(24.dp)) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(7.dp).alpha(pulse).background(Color(0xFFFF3B30), CircleShape))
                Text("🔊 ${sound?.title ?: alarm.sounds.firstOrNull()?.title ?: "Сигнал"} · $rotationLabel", style = MaterialTheme.typography.labelLarge)
            }
        }
        Text("Звук не выключится, пока не решены все миссии", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)

        if (state.isTest) {
            androidx.compose.material3.OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.End),
            ) { Text("Завершить тест") }
        }

        when {
            noMissions -> {
                Spacer(Modifier.height(18.dp))
                if (!state.isTest) {
                    Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().widthIn(max = 440.dp).height(68.dp)) {
                        Text("ОТКЛЮЧИТЬ", fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    }
                } else {
                    Text("Для этого будильника миссии не заданы", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            missionIndex < alarm.missions.size -> {
                LinearProgressIndicator(progress = { missionIndex.toFloat() / alarm.missions.size }, modifier = Modifier.fillMaxWidth().widthIn(max = 440.dp))
                key(state.sessionId) {
                    MissionRunnerHost(
                        mission = alarm.missions[missionIndex], missionIndex = missionIndex, totalMissions = alarm.missions.size,
                        onMissionCompleted = { stats -> onMissionCompleted(state, missionIndex, stats) },
                        modifier = Modifier.fillMaxWidth().widthIn(max = 520.dp).heightIn(max = missionRunnerMaxHeight),
                    )
                }
            }
            else -> {
                Text("Все миссии решены", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                if (!state.isTest) {
                    Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().widthIn(max = 440.dp).height(62.dp)) { Text("ОТКЛЮЧИТЬ") }
                }
            }
        }
        if (!state.isTest && snoozesLeft > 0) {
            androidx.compose.material3.OutlinedButton(onClick = onSnooze, modifier = Modifier.fillMaxWidth().widthIn(max = 440.dp).height(54.dp)) {
                Text("Отложить на ${alarm.snoozeMinutes} мин (осталось $snoozesLeft)")
            }
        }
            }
        }
    }
}

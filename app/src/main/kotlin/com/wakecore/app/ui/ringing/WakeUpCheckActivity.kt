package com.wakecore.app.ui.ringing

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wakecore.app.data.prefs.WakeCoreStore
import com.wakecore.app.domain.model.ThemeMode
import com.wakecore.app.service.AlarmReceiver
import com.wakecore.app.ui.theme.WakeCoreTheme
import kotlinx.coroutines.delay

class WakeUpCheckActivity : ComponentActivity() {
    private var alarmId: String? = null
    private var token: Long = Long.MIN_VALUE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        setIntentData(intent)
        render()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        setIntentData(intent)
        render()
    }

    private fun setIntentData(intent: Intent) {
        alarmId = intent.getStringExtra(AlarmReceiver.EXTRA_ALARM_ID)
        token = intent.getLongExtra(AlarmReceiver.EXTRA_TOKEN, Long.MIN_VALUE)
    }

    private fun render() {
        val id = alarmId
        if (id == null || token == Long.MIN_VALUE) { finish(); return }
        val alarm = WakeCoreStore.getInstance(this).alarms.value.firstOrNull { it.id == id }
        if (alarm == null) { finish(); return }
        val deadline = token
        setContent {
            WakeCoreTheme(mode = ThemeMode.OLED_DARK) {
                WakeUpCheckScreen(
                    alarmName = alarm.label,
                    deadlineMillis = deadline,
                    onConfirm = {
                        if (AlarmReceiver.confirmWakeUpCheck(this, id, deadline)) finish()
                    },
                )
            }
        }
    }
}

@Composable
private fun WakeUpCheckScreen(alarmName: String, deadlineMillis: Long, onConfirm: () -> Unit) {
    var now by remember(deadlineMillis) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(deadlineMillis) {
        while (now < deadlineMillis) {
            now = System.currentTimeMillis()
            delay(250)
        }
        now = System.currentTimeMillis()
    }
    val remaining = (deadlineMillis - now).coerceAtLeast(0)
    val total = 60_000L
    val mmss = remember(remaining) {
        val seconds = ((remaining + 999) / 1_000).toInt()
        "%02d:%02d".format(seconds / 60, seconds % 60)
    }
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color.Black,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 26.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
        Text("ПРОВЕРКА ПРОБУЖДЕНИЯ", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        Text(alarmName.ifBlank { "Будильник" }, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(22.dp))
        Text(mmss, style = MaterialTheme.typography.displayLarge.copy(fontSize = 92.sp, fontFeatureSettings = "tnum"), fontWeight = FontWeight.Light, textAlign = TextAlign.Center)
        Spacer(Modifier.height(18.dp))
        LinearProgressIndicator(
            progress = { (remaining.toFloat() / total).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().widthIn(max = 440.dp),
        )
        Spacer(Modifier.height(28.dp))
        Text("Подтверди, что не уснул обратно. Иначе будильник запустится заново.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
        Spacer(Modifier.height(32.dp))
        Button(onClick = onConfirm, enabled = remaining > 0, modifier = Modifier.fillMaxWidth().widthIn(max = 440.dp).height(66.dp)) {
            Text("Я НЕ СПЛЮ", fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        }
        }
    }
}

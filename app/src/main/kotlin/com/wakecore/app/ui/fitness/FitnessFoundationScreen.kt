package com.wakecore.app.ui.fitness

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wakecore.app.data.prefs.WakeCoreStore
import com.wakecore.app.domain.model.WakeLog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

@Composable
fun FitnessFoundationScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = WakeCoreStore.getInstance(context)
    val logs by store.wakeLogs.collectAsState()
    val totalSquats = logs.sumOf { it.squatsLogged }
    val average = logs.takeIf { it.isNotEmpty() }?.map { it.solveDurationSeconds }?.average()?.toLong() ?: 0L
    val streak = currentStreak(logs)
    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Text("ФИТНЕС", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Утро в движении", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Metric("СЕРИЯ", "$streak дн.", Modifier.weight(1f))
                Metric("ПРИСЕДАНИЯ", "$totalSquats", Modifier.weight(1f))
                Metric("СРЕДНЕЕ", duration(average), Modifier.weight(1f))
            }
            Spacer(Modifier.height(24.dp))
            Text("Последние пробуждения", style = MaterialTheme.typography.titleLarge)
            if (logs.isEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("Завершённые звонки появятся здесь. Тестовые звонки не попадают в историю.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        items(logs.sortedByDescending { it.dismissedAtMillis }) { log -> WakeLogCard(log) }
        item {
            Spacer(Modifier.height(12.dp))
            Text("Дальше", style = MaterialTheme.typography.titleLarge)
            Text("Шаги, история активности и расширенная статистика будут добавлены в следующем этапе.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Metric(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface)) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Text(value, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"), maxLines = 1)
        }
    }
}

@Composable
private fun WakeLogCard(log: WakeLog) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface)) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(log.alarmLabel.ifBlank { "Будильник" }, style = MaterialTheme.typography.titleMedium)
                Text(if (log.wakeUpCheckPassed == true) "ПРОВЕРКА ✓" else "ЗАВЕРШЁН", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
            }
                Text(SimpleDateFormat("d MMM, HH:mm", Locale.forLanguageTag("ru")).format(Date(log.dismissedAtMillis)), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Text("${duration(log.solveDurationSeconds)}  ·  ${log.missionsCompleted} заданий  ·  ${log.squatsLogged} приседаний", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

internal fun currentStreak(logs: List<WakeLog>): Int = calculateStreak(logs, java.time.LocalDate.now())

internal fun calculateStreak(logs: List<WakeLog>, today: java.time.LocalDate): Int {
    if (logs.isEmpty()) return 0
    val days = logs.map { java.time.Instant.ofEpochMilli(it.dismissedAtMillis).atZone(java.time.ZoneId.systemDefault()).toLocalDate() }.toSet()
    var date = today
    if (date !in days) date = date.minusDays(1)
    if (date !in days) return 0
    var count = 0
    while (date in days) { count++; date = date.minusDays(1) }
    return count
}

internal fun duration(seconds: Long): String {
    val mins = TimeUnit.SECONDS.toMinutes(seconds)
    val secs = seconds - TimeUnit.MINUTES.toSeconds(mins)
    return if (mins > 0) String.format(Locale.ROOT, "%d:%02d", mins, secs) else "0:${String.format(Locale.ROOT, "%02d", secs)}"
}

package com.wakecore.app.ui.alarms

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.wakecore.app.data.prefs.WakeCoreStore
import com.wakecore.app.domain.model.*
import com.wakecore.app.domain.scheduler.AlarmScheduler
import com.wakecore.app.domain.scheduler.NextTriggerCalculator
import com.wakecore.app.service.AlarmRingingService
import com.wakecore.app.service.AntiCheatStatusChecker
import com.wakecore.app.service.ShieldStatus
import com.wakecore.app.ui.shield.AutoSetupWizardDialog
import com.wakecore.app.ui.shield.SetupStepPlanner
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import java.util.UUID

@Composable
fun AlarmsListScreen(
    onEditAlarm: (String?) -> Unit,
    onOpenShield: () -> Unit,
    onSetup: () -> Unit = onOpenShield,
    setupAlarmId: String? = null,
    onSetupHandled: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val store = remember(context) { WakeCoreStore.getInstance(context) }
    val alarms by store.alarms.collectAsStateWithLifecycle()
    val active by store.activeRinging.collectAsStateWithLifecycle()
    var shieldStatus by remember { mutableStateOf<ShieldStatus?>(null) }
    LifecycleResumeEffect(context) {
        shieldStatus = runCatching { AntiCheatStatusChecker.check(context) }.getOrNull()
        onPauseOrDispose { }
    }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    LaunchedEffect(resumed) {
        while (resumed) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(30_000) }
    }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingAlarmId by rememberSaveable { mutableStateOf<String?>(null) }
    var setupVisible by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(setupAlarmId) { if (setupAlarmId != null) { pendingAlarmId = setupAlarmId; setupVisible = true } }
    val upcoming = remember(alarms, now) {
        alarms.filter { it.enabled }.mapNotNull { alarm ->
            runCatching { alarm to NextTriggerCalculator.computeNextTriggerMillis(alarm, ZonedDateTime.ofInstant(Instant.ofEpochMilli(now), ZoneId.systemDefault())) }.getOrNull()
        }.minByOrNull { it.second }
    }
    fun toggleAndSchedule(alarmId: String, enabled: Boolean) {
        runCatching {
            store.toggleAlarm(alarmId, enabled)
            val changed = store.alarms.value.firstOrNull { it.id == alarmId } ?: return@runCatching
            if (enabled) AlarmScheduler(context).scheduleAlarm(changed) else AlarmScheduler(context).cancelAlarm(alarmId)
        }.onFailure { Toast.makeText(context, "Не удалось изменить будильник", Toast.LENGTH_SHORT).show() }
    }
    Scaffold(modifier = modifier.fillMaxSize(), floatingActionButton = {
        FloatingActionButton(onClick = { onEditAlarm(null) }, containerColor = MaterialTheme.colorScheme.onSurface, contentColor = MaterialTheme.colorScheme.surface) {
            Icon(Icons.Default.Add, "Добавить будильник")
        }
    }) { insets ->
        LazyColumn(Modifier.fillMaxSize().padding(insets), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("СЛЕДУЮЩИЙ БУДИЛЬНИК", style = MaterialTheme.typography.labelLarge, letterSpacing = 1.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (upcoming == null) {
                        Text("Все будильники выключены", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium)
                    } else {
                        Text(String.format(Locale.getDefault(), "%02d:%02d", upcoming.first.hour, upcoming.first.minute), fontSize = 48.sp, lineHeight = 52.sp, fontWeight = FontWeight.Light, style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"))
                        Text(formatUntil(upcoming.second, now), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            shieldStatus?.let { status ->
                val denied = buildList {
                    if (!status.canScheduleExactAlarms) add("точные сигналы")
                    if (!status.canUseFullScreenIntent) add("полноэкранный запуск")
                }
                if (denied.isNotEmpty() || !status.hasNotificationPermission || !status.isIgnoringBatteryOptimizations) item {
                    Card(
                        onClick = onSetup,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .55f), contentColor = MaterialTheme.colorScheme.onSurface),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(Modifier.size(9.dp).background(Color(0xFFFFB74D), CircleShape))
                            Text("Нужны настройки: ${(denied + buildList { if (!status.hasNotificationPermission) add("уведомления"); if (!status.isIgnoringBatteryOptimizations) add("батарея без ограничений") }).joinToString(" · ")}", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            Text("Открыть", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            item { Text("БУДИЛЬНИКИ", style = MaterialTheme.typography.labelLarge, letterSpacing = 1.4.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (alarms.isEmpty()) item { Text("Будильников пока нет. Нажмите +, чтобы создать первый.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            itemsIndexed(alarms, key = { _, a -> a.id }) { _, alarm ->
                AlarmCard(alarm, isActive = active?.alarmId == alarm.id && active?.isTest != true,
                    onToggle = { enabled ->
                        if (enabled) {
                            val currentStatus = runCatching { AntiCheatStatusChecker.check(context) }.getOrNull()
                            val needsCamera = alarm.missions.any { it.type == MissionType.BARCODE }
                            toggleAndSchedule(alarm.id, true)
                            if (currentStatus != null && SetupStepPlanner.hasCriticalMissing(currentStatus, needsCamera)) {
                                pendingAlarmId = alarm.id
                                setupVisible = true
                            }
                        } else toggleAndSchedule(alarm.id, enabled)
                    },
                    onEdit = { onEditAlarm(alarm.id) }, onTest = {
                        if (store.activeRinging.value != null || AlarmRingingService.isRinging.value) Toast.makeText(context, "Сначала завершите текущий звонок", Toast.LENGTH_SHORT).show()
                        else AlarmRingingService.startRinging(context, alarm.id, isTest = true)
                    }, onDelete = { deleteId = alarm.id })
            }
        }
    }
    deleteId?.let { id ->
        AlertDialog(onDismissRequest = { deleteId = null }, title = { Text("Удалить будильник?") }, text = { Text("Это действие нельзя отменить.") },
            confirmButton = { TextButton(onClick = { runCatching { store.deleteAlarm(id); AlarmScheduler(context).cancelAlarm(id) }.onFailure { Toast.makeText(context, "Не удалось удалить будильник", Toast.LENGTH_SHORT).show() }; deleteId = null }) { Text("Удалить") } },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text("Отмена") } })
    }
    val pending = alarms.firstOrNull { it.id == pendingAlarmId }
    AutoSetupWizardDialog(visible = setupVisible, includeOptionalAntiCheat = false, requireCamera = pending?.missions?.any { it.type == MissionType.BARCODE } == true) { _ ->
        setupVisible = false
        // MainScreen reschedules persisted alarms when the Activity resumes from system settings.
        pendingAlarmId = null
        onSetupHandled()
    }
}


@Composable
private fun AlarmCard(alarm: Alarm, isActive: Boolean, onToggle: (Boolean) -> Unit, onEdit: () -> Unit, onTest: () -> Unit, onDelete: () -> Unit) {
    Card(shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .55f), contentColor = MaterialTheme.colorScheme.onSurface)) {
        Column(Modifier.fillMaxWidth().clickable(onClick = onEdit).padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(String.format(Locale.getDefault(), "%02d:%02d", alarm.hour, alarm.minute), fontSize = 42.sp, lineHeight = 46.sp, fontWeight = FontWeight.Light, modifier = Modifier.weight(1f), style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"))
                Switch(checked = alarm.enabled, onCheckedChange = onToggle)
            }
            if (alarm.label.isNotBlank()) Text(alarm.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (alarm.repeatDays.isEmpty()) Pill("Один раз") else listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс").forEachIndexed { i, day -> if (i + 1 in alarm.repeatDays) Pill(day) }
            }
            Text(missionSummary(alarm.missions), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(soundSummary(alarm), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (isActive) Text("СЕЙЧАС ЗВОНИТ", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onTest) { Icon(Icons.Default.PlayArrow, null); Text("Тест") }
                TextButton(onClick = onEdit) { Icon(Icons.Default.Edit, null); Text("Изменить") }
                TextButton(onClick = onDelete) { Icon(Icons.Default.DeleteOutline, null, tint = MaterialTheme.colorScheme.error); Text("Удалить", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
}

private fun missionSummary(missions: List<MissionConfig>): String = if (missions.isEmpty()) "Без заданий" else missions.joinToString(" • ") { m ->
    missionTitle(m.type) + if (m.type == MissionType.SHAKE || m.type == MissionType.SQUATS) " ${m.count}" else " ×${m.count}"
}
private fun soundSummary(alarm: Alarm): String {
    val soundCount = if (alarm.rotationMode == RotationMode.SINGLE_LOOP) 1 else alarm.sounds.size
    val count = "$soundCount ${russianPlural(soundCount, "звук", "звука", "звуков")}"
    return when (alarm.rotationMode) {
        RotationMode.ROTATE_INTERVAL -> "$count · каждые ${alarm.rotationSeconds} с"
        RotationMode.SHUFFLE_INTERVAL -> "$count · случайно, каждые ${alarm.rotationSeconds} с"
        RotationMode.ESCALATE_ON_MISSION -> "$count · по миссиям"
        RotationMode.SINGLE_LOOP -> "$count · один звук"
    }
}
private fun russianPlural(value: Int, one: String, few: String, many: String): String {
    val lastTwo = value % 100
    val last = value % 10
    return when {
        lastTwo in 11..14 -> many
        last == 1 -> one
        last in 2..4 -> few
        else -> many
    }
}
private fun formatUntil(trigger: Long, now: Long): String {
    val mins = ((trigger - now) / 60_000).coerceAtLeast(0)
    val hours = mins / 60
    val minutes = mins % 60
    return when {
        hours == 0L -> "через $minutes ${russianPlural(minutes.toInt(), "минуту", "минуты", "минут")}"
        minutes == 0L -> "через $hours ${russianPlural(hours.toInt(), "час", "часа", "часов")}"
        else -> "через $hours ${russianPlural(hours.toInt(), "час", "часа", "часов")} $minutes ${russianPlural(minutes.toInt(), "минуту", "минуты", "минут")}"
    }
}
@Composable private fun Pill(text:String){Surface(shape=CircleShape,color=MaterialTheme.colorScheme.surfaceVariant){Text(text,Modifier.padding(horizontal=9.dp,vertical=5.dp),style=MaterialTheme.typography.labelMedium)}}

private fun missionTitle(type: MissionType) = when(type) {
    MissionType.MATH -> "Математика"; MissionType.MEMORY_TILES -> "Сетка памяти"; MissionType.SHAKE -> "Тряска"; MissionType.SQUATS -> "Приседания / шаги"
    MissionType.TYPING -> "Набор фразы / кода"; MissionType.BARCODE -> "Штрихкод / QR-код"; MissionType.STROOP -> "Струп-рефлекс"; MissionType.SCHULTE -> "Таблица Шульте"
}
private fun missionDescription(type: MissionType) = when(type) {
    MissionType.MATH -> "Решайте примеры без калькулятора."; MissionType.MEMORY_TILES -> "Запомните подсвеченные клетки и повторите последовательность."
    MissionType.SHAKE -> "Встряхните телефон нужное число раз."; MissionType.SQUATS -> "Выполните приседания, удерживая телефон перед собой."
    MissionType.TYPING -> "Наберите фразу или код вручную."; MissionType.BARCODE -> "Наведите камеру на заданный штрихкод или QR-код."
    MissionType.STROOP -> "Выберите цвет чернил, а не слово."; MissionType.SCHULTE -> "Нажимайте числа по порядку на перемешанной сетке."
}
private fun missionUnit(type: MissionType) = when(type) {
    MissionType.MATH -> "Примеры"; MissionType.MEMORY_TILES -> "Раунды"; MissionType.SHAKE -> "Встряхивания"; MissionType.SQUATS -> "Повторения"
    MissionType.TYPING -> "Фразы"; MissionType.BARCODE -> "Сканирования"; MissionType.STROOP -> "Раунды"; MissionType.SCHULTE -> "Таблицы"
}
private fun difficultyTitle(difficulty: Difficulty) = when(difficulty) { Difficulty.EASY -> "Лёгкий"; Difficulty.MEDIUM -> "Средний"; Difficulty.HARD -> "Сложный"; Difficulty.BRUTAL -> "Брутальный" }

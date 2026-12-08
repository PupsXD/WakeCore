package com.wakecore.app.ui.alarms
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.wakecore.app.missions.BarcodeScannerDialog
import com.wakecore.app.missions.countRange
import com.wakecore.app.missions.defaultCount
import com.wakecore.app.service.AlarmRingingService
import com.wakecore.app.ui.sounds.SoundPlaylistPickerDialog
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import java.util.UUID

@Composable
@OptIn(ExperimentalLayoutApi::class)
fun AlarmEditorScreen(alarmId: String?, onBack: () -> Unit, onSetupRequired: (String) -> Unit = {}, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = remember(context) { WakeCoreStore.getInstance(context) }
    val alarms by store.alarms.collectAsStateWithLifecycle()
    val original = remember(alarms, alarmId) { alarms.firstOrNull { it.id == alarmId } }
    var initialized by rememberSaveable(alarmId) { mutableStateOf(false) }
    var hour by rememberSaveable(alarmId) { mutableIntStateOf(7) }
    var minute by rememberSaveable(alarmId) { mutableIntStateOf(0) }
    var enabled by rememberSaveable(alarmId) { mutableStateOf(true) }
    var label by rememberSaveable(alarmId) { mutableStateOf("") }
    var days by rememberSaveable(alarmId) { mutableStateOf(emptySet<Int>()) }
    val soundSaver = remember(alarmId) {
        Saver<SnapshotStateList<SoundItem>, String>(
            save = { list -> Json.encodeToString(ListSerializer(SoundItem.serializer()), list.toList()) },
            restore = { json -> mutableStateListOf<SoundItem>().apply {
                addAll(Json.decodeFromString(ListSerializer(SoundItem.serializer()), json))
            } },
        )
    }
    val missionSaver = remember(alarmId) {
        Saver<SnapshotStateList<MissionConfig>, String>(
            save = { list -> Json.encodeToString(ListSerializer(MissionConfig.serializer()), list.toList()) },
            restore = { json -> mutableStateListOf<MissionConfig>().apply {
                addAll(Json.decodeFromString(ListSerializer(MissionConfig.serializer()), json))
            } },
        )
    }
    val sounds = rememberSaveable(alarmId, saver = soundSaver) { mutableStateListOf<SoundItem>() }
    var mode by rememberSaveable(alarmId) { mutableStateOf(RotationMode.ROTATE_INTERVAL) }
    var seconds by rememberSaveable(alarmId) { mutableIntStateOf(20) }
    var volume by rememberSaveable(alarmId) { mutableIntStateOf(95) }
    var volumeLock by rememberSaveable(alarmId) { mutableStateOf(true) }
    var ramp by rememberSaveable(alarmId) { mutableIntStateOf(0) }
    var vibrate by rememberSaveable(alarmId) { mutableStateOf(true) }
    var snoozes by rememberSaveable(alarmId) { mutableIntStateOf(0) }
    var snoozeMinutes by rememberSaveable(alarmId) { mutableIntStateOf(5) }
    var checkMinutes by rememberSaveable(alarmId) { mutableIntStateOf(0) }
    var guard by rememberSaveable(alarmId) { mutableStateOf(true) }
    val missions = rememberSaveable(alarmId, saver = missionSaver) { mutableStateListOf<MissionConfig>() }
    var showSounds by remember { mutableStateOf(false) }
    var showBarcode by remember { mutableStateOf(false) }
    var barcodeMissionId by rememberSaveable(alarmId) { mutableStateOf<String?>(null) }
    var addMission by remember { mutableStateOf(false) }
    val missing = alarmId != null && original == null
    LaunchedEffect(original, alarmId) {
        if (!initialized) {
            original?.let { a ->
                hour = a.hour
                minute = a.minute
                enabled = a.enabled
                label = a.label
                days = a.repeatDays
                sounds.clear()
                sounds.addAll(a.sounds)
                mode = a.rotationMode
                seconds = a.rotationSeconds
                volume = a.volumePercent
                volumeLock = a.volumeLock
                ramp = a.gradualRampSeconds
                vibrate = a.vibrate
                snoozes = a.maxSnoozes
                snoozeMinutes = a.snoozeMinutes
                checkMinutes = a.wakeUpCheckMinutes
                guard = a.preventPowerOff
                missions.addAll(a.missions)
            } ?: run { sounds.addAll(com.wakecore.app.data.sound.BuiltInSounds.all().take(1)); missions.add(newMission(MissionType.MATH)) }
            initialized = true
        }
    }
    Scaffold(modifier = modifier.fillMaxSize(), bottomBar = {
        Surface(tonalElevation = 3.dp) { Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onBack, modifier = Modifier.weight(1f)) { Text("Назад") }
            Button(onClick = {
                val id = original?.id ?: UUID.randomUUID().toString()
                val alarm = (original ?: Alarm(id, hour, minute, sounds = sounds.toList(), missions = missions.toList())).copy(
                    hour=hour, minute=minute, enabled=enabled, label=label.trim(), repeatDays=days, sounds=sounds.toList(), rotationMode=mode, rotationSeconds=seconds,
                    missions=missions.toList().take(5), vibrate=vibrate, volumePercent=volume, volumeLock=volumeLock, gradualRampSeconds=ramp,
                    maxSnoozes=snoozes, snoozeMinutes=snoozeMinutes, wakeUpCheckMinutes=checkMinutes, preventPowerOff=guard)
                runCatching {
                    store.upsertAlarm(alarm)
                    val criticalMissing = alarm.enabled && com.wakecore.app.ui.shield.SetupStepPlanner.hasCriticalMissing(
                        com.wakecore.app.service.AntiCheatStatusChecker.check(context), alarm.missions.any { it.type == MissionType.BARCODE })
                    if (alarm.enabled) AlarmScheduler(context).scheduleAlarm(alarm)
                    else if (!alarm.enabled) AlarmScheduler(context).cancelAlarm(alarm.id)
                    if (criticalMissing) onSetupRequired(alarm.id) else onBack()
                }
                    .onFailure { Toast.makeText(context, "Не удалось сохранить будильник", Toast.LENGTH_LONG).show() }
            }, enabled = initialized && !missing, modifier = Modifier.weight(1f)) { Text("Сохранить") }
        } }
    }) { insets ->
        Column(Modifier.fillMaxSize().padding(insets).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(if (alarmId == null) "Новый будильник" else "Изменить будильник", style = MaterialTheme.typography.headlineSmall)
            if (missing) Text("Будильник не найден", color = MaterialTheme.colorScheme.error)
            Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                TimeWheelColumn("ЧАСЫ", 0..23, hour, { hour = it })
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(20.dp))
                    Box(Modifier.height(210.dp), contentAlignment = Alignment.Center) {
                        Text(":", fontSize = 38.sp)
                    }
                }
                TimeWheelColumn("МИНУТЫ", 0..59, minute, { minute = it })
            }
            OutlinedTextField(label, { label=it.take(60) }, label={Text("Название (необязательно)")}, modifier=Modifier.fillMaxWidth(), singleLine=true)
            Text("Повтор", style=MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                FilterChip(days == setOf(1,2,3,4,5), { days=if(days==setOf(1,2,3,4,5)) emptySet() else setOf(1,2,3,4,5) }, label={Text("Будни")})
                FilterChip(days == setOf(6,7), { days=if(days==setOf(6,7)) emptySet() else setOf(6,7) }, label={Text("Выходные")})
                FilterChip(days.size==7, { days=if(days.size==7) emptySet() else (1..7).toSet() }, label={Text("Каждый день")})
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс").forEachIndexed { index, day ->
                    val selected = index + 1 in days
                    Surface(
                        onClick = { days = if (selected) days - (index + 1) else days + (index + 1) },
                        modifier = Modifier.size(48.dp),
                        shape = CircleShape,
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(day, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            HorizontalDivider()
            SectionTitle("Звуки")
            sounds.forEachIndexed { index, sound ->
                Card(shape=RoundedCornerShape(14.dp)) { Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment=Alignment.CenterVertically) {
                    Text("${index+1}. ${sound.title}", Modifier.weight(1f), maxLines=1, overflow=TextOverflow.Ellipsis)
                    IconButton(onClick = { if (index > 0) sounds.swap(index, index - 1) }, enabled = index > 0) {
                        Icon(Icons.Default.ArrowUpward, "Вверх")
                    }
                    IconButton(onClick = { if (index < sounds.lastIndex) sounds.swap(index, index + 1) }, enabled = index < sounds.lastIndex) {
                        Icon(Icons.Default.ArrowDownward, "Вниз")
                    }
                    IconButton(onClick = { sounds.removeAt(index) }) { Icon(Icons.Default.DeleteOutline, "Убрать") }
                } }
            }
            OutlinedButton(onClick={showSounds=true}, modifier=Modifier.fillMaxWidth()) { Text("Выбрать звуки (Мемы / Онлайн / Файлы)") }
            Text("Ротация звука", style=MaterialTheme.typography.titleMedium)
            listOf(RotationMode.ROTATE_INTERVAL to "По таймеру", RotationMode.SHUFFLE_INTERVAL to "Случайно", RotationMode.ESCALATE_ON_MISSION to "По миссиям", RotationMode.SINGLE_LOOP to "Один звук").forEach { (m,title) -> RadioRow(title, mode==m) { mode=m } }
            if(mode==RotationMode.ROTATE_INTERVAL || mode==RotationMode.SHUFFLE_INTERVAL) ChoiceChips("Интервал", listOf(10,15,20,30,60), seconds, {seconds=it})
            ChoiceChips("Громкость", listOf(50,60,70,80,90,100), volume, {volume=it}, suffix="%")
            SwitchRow("Зафиксировать громкость", volumeLock){volumeLock=it}
            ChoiceChips("Плавный набор", listOf(0,15,30), ramp, {ramp=it}, suffix="с")
            SwitchRow("Вибрация", vibrate){vibrate=it}
            HorizontalDivider()
            SectionTitle("Цепочка заданий")
            if(missions.isEmpty()) Text("Для старых будильников задания можно добавить отдельно.", color=MaterialTheme.colorScheme.onSurfaceVariant)
            missions.forEachIndexed { index, mission ->
                MissionCard(
                    mission = mission,
                    canDelete = missions.size > 1,
                    onChange = { missions[index] = it },
                    onUp = { if (index > 0) missions.swap(index, index - 1) },
                    onDown = { if (index < missions.lastIndex) missions.swap(index, index + 1) },
                    onDelete = { if (missions.size > 1) missions.removeAt(index) },
                    onBarcode = { barcodeMissionId = mission.id; showBarcode = true },
                )
            }
            OutlinedButton(onClick={addMission=true}, enabled=missions.size<5, modifier=Modifier.fillMaxWidth()) { Icon(Icons.Default.Add,null); Text("Добавить задание (${missions.size}/5)") }
            HorizontalDivider()
            ChoiceChips("Повторный звонок", listOf(0,1,2,3), snoozes, {snoozes=it}, suffix="×")
            if(snoozes>0) ChoiceChips("Отложить на", listOf(3,5,10), snoozeMinutes, {snoozeMinutes=it}, suffix=" мин")
            ChoiceChips("Проверка пробуждения", listOf(0,3,5,10), checkMinutes, {checkMinutes=it}, suffix=" мин")
            if(checkMinutes>0) Text("Если не подтвердить проверку за 60 секунд, будильник запустится снова.", style=MaterialTheme.typography.bodySmall, color=MaterialTheme.colorScheme.onSurfaceVariant)
            SwitchRow("Защита от выхода во время звонка", guard){guard=it}
            SwitchRow("Включён", enabled){enabled=it}
            Spacer(Modifier.height(8.dp))
        }
    }
    if(showSounds) SoundPlaylistPickerDialog(sounds.toList(), {selected -> sounds.clear(); sounds.addAll(selected); showSounds=false}, {showSounds=false})
    if(showBarcode) BarcodeScannerDialog(onScanned={ value ->
        val targetIndex = missions.indexOfFirst { it.id == barcodeMissionId && it.type == MissionType.BARCODE }
        if (targetIndex >= 0) missions[targetIndex] = missions[targetIndex].copy(barcodeValue = value)
        showBarcode = false
    }, onDismiss={showBarcode=false})
    if(addMission) AlertDialog(onDismissRequest={addMission=false}, title={Text("Выберите задание")}, text={Column(Modifier.heightIn(max=480.dp).verticalScroll(rememberScrollState())) { MissionType.entries.forEach { type -> TextButton(onClick={missions.add(newMission(type));addMission=false}, modifier=Modifier.fillMaxWidth()) { Column(Modifier.fillMaxWidth(), horizontalAlignment=Alignment.Start) { Text(missionTitle(type)); Text(missionDescription(type), style=MaterialTheme.typography.bodySmall) } } } }}, confirmButton={TextButton(onClick={addMission=false}){Text("Закрыть")}})
}

private fun newMission(type: MissionType) = MissionConfig(UUID.randomUUID().toString(), type, count=type.defaultCount(Difficulty.MEDIUM))

private fun <T> SnapshotStateList<T>.swap(first: Int, second: Int) {
    val value = this[first]
    this[first] = this[second]
    this[second] = value
}

@Composable private fun TimeWheelColumn(label: String, values: IntRange, selected: Int, onSelect: (Int) -> Unit) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = selected)
    LaunchedEffect(selected) { listState.animateScrollToItem(selected, scrollOffset = -84) }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(
            modifier = Modifier.width(88.dp).height(210.dp),
            state = listState,
            contentPadding = PaddingValues(vertical = 80.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            items(values.toList()) { value ->
                Card(
                    onClick = { onSelect(value) },
                    modifier = Modifier.fillMaxWidth().height(42.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = if (value == selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .45f)),
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(String.format(Locale.getDefault(), "%02d", value), fontSize = 23.sp, fontWeight = if (value == selected) FontWeight.SemiBold else FontWeight.Normal, style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"))
                    }
                }
            }
        }
    }
}
@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f))
        Switch(checked, onChange)
    }
}

@Composable
private fun RadioRow(title: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected, onClick)
        Text(title)
    }
}

@Composable
private fun ChoiceChips(
    title: String,
    options: List<Int>,
    selected: Int,
    onSelect: (Int) -> Unit,
    suffix: String = "",
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            options.forEach { value ->
                FilterChip(
                    selected = selected == value,
                    onClick = { onSelect(value) },
                    label = { Text("$value$suffix") },
                )
            }
        }
    }
}

@Composable
private fun MissionCard(
    mission: MissionConfig,
    canDelete: Boolean,
    onChange: (MissionConfig) -> Unit,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onDelete: () -> Unit,
    onBarcode: () -> Unit,
) {
    Card(shape = RoundedCornerShape(18.dp)) {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(missionTitle(mission.type), style = MaterialTheme.typography.titleMedium)
                    Text(
                        missionDescription(mission.type),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onUp) { Icon(Icons.Default.ArrowUpward, "Вверх") }
                IconButton(onClick = onDown) { Icon(Icons.Default.ArrowDownward, "Вниз") }
                IconButton(onClick = onDelete, enabled = canDelete) { Icon(Icons.Default.DeleteOutline, "Удалить") }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Difficulty.entries.forEach { difficulty ->
                    FilterChip(
                        selected = mission.difficulty == difficulty,
                        onClick = {
                            val count = mission.type.defaultCount(difficulty).coerceIn(mission.type.countRange)
                            onChange(mission.copy(difficulty = difficulty, count = count))
                        },
                        label = { Text(difficultyTitle(difficulty)) },
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${missionUnit(mission.type)}: ${mission.count}", Modifier.weight(1f))
                OutlinedButton(
                    onClick = { onChange(mission.copy(count = (mission.count - 1).coerceIn(mission.type.countRange))) },
                    contentPadding = PaddingValues(horizontal = 16.dp),
                ) { Text("−") }
                OutlinedButton(
                    onClick = { onChange(mission.copy(count = (mission.count + 1).coerceIn(mission.type.countRange))) },
                    contentPadding = PaddingValues(horizontal = 16.dp),
                ) { Text("+") }
            }
            if (mission.type == MissionType.BARCODE) {
                Text(
                    if (mission.barcodeValue.isNullOrBlank()) "Штрихкод не привязан" else "Код: ${mission.barcodeValue}",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                OutlinedButton(onClick = onBarcode) { Text("Привязать штрихкод / QR") }
                if (!mission.barcodeValue.isNullOrBlank()) {
                    Text("При показе миссии отобразится привязанный код.", style = MaterialTheme.typography.bodySmall)
                }
            }
            if (mission.type == MissionType.TYPING) {
                OutlinedTextField(
                    value = mission.customPhrase.orEmpty(),
                    onValueChange = { onChange(mission.copy(customPhrase = it.take(120))) },
                    label = { Text("Фраза для набора (необязательно)") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
private fun missionTitle(type: MissionType): String = when (type) {
    MissionType.MATH -> "Математика"
    MissionType.MEMORY_TILES -> "Сетка памяти"
    MissionType.SHAKE -> "Тряска"
    MissionType.SQUATS -> "Приседания / шаги"
    MissionType.TYPING -> "Набор фразы / кода"
    MissionType.BARCODE -> "Штрихкод / QR-код"
    MissionType.STROOP -> "Струп-рефлекс"
    MissionType.SCHULTE -> "Таблица Шульте"
}

private fun missionDescription(type: MissionType): String = when (type) {
    MissionType.MATH -> "Решайте примеры без калькулятора."
    MissionType.MEMORY_TILES -> "Запомните подсвеченные клетки и повторите последовательность."
    MissionType.SHAKE -> "Встряхните телефон нужное число раз."
    MissionType.SQUATS -> "Выполните приседания, удерживая телефон перед собой."
    MissionType.TYPING -> "Наберите фразу или код вручную."
    MissionType.BARCODE -> "Наведите камеру на заданный штрихкод или QR-код."
    MissionType.STROOP -> "Выберите цвет чернил, а не слово."
    MissionType.SCHULTE -> "Нажимайте числа по порядку на перемешанной сетке."
}

private fun missionUnit(type: MissionType): String = when (type) {
    MissionType.MATH -> "Примеры"
    MissionType.MEMORY_TILES, MissionType.STROOP -> "Раунды"
    MissionType.SHAKE -> "Встряхивания"
    MissionType.SQUATS -> "Повторения"
    MissionType.TYPING -> "Фразы"
    MissionType.BARCODE -> "Сканирования"
    MissionType.SCHULTE -> "Таблицы"
}

private fun difficultyTitle(difficulty: Difficulty): String = when (difficulty) {
    Difficulty.EASY -> "Лёгкий"
    Difficulty.MEDIUM -> "Средний"
    Difficulty.HARD -> "Сложный"
    Difficulty.BRUTAL -> "Брутальный"
}

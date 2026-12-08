package com.wakecore.app.ui.shield

import android.Manifest
import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.app.ActivityCompat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wakecore.app.ui.shield.SetupStepPlanner
import com.wakecore.app.ui.shield.isSamsungManufacturer
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wakecore.app.data.prefs.WakeCoreStore
import com.wakecore.app.domain.model.AppSettings
import com.wakecore.app.service.AlarmRingingService
import com.wakecore.app.service.AntiCheatStatusChecker
import com.wakecore.app.service.WakeCoreDeviceAdminReceiver
import java.util.Locale

private data class PermissionRow(
    val title: String,
    val detail: String,
    val enabled: Boolean,
    val actionLabel: String = "Настроить",
    val actionEnabled: Boolean = true,
    val action: () -> Unit,
    val toggleChecked: Boolean? = null,
    val onToggle: ((Boolean) -> Unit)? = null,
)

@Composable
fun ShieldHubScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = remember(context) { WakeCoreStore.getInstance(context) }
    val alarms by store.alarms.collectAsStateWithLifecycle()
    val appSettings by store.settings.collectAsStateWithLifecycle()
    val ringing by store.activeRinging.collectAsStateWithLifecycle()
    var testAlarmId by rememberSaveable { mutableStateOf<String?>(null) }
    var revision by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    var reviewSamsungOnReturn by rememberSaveable { mutableStateOf(false) }
    val appSettingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (reviewSamsungOnReturn) { store.updateSettings { it.copy(samsungBatteryReviewed = true) }; reviewSamsungOnReturn = false }
        revision++
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        revision++
        if (!granted && (context as? Activity)?.let { !ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA) } == true) {
            runCatching { appSettingsLauncher.launch(appDetailsIntent(context)) }
        }
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        revision++
        if (!granted) {
            runCatching { appSettingsLauncher.launch(notificationSettingsIntent(context)) }
                .onFailure { runCatching { appSettingsLauncher.launch(appDetailsIntent(context)) } }
        }
    }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) revision++ }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    fun launchBestEffort(intents: List<Intent>): Boolean {
        var launched = false
        for (intent in intents) {
            if (launched) break
            runCatching { appSettingsLauncher.launch(intent); launched = true }
        }
        revision++
        return launched
    }
    fun openAppDetails() = launchBestEffort(listOf(appDetailsIntent(context)))
    fun askNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else launchBestEffort(listOf(notificationSettingsIntent(context), appDetailsIntent(context)))
    }
    val rows = remember(context, revision, ringing, appSettings) {
        shieldRows(
            context = context,
            isRinging = ringing != null,
            settings = appSettings,
            updateSettings = { transform -> store.updateSettings(transform) },
            launchSettings = { intents -> launchBestEffort(intents) },
            requestCamera = {
                if (context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) openAppDetails()
                else cameraLauncher.launch(Manifest.permission.CAMERA)
            },
            requestNotifications = ::askNotifications,
        )
    }
    var maxRootExpanded by rememberSaveable { mutableStateOf(false) }
    var wizardVisible by rememberSaveable { mutableStateOf(false) }
    val enabledCount = rows.count { it.enabled }
    val remaining = remember(context, revision, appSettings) {
        SetupStepPlanner.missingSteps(
            status = AntiCheatStatusChecker.check(context),
            isSamsung = isSamsungManufacturer(Build.MANUFACTURER),
            samsungBatteryReviewed = appSettings.samsungBatteryReviewed,
            includeOptionalAntiCheat = true,
            requireCamera = true,
        ).size
    }
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val activeDot = if (dark) Color(0xFF30D158) else Color(0xFF1B5E20)
    val inactiveDot = if (dark) Color(0xFFFFD166) else Color(0xFF8A4B08)

    LazyColumn(modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Text("ЗАЩИТА S24 ULTRA · $enabledCount / 7 АКТИВНО", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(progress = { enabledCount / 7f }, modifier = Modifier.fillMaxWidth(), color = activeDot, trackColor = MaterialTheme.colorScheme.surfaceVariant)
        }
        item {
            if (remaining == 0) TextButton(onClick = { wizardVisible = true }, modifier = Modifier.fillMaxWidth()) { Text("Все настройки активны", color = activeDot) }
            else Button(onClick = { wizardVisible = true }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onSurface, contentColor = MaterialTheme.colorScheme.surface)) {
                Text("Настроить всё по очереди (осталось $remaining)")
            }
            TextButton(onClick = { reviewSamsungOnReturn = launchBestEffort(setupIntents(context, SetupStep.SAMSUNG_ONE_UI_BATTERY)) }, modifier = Modifier.fillMaxWidth()) { Text("Samsung One UI: спящий режим") }
        }
        item {
            Card(onClick = { maxRootExpanded = !maxRootExpanded }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Максимум без Root", style = MaterialTheme.typography.titleLarge)
                        Icon(if (maxRootExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, contentDescription = if (maxRootExpanded) "Свернуть" else "Подробнее")
                    }
                    Text("Knox остаётся целым", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (maxRootExpanded) {
                        Spacer(Modifier.height(8.dp))
                        Text("Обычное приложение не может полностью блокировать системное меню питания, принудительную остановку, разряд батареи или все ограничения One UI. Accessibility Guard может закрывать некоторые обнаруженные системные окна во время звонка, но не гарантирует защиту от каждого обхода. Закрепление экрана и Shizuku требуют отдельных действий пользователя и тоже не являются абсолютной защитой.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Возвращать экран при нажатии Home", style = MaterialTheme.typography.titleMedium)
                        Text("Во время звонка возвращает миссию на экран после ухода из WakeCore.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(checked = appSettings.homeSnapBackEnabled, onCheckedChange = { enabled -> store.updateSettings { it.copy(homeSnapBackEnabled = enabled) } })
                }
            }
        }
        items(rows) { row ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(row.title, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(3.dp))
                        Text(row.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Surface(Modifier.size(8.dp), shape = CircleShape, color = if (row.enabled) activeDot else inactiveDot, content = {})
                            Text(if (row.enabled) "Включено" else "Нужна настройка", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    when {
                        row.toggleChecked != null -> Switch(checked = row.toggleChecked, onCheckedChange = { row.onToggle?.invoke(it) })
                        else -> TextButton(enabled = row.actionEnabled, onClick = row.action) { Text(row.actionLabel) }
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(Modifier.size(8.dp), shape = CircleShape, color = activeDot, content = {})
                        Text("Direct Boot · всегда доступно", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Расписание лежит в Device Protected Storage, а при загрузке зарегистрирован LOCKED_BOOT_COMPLETED. Это позволяет восстановить таймер до первой разблокировки, если ОС допускает запуск на устройстве. После аппаратной перезагрузки удержанием Power около 7 секунд текущий звонок и аудиосессия прекращаются; Android может отложить или ограничить запуск воспроизведения до разблокировки. WakeCore не предотвращает аппаратный перезапуск и не обещает звонок до PIN на каждом устройстве.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Тест будильника", style = MaterialTheme.typography.titleMedium)
                    Text("Проверить звук, ротацию мемов и цепочку миссий без ожидания времени.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (alarms.isEmpty()) {
                        Text("Сначала создайте будильник на главном экране.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        val selectedAlarm = alarms.firstOrNull { it.id == testAlarmId } ?: alarms.first()
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(alarms, key = { it.id }) { alarm ->
                                val timeText = String.format(Locale.getDefault(), "%02d:%02d", alarm.hour, alarm.minute)
                                val chipLabel = if (alarm.label.isNotBlank()) "$timeText · ${alarm.label}" else timeText
                                FilterChip(
                                    selected = alarm.id == selectedAlarm.id,
                                    onClick = { testAlarmId = alarm.id },
                                    label = { Text(chipLabel, maxLines = 1) },
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                if (store.activeRinging.value != null || AlarmRingingService.isRinging.value) {
                                    Toast.makeText(context, "Сначала завершите текущий звонок", Toast.LENGTH_SHORT).show()
                                } else {
                                    AlarmRingingService.startRinging(context, selectedAlarm.id, isTest = true)
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Запустить тестовый звонок")
                        }
                    }
                }
            }
        }
        item {
            Text("One UI: Батарея → Не ограничено; Приложения в режиме ожидания → Никогда. Эти системные настройки могут помочь доставке будильника, но не отменяют правила Android.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    AutoSetupWizardDialog(visible = wizardVisible, includeOptionalAntiCheat = true, requireCamera = true) { wizardVisible = false; revision++ }
}

private fun shieldRows(
    context: Context,
    isRinging: Boolean,
    settings: AppSettings,
    updateSettings: ((AppSettings) -> AppSettings) -> Unit,
    launchSettings: (List<Intent>) -> Unit,
    requestCamera: () -> Unit,
    requestNotifications: () -> Unit,
): List<PermissionRow> {
    val status = AntiCheatStatusChecker.check(context)
    val admin = context.getSystemService(DevicePolicyManager::class.java)
    val adminComponent = ComponentName(context, WakeCoreDeviceAdminReceiver::class.java)
    val notificationSettings = notificationSettingsIntent(context)
    val appDetails = appDetailsIntent(context)
    return listOf(
        PermissionRow("Точные будильники", "Разрешает точный сигнал; без него Android использует менее точное расписание.", status.canScheduleExactAlarms, action = {
            if (Build.VERSION.SDK_INT >= 31) launchSettings(listOf(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")), appDetails))
        }),
        PermissionRow("Уведомления", "Показывают состояние активного звонка и действие для его завершения.", status.hasNotificationPermission, action = requestNotifications),
        PermissionRow("Полноэкранный сигнал", "Разрешает показывать экран звонка над блокировкой, если это разрешено Android.", status.canUseFullScreenIntent, action = {
            if (Build.VERSION.SDK_INT >= 34) launchSettings(listOf(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${context.packageName}")), notificationSettings, appDetails))
            else launchSettings(listOf(notificationSettings, appDetails))
        }),
        PermissionRow("Батарея без ограничений", "Разрешает исключение из Doze. Это может улучшить доставку отложенных задач, но не гарантирует её.", status.isIgnoringBatteryOptimizations, action = {
            val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
            val list = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            launchSettings(listOf(request, list, appDetails))
        }),
        PermissionRow("Защита от выключения и «Остановить»", "Служба доступности обрабатывает события экрана только во время звонка. Данные не отправляются.", status.isAccessibilityGuardActive, action = { launchSettings(listOf(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), appDetails)) }, toggleChecked = settings.accessibilityGuardEnabled, onToggle = { enabled ->
            updateSettings { it.copy(accessibilityGuardEnabled = enabled) }
            if (enabled) launchSettings(listOf(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), appDetails))
        }),
        PermissionRow("Администратор устройства", "Android попросит отключить права администратора перед удалением приложения. Это дополнительный шаг, а не запрет удаления.", status.isDeviceAdminActive, actionLabel = if (status.isDeviceAdminActive) "Отключить" else "Включить", actionEnabled = !status.isDeviceAdminActive || !isRinging, action = {
            if (status.isDeviceAdminActive) {
                if (!isRinging) admin.removeActiveAdmin(adminComponent)
            } else launchSettings(listOf(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent), appDetails))
        }),
        PermissionRow("Камера", "Требуется только для сканирования штрихкода; разрешение можно отозвать в любой момент.", status.hasCameraPermission, actionLabel = if (status.hasCameraPermission) "Настроить" else "Разрешить", action = requestCamera),
    )
}

private fun notificationSettingsIntent(context: Context) = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

private fun appDetailsIntent(context: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

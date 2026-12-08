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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wakecore.app.data.prefs.WakeCoreStore
import com.wakecore.app.service.AntiCheatStatusChecker
import com.wakecore.app.service.ShieldStatus
import com.wakecore.app.service.WakeCoreDeviceAdminReceiver

enum class SetupStep { NOTIFICATIONS, EXACT_ALARMS, FULL_SCREEN_INTENT, BATTERY_UNRESTRICTED, SAMSUNG_ONE_UI_BATTERY, ACCESSIBILITY_GUARD, DEVICE_ADMIN, CAMERA }

object SetupStepPlanner {
    fun missingSteps(status: ShieldStatus, isSamsung: Boolean, samsungBatteryReviewed: Boolean, includeOptionalAntiCheat: Boolean, requireCamera: Boolean, skipped: Set<SetupStep> = emptySet()): List<SetupStep> = buildList {
        if (!status.hasNotificationPermission) add(SetupStep.NOTIFICATIONS)
        if (!status.canScheduleExactAlarms) add(SetupStep.EXACT_ALARMS)
        if (!status.canUseFullScreenIntent) add(SetupStep.FULL_SCREEN_INTENT)
        if (!status.isIgnoringBatteryOptimizations) add(SetupStep.BATTERY_UNRESTRICTED)
        if (isSamsung && !samsungBatteryReviewed) add(SetupStep.SAMSUNG_ONE_UI_BATTERY)
        if (includeOptionalAntiCheat && !status.isAccessibilityGuardActive) add(SetupStep.ACCESSIBILITY_GUARD)
        if (includeOptionalAntiCheat && !status.isDeviceAdminActive) add(SetupStep.DEVICE_ADMIN)
        if (requireCamera && !status.hasCameraPermission) add(SetupStep.CAMERA)
    }.filterNot { it in skipped }

    fun hasCriticalMissing(status: ShieldStatus, requireCamera: Boolean = false): Boolean =
        !status.hasNotificationPermission || !status.canScheduleExactAlarms || !status.canUseFullScreenIntent ||
            !status.isIgnoringBatteryOptimizations || (requireCamera && !status.hasCameraPermission)
}
internal fun isSamsungManufacturer(manufacturer: String) = manufacturer.equals("samsung", ignoreCase = true)

@Composable
fun AutoSetupWizardDialog(
    visible: Boolean,
    includeOptionalAntiCheat: Boolean,
    requireCamera: Boolean,
    onboarding: Boolean = false,
    onFinished: (Boolean) -> Unit,
) {
    if (!visible) return
    val context = LocalContext.current
    val store = remember(context) { WakeCoreStore.getInstance(context) }
    val settings by store.settings.collectAsStateWithLifecycle()
    var status by remember { mutableStateOf(AntiCheatStatusChecker.check(context)) }
    var pendingStepName by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingSettingsFallback by rememberSaveable { mutableStateOf(false) }
    var initialQueueNames by rememberSaveable { mutableStateOf<List<String>?>(null) }
    var skippedNames by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var attempted by rememberSaveable { mutableStateOf(false) }
    var changed by rememberSaveable { mutableStateOf(false) }
    val samsung = isSamsungManufacturer(Build.MANUFACTURER)
    val skipped = skippedNames.mapNotNull { runCatching { SetupStep.valueOf(it) }.getOrNull() }.toSet()
    val queue = SetupStepPlanner.missingSteps(status, samsung, settings.samsungBatteryReviewed, includeOptionalAntiCheat, requireCamera, skipped)
    if (initialQueueNames == null) initialQueueNames = SetupStepPlanner.missingSteps(status, samsung, settings.samsungBatteryReviewed, includeOptionalAntiCheat, requireCamera).map { it.name }
    val initialTotal = initialQueueNames.orEmpty().size.coerceAtLeast(queue.size)
    val completed = (initialTotal - queue.size).coerceAtLeast(0)
    val current = queue.firstOrNull()
    fun refresh(launchedStep: SetupStep?) {
        status = AntiCheatStatusChecker.check(context)
        if (launchedStep == SetupStep.SAMSUNG_ONE_UI_BATTERY) store.updateSettings { it.copy(samsungBatteryReviewed = true) }
        val nowMissing = SetupStepPlanner.missingSteps(status, samsung, settings.samsungBatteryReviewed || launchedStep == SetupStep.SAMSUNG_ONE_UI_BATTERY, includeOptionalAntiCheat, requireCamera, skipped)
        changed = launchedStep != null && launchedStep !in nowMissing
        attempted = !changed
        if (changed) {
            pendingStepName = null
            pendingSettingsFallback = false
        }
    }
    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh(pendingStepName?.let { runCatching { SetupStep.valueOf(it) }.getOrNull() }) }
    val notificationsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val step = pendingStepName?.let { runCatching { SetupStep.valueOf(it) }.getOrNull() }
        refresh(step)
        if (!granted && pendingStepName == SetupStep.NOTIFICATIONS.name && Build.VERSION.SDK_INT >= 33 && (context as? Activity)?.let { !ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.POST_NOTIFICATIONS) } == true) {
            pendingSettingsFallback = true
            attempted = true
            changed = false
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val step = pendingStepName?.let { runCatching { SetupStep.valueOf(it) }.getOrNull() }
        refresh(step)
        if (!granted && pendingStepName == SetupStep.CAMERA.name && (context as? Activity)?.let { !ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.CAMERA) } == true) {
            pendingSettingsFallback = true
            attempted = true
            changed = false
        }
    }
    fun open(step: SetupStep) {
        pendingStepName = step.name
        attempted = false
        changed = false
        if (step == SetupStep.ACCESSIBILITY_GUARD && !settings.accessibilityGuardEnabled) {
            store.updateSettings { it.copy(accessibilityGuardEnabled = true) }
            status = AntiCheatStatusChecker.check(context)
            val nowMissing = SetupStepPlanner.missingSteps(status, samsung, true, includeOptionalAntiCheat, requireCamera, skipped)
            if (step !in nowMissing) {
                pendingStepName = null
                changed = true
                return
            }
        }
        if (pendingSettingsFallback && step == SetupStep.NOTIFICATIONS) {
            if (!launchIntents(settingsLauncher, listOf(notificationSettings(context), appDetails(context)))) attempted = true
            return
        }
        if (pendingSettingsFallback && step == SetupStep.CAMERA) {
            if (!launchIntents(settingsLauncher, listOf(appDetails(context)))) attempted = true
            return
        }
        if (step == SetupStep.NOTIFICATIONS && Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS); return
        }
        if (step == SetupStep.CAMERA && context.checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            cameraLauncher.launch(Manifest.permission.CAMERA); return
        }
        val intents = setupIntents(context, step)
        if (!launchIntents(settingsLauncher, intents)) { attempted = true; changed = false }
    }
    val titles = mapOf(
        SetupStep.NOTIFICATIONS to ("Уведомления" to "Разреши WakeCore отправлять уведомления, чтобы будильник мог сообщить о звонке."),
        SetupStep.EXACT_ALARMS to ("Точные будильники" to "Включи для WakeCore разрешение на точное планирование будильников."),
        SetupStep.FULL_SCREEN_INTENT to ("Поверх экрана блокировки" to "Разреши полноэкранные уведомления для WakeCore, чтобы показать экран звонка поверх блокировки."),
        SetupStep.BATTERY_UNRESTRICTED to ("Батарея без ограничений" to "Разреши WakeCore работать без ограничений оптимизации батареи."),
        SetupStep.SAMSUNG_ONE_UI_BATTERY to ("Неспящие приложения" to "Добавь WakeCore в список «Неспящие приложения» (Never sleeping apps)."),
        SetupStep.ACCESSIBILITY_GUARD to ("Защита от выключения и «Остановить»" to "Открой «Установленные приложения» → WakeCore → включи службу доступности."),
        SetupStep.DEVICE_ADMIN to ("Администратор устройства" to "Подтверди системный запрос, чтобы защитить звонок от случайной остановки."),
        SetupStep.CAMERA to ("Камера" to "Разреши доступ к камере для сканирования штрихкодов и QR-кодов."),
    )
    val criticalReady = !SetupStepPlanner.hasCriticalMissing(status, requireCamera)
    AlertDialog(
        onDismissRequest = { if (onboarding) store.updateSettings { it.copy(setupWizardDismissed = true) }; onFinished(false) },
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
        title = { Text(if (current == null && criticalReady) "Всё настроено!" else "Настройка WakeCore") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (current == null && criticalReady && queue.isEmpty()) {
                    val successGreen = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF30D158) else Color(0xFF1B5E20)
                    Text("Всё настроено! Будильник готов будить на 100%", color = successGreen)
                }
                else if (current == null) Text("Критические разрешения ещё не настроены. Их можно открыть в щите.")
                else {
                    Text("ШАГ ${completed + 1} ИЗ ${initialTotal.coerceAtLeast(1)}", style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"))
                    LinearProgressIndicator(
                        progress = { completed / initialTotal.coerceAtLeast(1).toFloat() },
                        modifier = Modifier.fillMaxWidth(),
                        trackColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(titles.getValue(current).first, style = MaterialTheme.typography.titleLarge)
                    Text(titles.getValue(current).second)
                    if (attempted && !changed) Text("Настройка пока не изменилась. Можно повторить или пропустить этот шаг.", color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            if (current == null) TextButton(onClick = { onFinished(criticalReady) }) { Text("Готово") }
            else Button(onClick = { attempted = false; changed = false; open(current) }) { Text(if (attempted) "Повторить" else if (queue.size > 1) "Настроить всё по очереди" else "Открыть настройку") }
        },
        dismissButton = {
            Row {
                if (current != null) TextButton(onClick = {
                    skippedNames = skippedNames + current.name
                    pendingStepName = null
                    pendingSettingsFallback = false
                    attempted = false
                    changed = false
                }) { Text("Пропустить") }
                TextButton(onClick = { if (onboarding) store.updateSettings { it.copy(setupWizardDismissed = true) }; onFinished(false) }) { Text("Позже") }
            }
        },
    )
}

private fun appDetails(context: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
private fun notificationSettings(context: Context) = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
private fun launchIntents(launcher: androidx.activity.result.ActivityResultLauncher<Intent>, intents: List<Intent>): Boolean {
    for (intent in intents) {
        try {
            launcher.launch(intent)
            return true
        } catch (_: android.content.ActivityNotFoundException) {
        } catch (_: SecurityException) {
        }
    }
    return false
}
internal fun setupIntents(context: Context, step: SetupStep): List<Intent> {
    val pkg = Uri.parse("package:${context.packageName}")
    val details = appDetails(context)
    return when (step) {
        SetupStep.NOTIFICATIONS -> listOf(notificationSettings(context), details)
        SetupStep.EXACT_ALARMS -> listOf(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg), details)
        SetupStep.FULL_SCREEN_INTENT -> if (Build.VERSION.SDK_INT >= 34) listOf(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg), notificationSettings(context), details) else listOf(notificationSettings(context), details)
        SetupStep.BATTERY_UNRESTRICTED -> listOf(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), details)
        SetupStep.SAMSUNG_ONE_UI_BATTERY -> listOf(
            Intent("com.samsung.android.sm.ACTION_OPEN_CHECKABLE_LISTACTIVITY").setPackage("com.samsung.android.lool").putExtra("activity_type", 2),
            Intent().setComponent(ComponentName("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity")),
            Intent().setComponent(ComponentName("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity")),
            Intent().setComponent(ComponentName("com.samsung.android.sm", "com.samsung.android.sm.battery.ui.BatteryActivity")),
            Intent("com.samsung.android.sm.ACTION_BATTERY"), details,
        )
        SetupStep.ACCESSIBILITY_GUARD -> listOf(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), details)
        SetupStep.DEVICE_ADMIN -> listOf(Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, ComponentName(context, WakeCoreDeviceAdminReceiver::class.java)), details)
        SetupStep.CAMERA -> listOf(details)
    }
}

package com.wakecore.app.ui.main

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wakecore.app.data.prefs.WakeCoreStore
import com.wakecore.app.domain.model.Alarm
import com.wakecore.app.domain.model.ThemeMode
import com.wakecore.app.domain.scheduler.AlarmScheduler
import com.wakecore.app.ui.alarms.AlarmEditorScreen
import com.wakecore.app.ui.alarms.AlarmsListScreen
import com.wakecore.app.ui.sounds.SoundLibraryScreen
import com.wakecore.app.ui.shield.ShieldHubScreen
import com.wakecore.app.ui.fitness.FitnessFoundationScreen
import com.wakecore.app.ui.shield.AutoSetupWizardDialog
import com.wakecore.app.service.AntiCheatStatusChecker
import com.wakecore.app.ui.shield.SetupStepPlanner

private enum class HomeTab(val title: String) { ALARMS("Будильники"), SOUNDS("Звуки"), SHIELD("Защита"), FITNESS("Фитнес") }

@Composable
fun MainScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = remember { WakeCoreStore.getInstance(context) }
    val alarms by store.alarms.collectAsStateWithLifecycle()
    val settings by store.settings.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(HomeTab.ALARMS.name) }
    var editingAlarm by rememberSaveable { mutableStateOf<String?>(null) }
    var editorOpen by rememberSaveable { mutableStateOf(false) }
    var showSetup by rememberSaveable { mutableStateOf(false) }
    var onboardingSetup by rememberSaveable { mutableStateOf(false) }
    var setupChecked by rememberSaveable { mutableStateOf(false) }
    var setupAlarmId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = HomeTab.valueOf(tab)

    val scheduler = remember(context) { AlarmScheduler(context) }
    LaunchedEffect(settings.setupWizardDismissed, setupChecked) {
        if (!setupChecked) {
            setupChecked = true
            val status = AntiCheatStatusChecker.check(context)
            if (!settings.setupWizardDismissed && SetupStepPlanner.hasCriticalMissing(status)) { showSetup = true; onboardingSetup = true }
        }
    }
    LaunchedEffect(alarms) { scheduler.rescheduleAll(alarms) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, alarms) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) scheduler.rescheduleAll(alarms) }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    if (editorOpen) {
        AlarmEditorScreen(alarmId = editingAlarm, onBack = { editorOpen = false; editingAlarm = null }, onSetupRequired = { id -> editorOpen = false; editingAlarm = null; setupAlarmId = id }, modifier = modifier)
        return
    }
    Scaffold(modifier = modifier, bottomBar = {
        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
            HomeTab.entries.forEach { item ->
                val icon = when (item) { HomeTab.ALARMS -> Icons.Rounded.Alarm; HomeTab.SOUNDS -> Icons.Rounded.GraphicEq; HomeTab.SHIELD -> Icons.Rounded.Shield; HomeTab.FITNESS -> Icons.Rounded.FitnessCenter }
                NavigationBarItem(selected = selected == item, onClick = { tab = item.name }, icon = { Icon(icon, contentDescription = item.title) }, label = { Text(item.title) }, colors = NavigationBarItemDefaults.colors(selectedIconColor = MaterialTheme.colorScheme.primary, selectedTextColor = MaterialTheme.colorScheme.primary, unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant, unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant, indicatorColor = MaterialTheme.colorScheme.primaryContainer))
            }
        }
    }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Header(settings.themeMode, onTheme = { mode -> store.updateSettings { it.copy(themeMode = mode) } })
            when (selected) {
                HomeTab.ALARMS -> AlarmsListScreen(onEditAlarm = { id -> editingAlarm = id; editorOpen = true }, onOpenShield = { tab = HomeTab.SHIELD.name }, onSetup = { onboardingSetup = false; showSetup = true }, setupAlarmId = setupAlarmId, onSetupHandled = { setupAlarmId = null })
                HomeTab.SOUNDS -> SoundLibraryScreen(Modifier.fillMaxSize())
                HomeTab.SHIELD -> ShieldHubScreen(Modifier.fillMaxSize())
                HomeTab.FITNESS -> FitnessFoundationScreen(Modifier.fillMaxSize())
            }
        }
    }
    AutoSetupWizardDialog(visible = showSetup, includeOptionalAntiCheat = true, requireCamera = false, onboarding = onboardingSetup) { showSetup = false; onboardingSetup = false }
}

@Composable
private fun Header(mode: ThemeMode, onTheme: (ThemeMode) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text("WAKECORE", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 2.sp))
        val modes = listOf(ThemeMode.OLED_DARK to "OLED", ThemeMode.MINIMAL_LIGHT to "Светлая", ThemeMode.SYSTEM to "Авто")
        val index = modes.indexOfFirst { it.first == mode }.coerceAtLeast(0)
        Surface(onClick = { onTheme(modes[(index + 1) % modes.size].first) }, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onSurface) {
            Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(modes[index].second, style = MaterialTheme.typography.labelLarge)
                Icon(Icons.Rounded.ExpandMore, contentDescription = "Сменить тему", modifier = Modifier.size(18.dp))
            }
        }
    }
}

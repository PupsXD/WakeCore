package com.wakecore.app.service

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent
import com.wakecore.app.data.prefs.WakeCoreStore
import java.util.Locale

class WakeCoreAccessibilityService : AccessibilityService() {
    private val store by lazy { WakeCoreStore.getInstance(this) }
    private val power by lazy { getSystemService(PowerManager::class.java) }

    override fun onServiceConnected() {
        super.onServiceConnected()
        connectedGuard = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        if (connectedGuard === this) connectedGuard = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (connectedGuard === this) connectedGuard = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (!AlarmRingingService.isRinging.value || !store.settings.value.accessibilityGuardEnabled) return
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || !power.isInteractive) return
        val alarm = AlarmRingingService.activeAlarm.value ?: return
        val app = event.packageName?.toString()?.lowercase(Locale.ROOT) ?: return
        val window = event.className?.toString()?.lowercase(Locale.ROOT).orEmpty()
        if (app == packageName) return
        val words = event.text.joinToString(" ").lowercase(Locale.ROOT)
        val systemUi = app == "com.android.systemui" || app == "com.samsung.android.globalactions"
        val shade = systemUi && SHADE_MARKERS.any { it in window || it in words }
        val powerMenu = alarm.preventPowerOff && systemUi && (
            app == "com.samsung.android.globalactions" ||
                POWER_CLASSES.any { it in window } ||
                (window == "android.app.dialog" && POWER_WORDS.any { it in words })
            )
        val appInfo = app == "com.android.settings" &&
            ("wakecore" in words || "com.wakecore.app" in words) &&
            (SETTINGS_MARKERS.any { it in words } || "appinfo" in window || "installedappdetails" in window)
        if (!shade && !powerMenu && !appInfo) return
        if (shade && Build.VERSION.SDK_INT >= 31) {
            performGlobalAction(GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
        }
        performGlobalAction(GLOBAL_ACTION_BACK)
        AlarmRingingService.bringRingingActivityForward(this, alarm.id)
    }

    override fun onInterrupt() = Unit

    companion object {
        internal var connectedGuard: WakeCoreAccessibilityService? = null
            private set
        private val SHADE_MARKERS = listOf(
            "notificationshade", "notification shade", "statusbar", "quicksettings", "quick settings", "быстрые настройки",
        )
        private val POWER_CLASSES = listOf("globalactions", "poweroff", "shutdown")
        private val POWER_WORDS = listOf("power off", "restart", "выключить", "перезагрузить", "выключение", "перезагрузка")
        private val SETTINGS_MARKERS = listOf("force stop", "app info", "остановить", "о приложении")
    }
}

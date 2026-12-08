package com.wakecore.app.service

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.admin.DeviceAdminReceiver
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import com.wakecore.app.R
import com.wakecore.app.data.prefs.WakeCoreStore

class WakeCoreDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence =
        context.getText(R.string.device_admin_disable_warning)
}

data class ShieldStatus(
    val canScheduleExactAlarms: Boolean,
    val hasNotificationPermission: Boolean,
    val canUseFullScreenIntent: Boolean,
    val isIgnoringBatteryOptimizations: Boolean,
    val isAccessibilityGuardActive: Boolean,
    val isDeviceAdminActive: Boolean,
    val hasCameraPermission: Boolean,
)

object AntiCheatStatusChecker {
    fun check(context: Context): ShieldStatus {
        val alarms = context.getSystemService(AlarmManager::class.java)
        val notifications = context.getSystemService(NotificationManager::class.java)
        val accessibility = context.getSystemService(AccessibilityManager::class.java)
        val power = context.getSystemService(PowerManager::class.java)
        val policies = context.getSystemService(DevicePolicyManager::class.java)
        val guard = ComponentName(context, WakeCoreAccessibilityService::class.java)
        return ShieldStatus(
            canScheduleExactAlarms = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms(),
            hasNotificationPermission = notifications.areNotificationsEnabled() &&
                (Build.VERSION.SDK_INT < 33 || granted(context, Manifest.permission.POST_NOTIFICATIONS)),
            canUseFullScreenIntent = Build.VERSION.SDK_INT < 34 || notifications.canUseFullScreenIntent(),
            isIgnoringBatteryOptimizations = power.isIgnoringBatteryOptimizations(context.packageName),
            isAccessibilityGuardActive = WakeCoreStore.getInstance(context).settings.value.accessibilityGuardEnabled &&
                accessibility.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any {
                    val service = it.resolveInfo.serviceInfo
                    ComponentName(service.packageName, service.name) == guard
                },
            isDeviceAdminActive = policies.isAdminActive(ComponentName(context, WakeCoreDeviceAdminReceiver::class.java)),
            hasCameraPermission = granted(context, Manifest.permission.CAMERA),
        )
    }

    private fun granted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}

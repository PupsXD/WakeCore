package com.wakecore.app

import android.os.Bundle
import android.os.Build
import android.graphics.Color as AndroidColor
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wakecore.app.data.prefs.WakeCoreStore
import com.wakecore.app.domain.model.ThemeMode
import com.wakecore.app.ui.theme.WakeCoreTheme

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    setContent {
      val store = WakeCoreStore.getInstance(this)
      val settings by store.settings.collectAsStateWithLifecycle()
      val systemDark = isSystemInDarkTheme()
      val dark = when (settings.themeMode) { ThemeMode.OLED_DARK -> true; ThemeMode.MINIMAL_LIGHT -> false; ThemeMode.SYSTEM -> systemDark }
      SideEffect {
        val barStyle = if (dark) SystemBarStyle.dark(AndroidColor.TRANSPARENT) else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
      }
      val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
      LaunchedEffect(Unit) {
        val prefs = getSharedPreferences("wakecore_ui", MODE_PRIVATE)
        val notGranted = Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        if (notGranted && !prefs.getBoolean("notifications_prompted", false)) {
          prefs.edit().putBoolean("notifications_prompted", true).apply()
          notifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
      }
      WakeCoreTheme(settings.themeMode) { Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { MainNavigation() } }
    }
  }
}

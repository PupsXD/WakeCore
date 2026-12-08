package com.wakecore.app

import android.app.Application
import com.wakecore.app.data.prefs.WakeCoreStore

class WakeCoreApplication : Application() {
    val store: WakeCoreStore by lazy { WakeCoreStore.getInstance(this) }

    override fun onCreate() {
        super.onCreate()
        store
    }
}

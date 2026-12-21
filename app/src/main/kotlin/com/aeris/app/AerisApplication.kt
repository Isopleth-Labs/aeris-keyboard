package com.aeris.app

import android.app.Application
import com.aeris.core.model.config.RuntimeKeyboardConfigStore

class AerisApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val prefs = getSharedPreferences("aeris_runtime_config", MODE_PRIVATE)
        RuntimeKeyboardConfigStore.initializePersistence(
            read = { prefs.getString("config_json", null) },
            write = { prefs.edit().putString("config_json", it).apply() }
        )
    }
}

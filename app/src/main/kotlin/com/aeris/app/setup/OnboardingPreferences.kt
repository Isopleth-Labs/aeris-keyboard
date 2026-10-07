package com.aeris.app.setup

import android.content.Context
import android.content.SharedPreferences

interface OnboardingPreferences {
    var hasSeenWelcome: Boolean
    var hasCompletedInitialSetup: Boolean
    fun reset()
}

class SharedPreferencesOnboardingPreferences(context: Context) : OnboardingPreferences {
    private val prefs: SharedPreferences = context.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    override var hasSeenWelcome: Boolean
        get() = prefs.getBoolean(KEY_HAS_SEEN_WELCOME, false)
        set(value) = prefs.edit().putBoolean(KEY_HAS_SEEN_WELCOME, value).apply()

    override var hasCompletedInitialSetup: Boolean
        get() = prefs.getBoolean(KEY_HAS_COMPLETED_INITIAL_SETUP, false)
        set(value) = prefs.edit().putBoolean(KEY_HAS_COMPLETED_INITIAL_SETUP, value).apply()

    override fun reset() {
        prefs.edit().clear().apply()
    }

    companion object {
        const val PREFS_NAME = "aeris_onboarding_prefs"
        const val KEY_HAS_SEEN_WELCOME = "has_seen_welcome"
        const val KEY_HAS_COMPLETED_INITIAL_SETUP = "has_completed_initial_setup"
    }
}

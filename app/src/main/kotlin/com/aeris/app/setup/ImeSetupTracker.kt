package com.aeris.app.setup

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ImeSetupTracker(
    val imeSystemManager: ImeSystemManager,
    val preferences: OnboardingPreferences
) {
    private val _setupState = MutableStateFlow(computeState())
    val setupState: StateFlow<ImeSetupState> = _setupState.asStateFlow()

    private fun computeState(): ImeSetupState {
        val enabled = imeSystemManager.isAerisEnabled()
        val selected = imeSystemManager.isAerisSelected()
        val completed = preferences.hasCompletedInitialSetup

        return when {
            !enabled -> {
                if (completed) ImeSetupState.PREVIOUSLY_COMPLETED_BUT_LATER_DISABLED
                else ImeSetupState.AERIS_NOT_ENABLED
            }
            !selected -> ImeSetupState.AERIS_ENABLED_NOT_SELECTED
            else -> ImeSetupState.AERIS_ENABLED_AND_SELECTED
        }
    }

    fun refresh() {
        _setupState.value = computeState()
    }

    /**
     * Initial routing rule:
     * if (!hasSeenWelcome) -> onboarding
     * else -> settings/home
     */
    fun shouldShowOnboarding(): Boolean = !preferences.hasSeenWelcome

    fun markStartedUsingAeris() {
        preferences.hasSeenWelcome = true
        preferences.hasCompletedInitialSetup = true
        refresh()
    }

    fun skipToSettings() {
        preferences.hasSeenWelcome = true
        preferences.hasCompletedInitialSetup = false
        refresh()
    }

    fun enableAeris(context: Context) {
        val intent = imeSystemManager.createEnableIntent()
        context.startActivity(intent)
    }

    fun selectAeris(context: Context): Boolean {
        val shown = imeSystemManager.showInputMethodPicker()
        if (!shown) {
            // Safe fallback if picker dialog cannot be displayed
            enableAeris(context)
        }
        return shown
    }
}

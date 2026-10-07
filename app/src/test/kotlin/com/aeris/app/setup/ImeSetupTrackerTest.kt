package com.aeris.app.setup

import android.content.ComponentName
import android.content.Intent
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.language.LanguageDefinitions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FakeImeSystemManager(
    var enabled: Boolean = false,
    var selected: Boolean = false,
    var pickerResult: Boolean = true,
    var packageName: String = "com.aeris.keyboard",
    var serviceClassName: String = "com.aeris.ime.service.AerisInputMethodService"
) : ImeSystemManager {

    var enableIntentCreatedCount = 0
    var showPickerInvokedCount = 0

    override fun isAerisEnabled(): Boolean = enabled
    override fun isAerisSelected(): Boolean = selected

    override fun createEnableIntent(): Intent {
        enableIntentCreatedCount++
        return Intent("android.settings.INPUT_METHOD_SETTINGS")
    }

    override fun showInputMethodPicker(): Boolean {
        showPickerInvokedCount++
        return pickerResult
    }

    override fun getAerisComponentName(): ComponentName {
        return ComponentName(packageName, serviceClassName)
    }
}

class FakeOnboardingPreferences(
    override var hasSeenWelcome: Boolean = false,
    override var hasCompletedInitialSetup: Boolean = false
) : OnboardingPreferences {
    override fun reset() {
        hasSeenWelcome = false
        hasCompletedInitialSetup = false
    }
}

class ImeSetupTrackerTest {

    private lateinit var systemManager: FakeImeSystemManager
    private lateinit var preferences: FakeOnboardingPreferences
    private lateinit var tracker: ImeSetupTracker

    @Before
    fun setUp() {
        RuntimeKeyboardConfigStore.resetToDefaults()
        systemManager = FakeImeSystemManager()
        preferences = FakeOnboardingPreferences()
        tracker = ImeSetupTracker(systemManager, preferences)
    }

    @Test
    fun testFirstLaunchWithAerisDisabled() {
        systemManager.enabled = false
        systemManager.selected = false
        preferences.hasSeenWelcome = false
        preferences.hasCompletedInitialSetup = false

        tracker.refresh()

        assertTrue("Initial launch must direct to onboarding", tracker.shouldShowOnboarding())
        assertEquals(ImeSetupState.AERIS_NOT_ENABLED, tracker.setupState.value)
    }

    @Test
    fun testAerisEnabledNotSelected() {
        systemManager.enabled = true
        systemManager.selected = false
        preferences.hasSeenWelcome = false

        tracker.refresh()

        assertTrue(tracker.shouldShowOnboarding())
        assertEquals(ImeSetupState.AERIS_ENABLED_NOT_SELECTED, tracker.setupState.value)
    }

    @Test
    fun testAerisEnabledAndSelected() {
        systemManager.enabled = true
        systemManager.selected = true
        preferences.hasSeenWelcome = false

        tracker.refresh()

        assertTrue("Presentation routing depends on hasSeenWelcome, not selected state", tracker.shouldShowOnboarding())
        assertEquals(ImeSetupState.AERIS_ENABLED_AND_SELECTED, tracker.setupState.value)
    }

    @Test
    fun testReturnFromSettingsRefresh() {
        systemManager.enabled = false
        systemManager.selected = false
        tracker.refresh()
        assertEquals(ImeSetupState.AERIS_NOT_ENABLED, tracker.setupState.value)

        // User goes to Android settings and turns on Aeris
        systemManager.enabled = true
        // Returning from Settings triggers refresh on ON_RESUME
        tracker.refresh()
        assertEquals(ImeSetupState.AERIS_ENABLED_NOT_SELECTED, tracker.setupState.value)

        // User invokes picker and selects Aeris
        systemManager.selected = true
        tracker.refresh()
        assertEquals(ImeSetupState.AERIS_ENABLED_AND_SELECTED, tracker.setupState.value)
    }

    @Test
    fun testPickerCancellation() {
        systemManager.enabled = true
        systemManager.selected = false
        tracker.refresh()

        // User opens picker dialog, but dismisses/cancels without selecting Aeris
        systemManager.showInputMethodPicker()
        tracker.refresh()

        assertEquals(ImeSetupState.AERIS_ENABLED_NOT_SELECTED, tracker.setupState.value)
    }

    @Test
    fun testSkipFlowDoesNotForceOnboardingOnSubsequentLaunch() {
        systemManager.enabled = false
        systemManager.selected = false
        assertTrue(tracker.shouldShowOnboarding())

        tracker.skipToSettings()

        assertTrue("hasSeenWelcome must be true after Skip", preferences.hasSeenWelcome)
        assertFalse("hasCompletedInitialSetup must remain false after Skip", preferences.hasCompletedInitialSetup)
        assertFalse("Subsequent launch must not force onboarding after Skip", tracker.shouldShowOnboarding())
        assertEquals(ImeSetupState.AERIS_NOT_ENABLED, tracker.setupState.value)
    }

    @Test
    fun testCompletedFlowSetsBothFlags() {
        tracker.markStartedUsingAeris()

        assertTrue(preferences.hasSeenWelcome)
        assertTrue(preferences.hasCompletedInitialSetup)
        assertFalse(tracker.shouldShowOnboarding())
    }

    @Test
    fun testOnboardingProcessRecreation() {
        preferences.hasSeenWelcome = true
        preferences.hasCompletedInitialSetup = true
        systemManager.enabled = true
        systemManager.selected = true

        val restoredTracker = ImeSetupTracker(systemManager, preferences)

        assertFalse(restoredTracker.shouldShowOnboarding())
        assertEquals(ImeSetupState.AERIS_ENABLED_AND_SELECTED, restoredTracker.setupState.value)
    }

    @Test
    fun testCompletedOnboardingFollowedByAerisBeingDisabled() {
        preferences.hasSeenWelcome = true
        preferences.hasCompletedInitialSetup = true
        systemManager.enabled = true
        systemManager.selected = true
        tracker.refresh()
        assertEquals(ImeSetupState.AERIS_ENABLED_AND_SELECTED, tracker.setupState.value)

        // User later disables Aeris in Android System Settings
        systemManager.enabled = false
        systemManager.selected = false
        tracker.refresh()

        assertEquals(
            "Must report PREVIOUSLY_COMPLETED_BUT_LATER_DISABLED so Home can show recovery",
            ImeSetupState.PREVIOUSLY_COMPLETED_BUT_LATER_DISABLED,
            tracker.setupState.value
        )
        // Preferences must not be wiped
        assertTrue(preferences.hasCompletedInitialSetup)
        assertTrue(preferences.hasSeenWelcome)
    }

    @Test
    fun testLanguageSelectionReuseOfRuntimeConfigStore() {
        val initialLangs = RuntimeKeyboardConfigStore.config.value.enabledLanguageTags
        assertEquals(listOf("en-US", "hi-IN"), initialLangs)

        // Enable Marathi and Gujarati from onboarding/setup
        RuntimeKeyboardConfigStore.setLanguageEnabled("mr-IN", true)
        RuntimeKeyboardConfigStore.setLanguageEnabled("gu-IN", true)

        val updatedLangs = RuntimeKeyboardConfigStore.config.value.enabledLanguageTags
        assertEquals(listOf("en-US", "hi-IN", "mr-IN", "gu-IN"), updatedLangs)

        // Disable Marathi
        RuntimeKeyboardConfigStore.setLanguageEnabled("mr-IN", false)
        assertEquals(listOf("en-US", "hi-IN", "gu-IN"), RuntimeKeyboardConfigStore.config.value.enabledLanguageTags)
    }

    @Test
    fun testLastEnabledLanguageProtection() {
        RuntimeKeyboardConfigStore.setEnabledLanguages(listOf("en-US"))
        assertEquals(1, RuntimeKeyboardConfigStore.config.value.enabledLanguageTags.size)

        // Attempt to disable the last enabled language
        RuntimeKeyboardConfigStore.setLanguageEnabled("en-US", false)

        assertEquals(
            "Last enabled language must not be disabled",
            listOf("en-US"),
            RuntimeKeyboardConfigStore.config.value.enabledLanguageTags
        )
    }

    @Test
    fun testPhase4c1DefaultsPreserved() {
        assertEquals(listOf("en-US", "hi-IN"), LanguageDefinitions.DEFAULT_ENABLED_LANGUAGE_TAGS)
        assertEquals("en-US", LanguageDefinitions.DEFAULT_CURRENT_LANGUAGE_TAG)
        assertEquals(5, LanguageDefinitions.ALL_SUPPORTED_LANGUAGES.size)
    }

    @Test
    fun testSelectedBeforeFirstLaunch() {
        systemManager.enabled = true
        systemManager.selected = true
        preferences.hasSeenWelcome = false
        preferences.hasCompletedInitialSetup = false

        tracker.refresh()

        assertTrue("First launch must route to onboarding even if Aeris was already selected via ADB or system", tracker.shouldShowOnboarding())
        assertEquals(ImeSetupState.AERIS_ENABLED_AND_SELECTED, tracker.setupState.value)
    }

    @Test
    fun testExactComponentNameMatching() {
        val expectedPkg = "com.aeris.keyboard"
        val expectedCls = "com.aeris.ime.service.AerisInputMethodService"

        // Exact match
        assertTrue(
            "Exact ComponentName string must match",
            AndroidImeSystemManager.isExactComponentMatch(
                "com.aeris.keyboard/com.aeris.ime.service.AerisInputMethodService",
                expectedPkg,
                expectedCls
            )
        )

        // Substring package mismatch
        assertFalse(
            "Package substring match must NOT match",
            AndroidImeSystemManager.isExactComponentMatch(
                "com.aeris.keyboard.other/com.aeris.ime.service.AerisInputMethodService",
                expectedPkg,
                expectedCls
            )
        )

        // Substring class mismatch
        assertFalse(
            "Class mismatch must NOT match",
            AndroidImeSystemManager.isExactComponentMatch(
                "com.aeris.keyboard/com.aeris.ime.service.OtherService",
                expectedPkg,
                expectedCls
            )
        )

        // Completely unrelated IME (e.g. Gboard)
        assertFalse(
            "Unrelated IME must NOT match",
            AndroidImeSystemManager.isExactComponentMatch(
                "com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME",
                expectedPkg,
                expectedCls
            )
        )
    }

    @Test
    fun testMalformedOrNullDefaultInputMethod() {
        val expectedPkg = "com.aeris.keyboard"
        val expectedCls = "com.aeris.ime.service.AerisInputMethodService"

        assertFalse(AndroidImeSystemManager.isExactComponentMatch(null, expectedPkg, expectedCls))
        assertFalse(AndroidImeSystemManager.isExactComponentMatch("", expectedPkg, expectedCls))
        assertFalse(AndroidImeSystemManager.isExactComponentMatch("   ", expectedPkg, expectedCls))
        assertFalse(AndroidImeSystemManager.isExactComponentMatch("not_a_valid_component", expectedPkg, expectedCls))
        assertFalse(AndroidImeSystemManager.isExactComponentMatch("///", expectedPkg, expectedCls))
        assertFalse(AndroidImeSystemManager.isExactComponentMatch("pkg/class/extra/parts", expectedPkg, expectedCls))
    }
}


package com.aeris.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.aeris.app.setup.AndroidImeSystemManager
import com.aeris.app.setup.ImeSetupTracker
import com.aeris.app.setup.SharedPreferencesOnboardingPreferences
import com.aeris.app.ui.screens.AboutScreen
import com.aeris.app.ui.screens.AdvancedScreen
import com.aeris.app.ui.screens.AppearanceScreen
import com.aeris.app.ui.screens.ClipboardScreen
import com.aeris.app.ui.screens.CorrectionsAndSuggestionsScreen
import com.aeris.app.ui.screens.DictionaryScreen
import com.aeris.app.ui.screens.EmojiAndExpressionScreen
import com.aeris.app.ui.screens.EnglishSettingsScreen
import com.aeris.app.ui.screens.GlideAndGesturesScreen
import com.aeris.app.ui.screens.HandwritingScreen
import com.aeris.app.ui.screens.HindiPresetsScreen
import com.aeris.app.ui.screens.HomeScreen
import com.aeris.app.ui.screens.KeyboardAndFeelScreen
import com.aeris.app.ui.screens.LanguagesAndLayoutsScreen
import com.aeris.app.ui.screens.OnboardingScreen
import com.aeris.app.ui.screens.PhysicalKeyboardScreen
import com.aeris.app.ui.screens.PrivacyAndSecurityScreen
import com.aeris.app.ui.screens.CompetitiveTranscriptionHarnessScreen
import com.aeris.app.ui.screens.HumanTouchCalibrationScreen
import com.aeris.app.ui.screens.TestInputHarnessScreen
import com.aeris.app.ui.screens.VoiceTypingScreen
import com.aeris.app.ui.theme.AerisTheme
import com.aeris.core.model.config.RuntimeKeyboardConfigStore

class MainActivity : ComponentActivity() {

    private var onDestinationReceived: ((String) -> Unit)? = null

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra("destination")?.let { dest ->
            onDestinationReceived?.invoke(dest)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val config by RuntimeKeyboardConfigStore.config.collectAsState()
            val navController = rememberNavController()

            val imeSystemManager = remember { AndroidImeSystemManager(applicationContext) }
            val onboardingPreferences = remember { SharedPreferencesOnboardingPreferences(applicationContext) }
            val imeSetupTracker = remember { ImeSetupTracker(imeSystemManager, onboardingPreferences) }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        imeSetupTracker.refresh()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            val explicitDest = intent?.getStringExtra("destination")?.takeIf { it.isNotEmpty() }
            val startDest = explicitDest ?: if (imeSetupTracker.shouldShowOnboarding()) "onboarding" else "settings/home"

            DisposableEffect(navController) {
                onDestinationReceived = { dest ->
                    navController.navigate(dest)
                }
                onDispose {
                    onDestinationReceived = null
                }
            }

            AerisTheme(themeMode = config.themeMode) {
                Scaffold(modifier = Modifier.fillMaxSize()) { _ ->
                    NavHost(
                        navController = navController,
                        startDestination = startDest
                    ) {
                        composable("onboarding") {
                            OnboardingScreen(
                                tracker = imeSetupTracker,
                                onFinish = {
                                    navController.navigate("settings/home") {
                                        popUpTo("onboarding") { inclusive = true }
                                    }
                                }
                            )
                        }
                        composable("settings/home") {
                            HomeScreen(
                                tracker = imeSetupTracker,
                                onNavigate = { route -> navController.navigate(route) }
                            )
                        }
                        composable("settings/languages") {
                            LanguagesAndLayoutsScreen(
                                onBackClick = { navController.popBackStack() },
                                onNavigate = { route -> navController.navigate(route) }
                            )
                        }
                        composable("settings/languages/hindi-presets") {
                            HindiPresetsScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }
                        composable("settings/languages/english-settings") {
                            EnglishSettingsScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }
                        composable("settings/keyboard-feel") {
                            KeyboardAndFeelScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }
                        composable("settings/appearance") {
                            AppearanceScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }
                        composable("settings/corrections") {
                            CorrectionsAndSuggestionsScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }
                        composable("settings/glide") {
                            GlideAndGesturesScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }
                        composable("settings/voice") {
                            VoiceTypingScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }
                        composable("settings/physical-keyboard") {
                            PhysicalKeyboardScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }
                        composable("settings/handwriting") {
                            HandwritingScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }
                        composable("settings/clipboard") {
                            ClipboardScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }
                        composable("settings/dictionary") {
                            DictionaryScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }
                        composable("settings/expression") {
                            EmojiAndExpressionScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }
                        composable("settings/privacy") {
                            PrivacyAndSecurityScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }
                        composable("settings/advanced") {
                            AdvancedScreen(
                                onBackClick = { navController.popBackStack() },
                                onNavigate = { route -> navController.navigate(route) }
                            )
                        }
                        composable("settings/about") {
                            AboutScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }
                        composable("settings/test-harness") {
                            TestInputHarnessScreen(
                                onBackClick = { navController.popBackStack() },
                                onNavigate = { route -> navController.navigate(route) }
                            )
                        }
                        composable("settings/touch-calibration") {
                            HumanTouchCalibrationScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }
                        composable("settings/competitive-benchmark") {
                            CompetitiveTranscriptionHarnessScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }
}

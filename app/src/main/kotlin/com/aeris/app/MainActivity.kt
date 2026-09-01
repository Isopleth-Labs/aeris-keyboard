package com.aeris.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.aeris.app.ui.screens.AboutScreen
import com.aeris.app.ui.screens.AdvancedScreen
import com.aeris.app.ui.screens.AppearanceScreen
import com.aeris.app.ui.screens.ClipboardScreen
import com.aeris.app.ui.screens.CorrectionsAndSuggestionsScreen
import com.aeris.app.ui.screens.DictionaryScreen
import com.aeris.app.ui.screens.EmojiAndExpressionScreen
import com.aeris.app.ui.screens.GlideAndGesturesScreen
import com.aeris.app.ui.screens.HandwritingScreen
import com.aeris.app.ui.screens.HomeScreen
import com.aeris.app.ui.screens.KeyboardAndFeelScreen
import com.aeris.app.ui.screens.LanguagesAndLayoutsScreen
import com.aeris.app.ui.screens.PhysicalKeyboardScreen
import com.aeris.app.ui.screens.PrivacyAndSecurityScreen
import com.aeris.app.ui.screens.VoiceTypingScreen
import com.aeris.app.ui.theme.AerisTheme
import com.aeris.core.model.config.RuntimeKeyboardConfigStore

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val config by RuntimeKeyboardConfigStore.config.collectAsState()
            val navController = rememberNavController()

            androidx.compose.runtime.LaunchedEffect(intent) {
                intent?.getStringExtra("destination")?.let { dest ->
                    if (dest.isNotEmpty() && dest != "settings/home") {
                        navController.navigate(dest)
                    }
                }
            }

            AerisTheme(themeMode = config.themeMode) {
                Scaffold(modifier = Modifier.fillMaxSize()) { _ ->
                    NavHost(
                        navController = navController,
                        startDestination = "settings/home"
                    ) {
                        composable("settings/home") {
                            HomeScreen(
                                onNavigate = { route -> navController.navigate(route) }
                            )
                        }
                        composable("settings/languages") {
                            LanguagesAndLayoutsScreen(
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
                            com.aeris.app.ui.screens.TestInputHarnessScreen(
                                onBackClick = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }
}

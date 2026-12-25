package com.aeris.app.ui.screens

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEmotions
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardAlt
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Spellcheck
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.aeris.app.setup.ImeSetupState
import com.aeris.app.setup.ImeSetupTracker
import com.aeris.app.ui.components.AerisKeyboardPreview
import com.aeris.app.ui.components.AerisSettingRow
import com.aeris.app.ui.components.AerisSettingsSection
import com.aeris.app.ui.theme.AerisTheme
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.language.LanguageDefinitions
import com.aeris.core.model.render.ThemeMode

@Composable
private fun AerisDivider() {
    HorizontalDivider(
        color = AerisTheme.colors.outlineSubtle,
        thickness = 0.5.dp
    )
}

@Composable
fun HomeScreen(
    tracker: ImeSetupTracker,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentConfig by RuntimeKeyboardConfigStore.config.collectAsState()
    val setupState by tracker.setupState.collectAsState()
    val colors = AerisTheme.colors

    val appearanceSummary = when (currentConfig.themeMode) {
        ThemeMode.DYNAMIC -> "Dynamic · ${currentConfig.dynamicPalette.name.lowercase().replaceFirstChar { it.uppercase() }}"
        ThemeMode.SYSTEM -> "System · Adaptive"
        ThemeMode.LIGHT -> "Light · Clean"
        ThemeMode.DARK -> "Dark · Charcoal"
    }

    val activeLangDef = LanguageDefinitions.getByTag(currentConfig.currentLanguageTag)
    val activeLangName = activeLangDef?.displayName ?: currentConfig.currentLanguageTag
    val languagesSummary = "${currentConfig.enabledLanguageTags.size} enabled · Active: $activeLangName"

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = AerisTheme.spacing.screenMargin, vertical = AerisTheme.spacing.md)
    ) {
        Spacer(modifier = Modifier.height(AerisTheme.spacing.xs))

        // ── 1. Editorial Brand Header ──
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = colors.sageAccent, fontWeight = FontWeight.Bold)) {
                    append("Aeris ")
                }
                withStyle(SpanStyle(color = colors.textPrimary, fontWeight = FontWeight.Normal)) {
                    append("Keyboard")
                }
            },
            style = MaterialTheme.typography.headlineLarge
        )

        Spacer(modifier = Modifier.height(2.dp))

        Text(
            text = "Calm. Precise. Private.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary
        )

        Spacer(modifier = Modifier.height(AerisTheme.spacing.md))

        // ── 2. Live Setup & System Status Card ──
        SetupStatusCard(
            setupState = setupState,
            languagesCount = currentConfig.enabledLanguageTags.size,
            onEnable = { tracker.enableAeris(context) },
            onSelect = { tracker.selectAeris(context) },
            onTestHarness = { onNavigate("settings/test-harness") },
            onRerunSetup = { onNavigate("onboarding") }
        )

        Spacer(modifier = Modifier.height(AerisTheme.spacing.md))

        // ── 3. Compact Live Keyboard Preview ──
        AerisKeyboardPreview(modifier = Modifier.fillMaxWidth())

        // ── 4. Preferences Section ──
        // ── 4. Production Settings (8 Sections) ──
        AerisSettingsSection(title = "Settings") {
            AerisSettingRow(
                title = "Typing",
                supportingText = "Auto-capitalization, suggestions, and punctuation",
                icon = Icons.Rounded.Spellcheck,
                showChevron = true,
                onClick = { onNavigate("settings/typing") }
            )
            AerisDivider()

            AerisSettingRow(
                title = "Languages",
                supportingText = languagesSummary,
                icon = Icons.Rounded.Language,
                showChevron = true,
                onClick = { onNavigate("settings/languages") }
            )
            AerisDivider()

            AerisSettingRow(
                title = "Appearance",
                supportingText = appearanceSummary,
                icon = Icons.Rounded.ColorLens,
                showChevron = true,
                onClick = { onNavigate("settings/appearance") }
            )
            AerisDivider()

            AerisSettingRow(
                title = "Layout",
                supportingText = "Number row, bottom row keys, and touch timing",
                icon = Icons.Rounded.Keyboard,
                showChevron = true,
                onClick = { onNavigate("settings/layout") }
            )
            AerisDivider()

            AerisSettingRow(
                title = "Sound & haptics",
                supportingText = if (currentConfig.vibrateOnKeypress)
                    "Haptics on (${currentConfig.hapticIntensity.displayName.lowercase()}) · Click ${if (currentConfig.soundOnKeypress) "on" else "off"}"
                else
                    "Haptics off · Click ${if (currentConfig.soundOnKeypress) "on" else "off"}",
                icon = Icons.Rounded.Tune,
                showChevron = true,
                onClick = { onNavigate("settings/sound-haptics") }
            )
            AerisDivider()

            AerisSettingRow(
                title = "Clipboard",
                supportingText = "Local ephemeral clipboard and sensitive filtering",
                icon = Icons.Rounded.ContentPaste,
                showChevron = true,
                onClick = { onNavigate("settings/clipboard") }
            )
            AerisDivider()

            AerisSettingRow(
                title = "Privacy",
                supportingText = "Processing stays on your device · No internet permission",
                icon = Icons.Rounded.Security,
                showChevron = true,
                onClick = { onNavigate("settings/privacy") }
            )
            AerisDivider()

            AerisSettingRow(
                title = "About",
                supportingText = "Version 0.1.0 · Private multilingual typing for Android",
                icon = Icons.Rounded.Info,
                showChevron = true,
                onClick = { onNavigate("settings/about") }
            )
        }

        // ── 5. Setup & Activation Section ──
        AerisSettingsSection(title = "Setup & Recovery") {
            AerisSettingRow(
                title = "Enable Aeris",
                supportingText = if (setupState == ImeSetupState.AERIS_NOT_ENABLED || setupState == ImeSetupState.PREVIOUSLY_COMPLETED_BUT_LATER_DISABLED)
                    "Not enabled · Open Android Settings" else "Enabled in Android Settings",
                icon = Icons.Rounded.Settings,
                showChevron = true,
                onClick = { tracker.enableAeris(context) }
            )
            AerisDivider()

            AerisSettingRow(
                title = "Switch Keyboard",
                supportingText = if (setupState == ImeSetupState.AERIS_ENABLED_AND_SELECTED)
                    "Aeris is active" else "Select Aeris as active keyboard",
                icon = Icons.Rounded.CheckCircle,
                showChevron = true,
                onClick = { tracker.selectAeris(context) }
            )
            AerisDivider()

            AerisSettingRow(
                title = "Setup Wizard",
                supportingText = "Re-run first-time onboarding walkthrough",
                icon = Icons.Rounded.SwapHoriz,
                showChevron = true,
                onClick = { onNavigate("onboarding") }
            )
        }

        // ── 6. Internal Developer Harness & Diagnostics (Debug-only) ──
        if (com.aeris.app.BuildConfig.DEBUG) {
            AerisSettingsSection(
                title = "Internal Developer Harness",
                description = "Local diagnostic instruments, field testing, and calibration"
            ) {
                AerisSettingRow(
                    title = "Test Input Fields",
                    supportingText = "Interactive harness with various IME actions and field types",
                    icon = Icons.AutoMirrored.Rounded.MenuBook,
                    showChevron = true,
                    onClick = { onNavigate("settings/test-harness") }
                )
                AerisDivider()

                AerisSettingRow(
                    title = "Human Touch Calibration",
                    supportingText = "Live prompted tap accuracy, drift, and decision boundary harness",
                    icon = Icons.Rounded.Tune,
                    showChevron = true,
                    onClick = { onNavigate("settings/touch-calibration") }
                )
                AerisDivider()

                AerisSettingRow(
                    title = "Competitive Benchmark",
                    supportingText = "Side-by-side transcription test with live WPM/KSPC telemetry",
                    icon = Icons.Rounded.SwapHoriz,
                    showChevron = true,
                    onClick = { onNavigate("settings/competitive-benchmark") }
                )
                AerisDivider()

                AerisSettingRow(
                    title = "Engine Diagnostics",
                    supportingText = "EmergencyLayout, Matrix renderer, and telemetry export",
                    icon = Icons.Rounded.Info,
                    showChevron = true,
                    onClick = { onNavigate("settings/advanced") }
                )
                AerisDivider()

                AerisSettingRow(
                    title = "Icon Optical Audit",
                    supportingText = "Isolated 48x48dp calibration boxes on pitch-black background",
                    icon = Icons.Rounded.CheckCircle,
                    showChevron = true,
                    onClick = { onNavigate("settings/icon-audit") }
                )
            }
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.huge))
    }
}

@Composable
private fun SetupStatusCard(
    setupState: ImeSetupState,
    languagesCount: Int,
    onEnable: () -> Unit,
    onSelect: () -> Unit,
    onTestHarness: () -> Unit,
    onRerunSetup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AerisTheme.colors

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surface)
            .border(
                width = 1.dp,
                color = when (setupState) {
                    ImeSetupState.AERIS_ENABLED_AND_SELECTED -> colors.sageAccent.copy(alpha = 0.5f)
                    ImeSetupState.AERIS_ENABLED_NOT_SELECTED -> colors.outlineSubtle
                    else -> colors.outlineSubtle
                },
                shape = RoundedCornerShape(10.dp)
            )
            .padding(AerisTheme.spacing.md)
    ) {
        when (setupState) {
            ImeSetupState.AERIS_ENABLED_AND_SELECTED -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = colors.sageAccent,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Aeris is active",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "Ready to type · $languagesCount typing languages enabled",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                        }
                    }
                    if (com.aeris.app.BuildConfig.DEBUG) {
                        OutlinedButton(
                            onClick = onTestHarness,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(text = "Test", color = colors.sageAccent)
                        }
                    }
                }
            }

            ImeSetupState.AERIS_ENABLED_NOT_SELECTED -> {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = null,
                            tint = colors.textPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Aeris is not active",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "Aeris is enabled in Settings. Switch to Aeris to start typing.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(AerisTheme.spacing.sm))
                    Button(
                        onClick = onSelect,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.sageAccent,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(text = "Switch to Aeris")
                    }
                }
            }

            ImeSetupState.PREVIOUSLY_COMPLETED_BUT_LATER_DISABLED -> {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = colors.textPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Aeris was disabled",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "Aeris was turned off in Android Settings. Re-enable to resume typing.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(AerisTheme.spacing.sm))
                    Button(
                        onClick = onEnable,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.sageAccent,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(text = "Re-enable Aeris")
                    }
                }
            }

            ImeSetupState.AERIS_NOT_ENABLED -> {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            tint = colors.textPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Keyboard not enabled",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "Enable Aeris in Android System Settings to use as your keyboard.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.textSecondary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(AerisTheme.spacing.sm))
                    Row {
                        Button(
                            onClick = onEnable,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.sageAccent,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(text = "Enable Aeris")
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        OutlinedButton(
                            onClick = onRerunSetup,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(text = "Setup Wizard", color = colors.textPrimary)
                        }
                    }
                }
            }
        }
    }
}

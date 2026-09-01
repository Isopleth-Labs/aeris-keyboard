package com.aeris.app.ui.screens

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.aeris.app.ui.components.AerisKeyboardPreview
import com.aeris.app.ui.components.AerisSettingRow
import com.aeris.app.ui.components.AerisSettingsSection
import com.aeris.app.ui.theme.AerisTheme
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.render.ThemeMode

// ──────────────────────────────────────────────
// Reusable Aeris divider — one source of truth
// for the subtle separator between setting rows
// ──────────────────────────────────────────────
@Composable
private fun AerisDivider() {
    HorizontalDivider(
        color = AerisTheme.colors.outlineSubtle,
        thickness = 0.5.dp
    )
}

@Composable
fun HomeScreen(
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val currentConfig by RuntimeKeyboardConfigStore.config.collectAsState()
    val colors = AerisTheme.colors

    val appearanceSummary = when (currentConfig.themeMode) {
        ThemeMode.DYNAMIC -> "Dynamic · ${currentConfig.dynamicPalette.name.lowercase().replaceFirstChar { it.uppercase() }}"
        ThemeMode.SYSTEM -> "System · Adaptive"
        ThemeMode.LIGHT -> "Light · Clean"
        ThemeMode.DARK -> "Dark · Charcoal"
    }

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

        // ── 2. Compact Live Keyboard Preview ──
        AerisKeyboardPreview(modifier = Modifier.fillMaxWidth())

        // ── 3. Preferences Section ──
        AerisSettingsSection(title = "Preferences") {

            AerisSettingRow(
                title = "Languages & Layouts",
                supportingText = "English (US) · QWERTY",
                icon = Icons.Rounded.Language,
                showChevron = true,
                onClick = { onNavigate("settings/languages") }
            )
            AerisDivider()

            AerisSettingRow(
                title = "Keyboard & Feel",
                supportingText = "Keys, haptics, gestures, shortcuts",
                icon = Icons.Rounded.Keyboard,
                showChevron = true,
                onClick = { onNavigate("settings/keyboard-feel") }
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
                title = "Corrections & Suggestions",
                supportingText = "Typing assistance and capitalization",
                icon = Icons.Rounded.Spellcheck,
                showChevron = true,
                onClick = { onNavigate("settings/corrections") }
            )
            AerisDivider()

            AerisSettingRow(
                title = "Glide & Gestures",
                supportingText = "Swipe and cursor controls",
                icon = Icons.Rounded.Gesture,
                showChevron = true,
                onClick = { onNavigate("settings/glide") }
            )
            AerisDivider()

            AerisSettingRow(
                title = "Voice Typing",
                supportingText = "On-device voice options",
                icon = Icons.Rounded.Mic,
                showChevron = true,
                onClick = { onNavigate("settings/voice") }
            )
            AerisDivider()

            AerisSettingRow(
                title = "Physical Keyboard",
                supportingText = "External keyboard behavior",
                icon = Icons.Rounded.KeyboardAlt,
                showChevron = true,
                onClick = { onNavigate("settings/physical-keyboard") }
            )
            AerisDivider()

            AerisSettingRow(
                title = "Handwriting",
                supportingText = "Stylus and handwriting input",
                icon = Icons.Rounded.Edit,
                showChevron = true,
                onClick = { onNavigate("settings/handwriting") }
            )
            AerisDivider()

            AerisSettingRow(
                title = "Clipboard",
                supportingText = "Local clipboard controls",
                icon = Icons.Rounded.ContentPaste,
                showChevron = true,
                onClick = { onNavigate("settings/clipboard") }
            )
            AerisDivider()

            AerisSettingRow(
                title = "Dictionary",
                supportingText = "Words and shortcuts",
                icon = Icons.AutoMirrored.Rounded.MenuBook,
                showChevron = true,
                onClick = { onNavigate("settings/dictionary") }
            )
            AerisDivider()

            AerisSettingRow(
                title = "Emoji & Expression",
                supportingText = "Emoji and expressive input",
                icon = Icons.Rounded.EmojiEmotions,
                showChevron = true,
                onClick = { onNavigate("settings/expression") }
            )
            AerisDivider()

            AerisSettingRow(
                title = "Privacy & Security",
                supportingText = "Local data and secure typing",
                icon = Icons.Rounded.Security,
                showChevron = true,
                onClick = { onNavigate("settings/privacy") }
            )
            AerisDivider()

            AerisSettingRow(
                title = "Advanced",
                supportingText = "Compatibility, diagnostics, test fields",
                icon = Icons.Rounded.Tune,
                showChevron = true,
                onClick = { onNavigate("settings/advanced") }
            )
            AerisDivider()

            AerisSettingRow(
                title = "About Aeris",
                supportingText = "Version, licenses, help and feedback",
                icon = Icons.Rounded.Info,
                showChevron = true,
                onClick = { onNavigate("settings/about") }
            )
        }

        // ── 4. Setup & Activation Section ──
        AerisSettingsSection(title = "Setup") {
            AerisSettingRow(
                title = "Enable Aeris",
                supportingText = "Enable keyboard in Android System Settings",
                icon = Icons.Rounded.Settings,
                showChevron = true,
                onClick = {
                    val intent = Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)
                    context.startActivity(intent)
                }
            )
            AerisDivider()

            AerisSettingRow(
                title = "Switch keyboard",
                supportingText = "Select Aeris as your active input method",
                icon = Icons.Rounded.CheckCircle,
                showChevron = true,
                onClick = {
                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.showInputMethodPicker()
                }
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.huge))
    }
}

package com.aeris.app.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aeris.app.ui.components.AerisSettingRow
import com.aeris.app.ui.components.AerisSettingsSection
import com.aeris.app.ui.components.AerisSubScreenScaffold
import com.aeris.app.ui.theme.AerisTheme

@Composable
fun PrivacyAndSecurityScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AerisSubScreenScaffold(
        title = "Privacy & Security",
        subtitle = "Local-only processing, zero telemetry, and secure typing",
        onBackClick = onBackClick,
        modifier = modifier
    ) {
        AerisSettingsSection(
            title = "Zero-Network Guarantee",
            description = "Aeris is built with an unbreakable local privacy boundary."
        ) {
            AerisSettingRow(
                title = "No Internet Permission",
                supportingText = "android.permission.INTERNET is excluded from AndroidManifest.xml. Aeris physically cannot communicate with external servers.",
                icon = Icons.Rounded.Security,
                enabled = true
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisSettingRow(
                title = "100% On-Device Execution",
                supportingText = "All layout resolution, haptic synthesis, and touch calculation runs strictly in local CPU process memory.",
                icon = Icons.Rounded.Lock,
                enabled = true
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.xl))

        AerisSettingsSection(
            title = "Secure Field Protections",
            description = "Defenses active when typing sensitive credentials."
        ) {
            AerisSettingRow(
                title = "Password Field Hardening",
                supportingText = "Learning, clipboard logging, and visual popups are automatically suppressed during password entry.",
                enabled = true
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisSettingRow(
                title = "RAM-Only Stage 1 Lifecycle",
                supportingText = "Runtime config is process-local. Safe clean defaults are restored upon application recreation.",
                enabled = true
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.huge))
    }
}

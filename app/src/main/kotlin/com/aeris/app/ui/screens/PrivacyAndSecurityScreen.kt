package com.aeris.app.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aeris.app.ui.components.AerisSettingRow
import com.aeris.app.ui.components.AerisSettingsSection
import com.aeris.app.ui.components.AerisSubScreenScaffold
import com.aeris.app.ui.theme.AerisTheme

/**
 * F2.17.2 — PRODUCTION PRIVACY SCREEN
 * Factual claims, network isolation disclosure, secure field protections.
 */
@Composable
fun PrivacyAndSecurityScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AerisSubScreenScaffold(
        title = "Privacy",
        subtitle = "On-device processing and secure typing protections",
        onBackClick = onBackClick,
        modifier = modifier
    ) {
        AerisSettingsSection(
            title = "Device Boundary",
            description = "Network isolation and local execution."
        ) {
            AerisSettingRow(
                title = "No Internet permission",
                supportingText = "The shipping keyboard does not request Android INTERNET permission.",
                icon = Icons.Rounded.Security,
                enabled = true
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisSettingRow(
                title = "On-device processing",
                supportingText = "Processing stays on your device.",
                icon = Icons.Rounded.Lock,
                enabled = true
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.xl))

        AerisSettingsSection(
            title = "Secure Field Protections",
            description = "Defenses active when entering sensitive credentials."
        ) {
            AerisSettingRow(
                title = "Password field hardening",
                supportingText = "Suggestions, clipboard logging, and popups are suppressed during password entry.",
                enabled = true
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisSettingRow(
                title = "Ephemeral memory buffer",
                supportingText = "Runtime state is stored in active process memory and reset when the process terminates.",
                enabled = true
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.huge))
    }
}

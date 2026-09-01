package com.aeris.app.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aeris.app.ui.components.AerisSettingRow
import com.aeris.app.ui.components.AerisSettingsSection
import com.aeris.app.ui.components.AerisSubScreenScaffold
import com.aeris.app.ui.theme.AerisTheme

@Composable
fun AdvancedScreen(
    onBackClick: () -> Unit,
    onNavigate: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    AerisSubScreenScaffold(
        title = "Advanced",
        subtitle = "Engine diagnostics, developer tools, and fallback configurations",
        onBackClick = onBackClick,
        modifier = modifier
    ) {
        AerisSettingsSection(
            title = "Engine Status",
            description = "Runtime compilation and safety subsystems."
        ) {
            AerisSettingRow(
                title = "EmergencyLayout Safety Fallback",
                supportingText = "Active · Zero-I/O in-memory safety singleton is ready",
                icon = Icons.Rounded.Info,
                enabled = true
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisSettingRow(
                title = "Single Canvas Matrix Renderer",
                supportingText = "Active · Zero Compose Button matrix overhead",
                icon = Icons.Rounded.Info,
                enabled = true
            )

            HorizontalDivider(
                color = AerisTheme.colors.outlineSubtle,
                thickness = 0.5.dp
            )

            AerisSettingRow(
                title = "Touch Target Decoupling",
                supportingText = "Active · visualBounds != touchBounds invariant enforced",
                icon = Icons.Rounded.Info,
                enabled = true
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.xl))

        AerisSettingsSection(
            title = "Developer Tools",
            description = "Verification harnesses and editor field testing."
        ) {
            AerisSettingRow(
                title = "Test Input Fields",
                supportingText = "Interactive harness with various IME actions and field types",
                icon = Icons.Rounded.BugReport,
                showChevron = true,
                onClick = { onNavigate?.invoke("settings/test-harness") }
            )
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.huge))
    }
}


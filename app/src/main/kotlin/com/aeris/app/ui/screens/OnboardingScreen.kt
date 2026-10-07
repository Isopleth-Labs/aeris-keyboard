package com.aeris.app.ui.screens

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeris.app.setup.ImeSetupState
import com.aeris.app.setup.ImeSetupTracker
import com.aeris.app.ui.theme.AerisTheme
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.language.LanguageDefinitions

@Composable
fun OnboardingScreen(
    tracker: ImeSetupTracker,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val setupState by tracker.setupState.collectAsState()
    val config by RuntimeKeyboardConfigStore.config.collectAsState()
    val colors = AerisTheme.colors

    var testInputText by remember { mutableStateOf("") }

    val isEnabled = setupState == ImeSetupState.AERIS_ENABLED_NOT_SELECTED ||
            setupState == ImeSetupState.AERIS_ENABLED_AND_SELECTED
    val isSelected = setupState == ImeSetupState.AERIS_ENABLED_AND_SELECTED

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = AerisTheme.spacing.screenMargin, vertical = AerisTheme.spacing.md)
    ) {
        // ── Top Header Row with Skip ──
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = colors.sageAccent, fontWeight = FontWeight.Bold)) {
                        append("Aeris ")
                    }
                    withStyle(SpanStyle(color = colors.textPrimary, fontWeight = FontWeight.Normal)) {
                        append("Setup")
                    }
                },
                style = MaterialTheme.typography.titleLarge
            )

            TextButton(
                onClick = {
                    tracker.skipToSettings()
                    onFinish()
                }
            ) {
                Text(
                    text = "Skip to Settings",
                    color = colors.textSecondary,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        Spacer(modifier = Modifier.height(AerisTheme.spacing.xs))

        Text(
            text = "Calm. Precise. Private.",
            style = MaterialTheme.typography.bodyMedium,
            color = colors.textSecondary
        )

        Spacer(modifier = Modifier.height(AerisTheme.spacing.lg))

        // ── Step 1: Enable Aeris ──
        StepCard(
            stepNumber = "1",
            title = "Enable Aeris in Android Settings",
            description = "Allow Aeris as an available keyboard on your device. Android will ask to confirm trust.",
            isCompleted = isEnabled,
            actionContent = {
                if (isEnabled) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Enabled",
                            tint = colors.sageAccent,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Enabled in System Settings",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.sageAccent,
                            fontWeight = FontWeight.Medium
                        )
                    }
                } else {
                    Button(
                        onClick = { tracker.enableAeris(context) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.sageAccent,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = "Enable Aeris")
                    }
                }
            }
        )

        Spacer(modifier = Modifier.height(AerisTheme.spacing.md))

        // ── Step 2: Select Aeris ──
        StepCard(
            stepNumber = "2",
            title = "Switch to Aeris",
            description = "Select Aeris as your active default input method.",
            isCompleted = isSelected,
            actionContent = {
                if (isSelected) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = colors.sageAccent,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Aeris is currently active",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.sageAccent,
                            fontWeight = FontWeight.Medium
                        )
                    }
                } else {
                    Button(
                        onClick = { tracker.selectAeris(context) },
                        enabled = isEnabled,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.sageAccent,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = "Switch Keyboard")
                    }
                }
            }
        )

        Spacer(modifier = Modifier.height(AerisTheme.spacing.md))

        // ── Step 3: Typing Languages ──
        StepCard(
            stepNumber = "3",
            title = "Choose Typing Languages",
            description = "English and Hindi are enabled by default. Opt into Marathi, Gujarati, or Punjabi anytime.",
            isCompleted = config.enabledLanguageTags.isNotEmpty(),
            actionContent = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    LanguageDefinitions.ALL_SUPPORTED_LANGUAGES.forEachIndexed { idx, lang ->
                        if (idx > 0) {
                            HorizontalDivider(
                                color = colors.outlineSubtle,
                                thickness = 0.5.dp,
                                modifier = Modifier.padding(vertical = 4.dp)
                            )
                        }

                        val isLangEnabled = config.enabledLanguageTags.contains(lang.languageTag)
                        val isOnlyEnabled = isLangEnabled && config.enabledLanguageTags.size <= 1

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${lang.displayName} (${lang.nativeName})",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = lang.languageTag,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.textSecondary
                                )
                            }

                            Switch(
                                checked = isLangEnabled,
                                onCheckedChange = { checked ->
                                    RuntimeKeyboardConfigStore.setLanguageEnabled(lang.languageTag, checked)
                                },
                                enabled = !isOnlyEnabled,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = colors.sageAccent,
                                    checkedTrackColor = colors.sageAccent.copy(alpha = 0.5f),
                                    uncheckedThumbColor = colors.textDisabled,
                                    uncheckedTrackColor = colors.surfaceVariant
                                )
                            )
                        }
                    }
                }
            }
        )

        Spacer(modifier = Modifier.height(AerisTheme.spacing.md))

        // ── Step 4: Interactive Typing Test & Finish ──
        StepCard(
            stepNumber = "4",
            title = "Test & Ready",
            description = if (isSelected) "Tap below to test typing with Aeris." else "Select Aeris above to test typing here.",
            isCompleted = isSelected,
            actionContent = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (isSelected) {
                        OutlinedTextField(
                            value = testInputText,
                            onValueChange = { testInputText = it },
                            placeholder = {
                                Text(
                                    text = "Type here to test Aeris...",
                                    color = colors.textDisabled
                                )
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = colors.sageAccent,
                                unfocusedBorderColor = colors.outlineSubtle,
                                focusedTextColor = colors.textPrimary,
                                unfocusedTextColor = colors.textPrimary
                            )
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surfaceVariant.copy(alpha = 0.5f))
                                .border(0.5.dp, colors.outlineSubtle, RoundedCornerShape(10.dp))
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = colors.textDisabled,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Select Aeris to test typing here.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.textDisabled
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(AerisTheme.spacing.lg))

                    Button(
                        onClick = {
                            tracker.markStartedUsingAeris()
                            onFinish()
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.sageAccent,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "Start using Aeris",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp
                        )
                    }
                }
            }
        )

        Spacer(modifier = Modifier.height(AerisTheme.spacing.xl))
    }
}

@Composable
private fun StepCard(
    stepNumber: String,
    title: String,
    description: String,
    isCompleted: Boolean,
    actionContent: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = AerisTheme.colors

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surface)
            .border(
                width = if (isCompleted) 1.dp else 0.5.dp,
                color = if (isCompleted) colors.sageAccent.copy(alpha = 0.4f) else colors.outlineSubtle,
                shape = RoundedCornerShape(10.dp)
            )
            .padding(AerisTheme.spacing.md)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (isCompleted) colors.sageAccent else colors.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    if (isCompleted) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Completed",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Text(
                            text = stepNumber,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary
                )
            }

            Spacer(modifier = Modifier.height(AerisTheme.spacing.xs))

            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier.padding(start = 38.dp)
            )

            Spacer(modifier = Modifier.height(AerisTheme.spacing.md))

            Box(modifier = Modifier.padding(start = 38.dp)) {
                actionContent()
            }
        }
    }
}

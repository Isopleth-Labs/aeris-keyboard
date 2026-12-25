package com.aeris.ime.ui.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeris.core.model.config.CoreVisualMode
import com.aeris.core.model.config.HapticCandidateV3
import com.aeris.core.model.config.HapticIntensity
import com.aeris.core.model.config.HapticTimingPoint
import com.aeris.core.model.config.KeyboardHeightPreset
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.config.TouchDeliveryMode
import com.aeris.core.model.render.KeyboardColors
import com.aeris.core.model.render.PressBubbleStyle
import com.aeris.core.model.render.PressIntensity
import com.aeris.core.model.render.PressTonalProfile

@Composable
fun InKeyboardQuickSettingsPanel(
    colors: KeyboardColors,
    onClose: () -> Unit,
    onOpenTheme: () -> Unit,
    onOpenFullSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val config by RuntimeKeyboardConfigStore.config.collectAsState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(colors.keyboardBackground))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        // Header Row: ABC back button, title, All Settings link
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(32.dp)
                    .background(Color(colors.keySurface), shape = RoundedCornerShape(8.dp))
                    .clickable { onClose() }
                    .padding(horizontal = 12.dp)
            ) {
                Text(
                    text = "ABC",
                    color = Color(colors.labelColor),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = "Quick Settings",
                color = Color(colors.labelColor),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(30.dp)
                    .background(Color(colors.keySurface), shape = RoundedCornerShape(8.dp))
                    .clickable { onOpenFullSettings() }
                    .padding(horizontal = 10.dp)
            ) {
                Text(
                    text = "More ➔",
                    color = Color(colors.actionKeySurface),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Scrollable settings list
        LazyColumn(
            contentPadding = PaddingValues(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            // 0. Keyboard Geometry Candidates (F2.16 Hand-Feel Evaluation)
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(colors.keySurface), shape = RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = "Keyboard Geometry (F2.16)",
                        color = Color(colors.labelColor),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "Evaluate G0 baseline vs G1 balanced dense vs G2 ergo dense",
                        color = Color(colors.secondaryLabelColor),
                        fontSize = 11.sp
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        com.aeris.core.model.layout.GeometryProfile.values().forEach { profile ->
                            val isSelected = config.geometryProfile == profile
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .background(
                                        color = if (isSelected) Color(colors.actionKeySurface) else Color(colors.keyboardBackground),
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable { RuntimeKeyboardConfigStore.setGeometryProfile(profile) }
                            ) {
                                Text(
                                    text = when (profile) {
                                        com.aeris.core.model.layout.GeometryProfile.G0_CURRENT -> "Base"
                                        com.aeris.core.model.layout.GeometryProfile.G1_BALANCED_DENSE -> "Profile X"
                                        com.aeris.core.model.layout.GeometryProfile.G2_ERGO_DENSE -> "Profile Y"
                                    },
                                    color = if (isSelected) Color.White else Color(colors.labelColor),
                                    fontSize = 11.5.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }

            // 1. Number Row Toggle
            item {
                QuickToggleItem(
                    title = "Number Row",
                    description = "Dedicated digit row at the top of keyboard",
                    isChecked = config.showNumberRow,
                    colors = colors,
                    onCheckedChange = { RuntimeKeyboardConfigStore.setShowNumberRow(it) }
                )
            }

            // 2. Keyboard Height Presets
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(colors.keySurface), shape = RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = "Keyboard Height",
                        color = Color(colors.labelColor),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        KeyboardHeightPreset.values().forEach { preset ->
                            val isSelected = config.heightPreset == preset
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .background(
                                        color = if (isSelected) Color(colors.actionKeySurface) else Color(colors.keyboardBackground),
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable { RuntimeKeyboardConfigStore.setHeightPreset(preset) }
                            ) {
                                Text(
                                    text = preset.displayName,
                                    color = if (isSelected) Color.White else Color(colors.labelColor),
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }

            // 3. Haptic Feedback Intensity
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(colors.keySurface), shape = RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Haptic Feedback",
                            color = Color(colors.labelColor),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (config.vibrateOnKeypress) config.hapticIntensity.displayName else "Off",
                            color = Color(colors.secondaryLabelColor),
                            fontSize = 12.sp
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            HapticIntensity.SYSTEM to "System",
                            HapticIntensity.LIGHT to "Aeris Soft",
                            HapticIntensity.BALANCED to "Aeris Crisp",
                            HapticIntensity.OFF to "Off"
                        ).forEach { (intensity, label) ->
                            val isSelected = if (intensity == HapticIntensity.OFF) {
                                !config.vibrateOnKeypress || config.hapticIntensity == HapticIntensity.OFF
                            } else {
                                config.vibrateOnKeypress && (config.hapticIntensity == intensity || (intensity == HapticIntensity.BALANCED && (config.hapticIntensity == HapticIntensity.MEDIUM || config.hapticIntensity == HapticIntensity.PRECISE)))
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(32.dp)
                                    .background(
                                        color = if (isSelected) Color(colors.actionKeySurface) else Color(colors.keyboardBackground),
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .clickable {
                                        if (intensity == HapticIntensity.OFF) {
                                            RuntimeKeyboardConfigStore.setVibrateOnKeypress(false)
                                            RuntimeKeyboardConfigStore.setHapticIntensity(HapticIntensity.OFF)
                                        } else {
                                            RuntimeKeyboardConfigStore.setVibrateOnKeypress(true)
                                            RuntimeKeyboardConfigStore.setHapticIntensity(intensity)
                                        }
                                    }
                            ) {
                                Text(
                                    text = label,
                                    color = if (isSelected) Color.White else Color(colors.labelColor),
                                    fontSize = 10.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }

            // F2.13 Touch Delivery Mode
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(colors.keySurface), shape = RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Touch Delivery Pipeline",
                            color = Color(colors.labelColor),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (config.touchDeliveryMode == TouchDeliveryMode.COMPOSE_POINTER_INPUT) "Baseline" else "Internal A/B",
                            color = Color(colors.secondaryLabelColor),
                            fontSize = 12.sp
                        )
                    }
                    Text(
                        text = "Hardware touch ingress pipeline (Compose pointerInput preserves tactile feel)",
                        color = Color(colors.secondaryLabelColor),
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            TouchDeliveryMode.COMPOSE_POINTER_INPUT to "Compose (Baseline)",
                            TouchDeliveryMode.DIRECT_MOTION_EVENT to "Direct MotionEvent"
                        ).forEach { (mode, label) ->
                            val isSelected = config.touchDeliveryMode == mode
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(32.dp)
                                    .background(
                                        color = if (isSelected) Color(colors.actionKeySurface) else Color(colors.keyboardBackground),
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .clickable { RuntimeKeyboardConfigStore.setTouchDeliveryMode(mode) }
                            ) {
                                Text(
                                    text = label,
                                    color = if (isSelected) Color.White else Color(colors.labelColor),
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }

            // F2.13 Core Visual Mode
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(colors.keySurface), shape = RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Core Visual Mode",
                            color = Color(colors.labelColor),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = config.coreVisualMode.displayName,
                            color = Color(colors.secondaryLabelColor),
                            fontSize = 12.sp
                        )
                    }
                    Text(
                        text = "1-Frame Ack: 2-4% tonal lift for 1 presented frame, no animation / no scale",
                        color = Color(colors.secondaryLabelColor),
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            CoreVisualMode.VISUAL_OFF to "Candidate 0",
                            CoreVisualMode.CONTACT_ACK_V2 to "Candidate 2",
                            CoreVisualMode.CONTACT_ACK_V3 to "Candidate 3"
                        ).forEach { (mode, label) ->
                            val isSelected = config.coreVisualMode == mode
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(32.dp)
                                    .background(
                                        color = if (isSelected) Color(colors.actionKeySurface) else Color(colors.keyboardBackground),
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .clickable { RuntimeKeyboardConfigStore.setCoreVisualMode(mode) }
                            ) {
                                Text(
                                    text = label,
                                    color = if (isSelected) Color.White else Color(colors.labelColor),
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }

            // F2.13 Blind Haptic Lab V3 (Blind test: no technical names shown)
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(colors.keySurface), shape = RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Blind Haptic Candidate",
                            color = Color(colors.labelColor),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Candidate ${config.hapticCandidateV3.id}",
                            color = Color(colors.secondaryLabelColor),
                            fontSize = 12.sp
                        )
                    }
                    Text(
                        text = "Blind evaluation: type naturally to rate crispness, softness, buzziness, and calmness",
                        color = Color(colors.secondaryLabelColor),
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            HapticCandidateV3.A,
                            HapticCandidateV3.B,
                            HapticCandidateV3.C,
                            HapticCandidateV3.D,
                            HapticCandidateV3.E
                        ).forEach { candidate ->
                            val isSelected = config.hapticCandidateV3 == candidate
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(32.dp)
                                    .background(
                                        color = if (isSelected) Color(colors.actionKeySurface) else Color(colors.keyboardBackground),
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .clickable { RuntimeKeyboardConfigStore.setHapticCandidateV3(candidate) }
                            ) {
                                Text(
                                    text = candidate.id,
                                    color = if (isSelected) Color.White else Color(colors.labelColor),
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }

            // F2.13 Haptic Timing Alignment
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(colors.keySurface), shape = RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Haptic Timing Point",
                            color = Color(colors.labelColor),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = when (config.hapticTimingPoint) {
                                HapticTimingPoint.AFTER_HIT_TEST -> "HitTest"
                                HapticTimingPoint.AFTER_STATE_MUTATION -> "Mutation"
                                HapticTimingPoint.AFTER_INVALIDATION -> "Invalidation"
                            },
                            color = Color(colors.secondaryLabelColor),
                            fontSize = 12.sp
                        )
                    }
                    Text(
                        text = "Synchronize tactile impulse with surface response (cohesive press event)",
                        color = Color(colors.secondaryLabelColor),
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            HapticTimingPoint.AFTER_HIT_TEST to "HitTest",
                            HapticTimingPoint.AFTER_STATE_MUTATION to "Mutation",
                            HapticTimingPoint.AFTER_INVALIDATION to "Invalidation"
                        ).forEach { (point, label) ->
                            val isSelected = config.hapticTimingPoint == point
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(32.dp)
                                    .background(
                                        color = if (isSelected) Color(colors.actionKeySurface) else Color(colors.keyboardBackground),
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .clickable { RuntimeKeyboardConfigStore.setHapticTimingPoint(point) }
                            ) {
                                Text(
                                    text = label,
                                    color = if (isSelected) Color.White else Color(colors.labelColor),
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }

            // 4. Key Sound
            item {
                QuickToggleItem(
                    title = "Keypress Sound",
                    description = "Play subtle auditory click on keystroke",
                    isChecked = config.soundOnKeypress,
                    colors = colors,
                    onCheckedChange = { RuntimeKeyboardConfigStore.setSoundOnKeypress(it) }
                )
            }

            // F2.10 Glass Bubble: Press Visual Style
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(colors.keySurface), shape = RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Press Visual",
                            color = Color(colors.labelColor),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = config.pressBubbleStyle.displayName,
                            color = Color(colors.secondaryLabelColor),
                            fontSize = 12.sp
                        )
                    }
                    Text(
                        text = "Touch feedback style (Glass bubble blooms at real finger contact point)",
                        color = Color(colors.secondaryLabelColor),
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            PressBubbleStyle.GLASS to "Glass",
                            PressBubbleStyle.PRISM to "Prism",
                            PressBubbleStyle.MINIMAL to "Minimal",
                            PressBubbleStyle.OFF to "Off"
                        ).forEach { (style, label) ->
                            val isSelected = config.pressBubbleStyle == style
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(32.dp)
                                    .background(
                                        color = if (isSelected) Color(colors.actionKeySurface) else Color(colors.keyboardBackground),
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .clickable { RuntimeKeyboardConfigStore.setPressBubbleStyle(style) }
                            ) {
                                Text(
                                    text = label,
                                    color = if (isSelected) Color.White else Color(colors.labelColor),
                                    fontSize = 10.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }

            // F2.10 Glass Bubble: Press Intensity
            if (config.pressBubbleStyle == PressBubbleStyle.GLASS || config.pressBubbleStyle == PressBubbleStyle.PRISM) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(colors.keySurface), shape = RoundedCornerShape(10.dp))
                            .padding(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Press Intensity",
                                color = Color(colors.labelColor),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = config.pressIntensity.displayName,
                                color = Color(colors.secondaryLabelColor),
                                fontSize = 12.sp
                            )
                        }
                        Text(
                            text = "Bubble radius and bloom luminance lift",
                            color = Color(colors.secondaryLabelColor),
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                PressIntensity.SOFT to "Soft",
                                PressIntensity.BALANCED to "Balanced",
                                PressIntensity.VISIBLE to "Visible"
                            ).forEach { (intensity, label) ->
                                val isSelected = config.pressIntensity == intensity
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(32.dp)
                                        .background(
                                            color = if (isSelected) Color(colors.actionKeySurface) else Color(colors.keyboardBackground),
                                            shape = RoundedCornerShape(6.dp)
                                        )
                                        .clickable { RuntimeKeyboardConfigStore.setPressIntensity(intensity) }
                                ) {
                                    Text(
                                        text = label,
                                        color = if (isSelected) Color.White else Color(colors.labelColor),
                                        fontSize = 10.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // F2.9 / F2.10 Glass Touch: Release Decay & Bubble Fade Duration
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(colors.keySurface), shape = RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = "Key Release & Fade Response",
                        color = Color(colors.labelColor),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Release visual duration (16ms default balances glass smoothness and speed)",
                        color = Color(colors.secondaryLabelColor),
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(0 to "0ms Glass", 8 to "8ms", 16 to "16ms", 24 to "24ms", 32 to "32ms").forEach { (duration, label) ->
                            val isSelected = config.bubbleFadeDurationMs == duration || config.releaseDurationMs == duration
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(32.dp)
                                    .background(
                                        color = if (isSelected) Color(colors.actionKeySurface) else Color(colors.keyboardBackground),
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .clickable {
                                        RuntimeKeyboardConfigStore.setReleaseDurationMs(duration)
                                        RuntimeKeyboardConfigStore.setBubbleFadeDurationMs(duration)
                                    }
                            ) {
                                Text(
                                    text = label,
                                    color = if (isSelected) Color.White else Color(colors.labelColor),
                                    fontSize = 10.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }

            // F2.9 Glass Touch: Press Tonal Depth
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(colors.keySurface), shape = RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = "Touch Confirmation Tint",
                        color = Color(colors.labelColor),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Optical feedback amplitude (Very Subtle avoids mechanical button plunge)",
                        color = Color(colors.secondaryLabelColor),
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            PressTonalProfile.VERY_SUBTLE to "Very Subtle (~2%)",
                            PressTonalProfile.SUBTLE to "Subtle (~4%)",
                            PressTonalProfile.CURRENT to "Button (~10%)"
                        ).forEach { (profile, label) ->
                            val isSelected = config.pressTonalProfile == profile
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(32.dp)
                                    .background(
                                        color = if (isSelected) Color(colors.actionKeySurface) else Color(colors.keyboardBackground),
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .clickable { RuntimeKeyboardConfigStore.setPressTonalProfile(profile) }
                            ) {
                                Text(
                                    text = label,
                                    color = if (isSelected) Color.White else Color(colors.labelColor),
                                    fontSize = 10.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }

            // F2.9 Touch Drift Hysteresis
            item {
                QuickToggleItem(
                    title = "Bounded Drift Hysteresis",
                    description = "Allows deliberate thumb slide to retarget adjacent key while locking micro-drift (<12dp)",
                    isChecked = config.boundedHysteresisEnabled,
                    colors = colors,
                    onCheckedChange = { RuntimeKeyboardConfigStore.setBoundedHysteresisEnabled(it) }
                )
            }

            // 5. Key Popup
            item {
                QuickToggleItem(
                    title = "Key Popup on Press",
                    description = "Show visual character preview balloon above tapped key",
                    isChecked = config.keyPopupOnPress,
                    colors = colors,
                    onCheckedChange = { RuntimeKeyboardConfigStore.setKeyPopupOnPress(it) }
                )
            }

            // 6. Long Press Delay
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(colors.keySurface), shape = RoundedCornerShape(10.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        text = "Long Press Duration",
                        color = Color(colors.labelColor),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(200f to "200 ms", 300f to "300 ms", 400f to "400 ms", 500f to "500 ms").forEach { (duration, label) ->
                            val isSelected = config.longPressDurationMs == duration
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(32.dp)
                                    .background(
                                        color = if (isSelected) Color(colors.actionKeySurface) else Color(colors.keyboardBackground),
                                        shape = RoundedCornerShape(6.dp)
                                    )
                                    .clickable { RuntimeKeyboardConfigStore.setLongPressDuration(duration) }
                            ) {
                                Text(
                                    text = label,
                                    color = if (isSelected) Color.White else Color(colors.labelColor),
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }

            // 7. Emoji Key Visibility
            item {
                QuickToggleItem(
                    title = "Emoji Key on Bottom Row",
                    description = "Show dedicated 😊 button next to spacebar",
                    isChecked = config.showEmojiKey,
                    colors = colors,
                    onCheckedChange = { RuntimeKeyboardConfigStore.setShowEmojiKey(it) }
                )
            }

            // 8. Language Switch Key
            item {
                QuickToggleItem(
                    title = "Language Switch Key (Globe)",
                    description = "Show 🌐 button to cycle enabled languages",
                    isChecked = config.showLanguageSwitchKey,
                    colors = colors,
                    onCheckedChange = { RuntimeKeyboardConfigStore.setShowLanguageSwitchKey(it) }
                )
            }

            // 9. Themes Quick Shortcut
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(colors.keySurface), shape = RoundedCornerShape(10.dp))
                        .clickable { onOpenTheme() }
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Themes & Appearance",
                            color = Color(colors.labelColor),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Switch between Sage, Charcoal, Peach, and Mist palettes",
                            color = Color(colors.secondaryLabelColor),
                            fontSize = 12.sp
                        )
                    }
                    Text(
                        text = "🎨 ➔",
                        color = Color(colors.actionKeySurface),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickToggleItem(
    title: String,
    description: String,
    isChecked: Boolean,
    colors: KeyboardColors,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(colors.keySurface), shape = RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!isChecked) }
            .padding(12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = title,
                color = Color(colors.labelColor),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = description,
                color = Color(colors.secondaryLabelColor),
                fontSize = 11.5.sp,
                lineHeight = 15.sp
            )
        }

        Switch(
            checked = isChecked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Color(colors.actionKeySurface),
                uncheckedThumbColor = Color(colors.secondaryLabelColor),
                uncheckedTrackColor = Color(colors.keyboardBackground)
            )
        )
    }
}

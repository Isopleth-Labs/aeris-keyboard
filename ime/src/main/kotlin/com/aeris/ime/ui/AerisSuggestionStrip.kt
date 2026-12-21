package com.aeris.ime.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.SuggestionState
import com.aeris.core.model.render.KeyboardColors
import com.aeris.core.model.render.KeyboardRenderState
import com.aeris.ime.theme.AerisIconTokens
import com.aeris.ime.theme.AerisThemeTokens

// Keep the original candidate objects for acceptance. A new request ID alone
// does not change the three visible positions or require a layout pass.
internal data class SuggestionSlots(
    val left: PredictionCandidate?,
    val center: PredictionCandidate?,
    val right: PredictionCandidate?,
    val typing: Boolean
)

internal fun SuggestionState.visibleSlots() = SuggestionSlots(
    left = if (candidates.size >= 2) candidates[0] else null,
    center = if (candidates.size >= 2) candidates[1] else candidates.firstOrNull(),
    right = candidates.getOrNull(2),
    typing = candidates.isNotEmpty() || composingPrefix.isNotEmpty()
)

@Composable
internal fun AerisSuggestionStrip(
    colors: KeyboardColors,
    railHeightDp: androidx.compose.ui.unit.Dp = AerisThemeTokens.SUGGESTION_RAIL_HEIGHT_DP.dp,
    snapshot: State<KeyboardRenderState>,
    onCandidateClick: ((PredictionCandidate) -> Unit)? = null,
    onOpenVoice: (() -> Unit)? = null,
    onOpenMore: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val slots by remember(snapshot) {
        derivedStateOf(structuralEqualityPolicy()) { snapshot.value.suggestionState.visibleSlots() }
    }
    // A single row keeps Tools stationary. Do not run overlapping entrance/exit
    // animations while prediction results switch between empty and populated.
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(railHeightDp)
            .background(Color(colors.keyboardBackground))
            .padding(horizontal = 6.dp, vertical = 2.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { /* Consume empty strip taps without sending a key. */ },
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToolbarActionButton(
            colors = colors,
            onClick = { onOpenMore?.invoke() },
            iconType = com.aeris.ime.theme.AerisIconType.TOOLS_GRID
        )
        if (!slots.typing && onOpenVoice != null) {
            Spacer(Modifier.weight(1f))
            ToolbarActionButton(colors, onOpenVoice, com.aeris.ime.theme.AerisIconType.VOICE)
        } else {
            val cell = Modifier.weight(1f)
            CandidateZone(slots.left, false, colors, onCandidateClick, cell)
            CandidateZone(slots.center, true, colors, onCandidateClick, cell)
            CandidateZone(slots.right, false, colors, onCandidateClick, cell)
        }
    }
}

@Composable
private fun ToolbarActionButton(
    colors: KeyboardColors,
    onClick: () -> Unit,
    iconType: com.aeris.ime.theme.AerisIconType
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val bg = if (isPressed) Color(colors.keyPressedSurface) else Color.Transparent

    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(44.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(iconType.nominalVisibleDp.dp)) {
            val strokeWidth = AerisIconTokens.STROKE_STANDARD_DP * density
            val cx = size.width / 2f
            val cy = size.height / 2f
            val iconColor = Color(colors.secondaryLabelColor)
            com.aeris.ime.theme.drawAerisIcon(
                drawScope = this,
                type = iconType,
                strokeWidth = strokeWidth,
                iconColor = iconColor,
                cx = cx,
                cy = cy,
                density = density,
                opticalScale = iconType.opticalScale
            )
        }
    }
}

@Composable
private fun CandidateZone(
    candidate: PredictionCandidate?,
    isCenter: Boolean,
    colors: KeyboardColors,
    onCandidateClick: ((PredictionCandidate) -> Unit)?,
    modifier: Modifier = Modifier
) {
    if (candidate == null) {
        Box(modifier = modifier.fillMaxHeight())
        return
    }

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressedBackground = Color(colors.keyPressedSurface).copy(alpha = 0.55f)
    val idleBackground = Color.Transparent

    Box(
        modifier = modifier
            .fillMaxHeight()
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .background(
                color = if (isPressed) pressedBackground else idleBackground,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = { onCandidateClick?.invoke(candidate) }
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = candidate.displayText,
            fontSize = 15.5.sp,
            fontWeight = if (isCenter) FontWeight.Medium else FontWeight.Normal,
            color = if (isCenter) Color(colors.labelColor) else Color(colors.secondaryLabelColor),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}



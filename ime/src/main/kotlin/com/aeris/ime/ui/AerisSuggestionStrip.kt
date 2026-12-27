package com.aeris.ime.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.SuggestionState
import com.aeris.core.model.render.KeyboardColors
import com.aeris.core.model.render.KeyboardRenderState
import com.aeris.ime.R
import com.aeris.ime.theme.AerisIconTokens
import com.aeris.ime.theme.AerisIconType
import com.aeris.ime.theme.AerisThemeTokens

// Keep the original candidate objects for acceptance. A new request ID alone
// does not change the three visible positions or require a layout pass.
internal data class SuggestionSlots(
    val left: PredictionCandidate?,
    val center: PredictionCandidate?,
    val right: PredictionCandidate?,
    val typing: Boolean
)

internal fun SuggestionState.visibleSlots(): SuggestionSlots {
    // The first result stays under the same thumb when alternatives arrive.
    // A bilingual pair has an explicit keep-spelling action at the left.
    val literalFirst = candidates.firstOrNull()?.source == "RAW_LATIN" &&
        candidates.getOrNull(1)?.kind == CandidateKind.TRANSLITERATION
    return SuggestionSlots(
        left = candidates.getOrNull(if (literalFirst) 0 else 1),
        center = candidates.getOrNull(if (literalFirst) 1 else 0),
        right = candidates.getOrNull(2),
        typing = candidates.isNotEmpty() || composingPrefix.isNotEmpty()
    )
}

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
            .background(Color(colors.suggestionSurface))
            .padding(horizontal = 4.dp)
            // Consume unclaimed taps without exposing an empty button to TalkBack.
            .pointerInput(Unit) { detectTapGestures(onTap = {}) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToolbarActionButton(
            colors = colors,
            onClick = { onOpenMore?.invoke() },
            iconType = AerisIconType.TOOLS_GRID
        )
        if (!slots.typing && onOpenVoice != null) {
            Spacer(Modifier.weight(1f))
            ToolbarActionButton(colors, onOpenVoice, AerisIconType.VOICE)
        } else {
            val cell = Modifier.weight(1f)
            CandidateZone(slots.left, false, colors, onCandidateClick, cell)
            CandidateZone(slots.center, true, colors, onCandidateClick, Modifier.weight(1.12f))
            CandidateZone(slots.right, false, colors, onCandidateClick, cell)
        }
    }
}

@Composable
private fun ToolbarActionButton(
    colors: KeyboardColors,
    onClick: () -> Unit,
    iconType: AerisIconType
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val description = stringResource(
        if (iconType == AerisIconType.VOICE) R.string.aeris_voice else R.string.aeris_tools
    )
    val bg = if (isPressed) Color(colors.keyPressedSurface) else Color.Transparent

    Box(
        modifier = Modifier
            .fillMaxHeight()
            .width(48.dp)
            .semantics { contentDescription = description }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 5.dp, vertical = 3.dp)
            .clip(CircleShape)
            .background(bg),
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

    // Dispose a held target when its commit changes. A late model result must
    // never substitute a different word between pointer down and pointer up.
    key(candidate.commitText, candidate.kind) {
        val interaction = remember { MutableInteractionSource() }
        val pressed by interaction.collectIsPressedAsState()
        val action = stringResource(when {
            candidate.source == "RAW_LATIN" -> R.string.aeris_keep_spelling
            candidate.kind == CandidateKind.CORRECTION -> R.string.aeris_use_correction
            else -> R.string.aeris_insert_suggestion
        })
        val surface = when {
            pressed -> Color(colors.keyPressedSurface)
            isCenter -> Color(colors.suggestionPill)
            else -> Color.Transparent
        }
        Box(
            modifier = modifier
                .fillMaxHeight()
                // The full cell accepts taps, including the inset around the visible shape.
                .clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = action,
                    onClick = { onCandidateClick?.invoke(candidate) }
                )
                .padding(horizontal = 2.dp, vertical = 4.dp)
                .background(surface, RoundedCornerShape(10.dp))
                .padding(horizontal = 3.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = candidate.displayText,
                fontSize = if (candidate.script == "Deva") 17.sp else 16.sp,
                fontWeight = if (isCenter) FontWeight.Medium else FontWeight.Normal,
                color = Color(colors.suggestionText),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

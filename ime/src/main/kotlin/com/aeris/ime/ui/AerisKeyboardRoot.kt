package com.aeris.ime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.aeris.ime.session.InputSessionController

@Composable
fun AerisKeyboardRoot(
    sessionController: InputSessionController,
    showPreviewSuggestions: Boolean = false,
    modifier: Modifier = Modifier
) {
    val renderState by sessionController.renderState.collectAsState()
    val colors = renderState.theme.colors
    val geometry = renderState.geometry

    val context = androidx.compose.ui.platform.LocalContext.current
    val onOpenSettings: () -> Unit = {
        try {
            val intent = android.content.Intent(context, Class.forName("com.aeris.app.MainActivity")).apply {
                flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                putExtra("destination", "settings/home")
            }
            context.startActivity(intent)
        } catch (_: Exception) {}
    }
    val onOpenTheme: () -> Unit = {
        try {
            val intent = android.content.Intent(context, Class.forName("com.aeris.app.MainActivity")).apply {
                flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
                putExtra("destination", "settings/appearance")
            }
            context.startActivity(intent)
        } catch (_: Exception) {}
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(colors.keyboardBackground))
            .navigationBarsPadding()
            .padding(top = 4.dp, bottom = 4.dp)
    ) {
        // 1. Suggestion Strip Shell / Toolbar (Active candidates or calm tools rail)
        AerisSuggestionStrip(
            colors = colors,
            metrics = renderState.suggestionMetrics,
            suggestionState = renderState.suggestionState,
            isTypingActive = renderState.suggestionState.composingPrefix.isNotEmpty() || renderState.suggestionState.candidates.isNotEmpty(),
            onCandidateClick = { candidate ->
                sessionController.onSuggestionCandidateClicked(candidate)
            },
            onOpenSettings = onOpenSettings,
            onOpenTheme = onOpenTheme
        )

        // 2. Single Unified Keyboard Matrix Surface
        val rowCount = renderState.layout.rows.size.coerceAtLeast(1)
        val keyboardHeightDp = (geometry.keyHeightDp * rowCount) +
                (geometry.verticalGapDp * (rowCount - 1).coerceAtLeast(0)) +
                (geometry.outerVerticalPaddingDp * 2)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(keyboardHeightDp.dp)
        ) {
            AerisKeyboardSurface(
                compiledLayout = renderState.layout,
                colors = colors,
                shiftState = renderState.shiftState,
                actionLabel = null,
                imeAction = renderState.editorContext.imeAction,
                activePointerKey = renderState.pressedKeyId?.let { renderState.layout.findKeyById(it) },
                vibrateOnKeypress = renderState.vibrateOnKeypress,
                hapticIntensity = renderState.hapticIntensity,
                keyPopupOnPress = renderState.keyPopupOnPress,
                gestureVisualState = renderState.activeGestureVisualState,
                layoutSessionId = renderState.layoutSessionId,
                sessionController = sessionController
            )
        }
    }
}

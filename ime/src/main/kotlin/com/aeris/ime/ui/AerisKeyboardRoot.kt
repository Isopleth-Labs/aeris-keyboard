package com.aeris.ime.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.structuralEqualityPolicy
import com.aeris.core.model.render.ActiveToolPanel
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import com.aeris.core.model.prediction.SuggestionState
import com.aeris.ime.session.InputSessionController
import com.aeris.ime.theme.AerisThemeTokens

private val TOOLS_EASING = androidx.compose.animation.core.CubicBezierEasing(0.23f, 1.0f, 0.32f, 1.0f)
private val TOOLS_ENTER_SPEC = androidx.compose.animation.core.tween<Float>(durationMillis = 130, easing = TOOLS_EASING)
private val TOOLS_EXIT_SPEC = androidx.compose.animation.core.tween<Float>(durationMillis = 100, easing = TOOLS_EASING)
private val TOOLS_ENTER_OFFSET_SPEC = androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntOffset>(durationMillis = 130, easing = TOOLS_EASING)
private val TOOLS_EXIT_OFFSET_SPEC = androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntOffset>(durationMillis = 100, easing = TOOLS_EASING)

@Composable
fun AerisKeyboardRoot(
    sessionController: InputSessionController,
    showPreviewSuggestions: Boolean = false,
    modifier: Modifier = Modifier
) {
    val snapshot = sessionController.renderState.collectAsState()
    // Both surfaces read the same snapshot. Only the rail observes prediction revisions.
    val renderState by remember(snapshot) {
        derivedStateOf(structuralEqualityPolicy()) {
            val state = snapshot.value
            if (state.suggestionState == SuggestionState.Idle) state
            else state.copy(suggestionState = SuggestionState.Idle)
        }
    }
    // Keep height authoritative if a preset ever uses different expanded and idle rails.
    val railHeightDp by remember(snapshot) {
        derivedStateOf(structuralEqualityPolicy()) { snapshot.value.railHeightDp }
    }
    val colors = renderState.theme.colors

    val context = androidx.compose.ui.platform.LocalContext.current
    val toolsVisible = renderState.activeToolPanel == ActiveToolPanel.MORE && railHeightDp > 0f

    val onOpenSettingsLaunch: () -> Unit = {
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

    // Dynamic IME Window Insets safe area calculation (Section 6 & Section 7)
    // SYSTEM_REQUIRED_INSET = max(navigationBars.bottom, mandatorySystemGestures.bottom, tappableElement.bottom)
    val navBarsBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val mandatoryGesturesBottom = WindowInsets.mandatorySystemGestures.asPaddingValues().calculateBottomPadding()
    val tappableBottom = WindowInsets.tappableElement.asPaddingValues().calculateBottomPadding()

    val systemRequiredInsetDp = max(max(navBarsBottom, mandatoryGesturesBottom), tappableBottom)
    // Keep the OS navigation area intact and leave clearance above it.
    val bottomChinDp = systemRequiredInsetDp + AerisThemeTokens.AERIS_EXTRA_OPTICAL_CLEARANCE_DP.dp
    androidx.compose.runtime.SideEffect { sessionController.bottomInsetDp = bottomChinDp.value }

    // IME_WINDOW_RECT: full window with continuous background extending into the chin
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color(colors.keyboardBackground))
            .padding(top = 2.dp)
    ) {
        // KEYBOARD_INTERACTIVE_CONTENT_RECT: all keys, toolbar, rail remain strictly above SYSTEM_SAFE_AREA
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = bottomChinDp)
        ) interactiveScope@ {
            // 1. Suggestion Strip Shell / Toolbar (Active candidates or calm tools rail)
            if (railHeightDp > 0f && renderState.benchmarkActive) {
                HumanBenchmarkOverlayStrip(
                    colors = colors,
                    targetLabel = renderState.benchmarkTargetLabel,
                    progress = renderState.benchmarkProgress,
                    onStop = { sessionController.stopHumanBenchmark() }
                )
            } else if (railHeightDp > 0f) {
                AerisSuggestionStrip(
                    colors = colors,
                    railHeightDp = railHeightDp.dp,
                    snapshot = snapshot,
                    onCandidateClick = { candidate ->
                        sessionController.onSuggestionCandidateClicked(candidate)
                    },
                    onOpenMore = {
                        if (toolsVisible) sessionController.closeToolPanel()
                            else sessionController.openToolPanel(ActiveToolPanel.MORE)
                    },
                )
            }

            // 2. Single Unified Keyboard Matrix Surface or In-Keyboard Tool Panel
            val keyboardHeightDp = renderState.layout.keybedHeightDp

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
                    highlightedKeyId = renderState.benchmarkTargetKeyId,
                    vibrateOnKeypress = renderState.vibrateOnKeypress,
                    hapticIntensity = renderState.hapticIntensity,
                    keyPopupOnPress = renderState.keyPopupOnPress,
                    gestureVisualState = renderState.activeGestureVisualState,
                    layoutSessionId = renderState.layoutSessionId,
                    sessionController = sessionController
                )

                // Tools Panel Motion Layer (150ms enter / 120ms exit, CubicBezierEasing)
                this@interactiveScope.AnimatedVisibility(
                    visible = toolsVisible,
                    enter = fadeIn(animationSpec = TOOLS_ENTER_SPEC) + slideInVertically(
                        animationSpec = TOOLS_ENTER_OFFSET_SPEC,
                        initialOffsetY = { 12 }
                    ),
                    exit = fadeOut(animationSpec = TOOLS_EXIT_SPEC) + slideOutVertically(
                        animationSpec = TOOLS_EXIT_OFFSET_SPEC,
                        targetOffsetY = { 12 }
                    )
                ) {
                    com.aeris.ime.ui.tools.InKeyboardToolsPanel(
                        colors = colors,
                        currentTheme = renderState.theme,
                        onClose = sessionController::closeToolPanel,
                        onOpenTheme = onOpenTheme,
                        onOpenFullSettings = onOpenSettingsLaunch,
                        onLanguageSwitch = { sessionController.cycleNextLanguage() },
                        onTextEditAction = { action -> sessionController.onTextToolAction(action) },
                        onPasteText = if (toolsVisible && !renderState.editorContext.isSensitive) {
                            { text -> sessionController.commitClipboardText(text) }
                        } else null,
                        onInsertEmoji = sessionController::commitEmoji,
                        onBackspace = sessionController::executeCanonicalBackspace,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(keyboardHeightDp.dp)
                    )
                }
            }
        }
    }
}

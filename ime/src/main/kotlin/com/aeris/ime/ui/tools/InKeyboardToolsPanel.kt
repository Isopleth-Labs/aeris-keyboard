package com.aeris.ime.ui.tools

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeris.core.model.config.KeyboardHeightPreset
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.render.KeyboardColors
import com.aeris.core.model.render.KeyboardTheme
import com.aeris.core.model.session.TextEditAction
import com.aeris.ime.theme.AerisIcon
import com.aeris.ime.theme.AerisIconButton
import com.aeris.ime.theme.AerisIconType

/**
 * F2.17.3 — TOOLS DORMANCY INSTRUMENTATION
 * Physically measures recompositions and layout passes when tools is open vs closed.
 */
object ToolsDormancyInstrumentation {
    val toolsPanelRecompositionCount = java.util.concurrent.atomic.AtomicInteger(0)
    val toolsGridRecompositionCount = java.util.concurrent.atomic.AtomicInteger(0)
    val measureLayoutPassCount = java.util.concurrent.atomic.AtomicInteger(0)

    fun reset() {
        toolsPanelRecompositionCount.set(0)
        toolsGridRecompositionCount.set(0)
        measureLayoutPassCount.set(0)
    }
}

/**
 * FAST TRACK F2.17.1 — PRODUCTION TOOLS MODEL
 */
enum class ToolId {
    CLIPBOARD,
    TEXT_EDITING,
    EMOJI,
    THEME,
    LANGUAGE,
    RESIZE,
    SETTINGS
}

data class ToolSpec(
    val id: ToolId,
    val icon: AerisIconType,
    val title: String,
    val subtitle: String = "",
    val enabled: Boolean = true,
    val visible: Boolean = true
)

/**
 * Neutral first-release order (P2 Premium Cards direction):
 * Row 1: Clipboard | Text editing
 * Row 2: Emoji | Theme
 * Row 3: Language | Resize
 */
private val PRIMARY_SHIPPING_TOOLS = listOf(
    ToolSpec(
        id = ToolId.CLIPBOARD,
        icon = AerisIconType.CLIPBOARD,
        title = "Clipboard",
        subtitle = "Recent text"
    ),
    ToolSpec(
        id = ToolId.TEXT_EDITING,
        icon = AerisIconType.TEXT_EDITING,
        title = "Text editing",
        subtitle = "Select, cut, d-pad"
    ),
    ToolSpec(
        id = ToolId.EMOJI,
        icon = AerisIconType.EMOJI,
        title = "Emoji",
        subtitle = "Symbols & faces"
    ),
    ToolSpec(
        id = ToolId.THEME,
        icon = AerisIconType.THEME,
        title = "Theme",
        subtitle = "Sage, charcoal"
    ),
    ToolSpec(
        id = ToolId.LANGUAGE,
        icon = AerisIconType.LANGUAGE,
        title = "Language",
        subtitle = "Switch layout"
    ),
    ToolSpec(
        id = ToolId.RESIZE,
        icon = AerisIconType.RESIZE,
        title = "Resize",
        subtitle = "Standard"
    )
)

/**
 * Flagship In-Keyboard Tools Surface (F2.17.1 Production)
 *
 * Implements P2 Premium Cards production layout with fixed-header spatial invariants:
 * - Left: Close [X] (or Back [<-] in subview) (48dp touch target, 22-24dp visible)
 * - Center: Calm "Tools" orientation title (16sp SemiBold)
 * - Right: Settings gear [⚙] in permanent invariant position (48dp touch target, 24dp visible)
 *
 * All prototype switcher chrome has been completely removed.
 */
@Composable
fun InKeyboardToolsPanel(
    colors: KeyboardColors,
    currentTheme: KeyboardTheme,
    onClose: () -> Unit,
    onOpenTheme: () -> Unit,
    onOpenFullSettings: () -> Unit,
    onLanguageSwitch: (() -> Unit)? = null,
    onTextEditAction: ((TextEditAction) -> Unit)? = null,
    onPasteText: ((String) -> Unit)? = null,
    onBackspace: () -> Unit,
    onInsertEmoji: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val config by RuntimeKeyboardConfigStore.config.collectAsState()
    // Drop a clipboard subview immediately, including during the outgoing animation.
    var activeSubView by remember(onPasteText != null) { mutableStateOf<String?>(null) }

    androidx.compose.runtime.SideEffect {
        ToolsDormancyInstrumentation.toolsPanelRecompositionCount.incrementAndGet()
    }

    val bg = Color(colors.keyboardBackground)
    val labelColor = Color(colors.labelColor)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(bg)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { /* Consume background taps on tools panel; prevents fallthrough to keyboard surface */ }
    ) {
        // ── 1. PRODUCTION TOOLS HEADER (Height: 48dp, 48x48dp touch targets) ──
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // LEFT: Back or Close Affordance
            AerisIconButton(
                type = if (activeSubView != null) AerisIconType.BACK else AerisIconType.CLOSE,
                onClick = {
                    if (activeSubView != null) {
                        activeSubView = null
                    } else {
                        onClose()
                    }
                },
                tint = labelColor,
                contentDescription = if (activeSubView != null) "Back to tools" else "Close tools"
            )

            // CENTER: Production Orientation Title
            Text(
                text = when (activeSubView) {
                    "clipboard" -> "Clipboard"
                    "text_editing" -> "Text Editing"
                    "theme" -> "Theme"
                    "emoji" -> "Emoji & Symbols"
                    else -> "Tools"
                },
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = labelColor
            )

            // RIGHT: Settings Gear in Permanent Invariant Position
            AerisIconButton(
                type = AerisIconType.SETTINGS,
                onClick = onOpenFullSettings,
                tint = labelColor,
                contentDescription = "Keyboard settings"
            )
        }

        // ── 2. SURFACE CONTENT: SUBVIEW OR PRODUCTION TOOLS GRID ──
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            when (activeSubView) {
                "clipboard" -> if (onPasteText != null) {
                    InKeyboardClipboardPanel(
                        colors = colors,
                        onPasteText = { text ->
                            onPasteText(text)
                            onClose()
                        },
                        onClose = { activeSubView = null },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                "text_editing" -> {
                    InKeyboardTextEditingPanel(
                        colors = colors,
                        onAction = { action -> onTextEditAction?.invoke(action) },
                        onClose = { activeSubView = null },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                "theme" -> {
                    InKeyboardThemePanel(
                        colors = colors,
                        currentTheme = currentTheme,
                        onClose = { activeSubView = null },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                "emoji" -> {
                    InKeyboardEmojiPanel(
                        colors = colors,
                        onEmojiSelect = { emoji -> onInsertEmoji?.invoke(emoji) },
                        onBackspace = onBackspace,
                        onClose = { activeSubView = null },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                else -> {
                    ProductionToolsGrid(
                        tools = if (onPasteText == null) {
                            PRIMARY_SHIPPING_TOOLS.filterNot { it.id == ToolId.CLIPBOARD }
                        } else PRIMARY_SHIPPING_TOOLS,
                        colors = colors,
                        currentHeightPreset = config.heightPreset,
                        onToolClick = { toolId ->
                            handleToolClick(
                                toolId = toolId,
                                onOpenSubView = { activeSubView = it },
                                onLanguageSwitch = onLanguageSwitch,
                                onOpenTheme = onOpenTheme,
                                currentHeightPreset = config.heightPreset
                            )
                        }
                    )
                }
            }
        }
    }
}

private fun handleToolClick(
    toolId: ToolId,
    onOpenSubView: (String) -> Unit,
    onLanguageSwitch: (() -> Unit)?,
    onOpenTheme: () -> Unit,
    currentHeightPreset: KeyboardHeightPreset
) {
    when (toolId) {
        ToolId.CLIPBOARD -> onOpenSubView("clipboard")
        ToolId.TEXT_EDITING -> onOpenSubView("text_editing")
        ToolId.EMOJI -> onOpenSubView("emoji")
        ToolId.THEME -> onOpenSubView("theme")
        ToolId.LANGUAGE -> onLanguageSwitch?.invoke()
        ToolId.RESIZE -> {
            val nextPreset = when (currentHeightPreset) {
                KeyboardHeightPreset.COMPACT -> KeyboardHeightPreset.STANDARD
                KeyboardHeightPreset.STANDARD -> KeyboardHeightPreset.TALL
                KeyboardHeightPreset.TALL -> KeyboardHeightPreset.COMPACT
            }
            RuntimeKeyboardConfigStore.setHeightPreset(nextPreset)
        }
        ToolId.SETTINGS -> onOpenTheme()
    }
}

/**
 * PRODUCTION P2 PREMIUM CARDS GRID
 *
 * 2-column tactile rounded cards:
 * - Height: 66dp
 * - Corner radius: 14dp
 * - Outer horizontal margin: 16dp
 * - Column gap: 12dp, Row gap: 10dp
 * - Internal padding: 14dp horizontal, 12dp vertical
 * - Leading 24dp optically normalized icon
 * - Title: 15sp SemiBold
 * - Subtitle: 13sp Regular
 * - Interactive press feedback: subtle tonal shift + 0.985x scale with 90ms ease-out return
 */
@Composable
private fun ProductionToolsGrid(
    tools: List<ToolSpec>,
    colors: KeyboardColors,
    currentHeightPreset: KeyboardHeightPreset,
    onToolClick: (ToolId) -> Unit,
    modifier: Modifier = Modifier
) {
    val keySurface = Color(colors.keySurface)
    val labelColor = Color(colors.labelColor)
    val secondary = labelColor.copy(alpha = 0.65f)

    androidx.compose.runtime.SideEffect {
        ToolsDormancyInstrumentation.toolsGridRecompositionCount.incrementAndGet()
    }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxSize()
    ) {
        items(tools, key = { it.id.name }) { tool ->
            val dynamicSubtitle = when (tool.id) {
                ToolId.RESIZE -> currentHeightPreset.displayName
                else -> tool.subtitle
            }

            val interactionSource = remember { MutableInteractionSource() }
            val isPressed by interactionSource.collectIsPressedAsState()
            val scale by animateFloatAsState(
                targetValue = if (isPressed) 0.985f else 1.0f,
                animationSpec = tween(durationMillis = 90, easing = FastOutSlowInEasing),
                label = "cardScale"
            )

            val cardBg = if (isPressed) keySurface.copy(alpha = 0.82f) else keySurface

            Row(
                modifier = Modifier
                    .height(66.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(RoundedCornerShape(14.dp))
                    .background(cardBg)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = { onToolClick(tool.id) }
                    )
                    .semantics {
                        contentDescription = "${tool.title}, $dynamicSubtitle"
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AerisIcon(
                    type = tool.icon,
                    tint = labelColor,
                    visibleSize = 24.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = tool.title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = labelColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (dynamicSubtitle.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = dynamicSubtitle,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Normal,
                            color = secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

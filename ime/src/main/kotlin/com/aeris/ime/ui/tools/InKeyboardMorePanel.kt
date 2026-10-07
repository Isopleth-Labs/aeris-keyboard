package com.aeris.ime.ui.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeris.core.model.render.KeyboardColors

private data class MoreToolItem(
    val id: String,
    val icon: String,
    val label: String,
    val subtitle: String? = null,
    val isDeferred: Boolean = false,
    val actionType: ActionType
)

private enum class ActionType {
    TEXT_EDITING,
    THEMES,
    QUICK_SETTINGS,
    CLIPBOARD,
    EMOJI,
    VOICE,
    FULL_SETTINGS,
    DEFERRED
}

private val MORE_TOOLS = listOf(
    MoreToolItem(
        id = "tool_edit",
        icon = "✏️",
        label = "Text Editing",
        subtitle = "Select, copy, cursor D-pad",
        actionType = ActionType.TEXT_EDITING
    ),
    MoreToolItem(
        id = "tool_theme",
        icon = "🎨",
        label = "Themes",
        subtitle = "Sage, Charcoal, Peach...",
        actionType = ActionType.THEMES
    ),
    MoreToolItem(
        id = "tool_settings",
        icon = "⚙️",
        label = "Quick Settings",
        subtitle = "Height, haptics, toggles",
        actionType = ActionType.QUICK_SETTINGS
    ),
    MoreToolItem(
        id = "tool_clipboard",
        icon = "📋",
        label = "Clipboard",
        subtitle = "Recent copied snippets",
        actionType = ActionType.CLIPBOARD
    ),
    MoreToolItem(
        id = "tool_emoji",
        icon = "😊",
        label = "Emoji & Symbols",
        subtitle = "Expressive emoji drawer",
        actionType = ActionType.EMOJI
    ),
    MoreToolItem(
        id = "tool_voice",
        icon = "🎙️",
        label = "Voice Typing",
        subtitle = "System speech-to-text",
        actionType = ActionType.VOICE
    ),
    MoreToolItem(
        id = "tool_one_handed",
        icon = "📱",
        label = "One-Handed",
        subtitle = "Deferred (Post-Alpha)",
        isDeferred = true,
        actionType = ActionType.DEFERRED
    ),
    MoreToolItem(
        id = "tool_floating",
        icon = "🪟",
        label = "Floating",
        subtitle = "Deferred (Post-Alpha)",
        isDeferred = true,
        actionType = ActionType.DEFERRED
    ),
    MoreToolItem(
        id = "tool_full_app",
        icon = "🧭",
        label = "All Settings",
        subtitle = "Aeris Companion App",
        actionType = ActionType.FULL_SETTINGS
    )
)

@Composable
fun InKeyboardMorePanel(
    colors: KeyboardColors,
    onOpenTextEditing: () -> Unit,
    onOpenTheme: () -> Unit,
    onOpenQuickSettings: () -> Unit,
    onOpenClipboard: () -> Unit,
    onOpenEmoji: () -> Unit,
    onOpenVoice: (() -> Unit)?,
    onOpenFullSettings: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(colors.keyboardBackground))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        // Header Row: ABC back button, title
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
                text = "More Tools",
                color = Color(colors.labelColor),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )

            Box(modifier = Modifier.size(32.dp))
        }

        // 3-Column Tool Grid
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            contentPadding = PaddingValues(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            items(MORE_TOOLS, key = { it.id }) { tool ->
                ToolTile(
                    tool = tool,
                    colors = colors,
                    onClick = {
                        when (tool.actionType) {
                            ActionType.TEXT_EDITING -> onOpenTextEditing()
                            ActionType.THEMES -> onOpenTheme()
                            ActionType.QUICK_SETTINGS -> onOpenQuickSettings()
                            ActionType.CLIPBOARD -> onOpenClipboard()
                            ActionType.EMOJI -> onOpenEmoji()
                            ActionType.VOICE -> onOpenVoice?.invoke()
                            ActionType.FULL_SETTINGS -> onOpenFullSettings()
                            ActionType.DEFERRED -> { /* Deferred feature notice */ }
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun ToolTile(
    tool: MoreToolItem,
    colors: KeyboardColors,
    onClick: () -> Unit
) {
    val alpha = if (tool.isDeferred) 0.55f else 1.0f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(82.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(colors.keySurface).copy(alpha = alpha))
            .border(0.75.dp, Color(colors.keyBorderColor), RoundedCornerShape(10.dp))
            .clickable(enabled = !tool.isDeferred) { onClick() }
            .padding(horizontal = 6.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = tool.icon,
                fontSize = 20.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = tool.label,
                color = Color(colors.labelColor).copy(alpha = alpha),
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
            if (tool.subtitle != null) {
                Text(
                    text = tool.subtitle,
                    color = if (tool.isDeferred) Color(colors.actionKeySurface) else Color(colors.secondaryLabelColor),
                    fontSize = 9.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }
    }
}

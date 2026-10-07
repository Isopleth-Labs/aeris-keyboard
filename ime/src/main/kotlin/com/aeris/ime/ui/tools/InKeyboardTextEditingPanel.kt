package com.aeris.ime.ui.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeris.core.model.render.KeyboardColors
import com.aeris.core.model.session.TextEditAction

@Composable
fun InKeyboardTextEditingPanel(
    colors: KeyboardColors,
    onAction: (TextEditAction) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(colors.keyboardBackground))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        // Header Row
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
                text = "Text Editing",
                color = Color(colors.labelColor),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )

            Box(modifier = Modifier.size(32.dp))
        }

        // Navigation & Editing Grid
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Left column: Action buttons (Select All, Cut, Copy, Paste)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ActionButton(
                    text = "Select All",
                    colors = colors,
                    onClick = { onAction(TextEditAction.SELECT_ALL) },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
                ActionButton(
                    text = "Cut",
                    colors = colors,
                    onClick = { onAction(TextEditAction.CUT) },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
                ActionButton(
                    text = "Copy",
                    colors = colors,
                    onClick = { onAction(TextEditAction.COPY) },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
                ActionButton(
                    text = "Paste",
                    colors = colors,
                    onClick = { onAction(TextEditAction.PASTE) },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                )
            }

            // Right column: D-Pad navigation arrows
            Column(
                modifier = Modifier
                    .weight(1.3f)
                    .fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Top row: Start of line, UP, End of line
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ArrowButton("⇤", colors, { onAction(TextEditAction.MOVE_HOME) }, Modifier.weight(1f))
                    ArrowButton("▲", colors, { onAction(TextEditAction.MOVE_UP) }, Modifier.weight(1f))
                    ArrowButton("⇥", colors, { onAction(TextEditAction.MOVE_END) }, Modifier.weight(1f))
                }

                // Middle row: LEFT, DOWN, RIGHT
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ArrowButton("◀", colors, { onAction(TextEditAction.MOVE_LEFT) }, Modifier.weight(1f))
                    ArrowButton("▼", colors, { onAction(TextEditAction.MOVE_DOWN) }, Modifier.weight(1f))
                    ArrowButton("▶", colors, { onAction(TextEditAction.MOVE_RIGHT) }, Modifier.weight(1f))
                }

                // Bottom row: Backspace and Delete Forward
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ActionButton(
                        text = "⌫ Back",
                        colors = colors,
                        onClick = { onAction(TextEditAction.BACKSPACE) },
                        modifier = Modifier.weight(1f)
                    )
                    ActionButton(
                        text = "Del ⌦",
                        colors = colors,
                        onClick = { onAction(TextEditAction.DELETE_FORWARD) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ActionButton(
    text: String,
    colors: KeyboardColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .background(Color(colors.keySurface), shape = RoundedCornerShape(8.dp))
            .clickable { onClick() }
    ) {
        Text(
            text = text,
            color = Color(colors.labelColor),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun ArrowButton(
    symbol: String,
    colors: KeyboardColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .background(Color(colors.keySurface), shape = RoundedCornerShape(8.dp))
            .clickable { onClick() }
    ) {
        Text(
            text = symbol,
            color = Color(colors.labelColor),
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

package com.aeris.ime.ui.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeris.core.model.render.KeyboardColors

@Composable
fun InKeyboardClipboardPanel(
    colors: KeyboardColors,
    onPasteText: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipItems = remember { mutableStateListOf<String>() }

    LaunchedEffect(Unit) {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (cm != null && cm.hasPrimaryClip()) {
                val clip = cm.primaryClip
                if (clip != null && clip.itemCount > 0) {
                    val text = clip.getItemAt(0).coerceToText(context).toString()
                    if (text.isNotBlank() && !clipItems.contains(text)) {
                        clipItems.add(text)
                    }
                }
            }
        } catch (_: Exception) {}
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(colors.keyboardBackground))
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        // Header Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Return to keyboard button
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
                text = "Clipboard",
                color = Color(colors.labelColor),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )

            // Clear button
            if (clipItems.isNotEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(32.dp)
                        .background(Color(colors.keySurface), shape = RoundedCornerShape(8.dp))
                        .clickable { clipItems.clear() }
                        .padding(horizontal = 10.dp)
                ) {
                    Text(
                        text = "Clear",
                        color = Color(colors.labelColor).copy(alpha = 0.8f),
                        fontSize = 12.sp
                    )
                }
            } else {
                Box(modifier = Modifier.size(32.dp))
            }
        }

        // Content
        if (clipItems.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "📋",
                        fontSize = 32.sp
                    )
                    Text(
                        text = "Your clipboard is empty",
                        color = Color(colors.labelColor).copy(alpha = 0.8f),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Copied text will show up here to paste quickly.",
                        color = Color(colors.secondaryLabelColor),
                        fontSize = 12.sp
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                items(clipItems) { text ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(colors.keySurface), shape = RoundedCornerShape(10.dp))
                            .clickable {
                                onPasteText(text)
                            }
                            .padding(12.dp)
                    ) {
                        Text(
                            text = text,
                            color = Color(colors.labelColor),
                            fontSize = 14.sp,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

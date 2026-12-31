package com.aeris.ime.ui.tools

import android.content.ClipboardManager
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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

// Use the documented literal so Android 8–12 can also honor the sensitive flag.
private const val SENSITIVE_CLIP = "android.content.extra.IS_SENSITIVE"

private fun <T> ClipboardManager.readTextItem(
    action: (Long, Boolean, CharSequence?) -> T?
): T? {
    return try {
        val clip = primaryClip ?: return null
        if (clip.itemCount == 0) return null
        val description = clip.description
        val extras = description.extras
        val sensitive = extras != null && extras.containsKey(SENSITIVE_CLIP) &&
            extras.getBoolean(SENSITIVE_CLIP, true)
        // Never resolve a URI or serialize an Intent as a text preview.
        action(description.timestamp, sensitive, clip.getItemAt(0).text)
    } catch (_: SecurityException) {
        null // Access may be revoked as focus changes.
    } catch (_: android.os.BadParcelableException) {
        null // Reject malformed clipboard metadata without logging it.
    }
}

internal class ClipboardPreviewListener(
    private val readPreview: () -> ClipboardPreview?,
    private val update: (ClipboardPreview?) -> Unit
) : ClipboardManager.OnPrimaryClipChangedListener {
    override fun onPrimaryClipChanged() = update(readPreview())
}

@Composable
fun InKeyboardClipboardPanel(
    colors: KeyboardColors,
    onPasteText: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(ClipboardManager::class.java) }
    var preview by remember(manager) { mutableStateOf<ClipboardPreview?>(null) }
    DisposableEffect(manager) {
        val listener = ClipboardPreviewListener(
            readPreview = { manager?.readTextItem(ClipboardPreview.Companion::create) },
            update = { preview = it }
        )
        manager?.addPrimaryClipChangedListener(listener)
        listener.onPrimaryClipChanged()
        onDispose { manager?.removePrimaryClipChangedListener(listener) }
    }
    val item = preview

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
            if (item != null) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(32.dp)
                        .background(Color(colors.keySurface), shape = RoundedCornerShape(8.dp))
                        .clickable { preview = null }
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
        if (item == null) {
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
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
                    .background(Color(colors.keySurface), shape = RoundedCornerShape(10.dp))
                    .clickable {
                        val text = manager?.readTextItem(item::pasteIfCurrent)
                        if (text != null) onPasteText(text) else preview = null
                    }
                    .padding(12.dp)
            ) {
                Text(
                    text = item.label,
                    color = Color(colors.labelColor),
                    fontSize = 14.sp,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

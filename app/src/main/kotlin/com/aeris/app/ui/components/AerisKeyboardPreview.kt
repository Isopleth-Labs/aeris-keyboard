package com.aeris.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aeris.core.model.layout.KeyGeometry
import com.aeris.ime.session.InputSessionController
import com.aeris.ime.ui.AerisKeyboardRoot

@Composable
fun AerisKeyboardPreview(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val previewSessionController = remember {
        InputSessionController(context).apply {
            setGeometry(
                KeyGeometry(
                    keyHeightDp = 37.0f,
                    verticalGapDp = 5.0f,
                    horizontalGapDp = 5.0f,
                    outerHorizontalPaddingDp = 10.0f,
                    outerVerticalPaddingDp = 5.0f,
                    cornerRadiusDp = 6.0f
                )
            )
        }
    }
    val previewShape = RoundedCornerShape(16.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(previewShape)
            .border(
                width = 0.75.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f),
                shape = previewShape
            )
            .background(MaterialTheme.colorScheme.surface)
    ) {
        AerisKeyboardRoot(
            sessionController = previewSessionController,
            showPreviewSuggestions = true
        )
    }
}


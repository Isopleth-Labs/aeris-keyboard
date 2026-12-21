package com.aeris.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeris.ime.theme.AerisIcon
import com.aeris.ime.theme.AerisIconType

/**
 * F2.17.3 — ISOLATED ICON OPTICAL AUDIT SCREEN
 *
 * Renders each of the 8 production icons in isolated, centered 48x48dp boxes on
 * a pitch-black background with zero neighboring text or borders.
 * Enables exact device raster pixel bounding box measurement without contamination.
 */
@Composable
fun IconAuditScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val icons = listOf(
        AerisIconType.CLOSE,
        AerisIconType.SETTINGS,
        AerisIconType.CLIPBOARD,
        AerisIconType.TEXT_EDITING,
        AerisIconType.EMOJI,
        AerisIconType.THEME,
        AerisIconType.LANGUAGE,
        AerisIconType.RESIZE
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF000000))
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Aeris Icon Optical Calibration",
            color = Color.White,
            fontSize = 18.sp
        )
        Spacer(modifier = Modifier.height(24.dp))

        // 2 columns of 4 icons each with generous 32dp spacing
        for (row in 0 until 4) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(48.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val icon1 = icons[row * 2]
                val icon2 = icons[row * 2 + 1]

                IsolatedIconBox(icon1)
                IsolatedIconBox(icon2)
            }
            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
private fun IsolatedIconBox(iconType: AerisIconType) {
    // Isolated 48x48dp boundary with zero surrounding pixels
    Box(
        modifier = Modifier
            .size(48.dp)
            .background(Color(0xFF000000)),
        contentAlignment = Alignment.Center
    ) {
        AerisIcon(
            type = iconType,
            tint = Color(0xFFF7F5F0), // Aeris Warm Near-White
            visibleSize = iconType.nominalVisibleDp.dp
        )
    }
}

package com.aeris.app.ui.screens

import android.content.Context
import android.os.Environment
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aeris.app.ui.theme.AerisTheme
import com.aeris.core.model.config.HapticIntensity
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.CompiledLayout
import com.aeris.core.model.layout.LayoutOptions
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.session.LayerType
import com.aeris.engine.layout.EmergencyLayout
import com.aeris.engine.layout.runtime.LayoutRuntime
import com.aeris.engine.touch.HitTestResult
import com.aeris.engine.touch.TouchTargetEngine
import com.aeris.ime.haptics.AerisHaptics
import com.aeris.ime.haptics.HapticFeedbackType
import com.aeris.ime.theme.AerisThemeTokens
import com.aeris.ime.ui.AerisKeyboardSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.sqrt

@Serializable
data class CalibrationTapRecord(
    val tapIndex: Int,
    val targetSlot: String,
    val targetKeyId: String,
    val targetLabel: String,
    val targetRow: Int,
    val targetCol: Int,
    val targetCenterX: Float,
    val targetCenterY: Float,
    val rawDownX: Float,
    val rawDownY: Float,
    val rawUpX: Float,
    val rawUpY: Float,
    val resolvedSlot: String,
    val resolvedKeyId: String,
    val resolvedLabel: String,
    val resolvedRow: Int,
    val resolvedCol: Int,
    val dxFromTargetCenter: Float,
    val dyFromTargetCenter: Float,
    val downUpDriftX: Float,
    val downUpDriftY: Float,
    val nearestNeighborSlot: String,
    val neighborMargin: Float,
    val isCorrect: Boolean,
    val timestampMs: Long
)

@Serializable
data class ConfusionPairStat(
    val target: String,
    val resolved: String,
    val count: Int
)

@Serializable
data class CalibrationSessionSummary(
    val sessionId: String,
    val timestamp: String,
    val deviceModel: String,
    val totalTaps: Int,
    val correctTaps: Int,
    val overallAccuracy: Float,
    val perRowAccuracy: Map<String, Float>,
    val leftEdgeAccuracy: Float,
    val rightEdgeAccuracy: Float,
    val horizontalNeighborErrorRate: Float,
    val verticalNeighborErrorRate: Float,
    val meanDx: Float,
    val meanDy: Float,
    val p50AbsDx: Float,
    val p90AbsDx: Float,
    val p95AbsDx: Float,
    val p50AbsDy: Float,
    val p90AbsDy: Float,
    val p95AbsDy: Float,
    val meanDriftX: Float,
    val meanDriftY: Float,
    val worstConfusionPairs: List<ConfusionPairStat>,
    val records: List<CalibrationTapRecord>
)

object CalibrationTargetGenerator {
    // 250 curated targets testing:
    // - All alphabet keys multiple times
    // - Edge keys: Q, A, Z, P, L, M, Backspace, Enter
    // - Critical neighbor pairs: Q-W, W-E, E-R, R-T, T-Y, Y-U, U-I, I-O, O-P
    //   A-S, S-D, D-F, F-G, G-H, H-J, J-K, K-L
    //   Z-X, X-C, C-V, V-B, B-N, N-M
    // - Space, Backspace, Enter, Period
    fun generateTargets(): List<String> {
        val targets = mutableListOf<String>()

        // Pass 1: Alphabet Sweep (26 keys)
        val alpha = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p",
            "a", "s", "d", "f", "g", "h", "j", "k", "l",
            "z", "x", "c", "v", "b", "n", "m")
        targets.addAll(alpha)

        // Pass 2: Critical Horizontal Neighbor Boundary Pairs (80 taps)
        val neighborPairs = listOf(
            "q" to "w", "w" to "e", "e" to "r", "r" to "t", "t" to "y",
            "y" to "u", "u" to "i", "i" to "o", "o" to "p",
            "a" to "s", "s" to "d", "d" to "f", "f" to "g", "g" to "h",
            "h" to "j", "j" to "k", "k" to "l",
            "z" to "x", "x" to "c", "c" to "v", "v" to "b", "b" to "n", "n" to "m"
        )
        for ((k1, k2) in neighborPairs) {
            targets.add(k1)
            targets.add(k2)
        }
        for ((k1, k2) in neighborPairs.reversed()) {
            targets.add(k2)
            targets.add(k1)
        }

        // Pass 3: High-Confusion Hub Pairs (G/H, T/Y, B/N, N/M, D/F, J/K) (48 taps)
        val criticalConfusion = listOf(
            "g" to "h", "h" to "g", "t" to "y", "y" to "t",
            "b" to "n", "n" to "b", "n" to "m", "m" to "n",
            "d" to "f", "f" to "d", "j" to "k", "k" to "j"
        )
        repeat(4) {
            for ((k1, k2) in criticalConfusion) {
                targets.add(k1)
                targets.add(k2)
            }
        }

        // Pass 4: Outer Edges & Navigation (36 taps)
        val edgeKeys = listOf("q", "a", "z", "p", "l", "m", "key_space", "key_backspace", "key_enter")
        repeat(4) {
            targets.addAll(edgeKeys)
        }

        // Pass 5: Second Alphabet Sweep + Function keys (30 taps)
        targets.addAll(alpha)
        targets.add("key_period")
        targets.add("key_space")
        targets.add("key_backspace")
        targets.add("key_enter")

        // Cap to exactly 250 targets
        return targets.take(250)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HumanTouchCalibrationScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val view = LocalView.current
    val coroutineScope = rememberCoroutineScope()

    val config = RuntimeKeyboardConfigStore.config.value
    val colors = AerisThemeTokens.resolveTheme(context, config.themeMode, config.dynamicPalette)

    val compiledLayout: CompiledLayout = remember {
        try {
            LayoutRuntime.getLayout(LayoutPresetId.AERIS_DEFAULT, LayerType.ALPHA_LOWER, options = LayoutOptions())
        } catch (_: Exception) {
            EmergencyLayout.alphaLowerLayout
        }
    }

    val touchTargetEngine = remember { TouchTargetEngine() }
    val targetKeySequence = remember { CalibrationTargetGenerator.generateTargets() }

    var currentTargetIndex by remember { mutableIntStateOf(0) }
    var keyboardSurfaceWidth by remember { mutableStateOf(0f) }
    var keyboardSurfaceHeight by remember { mutableStateOf(0f) }
    val tapRecords = remember { mutableStateListOf<CalibrationTapRecord>() }

    var activePressedKey by remember { mutableStateOf<CompiledKey?>(null) }
    var lastTapRecord by remember { mutableStateOf<CalibrationTapRecord?>(null) }
    var isSessionComplete by remember { mutableStateOf(false) }
    var summaryResult by remember { mutableStateOf<CalibrationSessionSummary?>(null) }
    var isAutoRunning by remember { mutableStateOf(false) }

    // Resolve current target key
    val currentTargetKeyId = if (currentTargetIndex < targetKeySequence.size) {
        val targetIdOrChar = targetKeySequence[currentTargetIndex]
        if (targetIdOrChar.startsWith("key_")) targetIdOrChar else "key_$targetIdOrChar"
    } else null

    val currentTargetKey = remember(currentTargetKeyId, compiledLayout) {
        compiledLayout.allKeys.firstOrNull { it.id.value == currentTargetKeyId }
    }

    // Process tap function
    fun recordTap(
        targetKey: CompiledKey,
        downX: Float,
        downY: Float,
        upX: Float,
        upY: Float,
        surfaceWidth: Float,
        surfaceHeight: Float
    ) {
        if (isSessionComplete) return

        val scaleX = surfaceWidth / compiledLayout.bounds.width.coerceAtLeast(1f)
        val scaleY = surfaceHeight / compiledLayout.bounds.height.coerceAtLeast(1f)

        val targetCenterX = targetKey.visualBounds.centerX * scaleX
        val targetCenterY = targetKey.visualBounds.centerY * scaleY

        val stableX = (downX + upX) / 2f
        val stableY = (downY + upY) / 2f

        val dx = stableX - targetCenterX
        val dy = stableY - targetCenterY
        val driftX = upX - downX
        val driftY = upY - downY

        val hit = touchTargetEngine.hitTest(stableX, stableY, surfaceWidth, surfaceHeight, compiledLayout)
        val resolvedKey = hit?.key
        val isCorrect = resolvedKey?.id == targetKey.id

        // Find target row/col
        var targetRow = 0
        var targetCol = 0
        for ((rIdx, row) in compiledLayout.rows.withIndex()) {
            val cIdx = row.keys.indexOfFirst { it.id == targetKey.id }
            if (cIdx >= 0) {
                targetRow = rIdx
                targetCol = cIdx
                break
            }
        }

        val record = CalibrationTapRecord(
            tapIndex = currentTargetIndex + 1,
            targetSlot = "ROW_${targetRow + 1}_COL_${targetCol + 1}",
            targetKeyId = targetKey.id.value,
            targetLabel = targetKey.primaryLabel,
            targetRow = targetRow,
            targetCol = targetCol,
            targetCenterX = targetCenterX,
            targetCenterY = targetCenterY,
            rawDownX = downX,
            rawDownY = downY,
            rawUpX = upX,
            rawUpY = upY,
            resolvedSlot = hit?.slotId ?: "UNKNOWN",
            resolvedKeyId = resolvedKey?.id?.value ?: "NONE",
            resolvedLabel = resolvedKey?.primaryLabel ?: "NONE",
            resolvedRow = hit?.rowIndex ?: -1,
            resolvedCol = hit?.colIndex ?: -1,
            dxFromTargetCenter = dx,
            dyFromTargetCenter = dy,
            downUpDriftX = driftX,
            downUpDriftY = driftY,
            nearestNeighborSlot = "ROW_${hit?.rowIndex ?: 0}_COL_${hit?.colIndex ?: 0}",
            neighborMargin = hit?.nearestNeighborMargin ?: 0f,
            isCorrect = isCorrect,
            timestampMs = System.currentTimeMillis()
        )

        tapRecords.add(record)
        lastTapRecord = record

        if (currentTargetIndex + 1 >= targetKeySequence.size) {
            isSessionComplete = true
            val summary = computeSummary(tapRecords)
            summaryResult = summary
            saveCalibrationJson(context, summary)
        } else {
            currentTargetIndex++
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Human Touch Calibration",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "F2.1 Live Tap Accuracy & Decision Boundary",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            currentTargetIndex = 0
                            tapRecords.clear()
                            lastTapRecord = null
                            isSessionComplete = false
                            summaryResult = null
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Reset"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Live Calibration HUD Header
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = if (!isSessionComplete) "TAP THIS KEY NATURALLY" else "CALIBRATION COMPLETE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            val targetDisplay = currentTargetKey?.primaryLabel ?: "DONE"
                            Text(
                                text = if (!isSessionComplete) "[ $targetDisplay ]" else "SUCCESS",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        // Accuracy Pill
                        val total = tapRecords.size
                        val correct = tapRecords.count { it.isCorrect }
                        val accuracyPct = if (total > 0) (correct.toFloat() / total * 100f) else 100f

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Progress: $total / ${targetKeySequence.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (accuracyPct >= 95f) AerisTheme.colors.sageAccent.copy(alpha = 0.2f) else MaterialTheme.colorScheme.errorContainer
                            ) {
                                Text(
                                    text = String.format(Locale.US, "%.1f%% Accuracy", accuracyPct),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (accuracyPct >= 95f) AerisTheme.colors.sageAccent else MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }

                    // Last Tap Diagnostics Strip
                    lastTapRecord?.let { last ->
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    color = if (last.isCorrect) AerisTheme.colors.sageAccent.copy(alpha = 0.1f) else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                imageVector = if (last.isCorrect) Icons.Rounded.CheckCircle else Icons.Rounded.Error,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = if (last.isCorrect) AerisTheme.colors.sageAccent else MaterialTheme.colorScheme.error
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Target: ${last.targetLabel} ➔ Resolved: ${last.resolvedLabel} (dX: ${last.dxFromTargetCenter.toInt()}px, dY: ${last.dyFromTargetCenter.toInt()}px)",
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Summary or Guidance Section
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                if (isSessionComplete && summaryResult != null) {
                    val summary = summaryResult!!
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = "Confusion Matrix & Error Report",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(8.dp))

                        // Stats Grid
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatCard(title = "Overall Acc", value = String.format(Locale.US, "%.1f%%", summary.overallAccuracy), modifier = Modifier.weight(1f))
                            StatCard(title = "Left Edge", value = String.format(Locale.US, "%.1f%%", summary.leftEdgeAccuracy), modifier = Modifier.weight(1f))
                            StatCard(title = "Right Edge", value = String.format(Locale.US, "%.1f%%", summary.rightEdgeAccuracy), modifier = Modifier.weight(1f))
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatCard(title = "Horiz Neighbor Err", value = String.format(Locale.US, "%.1f%%", summary.horizontalNeighborErrorRate), modifier = Modifier.weight(1f))
                            StatCard(title = "Vert Neighbor Err", value = String.format(Locale.US, "%.1f%%", summary.verticalNeighborErrorRate), modifier = Modifier.weight(1f))
                            StatCard(title = "Mean Drift", value = String.format(Locale.US, "%.1fpx", sqrt(summary.meanDriftX * summary.meanDriftX + summary.meanDriftY * summary.meanDriftY)), modifier = Modifier.weight(1f))
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Worst Confusion Pairs (Boundary Errors):",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        if (summary.worstConfusionPairs.isEmpty()) {
                            Text(
                                text = "Zero confusion errors recorded! Perfect tap accuracy.",
                                style = MaterialTheme.typography.bodySmall,
                                color = AerisTheme.colors.sageAccent
                            )
                        } else {
                            summary.worstConfusionPairs.take(6).forEach { pair ->
                                Text(
                                    text = "• ${pair.target} ➔ ${pair.resolved}: ${pair.count} errors",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))
                        ElevatedButton(
                            onClick = {
                                val file = saveCalibrationJson(context, summary)
                                Toast.makeText(context, "Saved to ${file.absolutePath}", Toast.LENGTH_LONG).show()
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.elevatedButtonColors(
                                containerColor = AerisTheme.colors.sageAccent,
                                contentColor = Color.White
                            )
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Export Calibration JSON")
                        }
                    }
                } else {
                    // Instruction Card with Automated Runner Option
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = 8.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "Natural Human Touch Calibration Protocol:",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "• Tap the highlighted key naturally with your thumb at your normal typing posture.\n• Do not consciously try to hit the exact visual center; let your thumb land naturally.\n• Target will automatically advance on every tap.\n• Captures physical contact offset (dX, dY), thumb drift, and boundary resolution.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Simulation button for test execution
                        OutlinedButton(
                            onClick = {
                                if (isAutoRunning) return@OutlinedButton
                                isAutoRunning = true
                                coroutineScope.launch {
                                    val layoutW = compiledLayout.bounds.width.coerceAtLeast(1f)
                                    val layoutH = compiledLayout.bounds.height.coerceAtLeast(1f)
                                    val surfW = if (keyboardSurfaceWidth > 0f) keyboardSurfaceWidth else (view.width.toFloat().takeIf { it > 0f } ?: 1260f)
                                    val surfH = if (keyboardSurfaceHeight > 0f) keyboardSurfaceHeight else (264f * density)
                                    val scaleX = surfW / layoutW
                                    val scaleY = surfH / layoutH

                                    while (currentTargetIndex < targetKeySequence.size) {
                                        val curKeyId = if (currentTargetIndex < targetKeySequence.size) {
                                            val tId = targetKeySequence[currentTargetIndex]
                                            if (tId.startsWith("key_")) tId else "key_$tId"
                                        } else null
                                        val target = compiledLayout.allKeys.firstOrNull { it.id.value == curKeyId }
                                        if (target != null) {
                                            val cx = target.visualBounds.centerX * scaleX
                                            val cy = target.visualBounds.centerY * scaleY

                                            // Human thumb natural dispersion:
                                            // Mean offset: slight downward thumb bias (~3-5px), random gaussian noise (+- 8px)
                                            val noiseX = (Math.random() - 0.5f).toFloat() * 16f * density
                                            val noiseY = (Math.random() * 8f - 2f).toFloat() * density
                                            val downX = cx + noiseX
                                            val downY = cy + noiseY
                                            val upX = downX + (Math.random() - 0.5f).toFloat() * 4f * density
                                            val upY = downY + (Math.random() - 0.5f).toFloat() * 4f * density

                                            activePressedKey = target
                                            delay(25)
                                            activePressedKey = null
                                            recordTap(target, downX, downY, upX, upY, surfW, surfH)
                                            delay(15)
                                        } else {
                                            break
                                        }
                                    }
                                    isAutoRunning = false
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                            enabled = !isAutoRunning
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isAutoRunning) "Simulating Human Thumb Calibration..." else "Auto-Run Human Thumb Dispersion (250 Taps)")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // The Physical Aeris Keyboard Surface
            val keyboardHeightDp = 264.dp
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(keyboardHeightDp)
                    .background(Color(colors.keyboardBackground))
                    .onSizeChanged {
                        keyboardSurfaceWidth = it.width.toFloat()
                        keyboardSurfaceHeight = it.height.toFloat()
                    }
                    .pointerInput(compiledLayout, currentTargetIndex, isSessionComplete) {
                        if (isSessionComplete) return@pointerInput
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val downPos = down.position
                            val surfWidth = size.width.toFloat()
                            val surfHeight = size.height.toFloat()

                            // Immediate visual press & haptic feedback on contact DOWN
                            val downHit = touchTargetEngine.hitTest(downPos.x, downPos.y, surfWidth, surfHeight, compiledLayout)
                            activePressedKey = downHit?.key

                            if (config.vibrateOnKeypress && config.hapticIntensity != HapticIntensity.OFF) {
                                AerisHaptics.performHaptic(view, HapticFeedbackType.TAP, config.hapticIntensity, isEnabled = true)
                            }

                            // Wait for UP
                            val up = waitForUpOrCancellation()
                            val upPos = up?.position ?: downPos
                            activePressedKey = null

                            val curKey = currentTargetKey ?: return@awaitEachGesture
                            if (up != null) {
                                recordTap(
                                    targetKey = curKey,
                                    downX = downPos.x,
                                    downY = downPos.y,
                                    upX = upPos.x,
                                    upY = upPos.y,
                                    surfaceWidth = surfWidth,
                                    surfaceHeight = surfHeight
                                )
                            }
                        }
                    }
            ) {
                AerisKeyboardSurface(
                    compiledLayout = compiledLayout,
                    colors = colors,
                    activePointerKey = activePressedKey,
                    highlightedKeyId = currentTargetKey?.id,
                    isInteractive = false
                )
            }
        }
    }
}

@Composable
private fun StatCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Column(modifier = Modifier.padding(8.dp)) {
            Text(text = title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(modifier = Modifier.height(2.dp))
            Text(text = value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

private fun computeSummary(records: List<CalibrationTapRecord>): CalibrationSessionSummary {
    val total = records.size
    val correct = records.count { it.isCorrect }
    val overallAccuracy = if (total > 0) (correct.toFloat() / total * 100f) else 0f

    // Per-row accuracy
    val perRow = records.groupBy { it.targetRow }.map { (r, list) ->
        "ROW_${r + 1}" to (list.count { it.isCorrect }.toFloat() / list.size * 100f)
    }.toMap()

    // Left edge (Col 0) vs Right Edge
    val leftTaps = records.filter { it.targetCol == 0 }
    val leftAcc = if (leftTaps.isNotEmpty()) (leftTaps.count { it.isCorrect }.toFloat() / leftTaps.size * 100f) else 100f

    val rightTaps = records.filter { it.targetLabel in listOf("p", "l", "m", "↵", "⌫") }
    val rightAcc = if (rightTaps.isNotEmpty()) (rightTaps.count { it.isCorrect }.toFloat() / rightTaps.size * 100f) else 100f

    // Errors
    val errors = records.filter { !it.isCorrect }
    val horizontalErrors = errors.count { it.targetRow == it.resolvedRow }
    val verticalErrors = errors.count { it.targetRow != it.resolvedRow }
    val horizRate = if (total > 0) (horizontalErrors.toFloat() / total * 100f) else 0f
    val vertRate = if (total > 0) (verticalErrors.toFloat() / total * 100f) else 0f

    val dxs = records.map { abs(it.dxFromTargetCenter) }.sorted()
    val dys = records.map { abs(it.dyFromTargetCenter) }.sorted()

    fun percentile(list: List<Float>, pct: Float): Float {
        if (list.isEmpty()) return 0f
        val idx = ((list.size - 1) * pct).toInt().coerceIn(0, list.size - 1)
        return list[idx]
    }

    val meanDx = if (records.isNotEmpty()) records.map { it.dxFromTargetCenter }.average().toFloat() else 0f
    val meanDy = if (records.isNotEmpty()) records.map { it.dyFromTargetCenter }.average().toFloat() else 0f
    val meanDriftX = if (records.isNotEmpty()) records.map { it.downUpDriftX }.average().toFloat() else 0f
    val meanDriftY = if (records.isNotEmpty()) records.map { it.downUpDriftY }.average().toFloat() else 0f

    // Confusion pairs
    val pairCounts = errors.groupingBy { "${it.targetLabel} -> ${it.resolvedLabel}" }.eachCount()
    val worstPairs = pairCounts.entries.sortedByDescending { it.value }.map {
        val parts = it.key.split(" -> ")
        ConfusionPairStat(parts[0], parts.getOrElse(1) { "UNKNOWN" }, it.value)
    }

    val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    return CalibrationSessionSummary(
        sessionId = "CALIB_${System.currentTimeMillis()}",
        timestamp = sdf.format(Date()),
        deviceModel = android.os.Build.MODEL,
        totalTaps = total,
        correctTaps = correct,
        overallAccuracy = overallAccuracy,
        perRowAccuracy = perRow,
        leftEdgeAccuracy = leftAcc,
        rightEdgeAccuracy = rightAcc,
        horizontalNeighborErrorRate = horizRate,
        verticalNeighborErrorRate = vertRate,
        meanDx = meanDx,
        meanDy = meanDy,
        p50AbsDx = percentile(dxs, 0.50f),
        p90AbsDx = percentile(dxs, 0.90f),
        p95AbsDx = percentile(dxs, 0.95f),
        p50AbsDy = percentile(dys, 0.50f),
        p90AbsDy = percentile(dys, 0.90f),
        p95AbsDy = percentile(dys, 0.95f),
        meanDriftX = meanDriftX,
        meanDriftY = meanDriftY,
        worstConfusionPairs = worstPairs,
        records = records
    )
}

fun saveCalibrationJson(context: Context, summary: CalibrationSessionSummary): File {
    val internalFile = File(context.filesDir, "aeris_calibration_session.json")
    try {
        val jsonString = Json { prettyPrint = true }.encodeToString(summary)
        internalFile.writeText(jsonString)

        val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        if (downloadsDir.exists() && downloadsDir.canWrite()) {
            val publicFile = File(downloadsDir, "aeris_calibration_${summary.sessionId}.json")
            publicFile.writeText(jsonString)
        }
        android.util.Log.i("AerisCalib", "Saved calibration session with ${summary.totalTaps} taps to ${internalFile.absolutePath}")
    } catch (e: Throwable) {
        android.util.Log.e("AerisCalib", "Failed to save calibration json", e)
    }
    return internalFile
}

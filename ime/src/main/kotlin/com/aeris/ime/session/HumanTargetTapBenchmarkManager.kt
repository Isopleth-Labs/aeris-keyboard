package com.aeris.ime.session

import android.content.Context
import android.os.Environment
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.layout.CompiledLayout
import com.aeris.engine.touch.TouchTargetEngine
import com.aeris.ime.observation.ContinuousTelemetryManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.hypot

enum class BenchmarkMode {
    STANDARD_300,
    CENTER_CALIBRATION_240,
    BLIND_BOTTOM_ROW_200,
    EXTERIOR_EDGE_120
}

@Serializable
data class HumanBenchmarkTapRecord(
    val tapIndex: Int,
    val speedPace: String,
    val targetSlot: String,
    val targetKeyId: String,
    val targetLabel: String,
    val targetRow: Int,
    val targetCol: Int,
    val targetCenterX: Float,
    val targetCenterY: Float,
    val downX: Float,
    val downY: Float,
    val downTimeMs: Long,
    val upX: Float,
    val upY: Float,
    val upTimeMs: Long,
    val durationMs: Long,
    val downResolvedSlot: String,
    val downResolvedKeyId: String,
    val upResolvedSlot: String,
    val upResolvedKeyId: String,
    val centroidResolvedSlot: String,
    val centroidResolvedKeyId: String,
    val currentProductionResolvedSlot: String,
    val currentProductionResolvedKeyId: String,
    val dxFromTargetCenter: Float,
    val dyFromTargetCenter: Float,
    val downUpDriftX: Float,
    val downUpDriftY: Float,
    val driftDp: Float,
    val nearestNeighborSlot: String,
    val neighborMargin: Float,
    val isCorrectProduction: Boolean,
    val isNeighborError: Boolean = false,
    val targetInTop1: Boolean = false,
    val targetInTop2: Boolean = false,
    val targetInTop3: Boolean = false,
    val targetInTop4: Boolean = false,
    val top1CandidateKeyId: String = "",
    val top2CandidateKeyId: String = "",
    val top3CandidateKeyId: String = "",
    val top4CandidateKeyId: String = "",
    val spatialRecovered: Boolean = false,
    val spatialHarmed: Boolean = false,
    val screenX: Float = 0f,
    val screenY: Float = 0f,
    val rawLocalX: Float = 0f,
    val rawLocalY: Float = 0f,
    val canvasLocalX: Float = 0f,
    val canvasLocalY: Float = 0f,
    val visualKeyCenterX: Float = 0f,
    val visualKeyCenterY: Float = 0f,
    val touchKeyCenterX: Float = 0f,
    val touchKeyCenterY: Float = 0f,
    // F2.18A.2 Raw Event Data Fields
    val candidateId: String = "",
    val isNoHit: Boolean = false,
    val insideVisualBounds: Boolean = false,
    val insideTouchBounds: Boolean = false,
    val contactMajorPx: Float = 0f,
    val contactMinorPx: Float = 0f,
    val pressure: Float = 0f
)

@Serializable
data class HumanBenchmarkDataset(
    val sessionId: String,
    val timestamp: String,
    val deviceModel: String,
    val totalTaps: Int,
    val candidateId: String = "",
    val benchmarkMode: String = "",
    val slowTapCount: Int = 0,
    val normalTapCount: Int = 0,
    val fastTapCount: Int = 0,
    val primaryTop1Accuracy: Float = 0f,
    val top2IntentRecall: Float = 0f,
    val top3IntentRecall: Float = 0f,
    val top4IntentRecall: Float = 0f,
    val neighborErrorRate: Float = 0f,
    val slowTop1Accuracy: Float = 0f,
    val normalTop1Accuracy: Float = 0f,
    val fastTop1Accuracy: Float = 0f,
    val adjacentKeyErrorMatrix: Map<String, Int> = emptyMap(),
    val records: List<HumanBenchmarkTapRecord>
)

class HumanTargetTapBenchmarkManager(
    private val context: Context,
    private val touchTargetEngine: TouchTargetEngine
) {
    private var currentMode = BenchmarkMode.STANDARD_300
    private var targetSequence: List<String> = generateTargetSequence(BenchmarkMode.STANDARD_300)
    private val records = mutableListOf<HumanBenchmarkTapRecord>()
    private var currentIndex = 0

    private val _isBenchmarkActive = MutableStateFlow(false)
    val isBenchmarkActive: StateFlow<Boolean> = _isBenchmarkActive.asStateFlow()

    private val _currentTargetKeyId = MutableStateFlow<KeyId?>(null)
    val currentTargetKeyId: StateFlow<KeyId?> = _currentTargetKeyId.asStateFlow()

    private val _progressText = MutableStateFlow("")
    val progressText: StateFlow<String> = _progressText.asStateFlow()

    private val _targetLabel = MutableStateFlow("")
    val targetLabel: StateFlow<String> = _targetLabel.asStateFlow()

    fun startBenchmark(mode: BenchmarkMode = BenchmarkMode.STANDARD_300) {
        currentMode = mode
        targetSequence = generateTargetSequence(mode)
        records.clear()
        currentIndex = 0
        _isBenchmarkActive.value = true
        updateTarget()
    }

    fun startCalibration() {
        startBenchmark(BenchmarkMode.CENTER_CALIBRATION_240)
    }

    fun startBlindBottomRow() {
        startBenchmark(BenchmarkMode.BLIND_BOTTOM_ROW_200)
    }

    fun startExteriorEdge() {
        startBenchmark(BenchmarkMode.EXTERIOR_EDGE_120)
    }

    fun stopBenchmark(): File? {
        _isBenchmarkActive.value = false
        _currentTargetKeyId.value = null
        _targetLabel.value = ""
        _progressText.value = ""
        return if (records.isNotEmpty()) exportDataset() else null
    }

    private fun updateTarget() {
        if (currentIndex < targetSequence.size) {
            val keyStr = targetSequence[currentIndex]
            val keyIdStr = when (keyStr) {
                "globe" -> "key_globe"
                "comma" -> "key_comma"
                "period" -> "key_period"
                "space" -> "key_space"
                "enter" -> "key_enter"
                else -> if (keyStr.startsWith("key_")) keyStr else "key_$keyStr"
            }
            _currentTargetKeyId.value = KeyId(keyIdStr)
            _targetLabel.value = when (keyStr) {
                "space" -> "SPACE"
                "enter" -> "ENTER"
                "backspace" -> "BACKSPACE"
                "globe" -> "LANGUAGE"
                "comma" -> "COMMA (,)"
                "period" -> "PERIOD (.)"
                else -> keyStr.removePrefix("key_").uppercase()
            }

            val pace = when (currentMode) {
                BenchmarkMode.CENTER_CALIBRATION_240 -> {
                    val keyIdx = currentIndex / 20
                    val tapInKey = (currentIndex % 20) + 1
                    "CALIBRATION [${_targetLabel.value}] — Tap $tapInKey/20"
                }
                BenchmarkMode.BLIND_BOTTOM_ROW_200 -> {
                    val tapCount = currentIndex + 1
                    "BOTTOM-ROW STUDY [${_targetLabel.value}] — $tapCount/200"
                }
                BenchmarkMode.EXTERIOR_EDGE_120 -> {
                    val tapCount = currentIndex + 1
                    "EDGE STUDY [${_targetLabel.value}] — $tapCount/120"
                }
                else -> {
                    when {
                        currentIndex < 100 -> "Slow (Deliberate) [${currentIndex + 1}/100]"
                        currentIndex < 200 -> "Normal (Flow) [${currentIndex - 99}/100]"
                        else -> "Fast (Rapid) [${currentIndex - 199}/100]"
                    }
                }
            }
            _progressText.value = "$pace — Total ${currentIndex + 1}/${targetSequence.size}"
        } else {
            // Completed
            stopBenchmark()
        }
    }

    fun recordTap(
        downX: Float,
        downY: Float,
        downTimeMs: Long,
        upX: Float,
        upY: Float,
        upTimeMs: Long,
        density: Float,
        surfaceWidth: Float,
        surfaceHeight: Float,
        layout: CompiledLayout,
        currentProductionKey: CompiledKey?,
        latestObservation: com.aeris.core.model.touch.TouchObservation? = null,
        screenX: Float = 0f,
        screenY: Float = 0f,
        pressure: Float = 0f,
        touchMajorPx: Float = 0f,
        touchMinorPx: Float = 0f
    ) {
        if (!_isBenchmarkActive.value || currentIndex >= targetSequence.size) return

        val targetKeyId = _currentTargetKeyId.value ?: return
        val targetKey = layout.allKeys.firstOrNull { it.id == targetKeyId } ?: return

        val scaleX = surfaceWidth / layout.bounds.width.coerceAtLeast(1f)
        val scaleY = surfaceHeight / layout.bounds.height.coerceAtLeast(1f)

        val targetCenterX = targetKey.visualBounds.centerX * scaleX
        val targetCenterY = targetKey.visualBounds.centerY * scaleY
        val touchCenterX = targetKey.touchBounds.centerX * scaleX
        val touchCenterY = targetKey.touchBounds.centerY * scaleY

        val durationMs = (upTimeMs - downTimeMs).coerceAtLeast(0)
        val driftX = upX - downX
        val driftY = upY - downY
        val driftDp = hypot(driftX / density, driftY / density)

        // 1. Resolve DOWN_ONLY
        val downHit = touchTargetEngine.hitTest(downX, downY, surfaceWidth, surfaceHeight, layout)

        // 2. Resolve UP_ONLY
        val upHit = touchTargetEngine.hitTest(upX, upY, surfaceWidth, surfaceHeight, layout)

        // 3. Resolve SIMPLE_DOWN_UP_CENTROID
        val centroidX = (downX + upX) / 2f
        val centroidY = (downY + upY) / 2f
        val centroidHit = touchTargetEngine.hitTest(centroidX, centroidY, surfaceWidth, surfaceHeight, layout)

        // Target row and col
        var targetRow = 0
        var targetCol = 0
        for ((rIdx, row) in layout.rows.withIndex()) {
            val cIdx = row.keys.indexOfFirst { it.id == targetKey.id }
            if (cIdx >= 0) {
                targetRow = rIdx
                targetCol = cIdx
                break
            }
        }

        val effectiveProductionKey = currentProductionKey ?: downHit?.key
        var prodRow = -1
        var prodCol = -1
        if (effectiveProductionKey != null) {
            for ((rIdx, row) in layout.rows.withIndex()) {
                val cIdx = row.keys.indexOfFirst { it.id == effectiveProductionKey.id }
                if (cIdx >= 0) {
                    prodRow = rIdx
                    prodCol = cIdx
                    break
                }
            }
        }

        val pace = if (currentMode == BenchmarkMode.CENTER_CALIBRATION_240) {
            "CALIBRATION"
        } else {
            when {
                currentIndex < 100 -> "SLOW"
                currentIndex < 200 -> "NORMAL"
                else -> "FAST"
            }
        }

        // Top-4 candidate resolution
        val candidates = latestObservation?.evidence?.candidateKeys ?: emptyList()
        val c0 = candidates.getOrNull(0)?.key?.id?.value ?: (downHit?.key?.id?.value ?: "")
        val c1 = candidates.getOrNull(1)?.key?.id?.value ?: ""
        val c2 = candidates.getOrNull(2)?.key?.id?.value ?: ""
        val c3 = candidates.getOrNull(3)?.key?.id?.value ?: ""

        val inTop1 = c0 == targetKey.id.value
        val inTop2 = inTop1 || (c1 == targetKey.id.value)
        val inTop3 = inTop2 || (c2 == targetKey.id.value)
        val inTop4 = inTop3 || (c3 == targetKey.id.value)

        val isCorrect = effectiveProductionKey?.id == targetKey.id
        val isNeighbor = !isCorrect && (inTop4 || (downHit?.nearestNeighborMargin ?: 99f) < 25f)
        val spatialRecovered = !isCorrect && inTop4
        val spatialHarmed = false

        ContinuousTelemetryManager.recordPrimaryVsIntent(
            isPrimaryHitCorrect = isCorrect,
            isPrimaryNeighborWrong = isNeighbor,
            inTop2 = inTop2,
            inTop3 = inTop3,
            inTop4 = inTop4,
            spatialRecovered = spatialRecovered,
            spatialHarmed = spatialHarmed
        )

        val dx = downX - targetCenterX
        val dy = downY - targetCenterY

        // Internal Screen-to-Canvas debug probe (NO typed text)
        android.util.Log.i(
            "AerisTouchProbe",
            "PROBE: target=${targetKey.id.value} screen=(${screenX.toInt()},${screenY.toInt()}) " +
            "rawLocal=(${downX.toInt()},${downY.toInt()}) canvasLocal=(${downX.toInt()},${downY.toInt()}) " +
            "row=$targetRow col=$targetCol visCenter=(${targetCenterX.toInt()},${targetCenterY.toInt()}) " +
            "touchCenter=(${touchCenterX.toInt()},${touchCenterY.toInt()}) dx=${dx.toInt()} dy=${dy.toInt()} " +
            "resolved=${downHit?.key?.id?.value ?: "NONE"}"
        )

        val isInsideVisual = targetKey.visualBounds.contains(downX / scaleX, downY / scaleY)
        val isInsideTouch = targetKey.touchBounds.contains(downX / scaleX, downY / scaleY)
        val candidateId = when (com.aeris.core.model.config.RuntimeKeyboardConfigStore.config.value.geometryProfile) {
            com.aeris.core.model.layout.GeometryProfile.G1_BALANCED_DENSE -> "PROFILE_X"
            com.aeris.core.model.layout.GeometryProfile.G2_ERGO_DENSE -> "PROFILE_Y"
            else -> "PROFILE_BASE"
        }
        val isNoHit = downHit == null

        val record = HumanBenchmarkTapRecord(
            tapIndex = currentIndex + 1,
            speedPace = if (currentMode == BenchmarkMode.CENTER_CALIBRATION_240) "CALIBRATION" else if (currentMode == BenchmarkMode.BLIND_BOTTOM_ROW_200) "BOTTOM_ROW" else if (currentMode == BenchmarkMode.EXTERIOR_EDGE_120) "EXTERIOR_EDGE" else if (currentIndex < 100) "SLOW" else if (currentIndex < 200) "NORMAL" else "FAST",
            targetSlot = "ROW_${targetRow + 1}_COL_${targetCol + 1}",
            targetKeyId = targetKey.id.value,
            targetLabel = _targetLabel.value,
            targetRow = targetRow,
            targetCol = targetCol,
            targetCenterX = targetCenterX,
            targetCenterY = targetCenterY,
            downX = downX,
            downY = downY,
            downTimeMs = downTimeMs,
            upX = upX,
            upY = upY,
            upTimeMs = upTimeMs,
            durationMs = durationMs,
            downResolvedSlot = if (downHit != null) "ROW_${downHit.rowIndex + 1}_COL_${downHit.colIndex + 1}" else "NO_HIT",
            downResolvedKeyId = downHit?.key?.id?.value ?: "NO_HIT",
            upResolvedSlot = if (upHit != null) "ROW_${upHit.rowIndex + 1}_COL_${upHit.colIndex + 1}" else "NO_HIT",
            upResolvedKeyId = upHit?.key?.id?.value ?: "NO_HIT",
            centroidResolvedSlot = if (centroidHit != null) "ROW_${centroidHit.rowIndex + 1}_COL_${centroidHit.colIndex + 1}" else "NO_HIT",
            centroidResolvedKeyId = centroidHit?.key?.id?.value ?: "NO_HIT",
            currentProductionResolvedSlot = if (prodRow >= 0) "ROW_${prodRow + 1}_COL_${prodCol + 1}" else "NO_HIT",
            currentProductionResolvedKeyId = effectiveProductionKey?.id?.value ?: "NO_HIT",
            dxFromTargetCenter = dx,
            dyFromTargetCenter = dy,
            downUpDriftX = driftX,
            downUpDriftY = driftY,
            driftDp = driftDp,
            nearestNeighborSlot = "ROW_${downHit?.rowIndex ?: 0}_COL_${downHit?.colIndex ?: 0}",
            neighborMargin = downHit?.nearestNeighborMargin ?: 0f,
            isCorrectProduction = isCorrect,
            isNeighborError = isNeighbor,
            targetInTop1 = inTop1,
            targetInTop2 = inTop2,
            targetInTop3 = inTop3,
            targetInTop4 = inTop4,
            top1CandidateKeyId = c0,
            top2CandidateKeyId = c1,
            top3CandidateKeyId = c2,
            top4CandidateKeyId = c3,
            spatialRecovered = spatialRecovered,
            spatialHarmed = spatialHarmed,
            screenX = screenX,
            screenY = screenY,
            rawLocalX = downX,
            rawLocalY = downY,
            canvasLocalX = downX,
            canvasLocalY = downY,
            visualKeyCenterX = targetCenterX,
            visualKeyCenterY = targetCenterY,
            touchKeyCenterX = touchCenterX,
            touchKeyCenterY = touchCenterY,
            candidateId = candidateId,
            isNoHit = isNoHit,
            insideVisualBounds = isInsideVisual,
            insideTouchBounds = isInsideTouch,
            contactMajorPx = touchMajorPx,
            contactMinorPx = touchMinorPx,
            pressure = pressure
        )

        records.add(record)
        currentIndex++

        if (records.size % 20 == 0 || currentIndex >= targetSequence.size) {
            try {
                exportDataset()
            } catch (_: Exception) {}
        }

        if (currentIndex >= targetSequence.size) {
            stopBenchmark()
        } else {
            updateTarget()
        }
    }

    private fun exportDataset(): File {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val total = records.size
        val slowRecords = records.filter { it.speedPace == "SLOW" }
        val normalRecords = records.filter { it.speedPace == "NORMAL" }
        val fastRecords = records.filter { it.speedPace == "FAST" }

        val primaryTop1Acc = if (total > 0) records.count { it.isCorrectProduction }.toFloat() / total else 0f
        val top2Recall = if (total > 0) records.count { it.targetInTop2 }.toFloat() / total else 0f
        val top3Recall = if (total > 0) records.count { it.targetInTop3 }.toFloat() / total else 0f
        val top4Recall = if (total > 0) records.count { it.targetInTop4 }.toFloat() / total else 0f
        val neighborErrRate = if (total > 0) records.count { it.isNeighborError }.toFloat() / total else 0f

        val slowAcc = if (slowRecords.isNotEmpty()) slowRecords.count { it.isCorrectProduction }.toFloat() / slowRecords.size else 0f
        val normalAcc = if (normalRecords.isNotEmpty()) normalRecords.count { it.isCorrectProduction }.toFloat() / normalRecords.size else 0f
        val fastAcc = if (fastRecords.isNotEmpty()) fastRecords.count { it.isCorrectProduction }.toFloat() / fastRecords.size else 0f

        val errorMatrix = mutableMapOf<String, Int>()
        for (r in records) {
            if (!r.isCorrectProduction) {
                val pair = "${r.targetLabel}->${r.currentProductionResolvedKeyId.removePrefix("key_")}"
                errorMatrix[pair] = (errorMatrix[pair] ?: 0) + 1
            }
        }

        val candidateId = when (com.aeris.core.model.config.RuntimeKeyboardConfigStore.config.value.geometryProfile) {
            com.aeris.core.model.layout.GeometryProfile.G1_BALANCED_DENSE -> "PROFILE_X"
            com.aeris.core.model.layout.GeometryProfile.G2_ERGO_DENSE -> "PROFILE_Y"
            else -> "PROFILE_BASE"
        }
        val prefix = when (currentMode) {
            BenchmarkMode.CENTER_CALIBRATION_240 -> "CENTER_CALIBRATION"
            BenchmarkMode.BLIND_BOTTOM_ROW_200 -> "BLIND_BOTTOM_ROW"
            BenchmarkMode.EXTERIOR_EDGE_120 -> "EXTERIOR_EDGE"
            else -> "HUMAN_BENCHMARK"
        }
        val fileName = when (currentMode) {
            BenchmarkMode.CENTER_CALIBRATION_240 -> "aeris_center_calibration.json"
            BenchmarkMode.BLIND_BOTTOM_ROW_200 -> "aeris_blind_bottom_row_${candidateId}.json"
            BenchmarkMode.EXTERIOR_EDGE_120 -> "aeris_exterior_edge.json"
            else -> "aeris_human_raw_benchmark.json"
        }

        val dataset = HumanBenchmarkDataset(
            sessionId = "${prefix}_${System.currentTimeMillis()}",
            timestamp = sdf.format(Date()),
            deviceModel = android.os.Build.MODEL,
            totalTaps = total,
            candidateId = candidateId,
            benchmarkMode = currentMode.name,
            slowTapCount = slowRecords.size,
            normalTapCount = normalRecords.size,
            fastTapCount = fastRecords.size,
            primaryTop1Accuracy = primaryTop1Acc,
            top2IntentRecall = top2Recall,
            top3IntentRecall = top3Recall,
            top4IntentRecall = top4Recall,
            neighborErrorRate = neighborErrRate,
            slowTop1Accuracy = slowAcc,
            normalTop1Accuracy = normalAcc,
            fastTop1Accuracy = fastAcc,
            adjacentKeyErrorMatrix = errorMatrix,
            records = records.toList()
        )

        val jsonString = Json { prettyPrint = true }.encodeToString(dataset)

        // Internal files directory
        val internalFile = File(context.filesDir, fileName)
        internalFile.writeText(jsonString)
        android.util.Log.i("AerisAlphaReceiver", "Exported human benchmark to ${internalFile.absolutePath}, total records: $total")

        // Public Download directory
        try {
            val downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (downloadDir.exists()) {
                val publicFile = File(downloadDir, fileName)
                publicFile.writeText(jsonString)
                return publicFile
            }
        } catch (_: Exception) {}

        return internalFile
    }

    companion object {
        fun generateTargetSequence(mode: BenchmarkMode = BenchmarkMode.STANDARD_300): List<String> {
            val list = mutableListOf<String>()

            if (mode == BenchmarkMode.BLIND_BOTTOM_ROW_200) {
                // Requirement 3: Minimum 40 prompted intentional strikes per control (Language, Comma, Space, Period, Enter)
                // Randomize control order in balanced mini-blocks of 5 so all controls appear uniformly
                val controls = listOf("globe", "comma", "space", "period", "enter")
                val rng = java.util.Random(1791)
                repeat(40) {
                    val shuffled = controls.shuffled(rng)
                    list.addAll(shuffled)
                }
                return list // 40 * 5 = 200
            }

            if (mode == BenchmarkMode.EXTERIOR_EDGE_120) {
                // Requirement 8: Minimum 30 trials per exterior key (Q, A, P, L)
                val edgeKeys = listOf("q", "a", "p", "l")
                val rng = java.util.Random(1792)
                repeat(30) {
                    val shuffled = edgeKeys.shuffled(rng)
                    list.addAll(shuffled)
                }
                return list // 30 * 4 = 120
            }

            if (mode == BenchmarkMode.CENTER_CALIBRATION_240) {
                // Task Requirement 6: Genuine human prompted taps on visible key centers
                // Representative keys: Q, T, P (Row 1), A, G, L (Row 2), Z, V, M (Row 3), SPACE, ENTER, BACKSPACE.
                // 20 taps per target = 240 taps total
                val targets = listOf("q", "t", "p", "a", "g", "l", "z", "v", "m", "space", "enter", "backspace")
                for (target in targets) {
                    repeat(20) {
                        list.add(target)
                    }
                }
                return list
            }

            val alpha = listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p",
                "a", "s", "d", "f", "g", "h", "j", "k", "l",
                "z", "x", "c", "v", "b", "n", "m")

            // 1. Slow Phase (100 taps: deliberate key targets and alphabet sweeps)
            repeat(3) {
                list.addAll(alpha) // 26 * 3 = 78
            }
            val slowPairs = listOf(
                "a", "s", "d", "f", "g", "h", "j", "k", "l", "p",
                "o", "i", "u", "y", "t", "r", "e", "w", "q", "z", "x", "c"
            )
            list.addAll(slowPairs) // 22 -> 100 taps

            // 2. Normal Phase (100 taps: conversational neighbor boundary pairs & hubs)
            val normalPairs = listOf(
                "q" to "w", "w" to "e", "e" to "r", "r" to "t", "t" to "y",
                "y" to "u", "u" to "i", "i" to "o", "o" to "p",
                "a" to "s", "s" to "d", "d" to "f", "f" to "g", "g" to "h",
                "h" to "j", "j" to "k", "k" to "l",
                "z" to "x", "x" to "c", "c" to "v", "v" to "b", "b" to "n", "n" to "m",
                "t" to "g", "g" to "b", "y" to "h", "h" to "n", "u" to "j", "j" to "m",
                "e" to "d", "d" to "c", "r" to "f", "f" to "v", "w" to "s", "s" to "x"
            )
            for ((k1, k2) in normalPairs) {
                list.add(k1)
                list.add(k2)
            }
            for ((k1, k2) in normalPairs.take(16)) {
                list.add(k2)
                list.add(k1)
            } // 34*2 + 16*2 = 68 + 32 = 100 taps

            // 3. Fast Phase (100 taps: high-cadence alternating hub transitions)
            val fastHubs = listOf(
                "t", "y", "g", "h", "b", "n", "e", "r", "d", "f", "c", "v",
                "i", "o", "j", "k", "m", "a", "s", "l", "p", "u", "w", "x", "z", "q"
            )
            repeat(3) {
                list.addAll(fastHubs) // 78
            }
            val fastWords = listOf("t", "h", "e", "a", "n", "d", "y", "o", "u", "f", "o", "r", "w", "i", "t", "h", "b", "u", "t", "a", "l", "l")
            list.addAll(fastWords) // 22 -> 100 taps

            return list.take(300)
        }
    }
}

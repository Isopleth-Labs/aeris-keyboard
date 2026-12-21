package com.aeris.ime.observation

import android.content.Context
import android.os.Build
import android.util.Log
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.session.EditorContext
import com.aeris.core.model.session.EditorLayoutMode
import com.aeris.core.model.session.ImeAction
import com.aeris.core.model.session.InputVariation
import com.aeris.engine.touch.HitTestResult
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

/**
 * F2.9 Glass-Touch Monotonic Timestamp Breakdown.
 * All values are monotonic nanoseconds (System.nanoTime()).
 * Zero text, strings, or keystrokes are logged.
 */
data class TouchTimelineEvent(
    val actionDownNs: Long,
    val primaryKeyResolvedNs: Long,
    val pressedStateSetNs: Long,
    val hapticRequestNs: Long,
    val actionUpNs: Long,
    val gestureTapAcceptedNs: Long,
    val handleKeyActionNs: Long,
    val commitKeyNs: Long,
    val inputConnectionMutationNs: Long,
    val pressedStateClearNs: Long,
    val nextFrameCallbackNs: Long,
    val motionEventDownTimeNs: Long = 0L,
    val callbackEntryNs: Long = 0L,
    val motionEventUpTimeNs: Long = 0L,
    val upCallbackEntryNs: Long = 0L,
    val deliveryMode: String = "DIRECT_MOTION_EVENT"
)

/**
 * Zero-allocation fixed circular primitive ring buffer for high-frequency telemetry.
 * Completely eliminates heap garbage (no Node allocations, no boxed Longs) on the touch hot path.
 */
class PrimitiveLongRingBuffer(val capacity: Int = 2000) {
    private val buffer = LongArray(capacity)
    private var head = 0
    private var count = 0

    @Synchronized
    fun offer(value: Long) {
        buffer[head] = value
        head = (head + 1) % capacity
        if (count < capacity) count++
    }

    @Synchronized
    fun clear() {
        head = 0
        count = 0
    }

    val size: Int @Synchronized get() = count
    val isEmpty: Boolean @Synchronized get() = count == 0

    @Synchronized
    fun calculatePercentileMs(percentile: Double, isNano: Boolean = true): Double {
        if (count == 0) return 0.0
        val copy = LongArray(count)
        val start = if (count < capacity) 0 else head
        for (i in 0 until count) {
            copy[i] = buffer[(start + i) % capacity]
        }
        copy.sort()
        val index = ((count - 1) * percentile).toInt().coerceIn(0, count - 1)
        val value = copy[index]
        return if (isNano) value / 1_000_000.0 else value.toDouble()
    }

    @Synchronized
    fun calculateAverageMs(isNano: Boolean = true): Double {
        if (count == 0) return 0.0
        var sum = 0.0
        val start = if (count < capacity) 0 else head
        for (i in 0 until count) {
            val v = buffer[(start + i) % capacity]
            sum += if (isNano) v / 1_000_000.0 else v.toDouble()
        }
        return sum / count
    }

    @Synchronized
    fun calculateStdDevMs(): Double {
        if (count < 2) return 0.0
        val avg = calculateAverageMs(isNano = true)
        var varSum = 0.0
        val start = if (count < capacity) 0 else head
        for (i in 0 until count) {
            val vMs = buffer[(start + i) % capacity] / 1_000_000.0
            val diff = vMs - avg
            varSum += diff * diff
        }
        return kotlin.math.sqrt(varSum / count)
    }

    @Synchronized
    fun toList(): List<Long> {
        if (count == 0) return emptyList()
        val out = ArrayList<Long>(count)
        val start = if (count < capacity) 0 else head
        for (i in 0 until count) {
            out.add(buffer[(start + i) % capacity])
        }
        return out
    }
}

/**
 * FAST TRACK F2 — CONTINUOUS LOCAL TELEMETRY V2 & SAFE TOUCH TELEMETRY
 *
 * Privacy Contract (STRICT & NON-NEGOTIABLE):
 * - NO typed text, NO token strings, NO URLs, NO emails, NO clipboard data, NO password content.
 * - NO key sequence replay, NO chronological keystroke logging.
 * - Stores ONLY aggregate diagnostic counters, physical anonymous slot IDs (e.g. "ROW_2_COL_4"),
 *   and spatial offset/margin histograms.
 * - 100% on-device local storage. Zero network permissions, zero third-party telemetry.
 * - Survives IME session changes, app/IME process recreation, phone reboot, and PC/ADB disconnection.
 */
object ContinuousTelemetryManager {

    private const val TAG = "AerisContinuousTelemetry"
    const val TELEMETRY_FILE_NAME = "aeris_continuous_telemetry.json"
    private const val MAX_RECENT_SESSIONS = 10
    private const val MAX_LATENCY_SAMPLES = 2000

    private val isInitialized = AtomicBoolean(false)
    private val isSessionActive = AtomicBoolean(false)

    // Current Session ID and Timestamps
    // Identity only. A queued callback may outlive the editor that scheduled it.
    @Volatile internal var sessionToken = Any()
        private set
    @Volatile private var currentSessionId: String = ""
    @Volatile private var currentSessionStartTimeMs: Long = 0L
    @Volatile private var currentSessionEndTimeMs: Long = 0L

    // Current Session Counters
    private val sessionTouchCount = AtomicLong(0L)
    private val sessionRow1Touches = AtomicLong(0L)
    private val sessionRow2Touches = AtomicLong(0L)
    private val sessionRow3Touches = AtomicLong(0L)
    private val sessionBottomRowTouches = AtomicLong(0L)
    private val sessionEdgeTouches = AtomicLong(0L)
    private val sessionCenterTouches = AtomicLong(0L)

    private val sessionBackspaceWithin500ms = AtomicLong(0L)
    private val sessionBackspaceWithin1000ms = AtomicLong(0L)
    private val sessionRapidRetypeAfterDelete = AtomicLong(0L)

    private val sessionTotalKeyEvents = AtomicLong(0L)
    private val sessionCompletedTokens = AtomicLong(0L)
    private val sessionRawPreservedBoundaries = AtomicLong(0L)
    private val sessionNativeSuggestionTaps = AtomicLong(0L)
    private val sessionLatinSuggestionTaps = AtomicLong(0L)
    private val sessionRank1Taps = AtomicLong(0L)
    private val sessionRank2Taps = AtomicLong(0L)
    private val sessionRank3Taps = AtomicLong(0L)
    private val sessionCompositionCancels = AtomicLong(0L)
    private val sessionLanguageSwitches = AtomicLong(0L)

    // Histograms for Current Session (Bucket label -> Count)
    private val sessionOffsetXHistogram = ConcurrentHashMap<String, AtomicLong>()
    private val sessionOffsetYHistogram = ConcurrentHashMap<String, AtomicLong>()
    private val sessionNearestMarginHistogram = ConcurrentHashMap<String, AtomicLong>()
    private val sessionAnonymousSlotCounts = ConcurrentHashMap<String, AtomicLong>()
    private val sessionEditorContextCounts = ConcurrentHashMap<String, AtomicLong>()

    // Latency Queues for Current Session (Zero-allocation primitive ring buffers)
    private val sessionTouchResolutionLatenciesNs = PrimitiveLongRingBuffer()
    private val sessionDownToLogicalKeyNs = PrimitiveLongRingBuffer()
    private val sessionDownToVisualStateNs = PrimitiveLongRingBuffer()
    private val sessionDownToHapticNs = PrimitiveLongRingBuffer()
    private val sessionCandidateUpdateLatenciesMs = PrimitiveLongRingBuffer()

    // F2.8 Tactile Engine & Frame Presentation Queues
    private val sessionInputToFrameCallbackNs = PrimitiveLongRingBuffer()
    private val sessionHapticCallbackSkewNs = PrimitiveLongRingBuffer()

    // F2.9 Glass-Touch Response Latency Queues
    private val sessionTouchDurationNs = PrimitiveLongRingBuffer()
    private val sessionDownToTextMutationNs = PrimitiveLongRingBuffer()
    private val sessionUpToTextMutationNs = PrimitiveLongRingBuffer()
    private val sessionHapticToTextMutationNs = PrimitiveLongRingBuffer()
    private val sessionUpToVisualReleaseNs = PrimitiveLongRingBuffer()
    private val sessionPrevUpToNextDownNs = PrimitiveLongRingBuffer()
    private val sessionPressStateOverlapCount = AtomicLong(0L)
    private val sessionTotalTapsCount = AtomicLong(0L)

    // F2.8 Spatial Touch Recovery Metrics
    val touchTop4Generated = AtomicLong(0L)
    val touchTop4Consumed = AtomicLong(0L)
    val touchChangedCandidateSet = AtomicLong(0L)
    val touchChangedTop1 = AtomicLong(0L)
    val touchRecoveredGold = AtomicLong(0L)
    val touchHarmedGold = AtomicLong(0L)

    // F2.11 Raw Touch Responsiveness & CPU Queues
    val sessionDownHandlerCpuNs = PrimitiveLongRingBuffer()
    val sessionUpHandlerCpuNs = PrimitiveLongRingBuffer()
    val sessionUpToTapAcceptNs = PrimitiveLongRingBuffer()
    val sessionUpToCommitNs = PrimitiveLongRingBuffer()
    val sessionUpToInputConnectionNs = PrimitiveLongRingBuffer()

    // F2.12B End-to-End Touch Delivery Queues (Hardware eventTime authority)
    val sessionEventToCallbackNs = PrimitiveLongRingBuffer()
    val sessionEventToControllerNs = PrimitiveLongRingBuffer()
    val sessionEventToHapticNs = PrimitiveLongRingBuffer()
    val sessionEventToVisualNs = PrimitiveLongRingBuffer()
    val sessionInputFrameWaitNs = PrimitiveLongRingBuffer()
    val sessionEventDownToTextNs = PrimitiveLongRingBuffer()
    val sessionEventUpToTextNs = PrimitiveLongRingBuffer()
    val sessionSoftwareUpToTextNs = PrimitiveLongRingBuffer()

    // F2.15R4 Authoritative Down/Up to IC and Editor Mutation Queues
    val sessionEventDownToInputConnectionNs = PrimitiveLongRingBuffer()
    val sessionEventDownToEditorMutationNs = PrimitiveLongRingBuffer()
    val sessionEventUpToInputConnectionNs = PrimitiveLongRingBuffer()
    val sessionEventUpToEditorMutationNs = PrimitiveLongRingBuffer()

    // F2.13 Visual / Haptic Phase Metrics
    val sessionEventToHapticRequestNs = PrimitiveLongRingBuffer()
    val sessionEventToFirstRenderCallbackNs = PrimitiveLongRingBuffer()
    val sessionHapticToRenderCallbackSkewNs = PrimitiveLongRingBuffer()
    val sessionContactToDrawRequestNs = PrimitiveLongRingBuffer()
    val sessionContactToCandidateMutationNs = PrimitiveLongRingBuffer()
    val countHapticEarly = AtomicLong(0L)
    val countAligned = AtomicLong(0L)
    val countVisualEarly = AtomicLong(0L)

    // F2.11 Primary Hit vs Intent Counters
    val primaryHitCorrect = AtomicLong(0L)
    val primaryNeighborWrong = AtomicLong(0L)
    val intendedKeyInTop2 = AtomicLong(0L)
    val intendedKeyInTop3 = AtomicLong(0L)
    val intendedKeyInTop4 = AtomicLong(0L)
    val spatialRecoveredFinal = AtomicLong(0L)
    val spatialHarmedFinal = AtomicLong(0L)

    // Ephemeral State for Friction Proxies
    @Volatile private var lastCharInputTimestampMs: Long = 0L
    @Volatile private var lastBackspaceTimestampMs: Long = 0L
    @Volatile private var lastBoundaryCommitTimeMs: Long = 0L
    @Volatile private var unpersistedEventsCounter = 0

    // Rolling Aggregate Store
    private val aggregateLock = Any()
    private var rollingTotalSessions = 0L
    private var rollingTotalDurationMs = 0L
    private var rollingTotalTouches = 0L
    private var rollingRow1Touches = 0L
    private var rollingRow2Touches = 0L
    private var rollingRow3Touches = 0L
    private var rollingBottomRowTouches = 0L
    private var rollingEdgeTouches = 0L
    private var rollingCenterTouches = 0L
    private var rollingBackspaceWithin500ms = 0L
    private var rollingBackspaceWithin1000ms = 0L
    private var rollingRapidRetypeAfterDelete = 0L
    private var rollingTotalTokens = 0L
    private var rollingRawPreserved = 0L
    private var rollingNativeSuggestionTaps = 0L
    private var rollingLatinSuggestionTaps = 0L
    private var rollingCompositionCancels = 0L
    private var rollingLanguageSwitches = 0L

    private val rollingOffsetXHistogram = ConcurrentHashMap<String, Long>()
    private val rollingOffsetYHistogram = ConcurrentHashMap<String, Long>()
    private val rollingNearestMarginHistogram = ConcurrentHashMap<String, Long>()
    private val rollingAnonymousSlotCounts = ConcurrentHashMap<String, Long>()
    private val rollingEditorContextCounts = ConcurrentHashMap<String, Long>()

    // FIFO of Last N Completed Sessions
    private val recentSessionSummaries = mutableListOf<JSONObject>()

    fun initialize(context: Context) {
        if (isInitialized.compareAndSet(false, true)) {
            loadPersistentState(context)
            Log.i(TAG, "Continuous telemetry initialized. Rolling sessions: $rollingTotalSessions, touches: $rollingTotalTouches")
        }
    }

    private fun isDiagnosticsEnabled(): Boolean {
        return RuntimeKeyboardConfigStore.config.value.internalAlphaDiagnostics
    }

    fun onEditorSessionStarted(context: Context, editorContext: EditorContext) {
        if (!isDiagnosticsEnabled()) return
        initialize(context)

        if (isSessionActive.get()) {
            endCurrentSessionInternal(context)
        }

        resetSessionCounters()
        currentSessionId = UUID.randomUUID().toString().take(8)
        currentSessionStartTimeMs = System.currentTimeMillis()
        currentSessionEndTimeMs = 0L
        isSessionActive.set(true)

        val category = when {
            editorContext.variation == InputVariation.EMAIL || editorContext.layoutMode == EditorLayoutMode.EMAIL -> "EMAIL"
            editorContext.variation == InputVariation.URI || editorContext.layoutMode == EditorLayoutMode.URI -> "URL"
            editorContext.imeAction == ImeAction.SEND -> "CHAT"
            editorContext.imeAction == ImeAction.SEARCH -> "SEARCH"
            editorContext.isMultiline -> "NOTES"
            else -> "OTHER"
        }
        sessionEditorContextCounts.getOrPut(category) { AtomicLong(0L) }.incrementAndGet()
    }

    fun onEditorSessionFinished(context: Context) {
        if (!isSessionActive.get()) return
        endCurrentSessionInternal(context)
        flush(context)
    }

    private fun endCurrentSessionInternal(context: Context) {
        if (!isSessionActive.compareAndSet(true, false)) return
        currentSessionEndTimeMs = System.currentTimeMillis()
        val duration = (currentSessionEndTimeMs - currentSessionStartTimeMs).coerceAtLeast(0L)

        // Capture session summary
        val sessionJson = generateCurrentSessionSummaryJson(duration)

        synchronized(aggregateLock) {
            rollingTotalSessions++
            rollingTotalDurationMs += duration
            rollingTotalTouches += sessionTouchCount.get()
            rollingRow1Touches += sessionRow1Touches.get()
            rollingRow2Touches += sessionRow2Touches.get()
            rollingRow3Touches += sessionRow3Touches.get()
            rollingBottomRowTouches += sessionBottomRowTouches.get()
            rollingEdgeTouches += sessionEdgeTouches.get()
            rollingCenterTouches += sessionCenterTouches.get()
            rollingBackspaceWithin500ms += sessionBackspaceWithin500ms.get()
            rollingBackspaceWithin1000ms += sessionBackspaceWithin1000ms.get()
            rollingRapidRetypeAfterDelete += sessionRapidRetypeAfterDelete.get()
            rollingTotalTokens += sessionCompletedTokens.get()
            rollingRawPreserved += sessionRawPreservedBoundaries.get()
            rollingNativeSuggestionTaps += sessionNativeSuggestionTaps.get()
            rollingLatinSuggestionTaps += sessionLatinSuggestionTaps.get()
            rollingCompositionCancels += sessionCompositionCancels.get()
            rollingLanguageSwitches += sessionLanguageSwitches.get()

            mergeMapInto(sessionOffsetXHistogram, rollingOffsetXHistogram)
            mergeMapInto(sessionOffsetYHistogram, rollingOffsetYHistogram)
            mergeMapInto(sessionNearestMarginHistogram, rollingNearestMarginHistogram)
            mergeMapInto(sessionAnonymousSlotCounts, rollingAnonymousSlotCounts)
            mergeMapInto(sessionEditorContextCounts, rollingEditorContextCounts)

            recentSessionSummaries.add(sessionJson)
            while (recentSessionSummaries.size > MAX_RECENT_SESSIONS) {
                recentSessionSummaries.removeAt(0)
            }
        }
    }

    private fun mergeMapInto(source: ConcurrentHashMap<String, AtomicLong>, dest: ConcurrentHashMap<String, Long>) {
        source.forEach { (key, atomicVal) ->
            val v = atomicVal.get()
            if (v > 0) {
                dest.merge(key, v) { old, add -> old + add }
            }
        }
    }

    // --- TOUCH TELEMETRY HOOKS ---

    fun onTouchDownHit(
        hitResult: HitTestResult,
        downToLogicalKeyNs: Long,
        downToVisualNs: Long,
        downToHapticNs: Long,
        context: Context? = null
    ) {
        if (!isDiagnosticsEnabled()) return
        sessionTouchCount.incrementAndGet()

        // Row distribution
        when (hitResult.rowIndex) {
            0 -> sessionRow1Touches.incrementAndGet()
            1 -> sessionRow2Touches.incrementAndGet()
            2 -> sessionRow3Touches.incrementAndGet()
            3 -> sessionBottomRowTouches.incrementAndGet()
        }

        // Edge vs Center
        if (hitResult.isEdgeKey) {
            sessionEdgeTouches.incrementAndGet()
        } else {
            sessionCenterTouches.incrementAndGet()
        }

        // Histograms
        val bucketX = classifyOffsetBucket(hitResult.offsetX)
        sessionOffsetXHistogram.getOrPut(bucketX) { AtomicLong(0L) }.incrementAndGet()

        val bucketY = classifyOffsetBucket(hitResult.offsetY)
        sessionOffsetYHistogram.getOrPut(bucketY) { AtomicLong(0L) }.incrementAndGet()

        val bucketMargin = classifyMarginBucket(hitResult.nearestNeighborMargin)
        sessionNearestMarginHistogram.getOrPut(bucketMargin) { AtomicLong(0L) }.incrementAndGet()

        // Anonymous Physical Slot ID (e.g. "ROW_2_COL_4")
        if (hitResult.slotId.isNotEmpty()) {
            sessionAnonymousSlotCounts.getOrPut(hitResult.slotId) { AtomicLong(0L) }.incrementAndGet()
        }

        // Latencies
        recordLatency(sessionTouchResolutionLatenciesNs, hitResult.resolutionLatencyNs)
        recordLatency(sessionDownToLogicalKeyNs, downToLogicalKeyNs)
        recordLatency(sessionDownToVisualStateNs, downToVisualNs)
        if (downToHapticNs >= 0L) recordLatency(sessionDownToHapticNs, downToHapticNs)

        // Periodic flush check - dispatch to background executor to prevent UI thread disk I/O
        unpersistedEventsCounter++
        if (unpersistedEventsCounter >= 100 && context != null) {
            unpersistedEventsCounter = 0
            java.util.concurrent.ForkJoinPool.commonPool().execute {
                try {
                    flush(context)
                } catch (_: Throwable) {}
            }
        }
    }

    fun recordDownHandlerCpu(cpuNs: Long) {
        if (!isDiagnosticsEnabled()) return
        recordLatency(sessionDownHandlerCpuNs, cpuNs)
    }

    fun recordUpHandlerCpu(cpuNs: Long) {
        if (!isDiagnosticsEnabled()) return
        recordLatency(sessionUpHandlerCpuNs, cpuNs)
    }

    fun recordUpBreakdown(toTapAcceptNs: Long, toCommitNs: Long, toIcNs: Long) {
        if (!isDiagnosticsEnabled()) return
        recordLatency(sessionUpToTapAcceptNs, toTapAcceptNs)
        recordLatency(sessionUpToCommitNs, toCommitNs)
        recordLatency(sessionUpToInputConnectionNs, toIcNs)
    }

    fun recordPrimaryVsIntent(
        isPrimaryHitCorrect: Boolean,
        isPrimaryNeighborWrong: Boolean,
        inTop2: Boolean,
        inTop3: Boolean,
        inTop4: Boolean,
        spatialRecovered: Boolean = false,
        spatialHarmed: Boolean = false
    ) {
        if (!isDiagnosticsEnabled()) return
        if (isPrimaryHitCorrect) primaryHitCorrect.incrementAndGet()
        if (isPrimaryNeighborWrong) primaryNeighborWrong.incrementAndGet()
        if (inTop2) intendedKeyInTop2.incrementAndGet()
        if (inTop3) intendedKeyInTop3.incrementAndGet()
        if (inTop4) intendedKeyInTop4.incrementAndGet()
        if (spatialRecovered) spatialRecoveredFinal.incrementAndGet()
        if (spatialHarmed) spatialHarmedFinal.incrementAndGet()
    }

    fun recordFrameCallback(
        inputToCallbackNs: Long,
        hapticCallbackSkewNs: Long
    ) {
        if (!isDiagnosticsEnabled()) return
        recordLatency(sessionInputToFrameCallbackNs, inputToCallbackNs)
        if (hapticCallbackSkewNs >= 0L) recordLatency(sessionHapticCallbackSkewNs, hapticCallbackSkewNs)
    }

    fun recordTouchTimeline(event: TouchTimelineEvent, prevUpNs: Long = 0L) {
        if (!isDiagnosticsEnabled()) return
        sessionTotalTapsCount.incrementAndGet()

        val hwDownTime = if (event.motionEventDownTimeNs > 0L) event.motionEventDownTimeNs else event.actionDownNs
        val hwUpTime = if (event.motionEventUpTimeNs > 0L) event.motionEventUpTimeNs else event.actionUpNs
        val touchDurationNs = (hwUpTime - hwDownTime).coerceAtLeast(0L)
        recordLatency(sessionTouchDurationNs, touchDurationNs)
        recordLatency(sessionUpToVisualReleaseNs, (event.pressedStateClearNs - event.actionUpNs).coerceAtLeast(0L))
        val mutation = event.inputConnectionMutationNs
        val cbDown = event.callbackEntryNs
        if (mutation >= event.actionUpNs && mutation > 0L) {
            recordLatency(sessionDownToTextMutationNs, mutation - event.actionDownNs)
            recordLatency(sessionUpToTextMutationNs, mutation - event.actionUpNs)
            if (event.hapticRequestNs > 0L) recordLatency(sessionHapticToTextMutationNs, mutation - event.hapticRequestNs)
        }
        if (event.nextFrameCallbackNs > 0L && cbDown > 0L) {
            val waitNs = (event.nextFrameCallbackNs - cbDown).coerceAtLeast(0L)
            recordLatency(sessionInputFrameWaitNs, waitNs)
        }

        if (prevUpNs > 0L) {
            val interTapNs = (event.actionDownNs - prevUpNs).coerceAtLeast(0L)
            recordLatency(sessionPrevUpToNextDownNs, interTapNs)
            val releaseDurNs = RuntimeKeyboardConfigStore.config.value.releaseDurationMs * 1_000_000L
            if (releaseDurNs > 0L && interTapNs < releaseDurNs) {
                sessionPressStateOverlapCount.incrementAndGet()
            }
        }
    }

    fun recordDownDelivery(
        eventToCallbackNs: Long,
        eventToControllerNs: Long,
        eventToHapticNs: Long,
        eventToVisualNs: Long
    ) {
        if (!isDiagnosticsEnabled()) return
        recordLatency(sessionEventToCallbackNs, eventToCallbackNs.coerceAtLeast(0L))
        recordLatency(sessionEventToControllerNs, eventToControllerNs.coerceAtLeast(0L))
        if (eventToHapticNs >= 0L) recordLatency(sessionEventToHapticNs, eventToHapticNs)
        recordLatency(sessionEventToVisualNs, eventToVisualNs.coerceAtLeast(0L))
    }

    fun recordUpDelivery(softwareUpToTextNs: Long) {
        if (!isDiagnosticsEnabled()) return
        recordLatency(sessionSoftwareUpToTextNs, softwareUpToTextNs.coerceAtLeast(0L))
    }

    fun recordAuthoritativeMutationDelivery(
        eventDownToIcNs: Long,
        eventDownToMutationNs: Long,
        eventUpToIcNs: Long,
        eventUpToMutationNs: Long
    ) {
        if (!isDiagnosticsEnabled()) return
        recordLatency(sessionEventDownToInputConnectionNs, eventDownToIcNs.coerceAtLeast(0L))
        recordLatency(sessionEventDownToEditorMutationNs, eventDownToMutationNs.coerceAtLeast(0L))
        recordLatency(sessionEventUpToInputConnectionNs, eventUpToIcNs.coerceAtLeast(0L))
        recordLatency(sessionEventUpToEditorMutationNs, eventUpToMutationNs.coerceAtLeast(0L))
        recordLatency(sessionEventDownToTextNs, eventDownToMutationNs.coerceAtLeast(0L))
        recordLatency(sessionEventUpToTextNs, eventUpToMutationNs.coerceAtLeast(0L))
    }

    fun recordFrameWait(waitNs: Long) {
        if (!isDiagnosticsEnabled()) return
        recordLatency(sessionInputFrameWaitNs, waitNs.coerceAtLeast(0L))
    }

    fun recordVisualHapticPhase(
        eventToHapticNs: Long,
        eventToRenderNs: Long,
        skewNs: Long
    ) {
        if (!isDiagnosticsEnabled()) return
        recordLatency(sessionEventToHapticRequestNs, eventToHapticNs.coerceAtLeast(0L))
        recordLatency(sessionEventToFirstRenderCallbackNs, eventToRenderNs.coerceAtLeast(0L))
        recordLatency(sessionHapticToRenderCallbackSkewNs, skewNs.coerceAtLeast(0L))

        val diffNs = eventToRenderNs - eventToHapticNs
        when {
            diffNs > 4_000_000L -> countHapticEarly.incrementAndGet()
            diffNs < -4_000_000L -> countVisualEarly.incrementAndGet()
            else -> countAligned.incrementAndGet()
        }
    }

    fun recordContactToDrawRequest(ns: Long) {
        if (!isDiagnosticsEnabled()) return
        recordLatency(sessionContactToDrawRequestNs, ns.coerceAtLeast(0L))
    }

    fun recordContactToCandidateMutation(ns: Long) {
        if (!isDiagnosticsEnabled()) return
        recordLatency(sessionContactToCandidateMutationNs, ns.coerceAtLeast(0L))
    }

    fun calculateStdDevMs(queue: PrimitiveLongRingBuffer): Double {
        return queue.calculateStdDevMs()
    }

    fun recordSpatialTouchTelemetry(
        generated: Boolean,
        consumed: Boolean,
        changedCandidates: Boolean = false,
        changedTop1: Boolean = false,
        recoveredGold: Boolean = false,
        harmedGold: Boolean = false
    ) {
        if (generated) touchTop4Generated.incrementAndGet()
        if (consumed) touchTop4Consumed.incrementAndGet()
        if (changedCandidates) touchChangedCandidateSet.incrementAndGet()
        if (changedTop1) touchChangedTop1.incrementAndGet()
        if (recoveredGold) touchRecoveredGold.incrementAndGet()
        if (harmedGold) touchHarmedGold.incrementAndGet()
    }

    fun onKeyEvent(latencyMs: Long, isBackspace: Boolean = false, isCharacter: Boolean = false) {
        if (!isDiagnosticsEnabled()) return
        sessionTotalKeyEvents.incrementAndGet()
        val now = System.currentTimeMillis()

        if (isBackspace) {
            val elapsedSinceChar = now - lastCharInputTimestampMs
            if (lastCharInputTimestampMs > 0L) {
                if (elapsedSinceChar in 1..500) {
                    sessionBackspaceWithin500ms.incrementAndGet()
                    sessionBackspaceWithin1000ms.incrementAndGet()
                } else if (elapsedSinceChar in 501..1000) {
                    sessionBackspaceWithin1000ms.incrementAndGet()
                }
            }
            lastBackspaceTimestampMs = now
        } else if (isCharacter) {
            val elapsedSinceBackspace = now - lastBackspaceTimestampMs
            if (lastBackspaceTimestampMs > 0L && elapsedSinceBackspace in 1..500) {
                sessionRapidRetypeAfterDelete.incrementAndGet()
            }
            lastCharInputTimestampMs = now
        }
    }

    fun onCandidateUpdate(latencyMs: Long, hasNativeCandidate: Boolean) {
        if (!isDiagnosticsEnabled()) return
        recordLatency(sessionCandidateUpdateLatenciesMs, latencyMs)
    }

    fun onBoundaryCommit(separator: String, tokenCommitted: Boolean) {
        if (!isDiagnosticsEnabled()) return
        if (tokenCommitted) {
            sessionCompletedTokens.incrementAndGet()
            sessionRawPreservedBoundaries.incrementAndGet()
            lastBoundaryCommitTimeMs = System.currentTimeMillis()
        }
    }

    fun onSuggestionCandidateClicked(candidate: PredictionCandidate, indexInList: Int) {
        if (!isDiagnosticsEnabled()) return
        sessionCompletedTokens.incrementAndGet()
        val isNative = candidate.kind == CandidateKind.TRANSLITERATION ||
                candidate.commitText.any { it in '\u0900'..'\u097F' }

        if (isNative) {
            sessionNativeSuggestionTaps.incrementAndGet()
        } else {
            sessionLatinSuggestionTaps.incrementAndGet()
        }

        when (indexInList) {
            0 -> sessionRank1Taps.incrementAndGet()
            1 -> sessionRank2Taps.incrementAndGet()
            2 -> sessionRank3Taps.incrementAndGet()
        }
    }

    fun onCompositionCancelled() {
        if (!isDiagnosticsEnabled()) return
        sessionCompositionCancels.incrementAndGet()
    }

    fun onLanguageSwitched() {
        if (!isDiagnosticsEnabled()) return
        sessionLanguageSwitches.incrementAndGet()
    }

    // --- BUCKETING & STATS HELPERS ---

    private fun classifyOffsetBucket(offsetDp: Float): String {
        return when {
            offsetDp < -15f -> "<-15dp"
            offsetDp in -15f..-10f -> "-15..-10dp"
            offsetDp in -10f..-5f -> "-10..-5dp"
            offsetDp in -5f..0f -> "-5..0dp"
            offsetDp in 0f..5f -> "0..5dp"
            offsetDp in 5f..10f -> "5..10dp"
            offsetDp in 10f..15f -> "10..15dp"
            else -> ">15dp"
        }
    }

    private fun classifyMarginBucket(marginDp: Float): String {
        return when {
            marginDp < 2f -> "0..2dp"
            marginDp in 2f..4f -> "2..4dp"
            marginDp in 4f..6f -> "4..6dp"
            marginDp in 6f..8f -> "6..8dp"
            marginDp in 8f..12f -> "8..12dp"
            else -> ">12dp"
        }
    }

    private fun recordLatency(queue: PrimitiveLongRingBuffer, latency: Long) {
        queue.offer(latency)
    }

    private fun calculatePercentileMs(queue: PrimitiveLongRingBuffer, percentile: Double, isNano: Boolean = true): Double {
        return queue.calculatePercentileMs(percentile, isNano)
    }

    private fun calculateAverageMs(queue: PrimitiveLongRingBuffer, isNano: Boolean = true): Double {
        return queue.calculateAverageMs(isNano)
    }

    internal fun resetSessionCounters() {
        sessionToken = Any()
        sessionInputToFrameCallbackNs.clear()
        sessionHapticCallbackSkewNs.clear()
        sessionEventToHapticRequestNs.clear()
        sessionEventToFirstRenderCallbackNs.clear()
        sessionHapticToRenderCallbackSkewNs.clear()
        countHapticEarly.set(0L)
        countVisualEarly.set(0L)
        countAligned.set(0L)
        com.aeris.ime.ui.ContactVisualHotState.contactDrawCpuSamplesNs.clear()
        sessionTouchCount.set(0L)
        sessionRow1Touches.set(0L)
        sessionRow2Touches.set(0L)
        sessionRow3Touches.set(0L)
        sessionBottomRowTouches.set(0L)
        sessionEdgeTouches.set(0L)
        sessionCenterTouches.set(0L)
        sessionBackspaceWithin500ms.set(0L)
        sessionBackspaceWithin1000ms.set(0L)
        sessionRapidRetypeAfterDelete.set(0L)
        sessionTotalKeyEvents.set(0L)
        sessionCompletedTokens.set(0L)
        sessionRawPreservedBoundaries.set(0L)
        sessionNativeSuggestionTaps.set(0L)
        sessionLatinSuggestionTaps.set(0L)
        sessionRank1Taps.set(0L)
        sessionRank2Taps.set(0L)
        sessionRank3Taps.set(0L)
        sessionCompositionCancels.set(0L)
        sessionLanguageSwitches.set(0L)

        sessionOffsetXHistogram.clear()
        sessionOffsetYHistogram.clear()
        sessionNearestMarginHistogram.clear()
        sessionAnonymousSlotCounts.clear()
        sessionEditorContextCounts.clear()

        sessionTouchResolutionLatenciesNs.clear()
        sessionDownToLogicalKeyNs.clear()
        sessionDownToVisualStateNs.clear()
        sessionDownToHapticNs.clear()
        sessionCandidateUpdateLatenciesMs.clear()
        sessionTouchDurationNs.clear()
        sessionDownToTextMutationNs.clear()
        sessionUpToTextMutationNs.clear()
        sessionHapticToTextMutationNs.clear()
        sessionUpToVisualReleaseNs.clear()
        sessionPrevUpToNextDownNs.clear()
        sessionDownHandlerCpuNs.clear()
        sessionUpHandlerCpuNs.clear()
        sessionUpToTapAcceptNs.clear()
        sessionUpToCommitNs.clear()
        sessionUpToInputConnectionNs.clear()
        sessionEventToCallbackNs.clear()
        sessionEventToControllerNs.clear()
        sessionEventToHapticNs.clear()
        sessionEventToVisualNs.clear()
        sessionInputFrameWaitNs.clear()
        sessionEventDownToTextNs.clear()
        sessionEventUpToTextNs.clear()
        sessionSoftwareUpToTextNs.clear()
        sessionEventDownToInputConnectionNs.clear()
        sessionEventDownToEditorMutationNs.clear()
        sessionEventUpToInputConnectionNs.clear()
        sessionEventUpToEditorMutationNs.clear()
        sessionContactToDrawRequestNs.clear()
        sessionContactToCandidateMutationNs.clear()
        primaryHitCorrect.set(0L)
        primaryNeighborWrong.set(0L)
        intendedKeyInTop2.set(0L)
        intendedKeyInTop3.set(0L)
        intendedKeyInTop4.set(0L)
        spatialRecoveredFinal.set(0L)
        spatialHarmedFinal.set(0L)
        sessionPressStateOverlapCount.set(0L)
        sessionTotalTapsCount.set(0L)

        lastCharInputTimestampMs = 0L
        lastBackspaceTimestampMs = 0L
        lastBoundaryCommitTimeMs = 0L
    }

    // --- JSON SERIALIZATION & PERSISTENCE ---

    private fun generateCurrentSessionSummaryJson(durationMs: Long): JSONObject {
        val touches = sessionTouchCount.get()
        val edgeRate = if (touches > 0) sessionEdgeTouches.get().toDouble() / touches else 0.0
        val centerRate = if (touches > 0) sessionCenterTouches.get().toDouble() / touches else 0.0
        val df = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)

        return JSONObject().apply {
            put("session_id", currentSessionId)
            put("session_start_iso", df.format(Date(currentSessionStartTimeMs)))
            put("session_end_iso", df.format(Date(if (currentSessionEndTimeMs > 0) currentSessionEndTimeMs else System.currentTimeMillis())))
            put("session_duration_ms", durationMs)

            // Safe Touch Metrics
            put("TOUCH_COUNT", touches)
            put("ROW_1_TOUCH_COUNT", sessionRow1Touches.get())
            put("ROW_2_TOUCH_COUNT", sessionRow2Touches.get())
            put("ROW_3_TOUCH_COUNT", sessionRow3Touches.get())
            put("BOTTOM_ROW_TOUCH_COUNT", sessionBottomRowTouches.get())
            put("EDGE_KEY_TOUCH_RATE", edgeRate)
            put("CENTER_KEY_TOUCH_RATE", centerRate)

            put("BACKSPACE_WITHIN_500MS_AFTER_CHARACTER", sessionBackspaceWithin500ms.get())
            put("BACKSPACE_WITHIN_1000MS_AFTER_CHARACTER", sessionBackspaceWithin1000ms.get())
            put("RAPID_RETYPE_AFTER_DELETE", sessionRapidRetypeAfterDelete.get())

            // Histograms
            val xHist = JSONObject()
            sessionOffsetXHistogram.forEach { (k, v) -> xHist.put(k, v.get()) }
            put("TOUCH_OFFSET_X_HISTOGRAM", xHist)

            val yHist = JSONObject()
            sessionOffsetYHistogram.forEach { (k, v) -> yHist.put(k, v.get()) }
            put("TOUCH_OFFSET_Y_HISTOGRAM", yHist)

            val marginHist = JSONObject()
            sessionNearestMarginHistogram.forEach { (k, v) -> marginHist.put(k, v.get()) }
            put("NEAREST_NEIGHBOR_MARGIN_HISTOGRAM", marginHist)

            val slotCounts = JSONObject()
            sessionAnonymousSlotCounts.forEach { (k, v) -> slotCounts.put(k, v.get()) }
            put("ANONYMOUS_SLOT_COUNTS", slotCounts)

            // Latencies (ms)
            val latencies = JSONObject().apply {
                put("touch_resolution_p50_ms", calculatePercentileMs(sessionTouchResolutionLatenciesNs, 0.50, isNano = true))
                put("touch_resolution_p95_ms", calculatePercentileMs(sessionTouchResolutionLatenciesNs, 0.95, isNano = true))
                put("touch_resolution_p99_ms", calculatePercentileMs(sessionTouchResolutionLatenciesNs, 0.99, isNano = true))
                put("down_to_logical_key_p50_ms", calculatePercentileMs(sessionDownToLogicalKeyNs, 0.50, isNano = true))
                put("down_to_logical_key_p95_ms", calculatePercentileMs(sessionDownToLogicalKeyNs, 0.95, isNano = true))
                put("down_to_logical_key_p99_ms", calculatePercentileMs(sessionDownToLogicalKeyNs, 0.99, isNano = true))
                put("down_to_visual_state_p50_ms", calculatePercentileMs(sessionDownToVisualStateNs, 0.50, isNano = true))
                put("down_to_visual_state_p95_ms", calculatePercentileMs(sessionDownToVisualStateNs, 0.95, isNano = true))
                put("down_to_visual_state_p99_ms", calculatePercentileMs(sessionDownToVisualStateNs, 0.99, isNano = true))
                put("down_to_haptic_trigger_p50_ms", calculatePercentileMs(sessionDownToHapticNs, 0.50, isNano = true))
                put("down_to_haptic_trigger_p95_ms", calculatePercentileMs(sessionDownToHapticNs, 0.95, isNano = true))
                put("down_to_haptic_trigger_p99_ms", calculatePercentileMs(sessionDownToHapticNs, 0.99, isNano = true))
                // F2.9 Glass Touch Latency Breakdown
                put("touch_duration_p50_ms", calculatePercentileMs(sessionTouchDurationNs, 0.50, isNano = true))
                put("touch_duration_p95_ms", calculatePercentileMs(sessionTouchDurationNs, 0.95, isNano = true))
                put("touch_duration_p99_ms", calculatePercentileMs(sessionTouchDurationNs, 0.99, isNano = true))
                put("down_to_text_mutation_p50_ms", calculatePercentileMs(sessionDownToTextMutationNs, 0.50, isNano = true))
                put("down_to_text_mutation_p95_ms", calculatePercentileMs(sessionDownToTextMutationNs, 0.95, isNano = true))
                put("down_to_text_mutation_p99_ms", calculatePercentileMs(sessionDownToTextMutationNs, 0.99, isNano = true))
                put("up_to_text_mutation_p50_ms", calculatePercentileMs(sessionUpToTextMutationNs, 0.50, isNano = true))
                put("up_to_text_mutation_p95_ms", calculatePercentileMs(sessionUpToTextMutationNs, 0.95, isNano = true))
                put("up_to_text_mutation_p99_ms", calculatePercentileMs(sessionUpToTextMutationNs, 0.99, isNano = true))
                put("haptic_to_text_mutation_p50_ms", calculatePercentileMs(sessionHapticToTextMutationNs, 0.50, isNano = true))
                put("haptic_to_text_mutation_p95_ms", calculatePercentileMs(sessionHapticToTextMutationNs, 0.95, isNano = true))
                put("up_to_visual_release_p50_ms", calculatePercentileMs(sessionUpToVisualReleaseNs, 0.50, isNano = true))
                put("up_to_visual_release_p95_ms", calculatePercentileMs(sessionUpToVisualReleaseNs, 0.95, isNano = true))
                put("previous_up_to_next_down_p50_ms", calculatePercentileMs(sessionPrevUpToNextDownNs, 0.50, isNano = true))
                put("previous_up_to_next_down_p95_ms", calculatePercentileMs(sessionPrevUpToNextDownNs, 0.95, isNano = true))
                put("press_state_overlap_count", sessionPressStateOverlapCount.get())
                val tapCount = sessionTotalTapsCount.get()
                put("press_state_overlap_rate", if (tapCount > 0) sessionPressStateOverlapCount.get().toDouble() / tapCount else 0.0)
                // Part 14: INPUT_TO_FRAME_CALLBACK (not presented pixel)
                put("input_to_frame_callback_p50_ms", calculatePercentileMs(sessionInputToFrameCallbackNs, 0.50, isNano = true))
                put("input_to_frame_callback_p95_ms", calculatePercentileMs(sessionInputToFrameCallbackNs, 0.95, isNano = true))
                put("input_to_frame_callback_p99_ms", calculatePercentileMs(sessionInputToFrameCallbackNs, 0.99, isNano = true))
                put("haptic_frame_callback_skew_p50_ms", calculatePercentileMs(sessionHapticCallbackSkewNs, 0.50, isNano = true))
                put("haptic_frame_callback_skew_p95_ms", calculatePercentileMs(sessionHapticCallbackSkewNs, 0.95, isNano = true))
                put("haptic_frame_callback_skew_p99_ms", calculatePercentileMs(sessionHapticCallbackSkewNs, 0.99, isNano = true))

                // F2.11 Hot Path CPU & UP to Commit Breakdown
                put("down_handler_cpu_p50_ms", calculatePercentileMs(sessionDownHandlerCpuNs, 0.50, isNano = true))
                put("down_handler_cpu_p95_ms", calculatePercentileMs(sessionDownHandlerCpuNs, 0.95, isNano = true))
                put("down_handler_cpu_p99_ms", calculatePercentileMs(sessionDownHandlerCpuNs, 0.99, isNano = true))
                put("up_handler_cpu_p50_ms", calculatePercentileMs(sessionUpHandlerCpuNs, 0.50, isNano = true))
                put("up_handler_cpu_p95_ms", calculatePercentileMs(sessionUpHandlerCpuNs, 0.95, isNano = true))
                put("up_handler_cpu_p99_ms", calculatePercentileMs(sessionUpHandlerCpuNs, 0.99, isNano = true))
                put("up_to_tap_accept_p50_ms", calculatePercentileMs(sessionUpToTapAcceptNs, 0.50, isNano = true))
                put("up_to_tap_accept_p95_ms", calculatePercentileMs(sessionUpToTapAcceptNs, 0.95, isNano = true))
                put("up_to_tap_accept_p99_ms", calculatePercentileMs(sessionUpToTapAcceptNs, 0.99, isNano = true))
                put("up_to_commit_p50_ms", calculatePercentileMs(sessionUpToCommitNs, 0.50, isNano = true))
                put("up_to_commit_p95_ms", calculatePercentileMs(sessionUpToCommitNs, 0.95, isNano = true))
                put("up_to_commit_p99_ms", calculatePercentileMs(sessionUpToCommitNs, 0.99, isNano = true))
                put("up_to_inputconnection_p50_ms", calculatePercentileMs(sessionUpToInputConnectionNs, 0.50, isNano = true))
                put("up_to_inputconnection_p95_ms", calculatePercentileMs(sessionUpToInputConnectionNs, 0.95, isNano = true))
                put("up_to_inputconnection_p99_ms", calculatePercentileMs(sessionUpToInputConnectionNs, 0.99, isNano = true))

                // F2.12B Hardware Delivery & Frame Phase Metrics
                put("event_to_callback_p50_ms", calculatePercentileMs(sessionEventToCallbackNs, 0.50, isNano = true))
                put("event_to_callback_p95_ms", calculatePercentileMs(sessionEventToCallbackNs, 0.95, isNano = true))
                put("event_to_callback_p99_ms", calculatePercentileMs(sessionEventToCallbackNs, 0.99, isNano = true))
                put("event_to_controller_p50_ms", calculatePercentileMs(sessionEventToControllerNs, 0.50, isNano = true))
                put("event_to_controller_p95_ms", calculatePercentileMs(sessionEventToControllerNs, 0.95, isNano = true))
                put("event_to_controller_p99_ms", calculatePercentileMs(sessionEventToControllerNs, 0.99, isNano = true))
                put("event_to_haptic_p50_ms", calculatePercentileMs(sessionEventToHapticNs, 0.50, isNano = true))
                put("event_to_haptic_p95_ms", calculatePercentileMs(sessionEventToHapticNs, 0.95, isNano = true))
                put("event_to_haptic_p99_ms", calculatePercentileMs(sessionEventToHapticNs, 0.99, isNano = true))
                put("event_to_haptic_jitter_stddev_ms", calculateStdDevMs(sessionEventToHapticNs))
                put("event_to_visual_p50_ms", calculatePercentileMs(sessionEventToVisualNs, 0.50, isNano = true))
                put("event_to_visual_p95_ms", calculatePercentileMs(sessionEventToVisualNs, 0.95, isNano = true))
                put("input_frame_wait_p50_ms", calculatePercentileMs(sessionInputFrameWaitNs, 0.50, isNano = true))
                put("input_frame_wait_p95_ms", calculatePercentileMs(sessionInputFrameWaitNs, 0.95, isNano = true))
                put("event_down_to_text_p50_ms", calculatePercentileMs(sessionEventDownToTextNs, 0.50, isNano = true))
                put("event_down_to_text_p95_ms", calculatePercentileMs(sessionEventDownToTextNs, 0.95, isNano = true))
                put("event_down_to_text_p99_ms", calculatePercentileMs(sessionEventDownToTextNs, 0.99, isNano = true))
                put("event_up_to_text_p50_ms", calculatePercentileMs(sessionEventUpToTextNs, 0.50, isNano = true))
                put("event_up_to_text_p95_ms", calculatePercentileMs(sessionEventUpToTextNs, 0.95, isNano = true))
                put("event_up_to_text_p99_ms", calculatePercentileMs(sessionEventUpToTextNs, 0.99, isNano = true))
                put("software_up_to_text_p50_ms", calculatePercentileMs(sessionSoftwareUpToTextNs, 0.50, isNano = true))
                put("software_up_to_text_p95_ms", calculatePercentileMs(sessionSoftwareUpToTextNs, 0.95, isNano = true))
                put("software_up_to_text_p99_ms", calculatePercentileMs(sessionSoftwareUpToTextNs, 0.99, isNano = true))

                // F2.15R4 Authoritative Human Touch Dwell & Mutation Delivery Metrics
                put("contact_duration_p50_ms", calculatePercentileMs(sessionTouchDurationNs, 0.50, isNano = true))
                put("contact_duration_p90_ms", calculatePercentileMs(sessionTouchDurationNs, 0.90, isNano = true))
                put("contact_duration_p95_ms", calculatePercentileMs(sessionTouchDurationNs, 0.95, isNano = true))
                put("contact_to_haptic_request_p50_ms", calculatePercentileMs(sessionEventToHapticNs, 0.50, isNano = true))
                put("contact_to_haptic_request_p95_ms", calculatePercentileMs(sessionEventToHapticNs, 0.95, isNano = true))
                put("contact_to_haptic_request_p99_ms", calculatePercentileMs(sessionEventToHapticNs, 0.99, isNano = true))
                put("event_down_to_inputconnection_p50_ms", calculatePercentileMs(sessionEventDownToInputConnectionNs, 0.50, isNano = true))
                put("event_down_to_inputconnection_p95_ms", calculatePercentileMs(sessionEventDownToInputConnectionNs, 0.95, isNano = true))
                put("event_down_to_inputconnection_p99_ms", calculatePercentileMs(sessionEventDownToInputConnectionNs, 0.99, isNano = true))
                put("event_down_to_editor_mutation_p50_ms", calculatePercentileMs(sessionEventDownToEditorMutationNs, 0.50, isNano = true))
                put("event_down_to_editor_mutation_p95_ms", calculatePercentileMs(sessionEventDownToEditorMutationNs, 0.95, isNano = true))
                put("event_down_to_editor_mutation_p99_ms", calculatePercentileMs(sessionEventDownToEditorMutationNs, 0.99, isNano = true))
                put("event_up_to_inputconnection_p50_ms", calculatePercentileMs(sessionEventUpToInputConnectionNs, 0.50, isNano = true))
                put("event_up_to_inputconnection_p95_ms", calculatePercentileMs(sessionEventUpToInputConnectionNs, 0.95, isNano = true))
                put("event_up_to_inputconnection_p99_ms", calculatePercentileMs(sessionEventUpToInputConnectionNs, 0.99, isNano = true))
                put("event_up_to_editor_mutation_p50_ms", calculatePercentileMs(sessionEventUpToEditorMutationNs, 0.50, isNano = true))
                put("event_up_to_editor_mutation_p95_ms", calculatePercentileMs(sessionEventUpToEditorMutationNs, 0.95, isNano = true))
                put("event_up_to_editor_mutation_p99_ms", calculatePercentileMs(sessionEventUpToEditorMutationNs, 0.99, isNano = true))
                put("contact_ack_draw_cpu_p50_ns", calculatePercentileMs(com.aeris.ime.ui.ContactVisualHotState.contactDrawCpuSamplesNs, 0.50, isNano = false))
                put("contact_ack_draw_cpu_p95_ns", calculatePercentileMs(com.aeris.ime.ui.ContactVisualHotState.contactDrawCpuSamplesNs, 0.95, isNano = false))
                put("contact_ack_draw_cpu_p99_ns", calculatePercentileMs(com.aeris.ime.ui.ContactVisualHotState.contactDrawCpuSamplesNs, 0.99, isNano = false))
                put("full_surface_invalidation_count", com.aeris.ime.ui.ContactVisualHotState.fullSurfaceInvalidationCount.get())
                put("dirty_rect_invalidation_count", com.aeris.ime.ui.ContactVisualHotState.dirtyRectInvalidationCount.get())
                put("contact_to_draw_request_p50_ms", calculatePercentileMs(sessionContactToDrawRequestNs, 0.50, isNano = true))
                put("contact_to_draw_request_p95_ms", calculatePercentileMs(sessionContactToDrawRequestNs, 0.95, isNano = true))
                put("contact_to_candidate_mutation_p50_ms", calculatePercentileMs(sessionContactToCandidateMutationNs, 0.50, isNano = true))
                put("contact_to_candidate_mutation_p95_ms", calculatePercentileMs(sessionContactToCandidateMutationNs, 0.95, isNano = true))

                // F2.13 Visual / Haptic Phase Metrics
                put("event_to_haptic_request_p50_ms", calculatePercentileMs(sessionEventToHapticRequestNs, 0.50, isNano = true))
                put("event_to_haptic_request_p95_ms", calculatePercentileMs(sessionEventToHapticRequestNs, 0.95, isNano = true))
                put("event_to_first_render_callback_p50_ms", calculatePercentileMs(sessionEventToFirstRenderCallbackNs, 0.50, isNano = true))
                put("event_to_first_render_callback_p95_ms", calculatePercentileMs(sessionEventToFirstRenderCallbackNs, 0.95, isNano = true))
                put("haptic_to_render_callback_skew_p50_ms", calculatePercentileMs(sessionHapticToRenderCallbackSkewNs, 0.50, isNano = true))
                put("haptic_to_render_callback_skew_p95_ms", calculatePercentileMs(sessionHapticToRenderCallbackSkewNs, 0.95, isNano = true))
                put("haptic_early_count", countHapticEarly.get())
                put("aligned_count", countAligned.get())
                put("visual_early_count", countVisualEarly.get())
            }
            put("PRESS_LATENCY_METRICS", latencies)

            // F2.11 Primary vs Intent & F2.8 Spatial Touch Metrics
            val spatialMetrics = JSONObject().apply {
                put("PRIMARY_HIT_CORRECT", primaryHitCorrect.get())
                put("PRIMARY_NEIGHBOR_WRONG", primaryNeighborWrong.get())
                put("INTENDED_KEY_IN_TOP2", intendedKeyInTop2.get())
                put("INTENDED_KEY_IN_TOP3", intendedKeyInTop3.get())
                put("INTENDED_KEY_IN_TOP4", intendedKeyInTop4.get())
                put("SPATIAL_RECOVERED_FINAL", spatialRecoveredFinal.get())
                put("SPATIAL_HARMED_FINAL", spatialHarmedFinal.get())
                put("TOUCH_TOP4_GENERATED", touchTop4Generated.get())
                put("TOUCH_TOP4_CONSUMED", touchTop4Consumed.get())
                put("TOUCH_CHANGED_CANDIDATE_SET", touchChangedCandidateSet.get())
                put("TOUCH_CHANGED_TOP1", touchChangedTop1.get())
                put("TOUCH_RECOVERED_GOLD", touchRecoveredGold.get())
                put("TOUCH_HARMED_GOLD", touchHarmedGold.get())
            }
            put("SPATIAL_TOUCH_METRICS", spatialMetrics)

            // Session Typing Metrics
            put("COMPLETED_TOKEN_COUNT", sessionCompletedTokens.get())
            put("RAW_PRESERVED_BOUNDARY_COUNT", sessionRawPreservedBoundaries.get())
            put("NATIVE_SUGGESTION_TAP_COUNT", sessionNativeSuggestionTaps.get())
            put("LATIN_SUGGESTION_TAP_COUNT", sessionLatinSuggestionTaps.get())
            put("COMPOSITION_CANCEL_COUNT", sessionCompositionCancels.get())
            put("LANGUAGE_SWITCH_COUNT", sessionLanguageSwitches.get())
            put("TWO_THUMB_ROLLOVER_FORENSICS", TwoThumbRolloverTracer.exportDiagnosticsJson())
        }
    }

    private fun generateRollingAggregateSummaryJson(): JSONObject {
        synchronized(aggregateLock) {
            val totalTouches = rollingTotalTouches + sessionTouchCount.get()
            val totalRow1 = rollingRow1Touches + sessionRow1Touches.get()
            val totalRow2 = rollingRow2Touches + sessionRow2Touches.get()
            val totalRow3 = rollingRow3Touches + sessionRow3Touches.get()
            val totalBottomRow = rollingBottomRowTouches + sessionBottomRowTouches.get()
            val totalEdge = rollingEdgeTouches + sessionEdgeTouches.get()
            val totalCenter = rollingCenterTouches + sessionCenterTouches.get()

            val edgeRate = if (totalTouches > 0) totalEdge.toDouble() / totalTouches else 0.0
            val centerRate = if (totalTouches > 0) totalCenter.toDouble() / totalTouches else 0.0

            return JSONObject().apply {
                put("TOTAL_SESSIONS", rollingTotalSessions + (if (isSessionActive.get()) 1 else 0))
                put("TOTAL_DURATION_MS", rollingTotalDurationMs + (if (isSessionActive.get()) System.currentTimeMillis() - currentSessionStartTimeMs else 0L))
                put("TOUCH_COUNT", totalTouches)
                put("ROW_1_TOUCH_COUNT", totalRow1)
                put("ROW_2_TOUCH_COUNT", totalRow2)
                put("ROW_3_TOUCH_COUNT", totalRow3)
                put("BOTTOM_ROW_TOUCH_COUNT", totalBottomRow)
                put("EDGE_KEY_TOUCH_RATE", edgeRate)
                put("CENTER_KEY_TOUCH_RATE", centerRate)

                put("BACKSPACE_WITHIN_500MS_AFTER_CHARACTER", rollingBackspaceWithin500ms + sessionBackspaceWithin500ms.get())
                put("BACKSPACE_WITHIN_1000MS_AFTER_CHARACTER", rollingBackspaceWithin1000ms + sessionBackspaceWithin1000ms.get())
                put("RAPID_RETYPE_AFTER_DELETE", rollingRapidRetypeAfterDelete + sessionRapidRetypeAfterDelete.get())

                // Aggregate Histograms
                val xHist = JSONObject()
                rollingOffsetXHistogram.forEach { (k, v) -> xHist.put(k, v + (sessionOffsetXHistogram[k]?.get() ?: 0L)) }
                sessionOffsetXHistogram.forEach { (k, v) -> if (!xHist.has(k)) xHist.put(k, v.get()) }
                put("TOUCH_OFFSET_X_HISTOGRAM", xHist)

                val yHist = JSONObject()
                rollingOffsetYHistogram.forEach { (k, v) -> yHist.put(k, v + (sessionOffsetYHistogram[k]?.get() ?: 0L)) }
                sessionOffsetYHistogram.forEach { (k, v) -> if (!yHist.has(k)) yHist.put(k, v.get()) }
                put("TOUCH_OFFSET_Y_HISTOGRAM", yHist)

                val marginHist = JSONObject()
                rollingNearestMarginHistogram.forEach { (k, v) -> marginHist.put(k, v + (sessionNearestMarginHistogram[k]?.get() ?: 0L)) }
                sessionNearestMarginHistogram.forEach { (k, v) -> if (!marginHist.has(k)) marginHist.put(k, v.get()) }
                put("NEAREST_NEIGHBOR_MARGIN_HISTOGRAM", marginHist)

                val slotCounts = JSONObject()
                rollingAnonymousSlotCounts.forEach { (k, v) -> slotCounts.put(k, v + (sessionAnonymousSlotCounts[k]?.get() ?: 0L)) }
                sessionAnonymousSlotCounts.forEach { (k, v) -> if (!slotCounts.has(k)) slotCounts.put(k, v.get()) }
                put("ANONYMOUS_SLOT_COUNTS", slotCounts)

                put("TOTAL_COMPLETED_TOKENS", rollingTotalTokens + sessionCompletedTokens.get())
                put("RAW_PRESERVED_BOUNDARY_COUNT", rollingRawPreserved + sessionRawPreservedBoundaries.get())
                put("NATIVE_SUGGESTION_TAP_COUNT", rollingNativeSuggestionTaps + sessionNativeSuggestionTaps.get())
                put("LATIN_SUGGESTION_TAP_COUNT", rollingLatinSuggestionTaps + sessionLatinSuggestionTaps.get())
                put("COMPOSITION_CANCEL_COUNT", rollingCompositionCancels + sessionCompositionCancels.get())
                put("LANGUAGE_SWITCH_COUNT", rollingLanguageSwitches + sessionLanguageSwitches.get())
                put("TWO_THUMB_ROLLOVER_FORENSICS", TwoThumbRolloverTracer.exportDiagnosticsJson())
            }
        }
    }

    fun generateFullTelemetryJson(): String {
        val root = JSONObject().apply {
            put("schema_version", "aeris_continuous_telemetry_v2")
            put("target_hardware", "Nothing Phone 3 (A024)")
            put("export_timestamp_iso", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date()))
            put("CURRENT_SESSION_SUMMARY", generateCurrentSessionSummaryJson(
                if (isSessionActive.get()) System.currentTimeMillis() - currentSessionStartTimeMs else 0L
            ))
            put("ROLLING_AGGREGATE_SUMMARY", generateRollingAggregateSummaryJson())

            val recentArr = JSONArray()
            synchronized(aggregateLock) {
                recentSessionSummaries.forEach { recentArr.put(it) }
            }
            put("RECENT_SESSIONS", recentArr)
        }
        return root.toString(2)
    }

    fun flush(context: Context) {
        try {
            val jsonString = generateFullTelemetryJson()
            val file = File(context.filesDir, TELEMETRY_FILE_NAME)
            val tempFile = File(context.filesDir, "$TELEMETRY_FILE_NAME.tmp")
            tempFile.writeText(jsonString, Charsets.UTF_8)
            if (!tempFile.renameTo(file)) {
                // Fallback direct overwrite
                file.writeText(jsonString, Charsets.UTF_8)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to flush continuous telemetry", e)
        }
    }

    fun exportDiagnostics(context: Context): File? {
        flush(context)
        val internalFile = File(context.filesDir, TELEMETRY_FILE_NAME)
        try {
            val externalDir = context.getExternalFilesDir(null)
            if (externalDir != null && externalDir.exists()) {
                val extFile = File(externalDir, TELEMETRY_FILE_NAME)
                extFile.writeText(internalFile.readText(Charsets.UTF_8), Charsets.UTF_8)
                Log.i(TAG, "Exported continuous telemetry to external: ${extFile.absolutePath}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed copying telemetry to external dir", e)
        }
        return internalFile
    }

    fun resetDiagnostics(context: Context) {
        synchronized(aggregateLock) {
            rollingTotalSessions = 0L
            rollingTotalDurationMs = 0L
            rollingTotalTouches = 0L
            rollingRow1Touches = 0L
            rollingRow2Touches = 0L
            rollingRow3Touches = 0L
            rollingBottomRowTouches = 0L
            rollingEdgeTouches = 0L
            rollingCenterTouches = 0L
            rollingBackspaceWithin500ms = 0L
            rollingBackspaceWithin1000ms = 0L
            rollingRapidRetypeAfterDelete = 0L
            rollingTotalTokens = 0L
            rollingRawPreserved = 0L
            rollingNativeSuggestionTaps = 0L
            rollingLatinSuggestionTaps = 0L
            rollingCompositionCancels = 0L
            rollingLanguageSwitches = 0L

            rollingOffsetXHistogram.clear()
            rollingOffsetYHistogram.clear()
            rollingNearestMarginHistogram.clear()
            rollingAnonymousSlotCounts.clear()
            rollingEditorContextCounts.clear()
            recentSessionSummaries.clear()
            resetSessionCounters()
        }
        try {
            val file = File(context.filesDir, TELEMETRY_FILE_NAME)
            if (file.exists()) file.delete()
        } catch (_: Exception) {}
    }

    private fun loadPersistentState(context: Context) {
        val file = File(context.filesDir, TELEMETRY_FILE_NAME)
        if (!file.exists()) return
        try {
            val content = file.readText(Charsets.UTF_8)
            val root = JSONObject(content)
            val rolling = root.optJSONObject("ROLLING_AGGREGATE_SUMMARY") ?: return

            synchronized(aggregateLock) {
                rollingTotalSessions = rolling.optLong("TOTAL_SESSIONS", 0L)
                rollingTotalDurationMs = rolling.optLong("TOTAL_DURATION_MS", 0L)
                rollingTotalTouches = rolling.optLong("TOUCH_COUNT", 0L)
                rollingRow1Touches = rolling.optLong("ROW_1_TOUCH_COUNT", 0L)
                rollingRow2Touches = rolling.optLong("ROW_2_TOUCH_COUNT", 0L)
                rollingRow3Touches = rolling.optLong("ROW_3_TOUCH_COUNT", 0L)
                rollingBottomRowTouches = rolling.optLong("BOTTOM_ROW_TOUCH_COUNT", 0L)
                rollingBackspaceWithin500ms = rolling.optLong("BACKSPACE_WITHIN_500MS_AFTER_CHARACTER", 0L)
                rollingBackspaceWithin1000ms = rolling.optLong("BACKSPACE_WITHIN_1000MS_AFTER_CHARACTER", 0L)
                rollingRapidRetypeAfterDelete = rolling.optLong("RAPID_RETYPE_AFTER_DELETE", 0L)
                rollingTotalTokens = rolling.optLong("TOTAL_COMPLETED_TOKENS", 0L)
                rollingRawPreserved = rolling.optLong("RAW_PRESERVED_BOUNDARY_COUNT", 0L)
                rollingNativeSuggestionTaps = rolling.optLong("NATIVE_SUGGESTION_TAP_COUNT", 0L)
                rollingLatinSuggestionTaps = rolling.optLong("LATIN_SUGGESTION_TAP_COUNT", 0L)
                rollingCompositionCancels = rolling.optLong("COMPOSITION_CANCEL_COUNT", 0L)
                rollingLanguageSwitches = rolling.optLong("LANGUAGE_SWITCH_COUNT", 0L)

                loadJsonMap(rolling.optJSONObject("TOUCH_OFFSET_X_HISTOGRAM"), rollingOffsetXHistogram)
                loadJsonMap(rolling.optJSONObject("TOUCH_OFFSET_Y_HISTOGRAM"), rollingOffsetYHistogram)
                loadJsonMap(rolling.optJSONObject("NEAREST_NEIGHBOR_MARGIN_HISTOGRAM"), rollingNearestMarginHistogram)
                loadJsonMap(rolling.optJSONObject("ANONYMOUS_SLOT_COUNTS"), rollingAnonymousSlotCounts)

                val recentArr = root.optJSONArray("RECENT_SESSIONS")
                recentSessionSummaries.clear()
                if (recentArr != null) {
                    for (i in 0 until recentArr.length()) {
                        recentSessionSummaries.add(recentArr.getJSONObject(i))
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed loading persistent telemetry state", e)
        }
    }

    private fun loadJsonMap(obj: JSONObject?, map: ConcurrentHashMap<String, Long>) {
        if (obj == null) return
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            map[k] = obj.optLong(k, 0L)
        }
    }
}

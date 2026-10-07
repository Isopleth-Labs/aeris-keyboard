package com.aeris.ime.observation

import android.content.Context
import android.os.Build
import android.os.Environment
import android.util.Log
import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.session.EditorContext
import com.aeris.core.model.session.EditorLayoutMode
import com.aeris.core.model.session.ImeAction
import com.aeris.core.model.session.InputVariation
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * FAST TRACK F1.3 — LOCAL-ONLY ALPHA OBSERVATION RECORDER.
 *
 * Privacy Contract:
 * - NEVER stores typed token strings, message contents, names, emails, URLs, passwords, or clipboard text.
 * - Stores ONLY aggregate counters, timing deltas, coarse editor categories, and derived friction proxies.
 * - Zero network access, zero third-party telemetry, 100% on-device local storage.
 */
object AlphaObservationRecorder {

    private const val TAG = "AerisAlphaRecorder"
    const val OBSERVATION_FILE_NAME = "aeris_alpha_observation_f1_3.json"

    val isRecording = AtomicBoolean(false)
    private var sessionStartTimeMs = 0L
    private var sessionEndTimeMs = 0L

    // Core Event Counters
    val totalKeyEvents = AtomicLong(0L)
    val completedTokenCount = AtomicLong(0L)
    val rawPreservedBoundaryCount = AtomicLong(0L)

    val nativeSuggestionVisibleCount = AtomicLong(0L)
    val nativeSuggestionTapCount = AtomicLong(0L)
    val latinSuggestionTapCount = AtomicLong(0L)

    val suggestionRank1Tap = AtomicLong(0L)
    val suggestionRank2Tap = AtomicLong(0L)
    val suggestionRank3Tap = AtomicLong(0L)

    val backspaceWithin2sAfterBoundary = AtomicLong(0L)
    val backspaceWithin2sAfterSuggestionTap = AtomicLong(0L)

    val compositionCancelCount = AtomicLong(0L)
    val compositionRestartCount = AtomicLong(0L)
    val languageSwitchCount = AtomicLong(0L)

    val spaceBoundaryCount = AtomicLong(0L)
    val periodBoundaryCount = AtomicLong(0L)
    val commaBoundaryCount = AtomicLong(0L)
    val enterBoundaryCount = AtomicLong(0L)

    val crashCount = AtomicLong(0L)
    val anrCount = AtomicLong(0L)

    // Derived Privacy-Safe Friction Proxies
    val possibleUnwantedRawPreservation = AtomicLong(0L)
    val possibleWrongSuggestion = AtomicLong(0L)
    val possibleCommitRegret = AtomicLong(0L)
    val possibleTouchFriction = AtomicLong(0L)

    // Coarse Editor Category Counts
    val editorContextCounts = ConcurrentHashMap<String, AtomicLong>()

    // Latency Distribution Trackers (bounded in-memory samples)
    private val keyEventLatenciesMs = ConcurrentLinkedQueue<Long>()
    private val candidateUpdateLatenciesMs = ConcurrentLinkedQueue<Long>()
    private const val MAX_LATENCY_SAMPLES = 5000

    // Ephemeral State Timing (never logs content, only timestamps)
    @Volatile private var lastBoundaryCommitTimeMs: Long = 0L
    @Volatile private var lastBoundaryWasRawPreserved: Boolean = false
    @Volatile private var lastSuggestionTapTimeMs: Long = 0L
    @Volatile private var lastCharInputTimeMs: Long = 0L
    @Volatile private var lastCharWasSingleKey: Boolean = false

    fun registerCrashHandler() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            if (isRecording.get()) {
                crashCount.incrementAndGet()
                Log.e(TAG, "Uncaught exception during observation", throwable)
            }
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }

    fun startObservation(context: Context? = null) {
        resetCounters()
        sessionStartTimeMs = System.currentTimeMillis()
        sessionEndTimeMs = 0L
        isRecording.set(true)
        Log.i(TAG, "ALPHA_OBSERVATION_STARTED at $sessionStartTimeMs")
    }

    fun stopObservation(context: Context? = null): File? {
        if (!isRecording.getAndSet(false)) {
            Log.w(TAG, "stopObservation called while not recording.")
            return null
        }
        sessionEndTimeMs = System.currentTimeMillis()
        Log.i(TAG, "ALPHA_OBSERVATION_STOPPED at $sessionEndTimeMs. Total tokens=${completedTokenCount.get()}")

        val jsonString = generateSummaryJson()
        Log.i(TAG, "SUMMARY_JSON_EXPORT:\n$jsonString")

        // Persist to local file
        var targetFile: File? = null
        if (context != null) {
            try {
                val internalFile = File(context.filesDir, OBSERVATION_FILE_NAME)
                internalFile.writeText(jsonString, Charsets.UTF_8)
                targetFile = internalFile
                Log.i(TAG, "Exported internal observation file: ${internalFile.absolutePath}")

                // Also try external/downloads for easy direct pulling
                val externalDir = context.getExternalFilesDir(null)
                if (externalDir != null && externalDir.exists()) {
                    val extFile = File(externalDir, OBSERVATION_FILE_NAME)
                    extFile.writeText(jsonString, Charsets.UTF_8)
                    Log.i(TAG, "Exported external observation file: ${extFile.absolutePath}")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed writing observation summary file", e)
            }
        }
        return targetFile
    }

    private fun resetCounters() {
        totalKeyEvents.set(0L)
        completedTokenCount.set(0L)
        rawPreservedBoundaryCount.set(0L)
        nativeSuggestionVisibleCount.set(0L)
        nativeSuggestionTapCount.set(0L)
        latinSuggestionTapCount.set(0L)
        suggestionRank1Tap.set(0L)
        suggestionRank2Tap.set(0L)
        suggestionRank3Tap.set(0L)
        backspaceWithin2sAfterBoundary.set(0L)
        backspaceWithin2sAfterSuggestionTap.set(0L)
        compositionCancelCount.set(0L)
        compositionRestartCount.set(0L)
        languageSwitchCount.set(0L)
        spaceBoundaryCount.set(0L)
        periodBoundaryCount.set(0L)
        commaBoundaryCount.set(0L)
        enterBoundaryCount.set(0L)
        crashCount.set(0L)
        anrCount.set(0L)
        possibleUnwantedRawPreservation.set(0L)
        possibleWrongSuggestion.set(0L)
        possibleCommitRegret.set(0L)
        possibleTouchFriction.set(0L)

        editorContextCounts.clear()
        listOf("CHAT", "SEARCH", "NOTES", "EMAIL", "URL", "OTHER").forEach {
            editorContextCounts[it] = AtomicLong(0L)
        }

        keyEventLatenciesMs.clear()
        candidateUpdateLatenciesMs.clear()

        lastBoundaryCommitTimeMs = 0L
        lastBoundaryWasRawPreserved = false
        lastSuggestionTapTimeMs = 0L
        lastCharInputTimeMs = 0L
        lastCharWasSingleKey = false
    }

    // --- EVENT HOOKS ---

    fun onEditorSessionStarted(editorContext: EditorContext) {
        if (!isRecording.get()) return
        val category = when {
            editorContext.variation == InputVariation.EMAIL || editorContext.layoutMode == EditorLayoutMode.EMAIL -> "EMAIL"
            editorContext.variation == InputVariation.URI || editorContext.layoutMode == EditorLayoutMode.URI -> "URL"
            editorContext.imeAction == ImeAction.SEND -> "CHAT"
            editorContext.imeAction == ImeAction.SEARCH -> "SEARCH"
            editorContext.isMultiline -> "NOTES"
            else -> "OTHER"
        }
        editorContextCounts.getOrPut(category) { AtomicLong(0L) }.incrementAndGet()
    }

    fun onKeyEvent(latencyMs: Long, isBackspace: Boolean = false, isCharacter: Boolean = false) {
        if (!isRecording.get()) return
        totalKeyEvents.incrementAndGet()
        recordLatency(keyEventLatenciesMs, latencyMs)

        val now = System.currentTimeMillis()
        if (isBackspace) {
            // Check friction proxies
            val timeSinceBoundary = now - lastBoundaryCommitTimeMs
            if (lastBoundaryCommitTimeMs > 0L && timeSinceBoundary in 1..2000) {
                backspaceWithin2sAfterBoundary.incrementAndGet()
                possibleCommitRegret.incrementAndGet()
                if (lastBoundaryWasRawPreserved) {
                    possibleUnwantedRawPreservation.incrementAndGet()
                }
            }

            val timeSinceSuggestion = now - lastSuggestionTapTimeMs
            if (lastSuggestionTapTimeMs > 0L && timeSinceSuggestion in 1..2000) {
                backspaceWithin2sAfterSuggestionTap.incrementAndGet()
                possibleCommitRegret.incrementAndGet()
            }

            val timeSinceChar = now - lastCharInputTimeMs
            if (lastCharInputTimeMs > 0L && timeSinceChar in 1..300 && lastCharWasSingleKey) {
                possibleTouchFriction.incrementAndGet()
            }
            lastCharWasSingleKey = false
        } else if (isCharacter) {
            lastCharInputTimeMs = now
            lastCharWasSingleKey = true
        } else {
            lastCharWasSingleKey = false
        }
    }

    fun onCandidateUpdate(latencyMs: Long, hasNativeCandidate: Boolean) {
        if (!isRecording.get()) return
        recordLatency(candidateUpdateLatenciesMs, latencyMs)
        if (hasNativeCandidate) {
            nativeSuggestionVisibleCount.incrementAndGet()
        }
    }

    fun onBoundaryCommit(separator: String, tokenCommitted: Boolean) {
        if (!isRecording.get()) return
        val now = System.currentTimeMillis()

        when (separator) {
            " " -> spaceBoundaryCount.incrementAndGet()
            "." -> periodBoundaryCount.incrementAndGet()
            "," -> commaBoundaryCount.incrementAndGet()
            "\n" -> enterBoundaryCount.incrementAndGet()
        }

        if (tokenCommitted) {
            completedTokenCount.incrementAndGet()
            rawPreservedBoundaryCount.incrementAndGet()
            lastBoundaryCommitTimeMs = now
            lastBoundaryWasRawPreserved = true
        }
    }

    fun onSuggestionCandidateClicked(
        candidate: PredictionCandidate,
        indexInList: Int
    ) {
        if (!isRecording.get()) return
        val now = System.currentTimeMillis()
        completedTokenCount.incrementAndGet()

        val isNative = candidate.kind == CandidateKind.TRANSLITERATION ||
                candidate.commitText.any { it in '\u0900'..'\u097F' }

        if (isNative) {
            nativeSuggestionTapCount.incrementAndGet()
        } else {
            latinSuggestionTapCount.incrementAndGet()
        }

        when (indexInList) {
            0 -> suggestionRank1Tap.incrementAndGet()
            1 -> {
                suggestionRank2Tap.incrementAndGet()
                possibleWrongSuggestion.incrementAndGet()
            }
            2 -> {
                suggestionRank3Tap.incrementAndGet()
                possibleWrongSuggestion.incrementAndGet()
            }
        }

        lastSuggestionTapTimeMs = now
        lastBoundaryWasRawPreserved = false
    }

    fun onCompositionCancelled() {
        if (!isRecording.get()) return
        compositionCancelCount.incrementAndGet()
    }

    fun onCompositionRestarted() {
        if (!isRecording.get()) return
        compositionRestartCount.incrementAndGet()
    }

    fun onLanguageSwitched() {
        if (!isRecording.get()) return
        languageSwitchCount.incrementAndGet()
    }

    private fun recordLatency(queue: ConcurrentLinkedQueue<Long>, latencyMs: Long) {
        queue.add(latencyMs)
        while (queue.size > MAX_LATENCY_SAMPLES) {
            queue.poll()
        }
    }

    private fun calculatePercentile(queue: ConcurrentLinkedQueue<Long>, percentile: Double): Long {
        if (queue.isEmpty()) return 0L
        val list = queue.toList().sorted()
        val index = ((list.size - 1) * percentile).toInt()
        return list[index]
    }

    fun generateSummaryJson(): String {
        val durationMs = if (sessionEndTimeMs > sessionStartTimeMs) sessionEndTimeMs - sessionStartTimeMs else 0L
        val totalTokens = completedTokenCount.get()

        val rawPresRate = if (totalTokens > 0) rawPreservedBoundaryCount.get().toDouble() / totalTokens else 1.0
        val manualNativeRate = if (totalTokens > 0) nativeSuggestionTapCount.get().toDouble() / totalTokens else 0.0

        val totalRankedTaps = suggestionRank1Tap.get() + suggestionRank2Tap.get() + suggestionRank3Tap.get()
        val rank23Rate = if (totalRankedTaps > 0) {
            (suggestionRank2Tap.get() + suggestionRank3Tap.get()).toDouble() / totalRankedTaps
        } else 0.0

        val regretRate = if (totalTokens > 0) possibleCommitRegret.get().toDouble() / totalTokens else 0.0
        val backspaceAfterBoundaryRate = if (totalTokens > 0) backspaceWithin2sAfterBoundary.get().toDouble() / totalTokens else 0.0
        val compFailureRate = if (totalTokens > 0) compositionCancelCount.get().toDouble() / totalTokens else 0.0

        val df = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)

        val root = JSONObject().apply {
            put("schema_version", "aeris_alpha_observation_f1_3")
            put("target_hardware", "Nothing Phone 3 (A024)")
            put("session_start_iso", df.format(Date(sessionStartTimeMs)))
            put("session_end_iso", df.format(Date(if (sessionEndTimeMs > 0) sessionEndTimeMs else System.currentTimeMillis())))
            put("session_duration_ms", durationMs)
            put("session_duration_minutes", String.format(Locale.US, "%.1f", durationMs / 60000.0))

            // Primary Metrics
            put("REAL_HUMAN_COMPLETED_TOKEN_COUNT", totalTokens)
            put("TOTAL_KEY_EVENTS", totalKeyEvents.get())
            put("RAW_PRESERVED_BOUNDARY_COUNT", rawPreservedBoundaryCount.get())
            put("RAW_PRESERVATION_RATE", rawPresRate)

            put("NATIVE_SUGGESTION_VISIBLE_COUNT", nativeSuggestionVisibleCount.get())
            put("NATIVE_SUGGESTION_TAP_COUNT", nativeSuggestionTapCount.get())
            put("LATIN_SUGGESTION_TAP_COUNT", latinSuggestionTapCount.get())
            put("MANUAL_NATIVE_SELECTION_RATE", manualNativeRate)

            put("SUGGESTION_RANK_1_TAP", suggestionRank1Tap.get())
            put("SUGGESTION_RANK_2_TAP", suggestionRank2Tap.get())
            put("SUGGESTION_RANK_3_TAP", suggestionRank3Tap.get())
            put("RANK2_3_SELECTION_RATE", rank23Rate)

            put("BACKSPACE_WITHIN_2S_AFTER_BOUNDARY", backspaceWithin2sAfterBoundary.get())
            put("BACKSPACE_WITHIN_2S_AFTER_SUGGESTION_TAP", backspaceWithin2sAfterSuggestionTap.get())
            put("BACKSPACE_AFTER_BOUNDARY_RATE", backspaceAfterBoundaryRate)

            put("COMPOSITION_CANCEL_COUNT", compositionCancelCount.get())
            put("COMPOSITION_RESTART_COUNT", compositionRestartCount.get())
            put("COMPOSITION_FAILURE_RATE", compFailureRate)

            put("LANGUAGE_SWITCH_COUNT", languageSwitchCount.get())

            put("SPACE_BOUNDARY_COUNT", spaceBoundaryCount.get())
            put("PERIOD_BOUNDARY_COUNT", periodBoundaryCount.get())
            put("COMMA_BOUNDARY_COUNT", commaBoundaryCount.get())
            put("ENTER_BOUNDARY_COUNT", enterBoundaryCount.get())

            put("CRASH_COUNT", crashCount.get())
            put("ANR_COUNT", anrCount.get())

            // Friction Proxies
            val proxies = JSONObject().apply {
                put("POSSIBLE_UNWANTED_RAW_PRESERVATION", possibleUnwantedRawPreservation.get())
                put("POSSIBLE_WRONG_SUGGESTION", possibleWrongSuggestion.get())
                put("POSSIBLE_COMMIT_REGRET", possibleCommitRegret.get())
                put("POSSIBLE_TOUCH_FRICTION", possibleTouchFriction.get())
                put("COMMIT_REGRET_PROXY_RATE", regretRate)
            }
            put("friction_proxies", proxies)

            // Editor Contexts
            val editors = JSONObject().apply {
                editorContextCounts.forEach { (cat, count) ->
                    put(cat, count.get())
                }
            }
            put("editor_contexts", editors)

            // Latencies
            val latencies = JSONObject().apply {
                put("key_event_p50_ms", calculatePercentile(keyEventLatenciesMs, 0.50))
                put("key_event_p95_ms", calculatePercentile(keyEventLatenciesMs, 0.95))
                put("key_event_p99_ms", calculatePercentile(keyEventLatenciesMs, 0.99))
                put("candidate_update_p50_ms", calculatePercentile(candidateUpdateLatenciesMs, 0.50))
                put("candidate_update_p95_ms", calculatePercentile(candidateUpdateLatenciesMs, 0.95))
                put("candidate_update_p99_ms", calculatePercentile(candidateUpdateLatenciesMs, 0.99))
            }
            put("latency_metrics", latencies)
        }
        return root.toString(2)
    }
}

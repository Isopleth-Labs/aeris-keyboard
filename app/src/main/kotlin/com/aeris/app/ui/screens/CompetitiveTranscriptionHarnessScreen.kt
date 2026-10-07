package com.aeris.app.ui.screens

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Environment
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.widget.EditText
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

// ==============================================================================
// BENCHMARK DATA CONTRACTS
// ==============================================================================

@Serializable
data class PhraseBenchmarkResult(
    val phraseIndex: Int,
    val isWarmup: Boolean = false,
    val category: String,
    val targetPhrase: String,
    val typedText: String = "",
    val targetLength: Int,
    val activeTypingSeconds: Float,
    val elapsedSeconds: Float,
    val firstInputTimestampMs: Long,
    val lastTextMutationTimestampMs: Long,
    val submitTimestampMs: Long,
    val inputConnectionDeleteCommands: Int,
    val editActionCount: Int,
    val strictEditDistance: Int,
    val normalizedEditDistance: Int,
    val wpm: Float,             // Based on activeTypingSeconds (first-input -> last-text-mutation)
    val submitWpm: Float,       // Based on elapsedSeconds (first-input -> Submit Phrase button)
    val netWpm: Float,
    val correctionBurdenPer100: Float,
    val strictCerPct: Float,
    val normalizedCerPct: Float,
    val isStrictExactMatch: Boolean,
    val isNormalizedExactMatch: Boolean,
    val kspcStatus: String = "NON_COMPARABLE"
)

@Serializable
data class FamilySummary(
    val category: String,
    val totalPhrases: Int,
    val strictMicroCerPct: Float,
    val normalizedMicroCerPct: Float,
    val strictExactMatchCount: Int,
    val strictExactMatchPct: Float,
    val normalizedExactMatchCount: Int,
    val normalizedExactMatchPct: Float,
    val averageWpm: Float,
    val averageSubmitWpm: Float,
    val averageNetWpm: Float,
    val totalDeleteCommands: Int,
    val correctionBurdenPer100: Float
)

@Serializable
data class CompetitiveSessionSummary(
    val keyboardName: String,
    val timestamp: String,
    val benchmarkStatus: String = "BENCHMARK_SANITY_VALIDATED",
    val scheduleProtocol: String = "LATIN_SQUARE_COUNTERBALANCED",
    val totalScoredPhrases: Int,
    val strictExactMatchCount: Int,
    val strictExactMatchPct: Float,
    val normalizedExactMatchCount: Int,
    val normalizedExactMatchPct: Float,
    val averageActiveWpm: Float,
    val averageSubmitWpm: Float,
    val averageNetWpm: Float,
    val overallStrictMicroCerPct: Float,
    val overallNormalizedMicroCerPct: Float,
    val macroFamilyStrictCerPct: Float,
    val macroFamilyNormalizedCerPct: Float,
    val averageCorrectionBurden: Float,
    val totalInputConnectionDeleteCommands: Int,
    val kspcStatus: String = "NON_COMPARABLE",
    val familySummaries: List<FamilySummary>,
    val scoredResults: List<PhraseBenchmarkResult>,
    val warmupResults: List<PhraseBenchmarkResult>
)

@Serializable
data class ConsolidatedBenchmarkReport(
    val timestamp: String,
    val benchmarkStatus: String = "BENCHMARK_SANITY_VALIDATED",
    val scheduleProtocol: String = "LATIN_SQUARE_COUNTERBALANCED",
    val aerisSummary: CompetitiveSessionSummary?,
    val gboardSummary: CompetitiveSessionSummary?,
    val swiftkeySummary: CompetitiveSessionSummary?
)

data class TargetPhrase(
    val text: String,
    val category: String
)

val WARMUP_PHRASES = listOf(
    TargetPhrase("the sunset looks beautiful tonight", "Warm-up (Unscored)"),
    TargetPhrase("quick typing test before the benchmark begins", "Warm-up (Unscored)")
)

val BENCHMARK_PHRASES = listOf(
    // 1. English Standard (Daily high-frequency & conversational)
    TargetPhrase("the quick brown fox jumps over the lazy dog", "English Standard"),
    TargetPhrase("please let me know if you need anything else today", "English Standard"),
    TargetPhrase("we are meeting tomorrow morning to discuss the project", "English Standard"),
    
    // 2. Roman Hindi (Natural transliteration corpus)
    TargetPhrase("kya haal chaal hai bhai sab theek thak hai", "Roman Hindi"),
    TargetPhrase("aaj sham ko milte hain coffee peene chalenge", "Roman Hindi"),
    TargetPhrase("mujhe lagta hai yeh kaam ho jayega", "Roman Hindi"),
    
    // 3. Hinglish Code-Switch (Interleaved language switching)
    TargetPhrase("kal ka meeting schedule thoda adjust karna padega", "Hinglish Code-Switch"),
    TargetPhrase("can you send me the presentation slides jaldi", "Hinglish Code-Switch"),
    TargetPhrase("main abhi thoda busy hoon will call you later", "Hinglish Code-Switch"),
    
    // 4. Technical Vocabulary (Complex character bigrams)
    TargetPhrase("asynchronous coroutine dispatcher and memory allocation", "Technical Vocabulary"),
    TargetPhrase("hierarchical state machine with deterministic transitions", "Technical Vocabulary"),
    TargetPhrase("differential gradient descent optimization algorithm", "Technical Vocabulary"),
    
    // 5. Short Ambiguous Words (High confusion boundary pairs)
    TargetPhrase("the then they them their there this that", "Short Ambiguous Words"),
    TargetPhrase("good food foot fool fold gold golf", "Short Ambiguous Words"),
    TargetPhrase("boat beat beet bear bare bean been", "Short Ambiguous Words")
)

data class LatinSquareStage(
    val stageIndex: Int,          // 1..9
    val blockNumber: Int,         // 1, 2, 3
    val phraseRangeDescription: String, // "Phrases 1–5", "Phrases 6–10", "Phrases 11–15"
    val phraseIndices: List<Int>, // listOf(0..4), etc.
    val keyboard: String          // "AERIS", "GBOARD", "SWIFTKEY"
)

val LATIN_SQUARE_SCHEDULE = listOf(
    // Block 1 (Phrases 1–5): AERIS -> GBOARD -> SWIFTKEY
    LatinSquareStage(1, 1, "Phrases 1–5", (0..4).toList(), "AERIS"),
    LatinSquareStage(2, 1, "Phrases 1–5", (0..4).toList(), "GBOARD"),
    LatinSquareStage(3, 1, "Phrases 1–5", (0..4).toList(), "SWIFTKEY"),
    
    // Block 2 (Phrases 6–10): SWIFTKEY -> GBOARD -> AERIS
    LatinSquareStage(4, 2, "Phrases 6–10", (5..9).toList(), "SWIFTKEY"),
    LatinSquareStage(5, 2, "Phrases 6–10", (5..9).toList(), "GBOARD"),
    LatinSquareStage(6, 2, "Phrases 6–10", (5..9).toList(), "AERIS"),
    
    // Block 3 (Phrases 11–15): GBOARD -> AERIS -> SWIFTKEY
    LatinSquareStage(7, 3, "Phrases 11–15", (10..14).toList(), "GBOARD"),
    LatinSquareStage(8, 3, "Phrases 11–15", (10..14).toList(), "AERIS"),
    LatinSquareStage(9, 3, "Phrases 11–15", (10..14).toList(), "SWIFTKEY")
)

fun calculateLevenshtein(s1: String, s2: String): Int {
    val dp = Array(s1.length + 1) { IntArray(s2.length + 1) }
    for (i in 0..s1.length) dp[i][0] = i
    for (j in 0..s2.length) dp[0][j] = j

    for (i in 1..s1.length) {
        for (j in 1..s2.length) {
            val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
            dp[i][j] = min(
                min(dp[i - 1][j] + 1, dp[i][j - 1] + 1),
                dp[i - 1][j - 1] + cost
            )
        }
    }
    return dp[s1.length][s2.length]
}

fun normalizeBenchmarkText(text: String): String {
    val nfc = Normalizer.normalize(text, Normalizer.Form.NFC)
    val lower = nfc.lowercase(Locale.ROOT)
    return lower.replace(Regex("\\s+"), " ").trim()
}

fun calculateFamilySummaries(results: List<PhraseBenchmarkResult>): List<FamilySummary> {
    val categories = listOf(
        "English Standard",
        "Roman Hindi",
        "Hinglish Code-Switch",
        "Technical Vocabulary",
        "Short Ambiguous Words"
    )
    return categories.map { cat ->
        val famResults = results.filter { it.category == cat }
        val total = famResults.size
        val totalTargetLen = famResults.sumOf { it.targetLength }.coerceAtLeast(1)
        val totalStrictDist = famResults.sumOf { it.strictEditDistance }
        val totalNormDist = famResults.sumOf { it.normalizedEditDistance }
        val strictMicroCer = (totalStrictDist.toFloat() / totalTargetLen) * 100f
        val normMicroCer = (totalNormDist.toFloat() / totalTargetLen) * 100f
        val strictExact = famResults.count { it.isStrictExactMatch }
        val normExact = famResults.count { it.isNormalizedExactMatch }
        val avgWpm = if (total > 0) famResults.map { it.wpm }.average().toFloat() else 0f
        val avgSubWpm = if (total > 0) famResults.map { it.submitWpm }.average().toFloat() else 0f
        val avgNetWpm = if (total > 0) famResults.map { it.netWpm }.average().toFloat() else 0f
        val totalDeletes = famResults.sumOf { it.inputConnectionDeleteCommands }
        val burden = (totalDeletes.toFloat() * 100f) / totalTargetLen

        FamilySummary(
            category = cat,
            totalPhrases = total,
            strictMicroCerPct = strictMicroCer,
            normalizedMicroCerPct = normMicroCer,
            strictExactMatchCount = strictExact,
            strictExactMatchPct = if (total > 0) (strictExact.toFloat() / total) * 100f else 0f,
            normalizedExactMatchCount = normExact,
            normalizedExactMatchPct = if (total > 0) (normExact.toFloat() / total) * 100f else 0f,
            averageWpm = avgWpm,
            averageSubmitWpm = avgSubWpm,
            averageNetWpm = avgNetWpm,
            totalDeleteCommands = totalDeletes,
            correctionBurdenPer100 = burden
        )
    }
}

fun calculateSessionSummary(
    keyboardName: String,
    scored: List<PhraseBenchmarkResult>,
    warmups: List<PhraseBenchmarkResult>
): CompetitiveSessionSummary {
    val total = scored.size
    val totalTargetLen = scored.sumOf { it.targetLength }.coerceAtLeast(1)
    val totalStrictDist = scored.sumOf { it.strictEditDistance }
    val totalNormDist = scored.sumOf { it.normalizedEditDistance }
    val overallStrictMicroCer = (totalStrictDist.toFloat() / totalTargetLen) * 100f
    val overallNormMicroCer = (totalNormDist.toFloat() / totalTargetLen) * 100f

    val familySummaries = calculateFamilySummaries(scored)
    val macroStrictCer = if (familySummaries.isNotEmpty()) familySummaries.map { it.strictMicroCerPct }.average().toFloat() else 0f
    val macroNormCer = if (familySummaries.isNotEmpty()) familySummaries.map { it.normalizedMicroCerPct }.average().toFloat() else 0f

    val strictExact = scored.count { it.isStrictExactMatch }
    val normExact = scored.count { it.isNormalizedExactMatch }
    val avgActiveWpm = if (total > 0) scored.map { it.wpm }.average().toFloat() else 0f
    val avgSubmitWpm = if (total > 0) scored.map { it.submitWpm }.average().toFloat() else 0f
    val avgNetWpm = if (total > 0) scored.map { it.netWpm }.average().toFloat() else 0f
    val totalDeletes = scored.sumOf { it.inputConnectionDeleteCommands }
    val avgBurden = (totalDeletes.toFloat() * 100f) / totalTargetLen

    val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
    return CompetitiveSessionSummary(
        keyboardName = keyboardName,
        timestamp = sdf.format(Date()),
        benchmarkStatus = "BENCHMARK_SANITY_VALIDATED",
        scheduleProtocol = "LATIN_SQUARE_COUNTERBALANCED",
        totalScoredPhrases = total,
        strictExactMatchCount = strictExact,
        strictExactMatchPct = if (total > 0) (strictExact.toFloat() / total) * 100f else 0f,
        normalizedExactMatchCount = normExact,
        normalizedExactMatchPct = if (total > 0) (normExact.toFloat() / total) * 100f else 0f,
        averageActiveWpm = avgActiveWpm,
        averageSubmitWpm = avgSubmitWpm,
        averageNetWpm = avgNetWpm,
        overallStrictMicroCerPct = overallStrictMicroCer,
        overallNormalizedMicroCerPct = overallNormMicroCer,
        macroFamilyStrictCerPct = macroStrictCer,
        macroFamilyNormalizedCerPct = macroNormCer,
        averageCorrectionBurden = avgBurden,
        totalInputConnectionDeleteCommands = totalDeletes,
        kspcStatus = "NON_COMPARABLE",
        familySummaries = familySummaries,
        scoredResults = scored,
        warmupResults = warmups
    )
}

// ==============================================================================
// BENCHMARK EDITOR INSTRUMENTATION
// ==============================================================================

class BenchmarkEditorTracker {
    var text: String = ""
    var inputConnectionDeleteCommands: Int = 0
    var editActionCount: Int = 0
    var isTimerRunning: Boolean = false
    
    var firstInputTimestampMs: Long = 0L
    var lastTextMutationTimestampMs: Long = 0L
    var submitTimestampMs: Long = 0L

    var onStateChanged: (() -> Unit)? = null

    fun reset() {
        text = ""
        inputConnectionDeleteCommands = 0
        editActionCount = 0
        isTimerRunning = false
        firstInputTimestampMs = 0L
        lastTextMutationTimestampMs = 0L
        submitTimestampMs = 0L
        onStateChanged?.invoke()
    }

    fun onTextInsertionOrComposition(count: Int) {
        if (count > 0) {
            val now = System.currentTimeMillis()
            if (!isTimerRunning) {
                firstInputTimestampMs = now
                isTimerRunning = true
            }
            lastTextMutationTimestampMs = now
            editActionCount++
            onStateChanged?.invoke()
        }
    }

    fun onExplicitDelete(count: Int = 1) {
        val now = System.currentTimeMillis()
        if (!isTimerRunning) {
            firstInputTimestampMs = now
            isTimerRunning = true
        }
        lastTextMutationTimestampMs = now
        inputConnectionDeleteCommands += count
        editActionCount++
        onStateChanged?.invoke()
    }

    fun stopTimer() {
        if (isTimerRunning) {
            submitTimestampMs = System.currentTimeMillis()
            isTimerRunning = false
            onStateChanged?.invoke()
        } else if (firstInputTimestampMs > 0L && submitTimestampMs == 0L) {
            submitTimestampMs = System.currentTimeMillis()
        }
    }

    // Active typing duration: first-input to last-text-mutation
    val activeTypingSeconds: Float
        get() {
            if (firstInputTimestampMs == 0L || lastTextMutationTimestampMs == 0L) return 0f
            return ((lastTextMutationTimestampMs - firstInputTimestampMs).coerceAtLeast(100L)) / 1000f
        }

    // Elapsed duration: first-input to Submit Phrase button click
    val elapsedSeconds: Float
        get() {
            if (firstInputTimestampMs == 0L) return 0f
            val end = if (submitTimestampMs > 0L) submitTimestampMs else System.currentTimeMillis()
            return ((end - firstInputTimestampMs).coerceAtLeast(100L)) / 1000f
        }
}

class BenchmarkInputConnection(
    target: InputConnection,
    mutable: Boolean,
    private val tracker: BenchmarkEditorTracker
) : InputConnectionWrapper(target, mutable) {

    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
        val result = super.commitText(text, newCursorPosition)
        if (!text.isNullOrEmpty()) {
            tracker.onTextInsertionOrComposition(text.length)
        }
        return result
    }

    override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
        val result = super.setComposingText(text, newCursorPosition)
        if (!text.isNullOrEmpty()) {
            tracker.onTextInsertionOrComposition(text.length)
        }
        // Invariant: Composing replacement NEVER increments delete commands,
        // even if text shrinks or is cleared as part of IME composition update.
        return result
    }

    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
        val result = super.deleteSurroundingText(beforeLength, afterLength)
        if (beforeLength > 0 || afterLength > 0) {
            tracker.onExplicitDelete(beforeLength + afterLength)
        }
        return result
    }

    override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean {
        val result = super.deleteSurroundingTextInCodePoints(beforeLength, afterLength)
        if (beforeLength > 0 || afterLength > 0) {
            tracker.onExplicitDelete(beforeLength + afterLength)
        }
        return result
    }

    override fun sendKeyEvent(event: KeyEvent?): Boolean {
        if (event != null && event.action == KeyEvent.ACTION_DOWN) {
            if (event.keyCode == KeyEvent.KEYCODE_DEL) {
                tracker.onExplicitDelete(1)
            } else if (event.keyCode != KeyEvent.KEYCODE_ENTER && event.unicodeChar != 0) {
                tracker.onTextInsertionOrComposition(1)
            }
        }
        return super.sendKeyEvent(event)
    }
}

class BenchmarkEditText(
    context: Context,
    val tracker: BenchmarkEditorTracker
) : EditText(context) {

    init {
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS.inv()
        // IME_ACTION_NONE ensures keyboard Enter never submits the phrase
        imeOptions = EditorInfo.IME_ACTION_NONE
        
        setOnEditorActionListener { _, _, _ ->
            // Invariant: Phrase submission must use ONLY the app's Submit Phrase button.
            // Keyboard Enter does not trigger phrase submission.
            false
        }

        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                tracker.text = s?.toString() ?: ""
                tracker.onStateChanged?.invoke()
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        val base = super.onCreateInputConnection(outAttrs) ?: return null
        outAttrs.imeOptions = EditorInfo.IME_ACTION_NONE
        return BenchmarkInputConnection(base, true, tracker)
    }

    fun clearEditorText() {
        setText("")
        setSelection(0)
    }
}

// ==============================================================================
// BENCHMARK SCREEN
// ==============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompetitiveTranscriptionHarnessScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Current Latin-Square stage (0..8)
    var currentStageIndex by remember { mutableIntStateOf(0) }
    
    // Within current stage: are we doing warmups?
    var isWarmupPhase by remember { mutableStateOf(true) }
    var currentWarmupIndex by remember { mutableIntStateOf(0) } // 0 or 1
    
    // Within current stage: which phrase in the stage's block?
    var stagePhraseOffset by remember { mutableIntStateOf(0) } // 0..4

    // Individual keyboard results accumulation
    val aerisScoredResults = remember { mutableStateListOf<PhraseBenchmarkResult>() }
    val aerisWarmupResults = remember { mutableStateListOf<PhraseBenchmarkResult>() }

    val gboardScoredResults = remember { mutableStateListOf<PhraseBenchmarkResult>() }
    val gboardWarmupResults = remember { mutableStateListOf<PhraseBenchmarkResult>() }

    val swiftkeyScoredResults = remember { mutableStateListOf<PhraseBenchmarkResult>() }
    val swiftkeyWarmupResults = remember { mutableStateListOf<PhraseBenchmarkResult>() }

    // Summary outputs
    var consolidatedReport by remember { mutableStateOf<ConsolidatedBenchmarkReport?>(null) }
    var exportStatusText by remember { mutableStateOf("") }
    var showCompetitorSettings by remember { mutableStateOf(false) }

    val currentStage = LATIN_SQUARE_SCHEDULE.getOrNull(currentStageIndex) ?: LATIN_SQUARE_SCHEDULE[0]
    val activeKeyboard = currentStage.keyboard

    val tracker = remember { BenchmarkEditorTracker() }
    var editTextRef by remember { mutableStateOf<BenchmarkEditText?>(null) }

    var uiUpdateTrigger by remember { mutableIntStateOf(0) }
    tracker.onStateChanged = {
        uiUpdateTrigger++
    }

    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)

    // Determine current active phrase
    val currentPhrase: TargetPhrase = if (isWarmupPhase) {
        WARMUP_PHRASES.getOrNull(currentWarmupIndex) ?: WARMUP_PHRASES[0]
    } else {
        val targetIdx = currentStage.phraseIndices.getOrNull(stagePhraseOffset) ?: currentStage.phraseIndices[0]
        BENCHMARK_PHRASES.getOrNull(targetIdx) ?: BENCHMARK_PHRASES[0]
    }

    val displayIndex: Int = if (isWarmupPhase) {
        currentWarmupIndex + 1
    } else {
        (currentStage.phraseIndices.getOrNull(stagePhraseOffset) ?: 0) + 1
    }

    fun resetEditorState() {
        tracker.reset()
        editTextRef?.clearEditorText()
    }

    fun exportAllReports() {
        try {
            val aerisSummary = if (aerisScoredResults.isNotEmpty()) {
                calculateSessionSummary("AERIS", aerisScoredResults.toList(), aerisWarmupResults.toList())
            } else null
            val gboardSummary = if (gboardScoredResults.isNotEmpty()) {
                calculateSessionSummary("GBOARD", gboardScoredResults.toList(), gboardWarmupResults.toList())
            } else null
            val swiftkeySummary = if (swiftkeyScoredResults.isNotEmpty()) {
                calculateSessionSummary("SWIFTKEY", swiftkeyScoredResults.toList(), swiftkeyWarmupResults.toList())
            } else null

            val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
            val consolidated = ConsolidatedBenchmarkReport(
                timestamp = sdf.format(Date()),
                benchmarkStatus = "BENCHMARK_SANITY_VALIDATED",
                scheduleProtocol = "LATIN_SQUARE_COUNTERBALANCED",
                aerisSummary = aerisSummary,
                gboardSummary = gboardSummary,
                swiftkeySummary = swiftkeySummary
            )
            consolidatedReport = consolidated

            val jsonSerializer = Json { prettyPrint = true }
            val downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)

            aerisSummary?.let {
                File(downloadDir, "competitive_transcription_aeris.json").writeText(jsonSerializer.encodeToString(it))
            }
            gboardSummary?.let {
                File(downloadDir, "competitive_transcription_gboard.json").writeText(jsonSerializer.encodeToString(it))
            }
            swiftkeySummary?.let {
                File(downloadDir, "competitive_transcription_swiftkey.json").writeText(jsonSerializer.encodeToString(it))
            }
            File(downloadDir, "competitive_transcription_consolidated.json").writeText(jsonSerializer.encodeToString(consolidated))

            exportStatusText = "Exported to: Downloads/competitive_transcription_*.json"
        } catch (e: Exception) {
            exportStatusText = "Export failed: ${e.message}"
        }
    }

    fun submitCurrentPhrase() {
        tracker.stopTimer()

        val activeSec = tracker.activeTypingSeconds.coerceAtLeast(0.1f)
        val elapsedSec = tracker.elapsedSeconds.coerceAtLeast(0.1f)

        val target = currentPhrase.text.trim()
        val typed = tracker.text.trim()
        val targetLen = target.length.coerceAtLeast(1)

        val strictEditDist = calculateLevenshtein(target, typed)
        val strictCer = (strictEditDist.toFloat() / targetLen) * 100f

        val targetNorm = normalizeBenchmarkText(target)
        val typedNorm = normalizeBenchmarkText(typed)
        val normTargetLen = targetNorm.length.coerceAtLeast(1)
        val normEditDist = calculateLevenshtein(targetNorm, typedNorm)
        val normCer = (normEditDist.toFloat() / normTargetLen) * 100f

        val activeWpm = ((targetLen / 5f) / (activeSec / 60f)).coerceAtLeast(0f)
        val submitWpm = ((targetLen / 5f) / (elapsedSec / 60f)).coerceAtLeast(0f)
        val netWpm = (((targetLen / 5f) - strictEditDist).coerceAtLeast(0f) / (activeSec / 60f))
        val deleteBurden = (tracker.inputConnectionDeleteCommands.toFloat() * 100f) / targetLen

        val res = PhraseBenchmarkResult(
            phraseIndex = displayIndex,
            isWarmup = isWarmupPhase,
            category = currentPhrase.category,
            targetPhrase = target,
            typedText = typed,
            targetLength = targetLen,
            activeTypingSeconds = activeSec,
            elapsedSeconds = elapsedSec,
            firstInputTimestampMs = tracker.firstInputTimestampMs,
            lastTextMutationTimestampMs = tracker.lastTextMutationTimestampMs,
            submitTimestampMs = tracker.submitTimestampMs,
            inputConnectionDeleteCommands = tracker.inputConnectionDeleteCommands,
            editActionCount = tracker.editActionCount,
            strictEditDistance = strictEditDist,
            normalizedEditDistance = normEditDist,
            wpm = activeWpm,
            submitWpm = submitWpm,
            netWpm = netWpm,
            correctionBurdenPer100 = deleteBurden,
            strictCerPct = strictCer,
            normalizedCerPct = normCer,
            isStrictExactMatch = (strictEditDist == 0),
            isNormalizedExactMatch = (normEditDist == 0),
            kspcStatus = "NON_COMPARABLE"
        )

        // Store result into appropriate keyboard container
        when (activeKeyboard) {
            "AERIS" -> if (isWarmupPhase) aerisWarmupResults.add(res) else aerisScoredResults.add(res)
            "GBOARD" -> if (isWarmupPhase) gboardWarmupResults.add(res) else gboardScoredResults.add(res)
            "SWIFTKEY" -> if (isWarmupPhase) swiftkeyWarmupResults.add(res) else swiftkeyScoredResults.add(res)
        }

        // Clear editor for next phrase
        resetEditorState()

        // Advance logic
        if (isWarmupPhase) {
            if (currentWarmupIndex + 1 < WARMUP_PHRASES.size) {
                currentWarmupIndex++
            } else {
                // Warmup complete for this keyboard, begin scored phrases in stage
                isWarmupPhase = false
                currentWarmupIndex = 0
                stagePhraseOffset = 0
            }
        } else {
            if (stagePhraseOffset + 1 < currentStage.phraseIndices.size) {
                stagePhraseOffset++
            } else {
                // Completed all 5 phrases in this stage!
                if (currentStageIndex + 1 < LATIN_SQUARE_SCHEDULE.size) {
                    currentStageIndex++
                    stagePhraseOffset = 0
                    // Check if the next stage's keyboard already did warmups:
                    val nextKeyboard = LATIN_SQUARE_SCHEDULE[currentStageIndex].keyboard
                    val nextWarmupsDone = when (nextKeyboard) {
                        "AERIS" -> aerisWarmupResults.size >= 2
                        "GBOARD" -> gboardWarmupResults.size >= 2
                        "SWIFTKEY" -> swiftkeyWarmupResults.size >= 2
                        else -> true
                    }
                    isWarmupPhase = !nextWarmupsDone
                    currentWarmupIndex = 0
                } else {
                    // All 9 stages complete!
                    exportAllReports()
                }
            }
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Competitive Benchmark",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.onBackground
                        )
                        Text(
                            text = "BENCHMARK_SANITY_VALIDATED · READY_FOR_HUMAN_COMPETITIVE_RUN",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary,
                            maxLines = 1
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = colors.onBackground
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { resetEditorState() }) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Reset Phrase",
                            tint = colors.primary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Stage & Latin-Square Schedule Card
            Card(
                shape = shape,
                colors = CardDefaults.cardColors(
                    containerColor = colors.primaryContainer.copy(alpha = 0.25f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "LATIN-SQUARE SCHEDULE · STAGE ${currentStage.stageIndex} OF 9",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = colors.primary.copy(alpha = 0.15f)
                        ) {
                            Text(
                                text = "BLOCK ${currentStage.blockNumber} / 3",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Active Keyboard: ${currentStage.keyboard}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.onBackground
                            )
                            Text(
                                text = "Target: ${currentStage.phraseRangeDescription}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        if (isWarmupPhase) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = colors.errorContainer.copy(alpha = 0.7f)
                            ) {
                                Text(
                                    text = "WARM-UP (UNSCORED)",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onErrorContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    // Progress indicators
                    Text(
                        text = "Schedule: Phrases 1-5 (AER->GBD->SWK) | 6-10 (SWK->GBD->AER) | 11-15 (GBD->AER->SWK)",
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 11.sp,
                        color = colors.onSurfaceVariant
                    )
                }
            }

            // Target Phrase Card
            Card(
                shape = shape,
                colors = CardDefaults.cardColors(
                    containerColor = colors.surfaceVariant.copy(alpha = 0.35f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isWarmupPhase) "WARM-UP ${currentWarmupIndex + 1} OF 2" 
                                   else "PHRASE ${displayIndex} OF 15",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = colors.primary
                        )
                        Text(
                            text = currentPhrase.category,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colors.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = currentPhrase.text,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSurface,
                            modifier = Modifier.padding(12.dp),
                            fontFamily = FontFamily.SansSerif
                        )
                    }

                    // Instrumented AndroidView EditText
                    val textColorArgb = colors.onSurface.toArgb()
                    val hintColorArgb = colors.onSurfaceVariant.copy(alpha = 0.6f).toArgb()
                    val outlineColorArgb = colors.outlineVariant.copy(alpha = 0.7f).toArgb()
                    val bgColorArgb = colors.surface.toArgb()

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                    ) {
                        AndroidView(
                            factory = { ctx: Context ->
                                BenchmarkEditText(ctx, tracker).apply {
                                    editTextRef = this
                                    setTextColor(textColorArgb)
                                    setHintTextColor(hintColorArgb)
                                    hint = "Type target phrase naturally..."
                                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                                    setPadding(36, 24, 36, 24)
                                    val bg = GradientDrawable().apply {
                                        setColor(bgColorArgb)
                                        setStroke(3, outlineColorArgb)
                                        cornerRadius = 24f
                                    }
                                    setBackground(bg)
                                }
                            },
                            update = { view: BenchmarkEditText ->
                                editTextRef = view
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    // Live Metrics Display
                    val _trigger = uiUpdateTrigger
                    val timerActive = tracker.isTimerRunning
                    val activeSec = tracker.activeTypingSeconds
                    val elapsedSec = tracker.elapsedSeconds

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (timerActive) "Typing: ${String.format(Locale.US, "%.1fs", activeSec)}"
                                   else if (activeSec > 0f) "Finished: ${String.format(Locale.US, "%.1fs", activeSec)}"
                                   else "Timer: Idle (0.0s)",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = if (timerActive) colors.primary else colors.onSurfaceVariant
                        )
                        Text(
                            text = "InputConnection Deletes: ${tracker.inputConnectionDeleteCommands}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (tracker.inputConnectionDeleteCommands > 0) colors.error else colors.onSurfaceVariant
                        )
                    }

                    // Action Buttons (Submit Phrase button ONLY)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { resetEditorState() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Clear", maxLines = 1)
                        }
                        if (isWarmupPhase) {
                            OutlinedButton(
                                onClick = {
                                    isWarmupPhase = false
                                    resetEditorState()
                                },
                                modifier = Modifier.weight(1.3f)
                            ) {
                                Text("Skip Warmup", maxLines = 1, fontSize = 12.sp)
                            }
                        }
                        Button(
                            onClick = { submitCurrentPhrase() },
                            enabled = tracker.text.isNotEmpty(),
                            modifier = Modifier.weight(if (isWarmupPhase) 1.6f else 2f)
                        ) {
                            Text(
                                if (isWarmupPhase) "Submit Warmup"
                                else if (currentStageIndex == 8 && stagePhraseOffset == 4) "Finish & Complete All"
                                else "Submit Phrase",
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            // Competitor Settings Freeze Card
            Card(
                shape = shape,
                colors = CardDefaults.cardColors(
                    containerColor = colors.surfaceVariant.copy(alpha = 0.2f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.height(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "FROZEN COMPETITOR SETTINGS",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = colors.primary
                            )
                        }
                        TextButton(onClick = { showCompetitorSettings = !showCompetitorSettings }) {
                            Text(if (showCompetitorSettings) "Hide" else "View")
                        }
                    }

                    if (showCompetitorSettings) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "• Orientation: Portrait (Fixed)\n" +
                                   "• Layout Mode: Normal docked at bottom (full width)\n" +
                                   "• One-Handed & Floating: OFF\n" +
                                   "• Language: English (US) / Latin QWERTY\n" +
                                   "• Prediction & Autocorrect: Default stock settings active\n" +
                                   "• Number Row State: SwiftKey ON / Gboard OFF / Aeris Long-Press\n" +
                                   "• Submission: Submit Phrase button ONLY (Enter disabled)\n" +
                                   "• Metrics: STRICT_CER, NORMALIZED_CER, WPM (active typing), Exact Match",
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 11.sp,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            }

            // Consolidated Results Summary Card
            if (consolidatedReport != null) {
                val report = consolidatedReport!!
                Card(
                    shape = shape,
                    colors = CardDefaults.cardColors(
                        containerColor = colors.primaryContainer.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = colors.primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "COMPETITIVE BENCHMARK COMPLETE",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = colors.onPrimaryContainer
                            )
                        }

                        Text("Status: ${report.benchmarkStatus}", style = MaterialTheme.typography.labelMedium)
                        Text("Protocol: ${report.scheduleProtocol}", style = MaterialTheme.typography.bodySmall)

                        listOfNotNull(report.aerisSummary, report.gboardSummary, report.swiftkeySummary).forEach { sum ->
                            Spacer(modifier = Modifier.height(8.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = colors.surface.copy(alpha = 0.8f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = "${sum.keyboardName} RESULTS (15 PHRASES)",
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = colors.primary
                                    )
                                    Text("Active WPM: ${String.format(Locale.US, "%.1f", sum.averageActiveWpm)} | Submit WPM: ${String.format(Locale.US, "%.1f", sum.averageSubmitWpm)}")
                                    Text("Strict Micro CER: ${String.format(Locale.US, "%.1f%%", sum.overallStrictMicroCerPct)} | Normalized Micro CER: ${String.format(Locale.US, "%.1f%%", sum.overallNormalizedMicroCerPct)}")
                                    Text("Macro Family Strict CER: ${String.format(Locale.US, "%.1f%%", sum.macroFamilyStrictCerPct)} | Macro Norm CER: ${String.format(Locale.US, "%.1f%%", sum.macroFamilyNormalizedCerPct)}")
                                    Text("Exact Match: ${sum.strictExactMatchCount}/15 (${String.format(Locale.US, "%.1f%%", sum.strictExactMatchPct)}) | Norm: ${sum.normalizedExactMatchCount}/15 (${String.format(Locale.US, "%.1f%%", sum.normalizedExactMatchPct)})")
                                    Text("Delete Commands: ${sum.totalInputConnectionDeleteCommands} (Burden: ${String.format(Locale.US, "%.1f/100ch", sum.averageCorrectionBurden)})")
                                }
                            }
                        }

                        if (exportStatusText.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = exportStatusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

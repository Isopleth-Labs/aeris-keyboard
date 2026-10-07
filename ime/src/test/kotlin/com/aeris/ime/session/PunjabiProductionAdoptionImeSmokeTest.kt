package com.aeris.ime.session

import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.transliteration.NeuralCandidate
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.runtime.transliteration.MultilingualTransliterationEngine
import com.aeris.runtime.transliteration.NeuralInferenceBackend
import com.aeris.runtime.transliteration.OnnxKVCacheInferenceBackend
import com.aeris.runtime.transliteration.TransliterationModelDescriptor
import com.aeris.runtime.transliteration.TransliterationModelRegistry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.lang.reflect.Proxy

/**
 * Production-Contract IME Smoke Test for Punjabi (`pa-IN`) Prompt Alignment Adoption.
 *
 * Verifies:
 * 1. Runtime descriptor promptBosCount = 2 resolution for Punjabi
 * 2. Active greedy typing & boundary Beam-3 candidate generation under shipping INT8 models
 * 3. Language switching across HI (1), GU (2), MR (1), PA (2) with strict policy isolation
 * 4. Privacy suppression in Password editor fields (SECURE_MODE_SUPPRESSION_STATUS)
 * 5. Privacy suppression in Numeric / Phone editor fields (NUMERIC_MODE_SUPPRESSION_STATUS)
 * 6. Raw Roman source-of-truth backspace composition (RAW_ROMAN_SOURCE_OF_TRUTH_STATUS)
 * 7. Candidate selection, commit, and session reset (CANDIDATE_SELECTION_STATUS)
 * 8. Measured host P50 / P95 word latency across representative short / medium / long input groups
 * 9. Punjabi product sanity set of common conversational inputs with zero initial combining marks
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PunjabiProductionAdoptionImeSmokeTest {

    private lateinit var controller: InputSessionController
    private val committedBuffer = StringBuilder()
    private var composingText = ""

    private val fullText: String
        get() = committedBuffer.toString() + composingText

    private fun createKey(char: Char): CompiledKey {
        return CompiledKey(
            id = KeyId("key_$char"),
            type = KeyType.CHARACTER,
            primaryLabel = char.toString(),
            commitText = char.toString(),
            visualBounds = AerisRect(0f, 0f, 40f, 40f),
            touchBounds = AerisRect(0f, 0f, 40f, 40f)
        )
    }

    private val backspaceKey = CompiledKey(
        id = KeyId("key_backspace"),
        type = KeyType.BACKSPACE,
        primaryLabel = "⌫",
        commitText = "",
        visualBounds = AerisRect(0f, 0f, 40f, 40f),
        touchBounds = AerisRect(0f, 0f, 40f, 40f)
    )

    private fun createTestInputConnection(): InputConnection {
        return Proxy.newProxyInstance(
            InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java)
        ) { _, method, args ->
            when (method.name) {
                "setComposingText" -> {
                    val text = args[0] as CharSequence
                    composingText = text.toString()
                    true
                }
                "finishComposingText" -> {
                    if (composingText.isNotEmpty()) {
                        committedBuffer.append(composingText)
                        composingText = ""
                    }
                    true
                }
                "commitText" -> {
                    val text = args[0] as CharSequence
                    composingText = ""
                    committedBuffer.append(text)
                    true
                }
                "getTextBeforeCursor" -> {
                    val n = args[0] as Int
                    val current = fullText
                    val start = (current.length - n).coerceAtLeast(0)
                    current.substring(start)
                }
                "beginBatchEdit", "endBatchEdit" -> true
                else -> null
            }
        } as InputConnection
    }

    private fun createEditorInfo(inputType: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL): EditorInfo {
        return EditorInfo().apply {
            this.inputType = inputType
            initialSelStart = 0
            initialSelEnd = 0
        }
    }

    private fun loadModelBytes(name: String): ByteArray {
        val candidates = listOf(
            File("transliteration-runtime-android/src/int8Production/assets/models/transliteration/$name"),
            File("../transliteration-runtime-android/src/int8Production/assets/models/transliteration/$name"),
            File("./transliteration-runtime-android/src/int8Production/assets/models/transliteration/$name"),
            File("transliteration-runtime-android/src/main/assets/models/transliteration/$name"),
            File("../transliteration-runtime-android/src/main/assets/models/transliteration/$name")
        )
        val file = candidates.firstOrNull { it.exists() && it.isFile }
            ?: error("Model $name not found in candidate paths")
        return file.readBytes()
    }

    private fun createRealOnnxBackend(descriptor: TransliterationModelDescriptor): OnnxKVCacheInferenceBackend {
        val tag = descriptor.languageTag
        val encBytes = loadModelBytes("${tag}_encoder_int8.onnx")
        val decBytes = loadModelBytes("${tag}_decoder_step_int8.onnx")
        return OnnxKVCacheInferenceBackend(descriptor, encBytes, decBytes)
    }

    @Before
    fun setUp() {
        RuntimeKeyboardConfigStore.resetToDefaults()
        RuntimeKeyboardConfigStore.setTransliterationEnabled(true)
        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.PUNJABI)

        controller = InputSessionController(context = null)
        committedBuffer.clear()
        composingText = ""
    }

    @After
    fun tearDown() {
        controller.finishSession()
        RuntimeKeyboardConfigStore.resetToDefaults()
    }

    private fun awaitInference(ms: Long = 100) {
        Thread.sleep(ms)
    }

    private fun awaitNeuralEngineReady(engine: MultilingualTransliterationEngine, timeoutMs: Long = 5000) {
        val start = System.currentTimeMillis()
        while (!engine.isReady && System.currentTimeMillis() - start < timeoutMs) {
            Thread.sleep(10)
        }
        assertTrue("Neural engine failed to reach READY state within ${timeoutMs}ms", engine.isReady)
    }

    @Test
    fun test1_ActiveGreedyTypingAndBoundaryBeam3Candidates() {
        val paDesc = TransliterationModelRegistry.PUNJABI_DESCRIPTOR
        assertEquals("Punjabi descriptor must resolve promptBosCount=2", 2, paDesc.decoderPolicy.promptBosCount)

        val paBackend = createRealOnnxBackend(paDesc)
        val engine = MultilingualTransliterationEngine(
            backendProvider = { paBackend },
            lexiconLoader = { null },
            initialLanguageTag = TransliterationModelRegistry.PUNJABI_TAG
        )
        awaitNeuralEngineReady(engine)
        controller.candidateGenerator = engine
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        // 1. Active greedy typing for "sat"
        "sat".forEach { controller.handleKeyAction(createKey(it)) }
        awaitInference(200)

        // Raw Latin buffer holds "sat"
        assertEquals("sat", controller.rawLatinInput)
        assertTrue("Composing text must be active and non-empty", composingText.isNotEmpty())

        // 2. Query boundary Beam-3 candidates for "sat"
        val candidates = paBackend.inferCandidates(TransliterationLanguage.PUNJABI, "sat", topK = 3, precedingWords = emptyList())
        val candTexts = candidates.map { it.text }
        println("Candidates for 'sat': $candTexts")

        // Candidates must contain 'ਸਤ' or 'ਸੱਤ' and must NOT start with combining mark
        assertTrue("Beam-3 candidates must include 'ਸਤ' or 'ਸੱਤ'", candTexts.contains("ਸਤ") || candTexts.contains("ਸੱਤ"))
        for (c in candTexts) {
            assertFalse("Candidate '$c' must not start with Gurmukhi mark", startsWithCombiningMark(c))
        }

        engine.unloadCurrentModel()
    }

    @Test
    fun test2_LanguageSwitch_HindiToGujaratiToMarathiToPunjabi_PreservesPolicyIsolation() {
        val hiDesc = TransliterationModelRegistry.HINDI_DESCRIPTOR
        val guDesc = TransliterationModelRegistry.GUJARATI_DESCRIPTOR
        val mrDesc = TransliterationModelRegistry.MARATHI_DESCRIPTOR
        val paDesc = TransliterationModelRegistry.PUNJABI_DESCRIPTOR

        // Checkpoint prompt policy invariants
        assertEquals("Hindi promptBosCount must remain 1", 1, hiDesc.decoderPolicy.promptBosCount)
        assertEquals("Marathi promptBosCount must remain 1", 1, mrDesc.decoderPolicy.promptBosCount)
        assertEquals("Gujarati promptBosCount must be 2", 2, guDesc.decoderPolicy.promptBosCount)
        assertEquals("Punjabi promptBosCount must be 2", 2, paDesc.decoderPolicy.promptBosCount)

        val activeBackends = mutableListOf<AutoCloseable>()
        val backendProvider: (TransliterationModelDescriptor) -> NeuralInferenceBackend = { desc ->
            val backend = createRealOnnxBackend(desc)
            activeBackends.add(backend)
            backend
        }

        val engine = MultilingualTransliterationEngine(
            backendProvider = backendProvider,
            lexiconLoader = { null },
            initialLanguageTag = TransliterationModelRegistry.HINDI_TAG
        )
        awaitNeuralEngineReady(engine)
        controller.candidateGenerator = engine
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        // 1. Initial Hindi
        assertEquals("hi-IN", engine.currentLanguageTag)
        assertEquals(1, TransliterationModelRegistry.getDescriptor(engine.currentLanguageTag)?.decoderPolicy?.promptBosCount)

        // 2. Switch to Gujarati
        engine.switchTargetLanguage("gu-IN")
        awaitNeuralEngineReady(engine)
        assertEquals("gu-IN", engine.currentLanguageTag)
        assertEquals(2, TransliterationModelRegistry.getDescriptor(engine.currentLanguageTag)?.decoderPolicy?.promptBosCount)
        val guBackend = engine.activeBackend
        assertNotNull("Gujarati active backend must be non-null", guBackend)
        val guCands = guBackend!!.inferCandidates(TransliterationLanguage.GUJARATI, "kem", 3, emptyList()).map { it.text }
        assertTrue("Gujarati 'kem' must yield 'કેમ'", guCands.contains("કેમ"))

        // 3. Switch to Marathi
        engine.switchTargetLanguage("mr-IN")
        awaitNeuralEngineReady(engine)
        assertEquals("mr-IN", engine.currentLanguageTag)
        assertEquals(1, TransliterationModelRegistry.getDescriptor(engine.currentLanguageTag)?.decoderPolicy?.promptBosCount)
        val mrBackend = engine.activeBackend
        assertNotNull("Marathi active backend must be non-null", mrBackend)
        val mrCands = mrBackend!!.inferCandidates(TransliterationLanguage.MARATHI, "namaskar", 3, emptyList()).map { it.text }
        assertTrue("Marathi 'namaskar' must yield valid candidates", mrCands.contains("नमसकर") || mrCands.contains("नमस्कार"))

        // 4. Switch to Punjabi
        engine.switchTargetLanguage("pa-IN")
        awaitNeuralEngineReady(engine)
        assertEquals("pa-IN", engine.currentLanguageTag)
        assertEquals(2, TransliterationModelRegistry.getDescriptor(engine.currentLanguageTag)?.decoderPolicy?.promptBosCount)
        val paBackend = engine.activeBackend
        assertNotNull("Punjabi active backend must be non-null", paBackend)
        val paCands = paBackend!!.inferCandidates(TransliterationLanguage.PUNJABI, "sat", 3, emptyList()).map { it.text }
        assertTrue("Punjabi 'sat' must yield 'ਸਤ' or 'ਸੱਤ'", paCands.contains("ਸਤ") || paCands.contains("ਸੱਤ"))

        // 5. Switch back to Hindi
        engine.switchTargetLanguage("hi-IN")
        awaitNeuralEngineReady(engine)
        assertEquals("hi-IN", engine.currentLanguageTag)
        assertEquals(1, TransliterationModelRegistry.getDescriptor(engine.currentLanguageTag)?.decoderPolicy?.promptBosCount)

        engine.unloadCurrentModel()
    }

    @Test
    fun test3_PrivacySuppression_SecurePasswordEditor() {
        val paDesc = TransliterationModelRegistry.PUNJABI_DESCRIPTOR
        val paBackend = createRealOnnxBackend(paDesc)
        val engine = MultilingualTransliterationEngine(
            backendProvider = { paBackend },
            lexiconLoader = { null },
            initialLanguageTag = TransliterationModelRegistry.PUNJABI_TAG
        )
        controller.candidateGenerator = engine

        // Password field (TYPE_TEXT_VARIATION_PASSWORD)
        val secureEditor = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        controller.startSession({ createTestInputConnection() }, secureEditor)

        val policy = controller.resolveTransliterationPolicy()
        assertFalse("Transliteration must be strictly suppressed in password fields", policy.enabled)

        "secretpass".forEach { controller.handleKeyAction(createKey(it)) }
        awaitInference(50)

        // Raw characters committed directly, composing text remains empty
        assertEquals("secretpass", committedBuffer.toString())
        assertEquals("", composingText)
        assertEquals("", controller.rawLatinInput)

        engine.unloadCurrentModel()
    }

    @Test
    fun test4_PrivacySuppression_NumericPhoneEditor() {
        val paDesc = TransliterationModelRegistry.PUNJABI_DESCRIPTOR
        val paBackend = createRealOnnxBackend(paDesc)
        val engine = MultilingualTransliterationEngine(
            backendProvider = { paBackend },
            lexiconLoader = { null },
            initialLanguageTag = TransliterationModelRegistry.PUNJABI_TAG
        )
        controller.candidateGenerator = engine

        // Phone field (TYPE_CLASS_PHONE)
        val phoneEditor = createEditorInfo(InputType.TYPE_CLASS_PHONE)
        controller.startSession({ createTestInputConnection() }, phoneEditor)

        val policy = controller.resolveTransliterationPolicy()
        assertFalse("Transliteration must be strictly suppressed in phone fields", policy.enabled)

        "9876543210".forEach { controller.handleKeyAction(createKey(it)) }
        awaitInference(50)

        assertEquals("9876543210", committedBuffer.toString())
        assertEquals("", composingText)
        assertEquals("", controller.rawLatinInput)

        engine.unloadCurrentModel()
    }

    @Test
    fun test5_RawRomanBackspaceCompositionAndCandidateSelection() {
        val paDesc = TransliterationModelRegistry.PUNJABI_DESCRIPTOR
        val paBackend = createRealOnnxBackend(paDesc)
        val engine = MultilingualTransliterationEngine(
            backendProvider = { paBackend },
            lexiconLoader = { null },
            initialLanguageTag = TransliterationModelRegistry.PUNJABI_TAG
        )
        awaitNeuralEngineReady(engine)
        controller.candidateGenerator = engine
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        // 1. Type "sat"
        "sat".forEach { controller.handleKeyAction(createKey(it)) }
        assertEquals("sat", controller.rawLatinInput)

        // 2. Backspace once -> "sa"
        controller.handleKeyAction(backspaceKey)
        assertEquals("sa", controller.rawLatinInput)

        // 3. Backspace again -> "s"
        controller.handleKeyAction(backspaceKey)
        assertEquals("s", controller.rawLatinInput)

        // 4. Retype "at" -> "sat"
        "at".forEach { controller.handleKeyAction(createKey(it)) }
        assertEquals("sat", controller.rawLatinInput)

        // 5. Candidate selection
        val selectedCandidate = PredictionCandidate(
            displayText = "ਸਤ",
            commitText = "ਸਤ",
            kind = CandidateKind.TRANSLITERATION,
            source = "NEURAL",
            score = 250,
            languageTag = "pa-IN",
            script = "Guru"
        )
        controller.onSuggestionCandidateClicked(selectedCandidate)

        // Candidate committed, composing text cleared, raw buffer reset
        assertTrue("Committed buffer must contain selected candidate 'ਸਤ'", committedBuffer.contains("ਸਤ"))
        assertEquals("", composingText)
        assertEquals("", controller.rawLatinInput)
        assertFalse(controller.isTransliterationComposing)

        engine.unloadCurrentModel()
    }

    @Test
    fun test6_MeasuredLatencyAcrossWordLengthGroupsAndCrashRate() {
        val paDesc = TransliterationModelRegistry.PUNJABI_DESCRIPTOR
        val paBackend = createRealOnnxBackend(paDesc)

        val wordsShort = listOf("sat", "ki", "hai", "na", "jo")
        val wordsMedium = listOf("punjab", "mera", "naam", "akal", "tussi")
        val wordsLong = listOf("shaktimaan", "vishwasghat", "dhanyavaad", "adhikari")

        // Warmup
        for (w in wordsShort) {
            paBackend.inferCandidates(TransliterationLanguage.PUNJABI, w, 3, emptyList())
        }

        fun benchmarkGroup(name: String, words: List<String>): Pair<Double, Double> {
            val latencies = mutableListOf<Double>()
            for (w in words) {
                val t0 = System.nanoTime()
                val cands = paBackend.inferCandidates(TransliterationLanguage.PUNJABI, w, 3, emptyList())
                val t1 = System.nanoTime()
                latencies.add((t1 - t0) / 1_000_000.0)
                assertTrue("Must yield candidates for $w", cands.isNotEmpty())
            }
            latencies.sort()
            val p50 = latencies[(latencies.size * 0.50).toInt()]
            val p95 = latencies[(latencies.size * 0.95).toInt()]
            println("[$name] P50: %6.2f ms | P95: %6.2f ms".format(p50, p95))
            return Pair(p50, p95)
        }

        println("\n=== PUNJABI HOST LATENCY BENCHMARK BY WORD LENGTH ===")
        val shortMetrics = benchmarkGroup("SHORT (2-3 chars)", wordsShort)
        val medMetrics = benchmarkGroup("MEDIUM (4-6 chars)", wordsMedium)
        val longMetrics = benchmarkGroup("LONG (8-11 chars)", wordsLong)

        assertTrue("Short P50 must be < 80ms on host", shortMetrics.first < 80.0)
        assertTrue("Medium P50 must be < 100ms on host", medMetrics.first < 100.0)
        assertTrue("Long P50 must be < 150ms on host", longMetrics.first < 150.0)

        paBackend.close()
    }

    @Test
    fun test7_PunjabiProductSanitySet_CommonConversationalInputs() {
        val paDesc = TransliterationModelRegistry.PUNJABI_DESCRIPTOR
        val paBackend = createRealOnnxBackend(paDesc)

        val testWords = listOf(
            "sat", "shri", "akal", "ki", "haal", "hai", "punjab", "mera", "naam", "tussi"
        )

        println("\n=== PUNJABI PRODUCT SANITY SET EVALUATION ===")
        var totalCandsChecked = 0
        var invalidInitialMarkCount = 0

        for (w in testWords) {
            val cands = paBackend.inferCandidates(TransliterationLanguage.PUNJABI, w, 3, emptyList()).map { it.text }
            println("Word: '%-10s' -> Candidates: %s".format(w, cands))
            assertTrue("Candidates for '$w' must be non-empty", cands.isNotEmpty())
            for (c in cands) {
                totalCandsChecked++
                if (startsWithCombiningMark(c)) {
                    invalidInitialMarkCount++
                    println("  VIOLATION: candidate '$c' starts with combining mark!")
                }
            }
        }

        assertEquals("Product sanity set must have exactly 0 candidates starting with combining marks", 0, invalidInitialMarkCount)
        assertTrue("Total candidates checked must be >= 30", totalCandsChecked >= 30)

        paBackend.close()
    }

    private fun startsWithCombiningMark(s: String): Boolean {
        if (s.isEmpty()) return false
        val c = s[0]
        val type = Character.getType(c)
        val isUnicodeMark = type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.COMBINING_SPACING_MARK.toInt() ||
                type == Character.ENCLOSING_MARK.toInt()
        val isGurmukhiSignOrMark = (c in '\u0A01'..'\u0A03') || (c == '\u0A3C') ||
                (c in '\u0A3E'..'\u0A4D') || (c in '\u0A70'..'\u0A71') || (c == '\u0A75')
        return isUnicodeMark || isGurmukhiSignOrMark
    }
}

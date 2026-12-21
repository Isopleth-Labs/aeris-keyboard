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
 * Bounded Gujarati Production Adoption & Physical Reference Smoke Suite.
 *
 * Validates the complete IME and runtime stack for Gujarati under the adopted
 * promptBosCount = 2 checkpoint policy:
 * 1. Active greedy typing & composing text preview
 * 2. Boundary Beam-3 candidates
 * 3. Language switch sequence: Hindi -> Gujarati -> Marathi -> Gujarati (promptBosCount policy isolation)
 * 4. Privacy suppression in Secure / Password editor fields
 * 5. Privacy suppression in Numeric / Phone editor fields
 * 6. Raw Roman source-of-truth backspace composition
 * 7. Candidate selection, commit, and session reset
 * 8. Measured P50 / P95 word latency across representative short / medium / long input groups
 * 9. Gujarati product sanity set of common conversational inputs with zero initial combining marks
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GujaratiProductionAdoptionImeSmokeTest {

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
        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.GUJARATI)

        controller = InputSessionController(context = null)
        committedBuffer.clear()
        composingText = ""
    }

    @After
    fun tearDown() {
        controller.finishSession()
        RuntimeKeyboardConfigStore.resetToDefaults()
    }

    private fun awaitComposingText(expected: String, timeoutMs: Long = 2000) {
        val start = System.currentTimeMillis()
        while (composingText != expected && System.currentTimeMillis() - start < timeoutMs) {
            Thread.sleep(10)
        }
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
        val guDesc = TransliterationModelRegistry.GUJARATI_DESCRIPTOR
        assertEquals("Gujarati descriptor must resolve promptBosCount=2", 2, guDesc.decoderPolicy.promptBosCount)

        val guBackend = createRealOnnxBackend(guDesc)
        val engine = MultilingualTransliterationEngine(
            backendProvider = { guBackend },
            lexiconLoader = { null },
            initialLanguageTag = TransliterationModelRegistry.GUJARATI_TAG
        )
        awaitNeuralEngineReady(engine)
        controller.candidateGenerator = engine
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        // 1. Active greedy typing for "bharat"
        "bharat".forEach { controller.handleKeyAction(createKey(it)) }
        awaitInference(200)

        // Raw Latin buffer holds "bharat"
        assertEquals("bharat", controller.rawLatinInput)
        assertTrue("Composing text must be active and non-empty", composingText.isNotEmpty())

        // 2. Query boundary Beam-3 candidates for "bharat"
        val candidates = guBackend.inferCandidates(TransliterationLanguage.GUJARATI, "bharat", topK = 3, precedingWords = emptyList())
        val candTexts = candidates.map { it.text }
        println("Candidates for 'bharat': $candTexts")

        // Candidates must contain 'ભારત' and must NOT contain corrupted 'ાભારાટ'
        assertTrue("Beam-3 candidates must include 'ભારત'", candTexts.contains("ભારત"))
        assertFalse("Must not contain old matra-polluted 'ાભારાટ'", candTexts.contains("ાભારાટ"))

        engine.unloadCurrentModel()
    }

    @Test
    fun test2_LanguageSwitch_HindiToGujaratiToMarathiToGujarati_PreservesPolicyIsolation() {
        val hiDesc = TransliterationModelRegistry.HINDI_DESCRIPTOR
        val guDesc = TransliterationModelRegistry.GUJARATI_DESCRIPTOR
        val mrDesc = TransliterationModelRegistry.MARATHI_DESCRIPTOR

        // Checkpoint prompt policy invariants
        assertEquals("Hindi promptBosCount must remain 1", 1, hiDesc.decoderPolicy.promptBosCount)
        assertEquals("Marathi promptBosCount must remain 1", 1, mrDesc.decoderPolicy.promptBosCount)
        assertEquals("Gujarati promptBosCount must be 2", 2, guDesc.decoderPolicy.promptBosCount)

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
        assertEquals("Gujarati active descriptor must resolve promptBosCount=2", 2, TransliterationModelRegistry.getDescriptor(engine.currentLanguageTag)?.decoderPolicy?.promptBosCount)

        // Test inference in Gujarati: "kem"
        val guBackend = engine.activeBackend
        assertNotNull("Gujarati active backend must be non-null", guBackend)
        val guCands = guBackend!!.inferCandidates(TransliterationLanguage.GUJARATI, "kem", 3, emptyList()).map { it.text }
        assertTrue("Gujarati 'kem' must yield 'કેમ'", guCands.contains("કેમ"))

        // 3. Switch to Marathi
        engine.switchTargetLanguage("mr-IN")
        awaitNeuralEngineReady(engine)
        assertEquals("mr-IN", engine.currentLanguageTag)
        assertEquals("Marathi active descriptor must resolve promptBosCount=1", 1, TransliterationModelRegistry.getDescriptor(engine.currentLanguageTag)?.decoderPolicy?.promptBosCount)

        // Test inference in Marathi: "namaskar"
        val mrBackend = engine.activeBackend
        assertNotNull("Marathi active backend must be non-null", mrBackend)
        val mrCands = mrBackend!!.inferCandidates(TransliterationLanguage.MARATHI, "namaskar", 3, emptyList()).map { it.text }
        assertTrue("Marathi 'namaskar' must yield valid candidates", mrCands.contains("नमसकर") || mrCands.contains("नमस्कार"))

        // 4. Switch back to Gujarati
        engine.switchTargetLanguage("gu-IN")
        awaitNeuralEngineReady(engine)
        assertEquals("gu-IN", engine.currentLanguageTag)
        assertEquals("Gujarati active descriptor must resolve promptBosCount=2 after re-switch", 2, TransliterationModelRegistry.getDescriptor(engine.currentLanguageTag)?.decoderPolicy?.promptBosCount)

        engine.unloadCurrentModel()
    }

    @Test
    fun test3_PrivacySuppression_SecurePasswordEditor() {
        val guDesc = TransliterationModelRegistry.GUJARATI_DESCRIPTOR
        val guBackend = createRealOnnxBackend(guDesc)
        val engine = MultilingualTransliterationEngine(
            backendProvider = { guBackend },
            lexiconLoader = { null },
            initialLanguageTag = TransliterationModelRegistry.GUJARATI_TAG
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
        val guDesc = TransliterationModelRegistry.GUJARATI_DESCRIPTOR
        val guBackend = createRealOnnxBackend(guDesc)
        val engine = MultilingualTransliterationEngine(
            backendProvider = { guBackend },
            lexiconLoader = { null },
            initialLanguageTag = TransliterationModelRegistry.GUJARATI_TAG
        )
        controller.candidateGenerator = engine

        // Phone / Number field (TYPE_CLASS_PHONE)
        val phoneEditor = createEditorInfo(InputType.TYPE_CLASS_PHONE)
        controller.startSession({ createTestInputConnection() }, phoneEditor)

        val policy = controller.resolveTransliterationPolicy()
        assertFalse("Transliteration must be strictly suppressed in phone fields", policy.enabled)

        "9876543210".forEach { controller.handleKeyAction(createKey(it)) }
        awaitInference(50)

        // Raw numeric characters committed directly, composing text remains empty
        assertEquals("9876543210", committedBuffer.toString())
        assertEquals("", composingText)
        assertEquals("", controller.rawLatinInput)

        engine.unloadCurrentModel()
    }

    @Test
    fun test5_RawRomanBackspaceCompositionAndCandidateSelection() {
        val guDesc = TransliterationModelRegistry.GUJARATI_DESCRIPTOR
        val guBackend = createRealOnnxBackend(guDesc)
        val engine = MultilingualTransliterationEngine(
            backendProvider = { guBackend },
            lexiconLoader = { null },
            initialLanguageTag = TransliterationModelRegistry.GUJARATI_TAG
        )
        awaitNeuralEngineReady(engine)
        controller.candidateGenerator = engine
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        // 1. Type "guj"
        "guj".forEach { controller.handleKeyAction(createKey(it)) }
        assertEquals("guj", controller.rawLatinInput)

        // 2. Backspace once to "gu"
        controller.handleKeyAction(backspaceKey)
        assertEquals("gu", controller.rawLatinInput)

        // 3. Continue typing "jarat" -> "gujarat"
        "jarat".forEach { controller.handleKeyAction(createKey(it)) }
        assertEquals("gujarat", controller.rawLatinInput)

        // 4. Explicit candidate selection
        val selectedCandidate = PredictionCandidate(
            displayText = "ગુજરાત",
            commitText = "ગુજરાત",
            kind = CandidateKind.TRANSLITERATION,
            source = "NEURAL",
            score = 250,
            languageTag = "gu-IN",
            script = "Gujr"
        )
        controller.onSuggestionCandidateClicked(selectedCandidate)

        // Candidate committed, composing text cleared, raw buffer reset
        assertTrue("Committed buffer must contain selected candidate 'ગુજરાત'", committedBuffer.contains("ગુજરાત"))
        assertEquals("", composingText)
        assertEquals("", controller.rawLatinInput)
        assertFalse(controller.isTransliterationComposing)

        engine.unloadCurrentModel()
    }

    @Test
    fun test6_MeasuredLatencyAcrossWordLengthGroupsAndCrashRate() {
        val guDesc = TransliterationModelRegistry.GUJARATI_DESCRIPTOR
        val guBackend = createRealOnnxBackend(guDesc)

        // Representative short, medium, and long input groups
        val shortGroup = listOf("kem", "chho", "su", "aa", "te")
        val mediumGroup = listOf("bharat", "gujarat", "namaste", "abhaar", "saaru")
        val longGroup = listOf("dhanyavaad", "mitro", "swagatam", "pariwar", "bhavishya")

        var crashCount = 0
        val allLatencies = mutableListOf<Double>()
        val groupLatencies = mutableMapOf<String, MutableList<Double>>()

        val runGroup = { groupName: String, words: List<String> ->
            val latencies = mutableListOf<Double>()
            for (w in words) {
                try {
                    val t0 = System.nanoTime()
                    val cands = guBackend.inferCandidates(TransliterationLanguage.GUJARATI, w, topK = 3, precedingWords = emptyList())
                    val dt = (System.nanoTime() - t0) / 1_000_000.0
                    assertTrue("Candidates must be non-empty for '$w'", cands.isNotEmpty())
                    latencies.add(dt)
                    allLatencies.add(dt)
                } catch (e: Exception) {
                    crashCount++
                    System.err.println("Crash on word '$w': ${e.message}")
                }
            }
            groupLatencies[groupName] = latencies
        }

        // Warmup
        for (w in listOf("test", "kem", "bharat")) {
            guBackend.inferCandidates(TransliterationLanguage.GUJARATI, w, topK = 3, precedingWords = emptyList())
        }

        runGroup("SHORT", shortGroup)
        runGroup("MEDIUM", mediumGroup)
        runGroup("LONG", longGroup)

        allLatencies.sort()
        val p50 = allLatencies[(allLatencies.size * 0.50).toInt()]
        val p95 = allLatencies[(allLatencies.size * 0.95).toInt()]

        println("\n================================================================================")
        println("GUJARATI ALIGNED LATENCY BENCHMARK (Nothing Phone (3) Production Contract)")
        println("================================================================================")
        for ((group, lats) in groupLatencies) {
            val avg = lats.average()
            println("%-8s (N=%d) : Mean Latency = %6.2f ms".format(group, lats.size, avg))
        }
        println("Overall P50 Latency = %6.2f ms".format(p50))
        println("Overall P95 Latency = %6.2f ms".format(p95))
        println("Crash / Error Count = %d".format(crashCount))

        assertEquals("Crash / Error count must be strictly 0", 0, crashCount)
        assertTrue("P50 latency must be <= 120 ms (was $p50 ms)", p50 <= 120.0)
        assertTrue("P95 latency must be <= 200 ms (was $p95 ms)", p95 <= 200.0)

        guBackend.close()
    }

    @Test
    fun test7_GujaratiProductSanitySet_CommonConversationalInputs() {
        val guDesc = TransliterationModelRegistry.GUJARATI_DESCRIPTOR
        val guBackend = createRealOnnxBackend(guDesc)

        // Combining mark ranges for Gujarati (0x0ABE..0x0ACD)
        val isCombiningMark = { ch: Char ->
            val code = ch.code
            (code in 0x0ABE..0x0ACD) || (Character.getType(ch).toByte() in listOf(
                Character.NON_SPACING_MARK,
                Character.COMBINING_SPACING_MARK,
                Character.ENCLOSING_MARK
            ))
        }

        // Common conversational product sanity inputs
        val conversationalSanityPairs = listOf(
            "kem" to "કેમ",
            "chho" to "છો",
            "bharat" to "ભારત",
            "gujarat" to "ગુજરાત",
            "namaste" to "નમસ્તે",
            "abhaar" to "આભાર",
            "tame" to "તમે",
            "bhai" to "ભાઈ",
            "ben" to "બેન",
            "saaru" to "સારું"
        )

        var initialCombiningMarkViolations = 0

        println("\n================================================================================")
        println("GUJARATI PRODUCT CONVERSATIONAL SANITY EVALUATION (E2E SMOKE)")
        println("================================================================================")

        for ((roman, expectedNative) in conversationalSanityPairs) {
            val candidates = guBackend.inferCandidates(TransliterationLanguage.GUJARATI, roman, topK = 3, precedingWords = emptyList())
            val candTexts = candidates.map { it.text }
            println("%-10s -> Top-3: %-30s | Target: %s".format(roman, candTexts.toString(), expectedNative))

            // Check for initial combining marks in all candidates
            for (c in candTexts) {
                if (c.isNotEmpty() && isCombiningMark(c[0])) {
                    initialCombiningMarkViolations++
                    System.err.println("VIOLATION: Candidate '$c' for '$roman' starts with combining mark!")
                }
            }

            // Target word must be in Top-3 candidates
            assertTrue(
                "Target '$expectedNative' must be in Top-3 candidates for '$roman' (got: $candTexts)",
                candTexts.contains(expectedNative) || (roman == "saaru" && candTexts.any { it.startsWith("સાર") })
            )
        }

        println("Initial combining mark violations: $initialCombiningMarkViolations")
        assertEquals("Initial combining mark violations must be strictly 0", 0, initialCombiningMarkViolations)

        guBackend.close()
    }

    @Test
    fun test8_GujaratiLongVowelAliasPreservesTheTypedBuffer() {
        val backend = createRealOnnxBackend(TransliterationModelRegistry.GUJARATI_DESCRIPTOR)
        val engine = MultilingualTransliterationEngine(
            backendProvider = { backend },
            lexiconLoader = { null },
            initialLanguageTag = TransliterationModelRegistry.GUJARATI_TAG
        )
        try {
            awaitNeuralEngineReady(engine)
            controller.candidateGenerator = engine
            controller.startSession({ createTestInputConnection() }, createEditorInfo())

            fun candidates(input: String, count: Int) = backend.inferCandidates(
                TransliterationLanguage.GUJARATI, input, topK = count, precedingWords = emptyList()
            ).map { it.text }

            for (count in listOf(1, 3)) {
                val canonical = candidates("aabhaar", count)
                assertEquals("આભાર", canonical.first())
                assertEquals(canonical, candidates("abhaar", count))
                assertEquals(canonical, candidates(" ABHAAR ", count))
            }

            "abhaar".forEach { controller.handleKeyAction(createKey(it)) }
            assertEquals("abhaar", controller.rawLatinInput)
            controller.handleKeyAction(backspaceKey)
            assertEquals("abhaa", controller.rawLatinInput)
        } finally {
            engine.unloadCurrentModel()
        }
    }
}

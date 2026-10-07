package com.aeris.app

import android.content.Context
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.transliteration.TransliterationInferenceRequest
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.core.model.transliteration.TransliterationPolicyReason
import com.aeris.ime.session.InputSessionController
import com.aeris.runtime.transliteration.ModelLoadingState
import com.aeris.runtime.transliteration.MultilingualTransliterationEngine
import com.aeris.runtime.transliteration.OnnxKVCacheInferenceBackend
import com.aeris.runtime.transliteration.PRODUCTION_NEURAL_BACKEND
import com.aeris.runtime.transliteration.PRODUCTION_BEAM_ALPHA
import com.aeris.runtime.transliteration.ProductionTransliterationEngineFactory
import com.aeris.runtime.transliteration.TransliterationModelRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import com.aeris.core.model.session.ShiftState
import com.aeris.core.model.session.LayerType
import com.aeris.core.model.capitalization.ManualShiftState
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.lang.reflect.Proxy

/**
 * Authoritative Real IME Production End-to-End Test Suite.
 *
 * Runs on reference physical device (Nothing Phone 3, A024).
 * Enforces production runtime invariants across the full IME stack without instantiating backend directly:
 *
 * 1. IME_PRODUCTION_BACKEND_ASSERTION: ProductionTransliterationEngineFactory wires ONNX_INT8_KV_CPU
 * 2. IME_ROMAN_SOURCE_STATE: Keystroke routing updates raw Latin input buffer
 * 3. IME_NATIVE_COMPOSING_STATE: Neural candidate generator emits native Indic script candidates
 * 4. IME_CANDIDATE_SELECTION: Candidate acceptance commits native text and resets cleanly
 * 5. IME_EDITING_SEMANTICS: Backspace correctly rolls back composition without desync
 * 6. IME_LANGUAGE_SWITCH: Seamless target language transition with non-blocking model residency
 * 7. IME_SECURE_FIELD_SUPPRESSION: Numeric & password editors strictly suppress transliteration
 * 8. IME_RAW_ROMAN_FALLBACK: Disabled transliteration preserves verbatim Latin typing
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ImeProductionE2ETest {

    private lateinit var appContext: Context
    private lateinit var neuralEngine: MultilingualTransliterationEngine
    private lateinit var sessionController: InputSessionController

    private val committedBuffer = StringBuilder()
    private var composingText = ""

    private val fullText: String
        get() = committedBuffer.toString() + composingText

    private fun createCharKey(char: Char): CompiledKey = CompiledKey(
        id = KeyId("key_$char"),
        type = KeyType.CHARACTER,
        primaryLabel = char.toString(),
        commitText = char.toString(),
        visualBounds = AerisRect(0f, 0f, 40f, 40f),
        touchBounds = AerisRect(0f, 0f, 40f, 40f)
    )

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
                "deleteSurroundingText" -> {
                    val before = args[0] as Int
                    if (committedBuffer.isNotEmpty()) {
                        val len = committedBuffer.length
                        val del = before.coerceAtMost(len)
                        committedBuffer.delete(len - del, len)
                    }
                    true
                }
                "getTextBeforeCursor" -> {
                    val n = args[0] as Int
                    val current = fullText
                    val start = (current.length - n).coerceAtLeast(0)
                    current.substring(start)
                }
                "getCursorCapsMode" -> {
                    val reqModes = args[0] as Int
                    android.text.TextUtils.getCapsMode(fullText, fullText.length, reqModes)
                }
                "beginBatchEdit", "endBatchEdit" -> true
                else -> null
            }
        } as InputConnection
    }

    private fun typeLayoutChar(char: Char) {
        val layout = sessionController.renderState.value.layout
        val key = layout.allKeys.firstOrNull {
            it.type == KeyType.CHARACTER && it.primaryLabel.equals(char.toString(), ignoreCase = true)
        } ?: createCharKey(char)
        sessionController.handleKeyAction(key)
    }

    private fun createEditorInfo(inputTypeFlags: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL): EditorInfo {
        return EditorInfo().apply {
            inputType = inputTypeFlags
            initialSelStart = 0
            initialSelEnd = 0
        }
    }

    private fun awaitNeuralEngineReady(engine: MultilingualTransliterationEngine, timeoutMs: Long = 10000) {
        val start = System.currentTimeMillis()
        while (!engine.isReady && System.currentTimeMillis() - start < timeoutMs) {
            Thread.sleep(50)
        }
        assertTrue("Neural engine must be ready within $timeoutMs ms", engine.isReady)
    }

    @Before
    fun setUp() {
        appContext = InstrumentationRegistry.getInstrumentation().targetContext
        RuntimeKeyboardConfigStore.resetToDefaults()
        RuntimeKeyboardConfigStore.setTransliterationEnabled(true)
        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.HINDI)

        neuralEngine = ProductionTransliterationEngineFactory.createProductionEngine(appContext)
        awaitNeuralEngineReady(neuralEngine)

        sessionController = InputSessionController(context = appContext)
        sessionController.candidateGenerator = neuralEngine

        committedBuffer.clear()
        composingText = ""
    }

    @After
    fun tearDown() {
        sessionController.finishSession()
        neuralEngine.unloadCurrentModel()
        RuntimeKeyboardConfigStore.resetToDefaults()
    }

    @Test
    fun state1_IME_PRODUCTION_BACKEND_ASSERTION() {
        println(">>> EXECUTING STATE 1: IME_PRODUCTION_BACKEND_ASSERTION ...")
        assertNotNull("Neural engine must not be null", neuralEngine)
        assertTrue("Neural engine must be in READY state", neuralEngine.isReady)

        val activeBackend = neuralEngine.activeBackend
        assertNotNull("Active backend must be initialized", activeBackend)
        assertTrue(
            "Production backend MUST be OnnxKVCacheInferenceBackend, but got ${activeBackend!!::class.java.name}",
            activeBackend is OnnxKVCacheInferenceBackend
        )
        assertEquals("ONNX_INT8_KV_CPU", PRODUCTION_NEURAL_BACKEND)
        assertEquals(0.5, PRODUCTION_BEAM_ALPHA, 0.0)
        println("IME_PRODUCTION_BACKEND_ASSERTION = PASS")
    }

    @Test
    fun state2_IME_ROMAN_SOURCE_STATE() {
        println(">>> EXECUTING STATE 2: IME_ROMAN_SOURCE_STATE ...")
        sessionController.startSession({ createTestInputConnection() }, createEditorInfo())

        // Type 'n', 'a', 'm', 'a', 's', 't', 'e'
        "namaste".forEach { c ->
            sessionController.handleKeyAction(createCharKey(c))
        }

        assertEquals("namaste", sessionController.rawLatinInput)
        println("IME_ROMAN_SOURCE_STATE = PASS")
    }

    @Test
    fun state3_IME_NATIVE_COMPOSING_STATE() {
        println(">>> EXECUTING STATE 3: IME_NATIVE_COMPOSING_STATE ...")
        sessionController.startSession({ createTestInputConnection() }, createEditorInfo())

        // Type 'n', 'a', 'm', 'a', 's', 't', 'e'
        "namaste".forEach { c ->
            sessionController.handleKeyAction(createCharKey(c))
        }

        // Wait for async neural inference and candidate delivery
        val start = System.currentTimeMillis()
        var hasDevanagari = false
        while (System.currentTimeMillis() - start < 5000) {
            val text = composingText
            if (text.isNotEmpty() && text.any { it in '\u0900'..'\u097F' }) {
                hasDevanagari = true
                break
            }
            Thread.sleep(50)
        }

        assertTrue("Composing text must contain Devanagari characters: '$composingText'", hasDevanagari)
        println("Active Composing Text: $composingText")
        println("IME_NATIVE_COMPOSING_STATE = PASS")
    }

    @Test
    fun state4_IME_CANDIDATE_SELECTION() {
        println(">>> EXECUTING STATE 4: IME_CANDIDATE_SELECTION ...")
        sessionController.startSession({ createTestInputConnection() }, createEditorInfo())

        "namaste".forEach { c ->
            sessionController.handleKeyAction(createCharKey(c))
        }

        Thread.sleep(300)

        // Select transliteration candidate
        val selectedCandidate = PredictionCandidate(
            displayText = "नमस्ते",
            commitText = "नमस्ते",
            kind = com.aeris.core.model.prediction.CandidateKind.TRANSLITERATION,
            source = "NEURAL_HYBRID",
            score = 99,
            languageTag = "hi",
            script = "Deva"
        )
        sessionController.onSuggestionCandidateClicked(selectedCandidate)

        assertTrue("Committed buffer must contain accepted candidate: '$committedBuffer'", committedBuffer.contains("नमस्ते"))
        assertEquals("Composing text must be cleared after acceptance", "", composingText)
        assertFalse("Engine should no longer be composing", sessionController.isTransliterationComposing)
        println("Committed buffer: $committedBuffer")
        println("IME_CANDIDATE_SELECTION = PASS")
    }

    @Test
    fun state5_IME_EDITING_SEMANTICS() {
        println(">>> EXECUTING STATE 5: IME_EDITING_SEMANTICS ...")
        sessionController.startSession({ createTestInputConnection() }, createEditorInfo())

        "kar".forEach { c ->
            sessionController.handleKeyAction(createCharKey(c))
        }
        assertEquals("kar", sessionController.rawLatinInput)

        // Backspace 'r' -> "ka"
        sessionController.handleKeyAction(backspaceKey)
        assertEquals("ka", sessionController.rawLatinInput)
        assertTrue("Composing text must still be active", composingText.isNotEmpty())

        // Backspace 'a' -> "k"
        sessionController.handleKeyAction(backspaceKey)
        assertEquals("k", sessionController.rawLatinInput)

        // Backspace 'k' -> empty
        sessionController.handleKeyAction(backspaceKey)
        assertEquals("", sessionController.rawLatinInput)
        assertEquals("", composingText)
        assertFalse("Engine must be in empty state", sessionController.isTransliterationComposing)
        println("IME_EDITING_SEMANTICS = PASS")
    }

    @Test
    fun state6_IME_LANGUAGE_SWITCH() {
        println(">>> EXECUTING STATE 6: IME_LANGUAGE_SWITCH ...")
        sessionController.startSession({ createTestInputConnection() }, createEditorInfo())

        // Switch to Marathi
        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.MARATHI)
        neuralEngine.switchTargetLanguage(TransliterationModelRegistry.MARATHI_TAG)
        awaitNeuralEngineReady(neuralEngine)

        assertEquals(TransliterationModelRegistry.MARATHI_TAG, neuralEngine.currentLanguageTag)
        assertTrue(neuralEngine.activeBackend is OnnxKVCacheInferenceBackend)

        // Switch to Gujarati
        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.GUJARATI)
        neuralEngine.switchTargetLanguage(TransliterationModelRegistry.GUJARATI_TAG)
        awaitNeuralEngineReady(neuralEngine)

        assertEquals(TransliterationModelRegistry.GUJARATI_TAG, neuralEngine.currentLanguageTag)
        assertTrue(neuralEngine.activeBackend is OnnxKVCacheInferenceBackend)

        // Switch back to Hindi
        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.HINDI)
        neuralEngine.switchTargetLanguage(TransliterationModelRegistry.HINDI_TAG)
        awaitNeuralEngineReady(neuralEngine)

        assertEquals(TransliterationModelRegistry.HINDI_TAG, neuralEngine.currentLanguageTag)
        assertTrue(neuralEngine.activeBackend is OnnxKVCacheInferenceBackend)
        println("IME_LANGUAGE_SWITCH = PASS")
    }

    @Test
    fun state7_IME_SECURE_FIELD_SUPPRESSION() {
        println(">>> EXECUTING STATE 7: IME_SECURE_FIELD_SUPPRESSION ...")

        // 1. Numeric Field
        val numericEditor = createEditorInfo(InputType.TYPE_CLASS_NUMBER)
        sessionController.startSession({ createTestInputConnection() }, numericEditor)

        val numericPolicy = sessionController.resolveTransliterationPolicy()
        assertFalse("Transliteration MUST be disabled in numeric field", numericPolicy.enabled)
        assertEquals(TransliterationPolicyReason.SUPPRESSED_BY_EDITOR_MODE, numericPolicy.reason)
        sessionController.finishSession()

        // 2. Password Field
        val passwordEditor = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        sessionController.startSession({ createTestInputConnection() }, passwordEditor)

        val passwordPolicy = sessionController.resolveTransliterationPolicy()
        assertFalse("Transliteration MUST be disabled in password field", passwordPolicy.enabled)
        assertEquals(TransliterationPolicyReason.SUPPRESSED_BY_EDITOR_MODE, passwordPolicy.reason)
        sessionController.finishSession()

        // 3. Phone Field
        val phoneEditor = createEditorInfo(InputType.TYPE_CLASS_PHONE)
        sessionController.startSession({ createTestInputConnection() }, phoneEditor)

        val phonePolicy = sessionController.resolveTransliterationPolicy()
        assertFalse("Transliteration MUST be disabled in phone field", phonePolicy.enabled)
        assertEquals(TransliterationPolicyReason.SUPPRESSED_BY_EDITOR_MODE, phonePolicy.reason)
        sessionController.finishSession()

        println("IME_SECURE_FIELD_SUPPRESSION = PASS")
    }

    @Test
    fun state8_IME_RAW_ROMAN_FALLBACK() {
        println(">>> EXECUTING STATE 8: IME_RAW_ROMAN_FALLBACK ...")
        // Disable transliteration
        RuntimeKeyboardConfigStore.setTransliterationEnabled(false)

        sessionController.startSession({ createTestInputConnection() }, createEditorInfo())
        val policy = sessionController.resolveTransliterationPolicy()
        assertFalse("Policy must be disabled when config is false", policy.enabled)
        assertEquals(TransliterationPolicyReason.DISABLED_BY_USER_CONFIG, policy.reason)

        // Type "hello"
        "hello".forEach { c ->
            sessionController.handleKeyAction(createCharKey(c))
        }

        // Verbatim Roman committed
        assertEquals("hello", committedBuffer.toString())
        assertEquals("", composingText)
        println("Verbatim committed text: $committedBuffer")
        println("IME_RAW_ROMAN_FALLBACK = PASS")
    }

    @Test
    fun state9_ACTIVE_TYPING_USES_GREEDY() = runBlocking {
        println(">>> EXECUTING STATE 9: ACTIVE_TYPING_USES_GREEDY ...")
        val req = TransliterationInferenceRequest(
            sessionGeneration = 1L,
            compositionRevision = 1L,
            requestSequence = 1L,
            targetLanguage = TransliterationLanguage.HINDI,
            rawLatinInput = "namaste",
            topK = 1
        )
        val result = neuralEngine.generateCandidates(req)
        assertEquals("Active typing topK=1 must yield exactly 1 candidate", 1, result.candidates.size)
        assertTrue("Active typing candidate text must not be empty", result.candidates[0].text.isNotEmpty())
        println("Active typing greedy candidate: ${result.candidates[0].text}")
        println("ACTIVE_TYPING_USES_GREEDY = PASS")
    }

    @Test
    fun state10_WORD_BOUNDARY_USES_BEAM3_ALPHA05() = runBlocking {
        println(">>> EXECUTING STATE 10: WORD_BOUNDARY_USES_BEAM3_ALPHA05 ...")
        val desc = TransliterationModelRegistry.getDescriptor(TransliterationModelRegistry.HINDI_TAG)!!
        assertEquals("Beam width must be 3", 3, desc.decoderPolicy.beamWidth)
        assertEquals("Length normalization alpha must be 0.5", 0.5, desc.decoderPolicy.lengthPenaltyAlpha, 0.0)
        assertEquals("Max decode length must be 16", 16, desc.decoderPolicy.maxDecodeLen)

        val req = TransliterationInferenceRequest(
            sessionGeneration = 1L,
            compositionRevision = 1L,
            requestSequence = 2L,
            targetLanguage = TransliterationLanguage.HINDI,
            rawLatinInput = "namaste",
            topK = 3
        )
        val result = neuralEngine.generateCandidates(req)
        assertTrue("Word boundary Beam-3 candidate generation must return candidates", result.candidates.isNotEmpty())
        println("Word boundary Beam-3 alpha=0.5 candidates: ${result.candidates.map { it.text }}")
        println("WORD_BOUNDARY_USES_BEAM3_ALPHA05 = PASS")
    }

    @Test
    fun state11_MULTILINGUAL_SWITCH_PHYSICAL_SMOKE() {
        println(">>> EXECUTING STATE 11: MULTILINGUAL_SWITCH_PHYSICAL_SMOKE ...")
        // Configure fixture: explicitly enable all 5 languages for full cycle
        RuntimeKeyboardConfigStore.setEnabledLanguages(listOf("en-US", "hi-IN", "mr-IN", "gu-IN", "pa-IN"))
        RuntimeKeyboardConfigStore.setCurrentLanguage("en-US")

        sessionController.startSession({ createTestInputConnection() }, createEditorInfo())
        assertEquals("en-US", sessionController.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals("English (US)", sessionController.renderState.value.layout.allKeys.find { it.type == KeyType.SPACE }?.primaryLabel)

        val globeKey = CompiledKey(
            id = KeyId("key_globe"),
            type = KeyType.LANGUAGE_SWITCH,
            primaryLabel = "🌐",
            visualBounds = AerisRect(0f, 0f, 40f, 40f),
            touchBounds = AerisRect(0f, 0f, 40f, 40f),
            longPressVariants = listOf("en-US", "hi-IN", "mr-IN", "gu-IN", "pa-IN")
        )

        // 1. Globe tap: English -> Hindi
        sessionController.handleKeyAction(globeKey)
        assertEquals("hi-IN", sessionController.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals(LayoutPresetId.HINDI_TRANSLITERATION, sessionController.renderState.value.presetId)
        assertEquals("हिन्दी", sessionController.renderState.value.layout.allKeys.find { it.type == KeyType.SPACE }?.primaryLabel)
        assertEquals(TransliterationLanguage.HINDI, sessionController.activeTransliterationLanguage)

        // Type 'n', 'a', 'm' in Hindi
        "nam".forEach { c -> sessionController.handleKeyAction(createCharKey(c)) }
        assertEquals("nam", sessionController.rawLatinInput)

        // 2. Globe tap: Hindi -> Marathi (active composition flushed atomically)
        sessionController.handleKeyAction(globeKey)
        assertEquals("mr-IN", sessionController.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals(LayoutPresetId.AERIS_DEFAULT, sessionController.renderState.value.presetId)
        assertEquals("मराठी", sessionController.renderState.value.layout.allKeys.find { it.type == KeyType.SPACE }?.primaryLabel)
        assertEquals(TransliterationLanguage.MARATHI, sessionController.activeTransliterationLanguage)
        assertFalse("Old Hindi composition must be finalized and reset", sessionController.isTransliterationComposing)

        // Type 'k', 'a', 'r' in Marathi
        "kar".forEach { c -> sessionController.handleKeyAction(createCharKey(c)) }
        assertEquals("kar", sessionController.rawLatinInput)

        // 3. Globe tap: Marathi -> Gujarati
        sessionController.handleKeyAction(globeKey)
        assertEquals("gu-IN", sessionController.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals(LayoutPresetId.AERIS_DEFAULT, sessionController.renderState.value.presetId)
        assertEquals("ગુજરાતી", sessionController.renderState.value.layout.allKeys.find { it.type == KeyType.SPACE }?.primaryLabel)
        assertEquals(TransliterationLanguage.GUJARATI, sessionController.activeTransliterationLanguage)
        assertFalse("Old Marathi composition must be finalized and reset", sessionController.isTransliterationComposing)

        // Type 'k', 'e', 'm' in Gujarati
        "kem".forEach { c -> sessionController.handleKeyAction(createCharKey(c)) }
        assertEquals("kem", sessionController.rawLatinInput)

        // 4. Globe tap: Gujarati -> Punjabi
        sessionController.handleKeyAction(globeKey)
        assertEquals("pa-IN", sessionController.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals(LayoutPresetId.AERIS_DEFAULT, sessionController.renderState.value.presetId)
        assertEquals("ਪੰਜਾਬੀ", sessionController.renderState.value.layout.allKeys.find { it.type == KeyType.SPACE }?.primaryLabel)
        assertEquals(TransliterationLanguage.PUNJABI, sessionController.activeTransliterationLanguage)
        assertFalse("Old Gujarati composition must be finalized and reset", sessionController.isTransliterationComposing)

        // Type 's', 'a', 't' in Punjabi
        "sat".forEach { c -> sessionController.handleKeyAction(createCharKey(c)) }
        assertEquals("sat", sessionController.rawLatinInput)

        // 5. Globe tap: Punjabi -> English
        sessionController.handleKeyAction(globeKey)
        assertEquals("en-US", sessionController.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals(LayoutPresetId.AERIS_DEFAULT, sessionController.renderState.value.presetId)
        assertEquals("English (US)", sessionController.renderState.value.layout.allKeys.find { it.type == KeyType.SPACE }?.primaryLabel)
        assertFalse("Old Punjabi composition must be finalized and reset", sessionController.isTransliterationComposing)

        // 6. Direct picker selection: Hindi -> Punjabi
        sessionController.switchToLanguage("hi-IN")
        assertEquals("hi-IN", sessionController.renderState.value.layoutOptions.activeLanguageTag)
        sessionController.switchToLanguage("pa-IN")
        assertEquals("pa-IN", sessionController.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals(TransliterationLanguage.PUNJABI, sessionController.activeTransliterationLanguage)
        assertEquals("ਪੰਜਾਬੀ", sessionController.renderState.value.layout.allKeys.find { it.type == KeyType.SPACE }?.primaryLabel)

        // 7. Direct picker selection: Punjabi -> Gujarati
        sessionController.switchToLanguage("gu-IN")
        assertEquals("gu-IN", sessionController.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals(TransliterationLanguage.GUJARATI, sessionController.activeTransliterationLanguage)
        assertEquals("ગુજરાતી", sessionController.renderState.value.layout.allKeys.find { it.type == KeyType.SPACE }?.primaryLabel)

        // 8. Keypad suppression: Switch in numeric editor must be ignored
        val numericEditor = createEditorInfo(InputType.TYPE_CLASS_NUMBER)
        sessionController.startSession({ createTestInputConnection() }, numericEditor)
        sessionController.cycleNextLanguage()
        assertEquals("gu-IN", sessionController.renderState.value.layoutOptions.activeLanguageTag)
        sessionController.switchToLanguage("hi-IN")
        assertEquals("gu-IN", sessionController.renderState.value.layoutOptions.activeLanguageTag)

        println("MULTILINGUAL_SWITCH_PHYSICAL_SMOKE = PASS")
    }

    @Test
    fun state12_FIRST_RUN_ONBOARDING_AND_IME_SETUP_SMOKE() {
        println(">>> EXECUTING STATE 12: FIRST_RUN_ONBOARDING_AND_IME_SETUP_SMOKE ...")
        val context = appContext

        // 1. AndroidImeSystemManager on physical device
        val systemManager = com.aeris.app.setup.AndroidImeSystemManager(context)
        val componentName = systemManager.getAerisComponentName()
        assertEquals(context.packageName, componentName.packageName)
        assertEquals("com.aeris.ime.service.AerisInputMethodService", componentName.className)

        // Verify enable intent
        val enableIntent = systemManager.createEnableIntent()
        assertEquals(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS, enableIntent.action)
        assertTrue(
            "Intent must have FLAG_ACTIVITY_NEW_TASK",
            (enableIntent.flags and android.content.Intent.FLAG_ACTIVITY_NEW_TASK) != 0
        )

        // 2. Physical device preferences
        val prefs = com.aeris.app.setup.SharedPreferencesOnboardingPreferences(context)
        prefs.reset()
        assertFalse("Clean state hasSeenWelcome must be false", prefs.hasSeenWelcome)
        assertFalse("Clean state hasCompletedInitialSetup must be false", prefs.hasCompletedInitialSetup)

        // 3. ImeSetupTracker initial state derivation
        val tracker = com.aeris.app.setup.ImeSetupTracker(systemManager, prefs)
        assertTrue("Unseen welcome must route to onboarding", tracker.shouldShowOnboarding())

        // 4. Test Skip flow
        tracker.skipToSettings()
        assertTrue("hasSeenWelcome must be true after Skip", prefs.hasSeenWelcome)
        assertFalse("hasCompletedInitialSetup must be false after Skip", prefs.hasCompletedInitialSetup)
        assertFalse("Skip must prevent re-forcing onboarding", tracker.shouldShowOnboarding())

        // 5. Test Start Using Aeris flow
        tracker.markStartedUsingAeris()
        assertTrue("hasSeenWelcome must be true after completion", prefs.hasSeenWelcome)
        assertTrue("hasCompletedInitialSetup must be true after completion", prefs.hasCompletedInitialSetup)
        assertFalse(tracker.shouldShowOnboarding())

        // 6. Reset prefs after test clean up
        prefs.reset()

        println("FIRST_RUN_ONBOARDING_AND_IME_SETUP_SMOKE = PASS")
    }

    @Test
    fun state13_BACKSPACE_HOLD_REPEAT_AND_SWIPE_DELETE_SMOKE() {
        println(">>> EXECUTING STATE 13: BACKSPACE_HOLD_REPEAT_AND_SWIPE_DELETE_SMOKE ...")
        sessionController.startSession({ createTestInputConnection() }, createEditorInfo())

        val layout = sessionController.renderState.value.layout
        val bsKey = layout.allKeys.first { it.type == KeyType.BACKSPACE }
        val cx = bsKey.touchBounds.centerX
        val cy = bsKey.touchBounds.centerY
        val surfaceW = layout.bounds.width
        val surfaceH = layout.bounds.height

        // 1. Quick tap -> exactly one deletion
        committedBuffer.clear()
        committedBuffer.append("abcdef")
        sessionController.onTouchDown(x = cx, y = cy, width = surfaceW, height = surfaceH, density = 1.0f)
        Thread.sleep(80)
        sessionController.onTouchUp(x = cx, y = cy, density = 1.0f)
        Thread.sleep(50)
        assertEquals("Quick tap must delete exactly one character", "abcde", committedBuffer.toString())

        // 2. ~450ms hold -> repeat begins (first tick at ~400ms)
        committedBuffer.clear()
        committedBuffer.append("abcdefgh")
        sessionController.onTouchDown(x = cx, y = cy, width = surfaceW, height = surfaceH, density = 1.0f)
        Thread.sleep(450)
        assertTrue("Repeat flag must be set after 450ms hold", sessionController.hasRepeatedDuringCurrentHold)
        val repeatCountAt450 = sessionController.completedRepeatCount
        assertTrue("Repeat count must be at least 1 at 450ms, got $repeatCountAt450", repeatCountAt450 >= 1)
        sessionController.onTouchUp(x = cx, y = cy, density = 1.0f)
        Thread.sleep(50)

        // 3. Sustained hold -> repeat count / interval demonstrates acceleration
        committedBuffer.clear()
        committedBuffer.append("0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ") // 36 chars
        val startHoldTime = System.currentTimeMillis()
        val timestamps = mutableListOf<Long>()
        val counts = mutableListOf<Int>()

        sessionController.onTouchDown(x = cx, y = cy, width = surfaceW, height = surfaceH, density = 1.0f)

        // Sample at ~550ms (~1-2 repeats)
        Thread.sleep(550)
        timestamps.add(System.currentTimeMillis() - startHoldTime)
        counts.add(sessionController.completedRepeatCount)

        // Sample at ~1000ms (~5-6 repeats, enters 75ms stage)
        Thread.sleep(450)
        timestamps.add(System.currentTimeMillis() - startHoldTime)
        counts.add(sessionController.completedRepeatCount)

        // Sample at ~1500ms (~10+ repeats, enters 50ms stage)
        Thread.sleep(500)
        timestamps.add(System.currentTimeMillis() - startHoldTime)
        counts.add(sessionController.completedRepeatCount)

        val finalHoldRepeatCount = sessionController.completedRepeatCount
        sessionController.onTouchUp(x = cx, y = cy, density = 1.0f)

        println("Acceleration Samples: timestamps=$timestamps, counts=$counts, finalCount=$finalHoldRepeatCount")
        assertTrue("Repeats must progress through hold: counts=$counts", counts[1] > counts[0] && counts[2] > counts[1])
        assertTrue("Final repeat count after ~1.5s should be >= 8, was $finalHoldRepeatCount", finalHoldRepeatCount >= 8)

        // 4. Release -> immediate stop with zero trailing deletion
        val textAfterRelease = committedBuffer.toString()
        Thread.sleep(400)
        assertEquals("Buffer must remain unchanged after release", textAfterRelease, committedBuffer.toString())

        // 5. Swipe-left before repeat threshold -> word delete only, zero normal character tap delete
        committedBuffer.clear()
        committedBuffer.append("word1 word2 ")
        sessionController.onTouchDown(x = cx, y = cy, width = surfaceW, height = surfaceH, density = 1.0f)
        Thread.sleep(100) // well before 400ms repeat threshold
        sessionController.onTouchMove(x = cx - 35f, y = cy, density = 1.0f) // -35dp crosses -20dp threshold
        assertTrue("Must transfer to swipe-delete", sessionController.hasTransferredToSwipeDelete)
        sessionController.onTouchUp(x = cx - 35f, y = cy, density = 1.0f)
        Thread.sleep(100)
        assertEquals("Swipe-delete must delete word without trailing char delete", "word1 ", committedBuffer.toString())

        // 6. Swipe-left after repeat began -> repeat cancels and does not resume
        committedBuffer.clear()
        committedBuffer.append("first second ")
        sessionController.onTouchDown(x = cx, y = cy, width = surfaceW, height = surfaceH, density = 1.0f)
        Thread.sleep(450) // repeat starts
        val repeatsBeforeSwipe = sessionController.completedRepeatCount
        assertTrue("Must have repeated before swipe", repeatsBeforeSwipe >= 1)
        sessionController.onTouchMove(x = cx - 35f, y = cy, density = 1.0f)
        assertTrue("Must transfer to swipe-delete", sessionController.hasTransferredToSwipeDelete)
        val repeatsImmediatelyAfterSwipe = sessionController.completedRepeatCount
        Thread.sleep(300) // stationary after swipe
        assertEquals("Repeat must not resume after transfer to swipe", repeatsImmediatelyAfterSwipe, sessionController.completedRepeatCount)
        sessionController.onTouchUp(x = cx - 35f, y = cy, density = 1.0f)
        Thread.sleep(100)

        // 7. Roman transliteration composition remains coherent
        sessionController.switchToLanguage("hi-IN")
        "nam".forEach { c -> sessionController.handleKeyAction(createCharKey(c)) }
        assertEquals("nam", sessionController.rawLatinInput)
        sessionController.executeCanonicalBackspace()
        assertEquals("na", sessionController.rawLatinInput)
        sessionController.executeCanonicalBackspace()
        assertEquals("n", sessionController.rawLatinInput)
        sessionController.executeCanonicalBackspace()
        assertEquals("", sessionController.rawLatinInput)
        assertFalse(sessionController.isTransliterationComposing)

        // 8. Supplementary emoji deletion remains safe
        committedBuffer.clear()
        committedBuffer.append("test😀")
        sessionController.executeCanonicalBackspace()
        assertEquals("Supplementary emoji 😀 must be deleted atomically", "test", committedBuffer.toString())

        // 9. Extended grapheme cluster deletion check
        committedBuffer.clear()
        committedBuffer.append("a👍🏽")
        sessionController.executeCanonicalBackspace()
        // Modifier decomposed first
        assertEquals("Skin tone modifier decomposed", "a👍", committedBuffer.toString())
        sessionController.executeCanonicalBackspace()
        assertEquals("Base emoji deleted", "a", committedBuffer.toString())

        // 10. Empty-buffer hold is safe
        committedBuffer.clear()
        sessionController.onTouchDown(x = cx, y = cy, width = surfaceW, height = surfaceH, density = 1.0f)
        Thread.sleep(600)
        sessionController.onTouchUp(x = cx, y = cy, density = 1.0f)
        assertEquals("Empty buffer remains empty", "", committedBuffer.toString())

        // Reset to English
        sessionController.switchToLanguage("en-US")
        println("BACKSPACE_HOLD_REPEAT_AND_SWIPE_DELETE_SMOKE = PASS")
    }

    @Test
    fun state14_AUTO_CAPITALIZATION_AND_EDITOR_SYNC_SMOKE() {
        println(">>> EXECUTING STATE 14: AUTO_CAPITALIZATION_AND_EDITOR_SYNC_SMOKE ...")
        RuntimeKeyboardConfigStore.setTransliterationEnabled(false)

        // 1. Production Sentences Auto-Capitalization (TYPE_TEXT_FLAG_CAP_SENTENCES)
        val capSentencesEditor = createEditorInfo(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        )
        sessionController.startSession({ createTestInputConnection() }, capSentencesEditor)

        // Initial cursor at index 0 -> ShiftState.SHIFTED and ALPHA_UPPER
        assertEquals(ShiftState.SHIFTED, sessionController.renderState.value.shiftState)
        assertEquals(LayerType.ALPHA_UPPER, sessionController.renderState.value.layerType)

        // Type 'h' -> commits 'H', shift consumed -> returns to OFF and ALPHA_LOWER
        typeLayoutChar('h')
        assertEquals("H", committedBuffer.toString())
        assertEquals(ShiftState.OFF, sessionController.renderState.value.shiftState)
        assertEquals(LayerType.ALPHA_LOWER, sessionController.renderState.value.layerType)

        // Complete "Hello"
        "ello".forEach { typeLayoutChar(it) }
        assertEquals("Hello", committedBuffer.toString())
        assertEquals(ShiftState.OFF, sessionController.renderState.value.shiftState)

        // Add sentence punctuation ". "
        typeLayoutChar('.')
        val spaceKey = sessionController.renderState.value.layout.allKeys.first { it.type == KeyType.SPACE }
        sessionController.handleKeyAction(spaceKey)
        assertEquals("Hello. ", committedBuffer.toString())
        // Sentence boundary triggers getCursorCapsMode -> recomputes to SHIFTED
        assertEquals(ShiftState.SHIFTED, sessionController.renderState.value.shiftState)
        assertEquals(LayerType.ALPHA_UPPER, sessionController.renderState.value.layerType)

        // Next letter capitalized
        typeLayoutChar('w')
        assertEquals("Hello. W", committedBuffer.toString())
        assertEquals(ShiftState.OFF, sessionController.renderState.value.shiftState)
        assertEquals(LayerType.ALPHA_LOWER, sessionController.renderState.value.layerType)

        // 2. Production Words Auto-Capitalization (TYPE_TEXT_FLAG_CAP_WORDS)
        committedBuffer.clear()
        composingText = ""
        val capWordsEditor = createEditorInfo(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
        )
        sessionController.startSession({ createTestInputConnection() }, capWordsEditor)

        assertEquals(ShiftState.SHIFTED, sessionController.renderState.value.shiftState)
        typeLayoutChar('a')
        assertEquals("A", committedBuffer.toString())
        assertEquals(ShiftState.OFF, sessionController.renderState.value.shiftState)

        "pple".forEach { typeLayoutChar(it) }
        assertEquals("Apple", committedBuffer.toString())
        assertEquals(ShiftState.OFF, sessionController.renderState.value.shiftState)

        // Space triggers word boundary -> SHIFTED
        sessionController.handleKeyAction(spaceKey)
        assertEquals(ShiftState.SHIFTED, sessionController.renderState.value.shiftState)

        typeLayoutChar('b')
        assertEquals("Apple B", committedBuffer.toString())
        assertEquals(ShiftState.OFF, sessionController.renderState.value.shiftState)

        // 3. Production Characters Auto-Capitalization (TYPE_TEXT_FLAG_CAP_CHARACTERS)
        committedBuffer.clear()
        composingText = ""
        val capCharsEditor = createEditorInfo(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        )
        sessionController.startSession({ createTestInputConnection() }, capCharsEditor)

        assertEquals(ShiftState.AUTO_CAP_CHARACTERS, sessionController.renderState.value.shiftState)
        assertEquals(LayerType.ALPHA_UPPER, sessionController.renderState.value.layerType)
        // Must NOT masquerade as manual CAPS_LOCKED
        assertNotEquals(ShiftState.CAPS_LOCKED, sessionController.renderState.value.shiftState)
        assertEquals(ManualShiftState.AUTO, sessionController.manualShiftState)

        typeLayoutChar('p')
        typeLayoutChar('i')
        typeLayoutChar('n')
        assertEquals("PIN", committedBuffer.toString())
        // Remains AUTO_CAP_CHARACTERS throughout commits
        assertEquals(ShiftState.AUTO_CAP_CHARACTERS, sessionController.renderState.value.shiftState)
        assertEquals(LayerType.ALPHA_UPPER, sessionController.renderState.value.layerType)

        // 4. Editor transition isolation: CAP_CHARACTERS -> normal text editor has ZERO state leak
        committedBuffer.clear()
        composingText = ""
        sessionController.finishSession()
        val normalEditor = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL)
        sessionController.startSession({ createTestInputConnection() }, normalEditor)

        assertEquals(ShiftState.OFF, sessionController.renderState.value.shiftState)
        assertEquals(ManualShiftState.AUTO, sessionController.manualShiftState)
        assertEquals(LayerType.ALPHA_LOWER, sessionController.renderState.value.layerType)

        // 5. Multilingual cycle with Auto-Cap (English -> Hindi -> English)
        committedBuffer.clear()
        composingText = ""
        sessionController.startSession({ createTestInputConnection() }, capSentencesEditor)
        assertEquals(ShiftState.SHIFTED, sessionController.renderState.value.shiftState)
        assertEquals("en-US", sessionController.renderState.value.layoutOptions.activeLanguageTag)

        // Switch to Hindi -> Auto-Cap must be strictly suppressed
        sessionController.switchToLanguage("hi-IN")
        assertEquals("hi-IN", sessionController.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals(ShiftState.OFF, sessionController.renderState.value.shiftState)

        // Roman transliteration source buffer must remain lowercase and unaffected by editor cap flags
        sessionController.handleKeyAction(createCharKey('b'))
        sessionController.handleKeyAction(createCharKey('h'))
        sessionController.handleKeyAction(createCharKey('a'))
        assertEquals("bha", sessionController.rawLatinInput)
        assertFalse(sessionController.rawLatinInput.any { it.isUpperCase() })
        sessionController.handleKeyAction(spaceKey) // commits composition

        // Switch back to English -> Auto-Cap evaluates cursor context (mid-sentence after space -> OFF)
        sessionController.switchToLanguage("en-US")
        assertEquals("en-US", sessionController.renderState.value.layoutOptions.activeLanguageTag)
        assertEquals(ShiftState.OFF, sessionController.renderState.value.shiftState)

        // Adding sentence punctuation restores SHIFTED according to cursor policy
        typeLayoutChar('.')
        sessionController.handleKeyAction(spaceKey)
        assertEquals(ShiftState.SHIFTED, sessionController.renderState.value.shiftState)

        // 6. Security & Layout Mode invariants: Password & Keypad suppress auto-caps
        val passwordEditor = createEditorInfo(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        )
        sessionController.startSession({ createTestInputConnection() }, passwordEditor)
        assertEquals(ShiftState.OFF, sessionController.renderState.value.shiftState)

        val phoneEditor = createEditorInfo(InputType.TYPE_CLASS_PHONE or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS)
        sessionController.startSession({ createTestInputConnection() }, phoneEditor)
        assertEquals(ShiftState.OFF, sessionController.renderState.value.shiftState)

        val numberEditor = createEditorInfo(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS)
        sessionController.startSession({ createTestInputConnection() }, numberEditor)
        assertEquals(ShiftState.OFF, sessionController.renderState.value.shiftState)

        println("AUTO_CAPITALIZATION_AND_EDITOR_SYNC_SMOKE = PASS")
    }

    @Test
    fun state15_PERSONAL_VOCABULARY_SESSION_ONLY_SMOKE() = runBlocking {
        println(">>> EXECUTING STATE 15: PERSONAL_VOCABULARY_SESSION_ONLY_SMOKE ...")
        RuntimeKeyboardConfigStore.setTransliterationEnabled(false)

        // 1. Initial State: Store starts empty in a clean session
        sessionController.clearPersonalVocabulary()
        assertEquals("Initial personal vocabulary must be empty", 0, sessionController.personalVocabularySize)

        // 2. Type an eligible uncommon word in normal text
        val normalEditor = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL)
        sessionController.startSession({ createTestInputConnection() }, normalEditor)

        "aeristyping".forEach { typeLayoutChar(it) }
        val spaceKey = sessionController.renderState.value.layout.allKeys.first { it.type == KeyType.SPACE }
        sessionController.handleKeyAction(spaceKey)

        assertEquals("Uncommon word committed in normal text must be learned in-memory", 1, sessionController.personalVocabularySize)

        // 3. Verify session adaptation according to current prediction behavior
        val candidates = sessionController.querySessionCandidates("aeri")
        val personalCandidate = candidates.firstOrNull { it.displayText == "aeristyping" }
        assertNotNull("Session adaptation must yield candidate for prefix", personalCandidate)
        assertEquals(CandidateKind.PERSONAL, personalCandidate?.kind)

        // 4. Switch to password field and type another uncommon string
        val passwordEditor = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        sessionController.startSession({ createTestInputConnection() }, passwordEditor)

        "SecretPass123".forEach { typeLayoutChar(it) }
        sessionController.handleKeyAction(spaceKey)

        // Verify that string never becomes learned/predicted
        assertEquals("Password input must NEVER mutate personal vocabulary", 1, sessionController.personalVocabularySize)

        val passCandidates = sessionController.querySessionCandidates("Secret")
        assertTrue("Password editor must return ZERO candidates", passCandidates.isEmpty())

        // 5. Return to normal text and verify normal learner state remains coherent
        sessionController.startSession({ createTestInputConnection() }, normalEditor)
        assertEquals("Normal learner state must remain coherent (size 1)", 1, sessionController.personalVocabularySize)

        val checkCandidates = sessionController.querySessionCandidates("aeri")
        val coherentCandidate = checkCandidates.firstOrNull { it.displayText == "aeristyping" }
        assertNotNull("Previously learned session word must still be present", coherentCandidate)

        val secretCandidate = checkCandidates.firstOrNull { it.displayText.contains("SecretPass", ignoreCase = true) }
        assertTrue("Sensitive string must never appear in normal predictions", secretCandidate == null)

        // 6. Simulate process restart / store reset: verify automatically learned session vocabulary is gone
        sessionController.clearPersonalVocabulary()
        assertEquals("Process restart / reset must return store to 0", 0, sessionController.personalVocabularySize)

        val resetCandidates = sessionController.querySessionCandidates("aeri")
        val resetCandidate = resetCandidates.firstOrNull { it.displayText == "aeristyping" }
        assertTrue("After restart/reset, learned session candidate must be gone", resetCandidate == null)

        println("PERSONAL_VOCABULARY_SESSION_ONLY_SMOKE = PASS")
    }
}


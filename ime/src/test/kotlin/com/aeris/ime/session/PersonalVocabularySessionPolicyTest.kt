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
import com.aeris.core.model.prediction.PredictionLanguage
import com.aeris.core.model.prediction.PredictionPolicy
import com.aeris.core.model.prediction.PredictionRequest
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

class PersonalVocabularySessionPolicyTest {

    private val committedBuffer = StringBuilder()
    private var composingText = ""

    private val fullText: String
        get() = committedBuffer.toString() + composingText

    private fun makeKey(label: String, type: KeyType = KeyType.CHARACTER, commitText: String? = label): CompiledKey {
        return CompiledKey(
            id = KeyId("key_$label"),
            type = type,
            primaryLabel = label,
            commitText = commitText,
            visualBounds = AerisRect(0f, 0f, 40f, 40f),
            touchBounds = AerisRect(0f, 0f, 40f, 40f)
        )
    }

    private val spaceKey = makeKey(" ", KeyType.SPACE, commitText = " ")
    private val enterKey = makeKey("↵", KeyType.ENTER, commitText = "\n")
    private val dotKey = makeKey(".", KeyType.CHARACTER, commitText = ".")
    private val globeKey = makeKey("🌐", KeyType.LANGUAGE_SWITCH, commitText = null)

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
                    val deleteLen = before.coerceAtMost(committedBuffer.length)
                    if (deleteLen > 0) {
                        committedBuffer.delete(committedBuffer.length - deleteLen, committedBuffer.length)
                    }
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

    private fun createEditorInfo(
        inputType: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL,
        imeOptions: Int = EditorInfo.IME_ACTION_DONE
    ): EditorInfo {
        return EditorInfo().apply {
            this.inputType = inputType
            this.imeOptions = imeOptions
            this.packageName = "com.aeris.test"
            this.initialSelStart = 0
            this.initialSelEnd = 0
        }
    }

    private fun typeWord(controller: InputSessionController, word: String) {
        for (ch in word) {
            controller.handleKeyAction(makeKey(ch.toString()))
        }
    }

    @Before
    fun setUp() {
        RuntimeKeyboardConfigStore.resetToDefaults()
        committedBuffer.clear()
        composingText = ""
    }

    @After
    fun tearDown() {
        RuntimeKeyboardConfigStore.resetToDefaults()
    }

    @Test
    fun testEligibleNormalTextCanLearnInMemory() {
        val controller = InputSessionController(context = null)
        val normalInfo = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL)
        controller.startSession({ createTestInputConnection() }, normalInfo)

        assertEquals("Initial store must be empty", 0, controller.personalVocabularySize)

        // 1. Type eligible uncommon word and commit with SPACE
        typeWord(controller, "aeristyping")
        controller.handleKeyAction(spaceKey)

        assertEquals("Word committed with SPACE must be learned in memory", 1, controller.personalVocabularySize)

        // 2. Type another word and commit with ENTER
        typeWord(controller, "calmkeyboard")
        controller.handleKeyAction(enterKey)

        assertEquals("Word committed with ENTER must be learned in memory", 2, controller.personalVocabularySize)

        // 3. Type another word and commit with punctuation
        typeWord(controller, "sensibleflow")
        controller.handleKeyAction(dotKey)

        assertEquals("Word committed with punctuation must be learned in memory", 3, controller.personalVocabularySize)
    }

    @Test
    fun testLearnedWordInfluencesSessionPredictionAccordingToExistingPolicy() = runBlocking {
        val controller = InputSessionController(context = null)
        val normalInfo = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL)
        controller.startSession({ createTestInputConnection() }, normalInfo)

        // Learn "zaphodbeeblebrox"
        typeWord(controller, "zaphodbeeblebrox")
        controller.handleKeyAction(spaceKey)
        assertEquals(1, controller.personalVocabularySize)

        // Now query prediction for prefix "zapho"
        val policy = controller.resolvePredictionPolicy(controller.renderState.value.editorContext)
        assertTrue(policy.learningAllowed)
        assertTrue(policy.predictionsAllowed)

        val request = PredictionRequest(
            composingPrefix = "zapho",
            policy = policy,
            precedingWords = emptyList(),
            sessionGeneration = 1L,
            compositionRevision = 1L,
            requestSequence = 1L
        )

        val result = controller.predictionEngine.predict(request)
        val personalMatch = result.candidates.firstOrNull { it.displayText == "zaphodbeeblebrox" }
        assertNotNull("Learned word must be emitted as candidate", personalMatch)
        assertEquals(CandidateKind.PERSONAL, personalMatch?.kind)
        assertEquals("personal_vocab", personalMatch?.source)
    }

    @Test
    fun testPasswordInputIsNeverLearned() {
        val controller = InputSessionController(context = null)
        val passwordInfo = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        controller.startSession({ createTestInputConnection() }, passwordInfo)

        val policy = controller.resolvePredictionPolicy(controller.renderState.value.editorContext)
        assertFalse("Learning must be suppressed for password", policy.learningAllowed)
        assertFalse("Predictions must be suppressed for password", policy.predictionsAllowed)

        // Type sensitive string and commit with space
        typeWord(controller, "SuperSecret123")
        controller.handleKeyAction(spaceKey)

        assertEquals("Password input must NEVER be learned", 0, controller.personalVocabularySize)
    }

    @Test
    fun testNumericPasswordInputIsNeverLearned() {
        val controller = InputSessionController(context = null)
        val numPasswordInfo = createEditorInfo(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        controller.startSession({ createTestInputConnection() }, numPasswordInfo)

        val policy = controller.resolvePredictionPolicy(controller.renderState.value.editorContext)
        assertFalse("Learning must be suppressed for numeric password", policy.learningAllowed)

        typeWord(controller, "987654")
        controller.handleKeyAction(enterKey)

        assertEquals("Numeric password input must NEVER be learned", 0, controller.personalVocabularySize)
    }

    @Test
    fun testSecureEditorDoesNotMutateVocabulary() {
        val controller = InputSessionController(context = null)

        // 1. Learn a valid word in normal editor
        val normalInfo = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL)
        controller.startSession({ createTestInputConnection() }, normalInfo)
        typeWord(controller, "legitword")
        controller.handleKeyAction(spaceKey)
        assertEquals(1, controller.personalVocabularySize)

        // 2. Switch to Phone keypad
        val phoneInfo = createEditorInfo(InputType.TYPE_CLASS_PHONE)
        controller.startSession({ createTestInputConnection() }, phoneInfo)
        typeWord(controller, "18005550199")
        controller.handleKeyAction(spaceKey)
        assertEquals("Phone input must not mutate vocabulary", 1, controller.personalVocabularySize)

        // 3. Switch to Web Password
        val webPassInfo = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)
        controller.startSession({ createTestInputConnection() }, webPassInfo)
        typeWord(controller, "MySecretPass")
        controller.handleKeyAction(spaceKey)
        assertEquals("Web password must not mutate vocabulary", 1, controller.personalVocabularySize)

        // 4. Switch to Incognito / No Personalized Learning editor
        val incognitoInfo = createEditorInfo(
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL,
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        )
        controller.startSession({ createTestInputConnection() }, incognitoInfo)
        typeWord(controller, "PrivateBrowsingQuery")
        controller.handleKeyAction(spaceKey)
        assertEquals("Incognito editor must not mutate vocabulary", 1, controller.personalVocabularySize)

        // 5. Return to normal editor: only initial valid word remains
        controller.startSession({ createTestInputConnection() }, normalInfo)
        assertEquals("Store must remain exactly as established by normal text", 1, controller.personalVocabularySize)
    }

    @Test
    fun testProcessStoreRecreationStartsEmpty() {
        // Process A
        val controllerA = InputSessionController(context = null)
        controllerA.startSession({ createTestInputConnection() }, createEditorInfo())
        typeWord(controllerA, "ephemeralterm")
        controllerA.handleKeyAction(spaceKey)
        assertEquals(1, controllerA.personalVocabularySize)

        // Process B (simulates process restart / fresh process allocation)
        val controllerB = InputSessionController(context = null)
        controllerB.startSession({ createTestInputConnection() }, createEditorInfo())
        assertEquals("New process instance must start completely empty", 0, controllerB.personalVocabularySize)
    }

    @Test
    fun testNoDiskPersistenceIsPerformed() {
        val controller = InputSessionController(context = null)
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        typeWord(controller, "sensitiveword")
        controller.handleKeyAction(spaceKey)
        assertEquals(1, controller.personalVocabularySize)

        // Verify config serializer never exposes or persists learned words
        val serializedConfig = RuntimeKeyboardConfigStore.serializeConfig()
        assertFalse(
            "Serialized configuration must never contain learned words",
            serializedConfig.contains("sensitiveword")
        )
    }

    @Test
    fun testClearSessionVocabularyWorks() {
        val controller = InputSessionController(context = null)
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        typeWord(controller, "firstword")
        controller.handleKeyAction(spaceKey)
        typeWord(controller, "secondword")
        controller.handleKeyAction(spaceKey)
        assertEquals(2, controller.personalVocabularySize)

        // Clear session vocabulary immediately
        controller.clearPersonalVocabulary()
        assertEquals("Store must be reset to zero immediately", 0, controller.personalVocabularySize)
    }

    @Test
    fun testLanguageSwitchDoesNotLeakVocabularyAcrossUnsupportedLanguages() = runBlocking {
        // Enable English and Hindi
        RuntimeKeyboardConfigStore.setEnabledLanguages(listOf("en-US", "hi-IN"))
        RuntimeKeyboardConfigStore.setCurrentLanguage("en-US")
        val controller = InputSessionController(context = null)
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        // Learn English word
        typeWord(controller, "aerislingua")
        controller.handleKeyAction(spaceKey)
        assertEquals(1, controller.personalVocabularySize)

        // Switch to Hindi
        controller.switchToLanguage("hi-IN")
        val hindiPolicy = controller.resolvePredictionPolicy(controller.renderState.value.editorContext)
        assertFalse("Indic policy must disable learning", hindiPolicy.learningAllowed)

        // Type Hindi keystrokes and commit
        typeWord(controller, "namaste")
        controller.handleKeyAction(spaceKey)

        assertEquals("Indic session must not learn or modify personal store", 1, controller.personalVocabularySize)

        // Prediction in Hindi for "aeri" must not emit English personal candidate on Hindi rail
        val hindiRequest = PredictionRequest(
            composingPrefix = "aeri",
            policy = hindiPolicy,
            precedingWords = emptyList(),
            sessionGeneration = 1L,
            compositionRevision = 1L,
            requestSequence = 1L
        )
        val hindiResult = controller.predictionEngine.predict(hindiRequest)
        assertTrue(
            "Hindi prediction must not include personal candidates",
            hindiResult.candidates.none { it.kind == CandidateKind.PERSONAL }
        )

        // Switch back to English
        controller.switchToLanguage("en-US")
        val englishPolicy = controller.resolvePredictionPolicy(controller.renderState.value.editorContext)
        assertTrue("English policy must re-enable learning", englishPolicy.learningAllowed)

        val englishRequest = PredictionRequest(
            composingPrefix = "aeri",
            policy = englishPolicy,
            precedingWords = emptyList(),
            sessionGeneration = 1L,
            compositionRevision = 1L,
            requestSequence = 1L
        )
        val englishResult = controller.predictionEngine.predict(englishRequest)
        assertTrue(
            "English prediction must find personal candidate",
            englishResult.candidates.any { it.displayText == "aerislingua" && it.kind == CandidateKind.PERSONAL }
        )
    }

    @Test
    fun testExistingPredictionBehaviorRemainsStable() = runBlocking {
        val controller = InputSessionController(context = null)
        val normalInfo = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL)
        controller.startSession({ createTestInputConnection() }, normalInfo)

        val policy = controller.resolvePredictionPolicy(controller.renderState.value.editorContext)

        // 1. High-frequency word completion works as normal
        val req = PredictionRequest(
            composingPrefix = "th",
            policy = policy,
            precedingWords = emptyList(),
            sessionGeneration = 1L,
            compositionRevision = 1L,
            requestSequence = 1L
        )
        val res = controller.predictionEngine.predict(req)
        assertTrue("Dictionary completions must continue to function", res.candidates.isNotEmpty())

        // 2. Autocorrect evaluation remains intact
        val typoCandidate = controller.predictionEngine.evaluateWordCommit("teh", policy)
        assertNotNull("Common typo 'teh' must still trigger autocorrect candidate", typoCandidate)
        assertEquals("the", typoCandidate?.correction)
    }
}

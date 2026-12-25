package com.aeris.ime.session

import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.transliteration.NeuralCandidate
import com.aeris.core.model.transliteration.NeuralCandidateResult
import com.aeris.core.model.transliteration.TransliterationInferenceRequest
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.engine.input.transliteration.TransliterationCandidateGenerator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

@OptIn(ExperimentalCoroutinesApi::class)
class NeuralTransliterationCoordinatorTest {

    private lateinit var testScope: TestScope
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

    private fun createEditorInfo(): EditorInfo {
        return EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL
            initialSelStart = 0
            initialSelEnd = 0
        }
    }

    @Before
    fun setUp() {
        testScope = TestScope()
        RuntimeKeyboardConfigStore.resetToDefaults()
        RuntimeKeyboardConfigStore.setTransliterationEnabled(true)
        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.HINDI)

        controller = InputSessionController(
            coroutineScope = testScope
        )
        committedBuffer.clear()
        composingText = ""
        controller.startSession({ createTestInputConnection() }, createEditorInfo())
    }

    @After
    fun tearDown() {
        controller.finishSession()
        RuntimeKeyboardConfigStore.resetToDefaults()
    }

    @Test
    fun romanSuggestionAfterHindiBackspaceDoesNotOverwriteNativePreview() {
        "bharat".forEach { controller.handleKeyAction(createKey(it)) }
        controller.handleKeyAction(backspaceKey)
        assertEquals("भार", composingText)
        val response = NeuralCandidateResult(
            sessionGeneration = controller.transliterationSessionGeneration,
            compositionRevision = controller.transliterationRevision,
            requestSequence = controller.transliterationRequestSequence,
            targetLanguage = TransliterationLanguage.HINDI,
            rawLatinInput = "bhara", candidates = listOf(NeuralCandidate("bhara", 99))
        )
        assertTrue(controller.applyNeuralCandidateResult(response))
        assertEquals("भार", composingText)
        assertEquals("bhara", controller.rawLatinInput)
    }

    @Test
    fun testFreshNeuralResultIsAppliedAndUpdatesComposingText() {
        "namaste".forEach { controller.handleKeyAction(createKey(it)) }
        val gen = controller.transliterationSessionGeneration
        val rev = controller.transliterationRevision

        val freshResult = NeuralCandidateResult(
            sessionGeneration = gen,
            compositionRevision = rev,
            requestSequence = controller.transliterationRequestSequence,
            targetLanguage = TransliterationLanguage.HINDI,
            rawLatinInput = "namaste",
            candidates = listOf(
                NeuralCandidate("नमस्ते", 99),
                NeuralCandidate("नमसते", 85)
            )
        )

        assertTrue(controller.isNeuralCandidateResultValid(freshResult))
        val applied = controller.applyNeuralCandidateResult(freshResult)
        assertTrue(applied)
        assertEquals("नमस्ते", composingText)
        controller.finalizeTransliterationAndReset(" ")
        val afterCommit = committedBuffer.toString()
        val idle = freshResult.copy(
            sessionGeneration = controller.transliterationSessionGeneration,
            compositionRevision = controller.transliterationRevision
        )
        assertFalse(controller.applyNeuralCandidateResult(idle))
        assertEquals("", composingText)
        assertEquals(afterCommit, committedBuffer.toString())
    }

    @Test
    fun testStaleSessionGenerationIsDroppedWithZeroUiSideEffects() {
        val oldGen = controller.transliterationSessionGeneration
        controller.finalizeTransliterationAndReset()
        val currentGen = controller.transliterationSessionGeneration
        assertTrue(currentGen > oldGen)

        val staleResult = NeuralCandidateResult(
            sessionGeneration = oldGen,
            compositionRevision = 0L,
            requestSequence = 1L,
            targetLanguage = TransliterationLanguage.HINDI,
            rawLatinInput = "namaste",
            candidates = listOf(NeuralCandidate("नमस्ते_STALE", 99))
        )

        assertFalse(controller.isNeuralCandidateResultValid(staleResult))
        val applied = controller.applyNeuralCandidateResult(staleResult)
        assertFalse("Stale session generation result must be dropped", applied)
        assertEquals("", composingText)
    }

    @Test
    fun testStaleCompositionRevisionIsDroppedWithZeroUiSideEffects() {
        controller.handleKeyAction(createKey('m'))
        val rev1 = controller.transliterationRevision

        controller.handleKeyAction(createKey('a'))
        val rev2 = controller.transliterationRevision
        assertTrue(rev2 > rev1)

        val staleRev1Result = NeuralCandidateResult(
            sessionGeneration = controller.transliterationSessionGeneration,
            compositionRevision = rev1,
            requestSequence = 1L,
            targetLanguage = TransliterationLanguage.HINDI,
            rawLatinInput = "m",
            candidates = listOf(NeuralCandidate("म_LATE", 90))
        )

        assertFalse(controller.isNeuralCandidateResultValid(staleRev1Result))
        val applied = controller.applyNeuralCandidateResult(staleRev1Result)
        assertFalse("Late revision result must be dropped with zero side effects", applied)
        // Ensure composing text remains unaffected by the late arrival
        assertEquals("म", composingText)
    }

    @Test
    fun testPrefixThresholdBypassesGeneratorForShortInput() {
        var generatorCallCount = 0
        val mockGenerator = object : TransliterationCandidateGenerator {
            override suspend fun generateCandidates(request: TransliterationInferenceRequest): NeuralCandidateResult {
                generatorCallCount++
                return NeuralCandidateResult(
                    sessionGeneration = request.sessionGeneration,
                    compositionRevision = request.compositionRevision,
                    requestSequence = request.requestSequence,
                    targetLanguage = request.targetLanguage,
                    rawLatinInput = request.rawLatinInput,
                    candidates = listOf(NeuralCandidate("भरत", 90))
                )
            }
        }

        controller.candidateGenerator = mockGenerator
        controller.minNeuralInputLength = 3

        // 1 char: 'b' -> instant Akshara prefix 'ब'
        controller.handleKeyAction(createKey('b'))
        testScope.advanceTimeBy(50)
        assertEquals("ब", composingText)
        assertEquals(0, generatorCallCount)

        // 2 chars: 'bh' -> instant Akshara prefix 'भ'
        controller.handleKeyAction(createKey('h'))
        testScope.advanceTimeBy(50)
        assertEquals("भ", composingText)
        assertEquals(0, generatorCallCount)

        // 3 chars: 'bha' -> triggers generator
        controller.handleKeyAction(createKey('a'))
        testScope.advanceTimeBy(50)
        assertEquals(1, generatorCallCount)
    }

    @Test
    fun testRapidTypingCancelsPendingDebouncedInference() {
        val requestsReceived = mutableListOf<String>()
        val mockGenerator = object : TransliterationCandidateGenerator {
            override suspend fun generateCandidates(request: TransliterationInferenceRequest): NeuralCandidateResult {
                requestsReceived.add(request.rawLatinInput)
                return NeuralCandidateResult(
                    sessionGeneration = request.sessionGeneration,
                    compositionRevision = request.compositionRevision,
                    requestSequence = request.requestSequence,
                    targetLanguage = request.targetLanguage,
                    rawLatinInput = request.rawLatinInput,
                    candidates = listOf(NeuralCandidate("नमस्ते", 99))
                )
            }
        }

        controller.candidateGenerator = mockGenerator
        controller.minNeuralInputLength = 3

        // Type 'n', 'a', 'm' rapidly (within debounce interval)
        controller.handleKeyAction(createKey('n'))
        controller.handleKeyAction(createKey('a'))
        controller.handleKeyAction(createKey('m')) // 3 chars

        // Rapidly type 'a' before 15ms debounce completes
        testScope.advanceTimeBy(5)
        controller.handleKeyAction(createKey('a')) // 4 chars

        // Advance past debounce
        testScope.advanceTimeBy(50)

        // The earlier 3-char request should have been cancelled before running
        assertEquals(1, requestsReceived.size)
        assertEquals("nama", requestsReceived[0])
    }
}

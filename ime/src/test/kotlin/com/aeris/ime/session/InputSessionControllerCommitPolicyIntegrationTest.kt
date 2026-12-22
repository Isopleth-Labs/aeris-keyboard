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
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.transliteration.TransliterationCandidate
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.core.model.transliteration.TransliterationMode
import com.aeris.engine.input.transliteration.BetaSafeCommitPolicy
import com.aeris.engine.input.transliteration.CommitAction
import com.aeris.engine.input.transliteration.CommitDecision
import com.aeris.engine.input.transliteration.CommitPolicy
import com.aeris.engine.input.transliteration.HindiTransliterationModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

/**
 * Fast Track F1.2 Production IME Commit Policy Integration Test Suite.
 *
 * Exercises the complete real IME pipeline:
 * Key Event -> InputSessionController -> Roman Composition -> Hindi Transliteration Model
 * -> Ranked Candidates -> BetaSafeCommitPolicy -> SPACE -> InputConnection
 *
 * Verifies:
 * 1. ABSTAIN_PRESERVE_RAW on conservative policy: Space preserves raw Latin for tokens below MS183.
 * 2. ABSTAIN_PRESERVE_RAW: Space preserves verbatim Latin typing on ambiguous/low-confidence tokens.
 * 3. Candidate-strip manual selection: Tapping suggestion strip commits candidate cleanly and updates history.
 * 4. Backspace after Hindi autocommit removes the separator and keeps the chosen script.
 * 5. Editor restart / composing restart: Resetting editor cleans state and history.
 */
class InputSessionControllerCommitPolicyIntegrationTest {

    private lateinit var controller: InputSessionController
    private var composingText = ""
    private val committedBuffer = StringBuilder()

    private val spaceKey = CompiledKey(
        id = KeyId("key_space"),
        type = KeyType.SPACE,
        primaryLabel = " ",
        commitText = " ",
        visualBounds = AerisRect(0f, 0f, 100f, 40f),
        touchBounds = AerisRect(0f, 0f, 100f, 40f)
    )

    private val backspaceKey = CompiledKey(
        id = KeyId("key_backspace"),
        type = KeyType.BACKSPACE,
        primaryLabel = "⌫",
        visualBounds = AerisRect(0f, 0f, 40f, 40f),
        touchBounds = AerisRect(0f, 0f, 40f, 40f)
    )

    private fun createCharKey(char: Char): CompiledKey {
        return CompiledKey(
            id = KeyId("key_$char"),
            type = KeyType.CHARACTER,
            primaryLabel = char.toString(),
            commitText = char.toString(),
            visualBounds = AerisRect(0f, 0f, 40f, 40f),
            touchBounds = AerisRect(0f, 0f, 40f, 40f)
        )
    }

    private fun createEditorInfo(): EditorInfo {
        return EditorInfo().apply {
            this.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL
            this.imeOptions = EditorInfo.IME_ACTION_DONE
            this.packageName = "com.aeris.test"
            this.initialSelStart = 0
            this.initialSelEnd = 0
        }
    }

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
                    val len = committedBuffer.length
                    if (len >= before) {
                        committedBuffer.delete(len - before, len)
                    }
                    true
                }
                "getTextBeforeCursor" -> {
                    val n = args[0] as Int
                    val total = committedBuffer.toString() + composingText
                    total.takeLast(n)
                }
                "beginBatchEdit" -> true
                "endBatchEdit" -> true
                "getSelectedText" -> null
                "sendKeyEvent" -> true
                else -> null
            }
        } as InputConnection
    }

    @Before
    fun setup() {
        composingText = ""
        committedBuffer.clear()
        RuntimeKeyboardConfigStore.resetToDefaults()
        RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_TRANSLITERATION)
        RuntimeKeyboardConfigStore.setCurrentLanguage("hi-IN")
        RuntimeKeyboardConfigStore.setTransliterationEnabled(true)
        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.HINDI)

        controller = InputSessionController(context = null, keySoundPlayer = null)
        controller.startSession({ createTestInputConnection() }, createEditorInfo())
    }

    @After
    fun tearDown() {
        controller.finishSession()
        RuntimeKeyboardConfigStore.resetToDefaults()
    }

    private fun typeWord(word: String) {
        for (ch in word) {
            controller.handleKeyAction(createCharKey(ch))
        }
    }

    @Test
    fun test1_AbstainPreserveRaw_OnConservativePolicy() {
        // With F1.2 calibrated policy (MS183), even "namaste" abstains
        // because the policy is intentionally conservative for beta safety.
        typeWord("namaste")
        assertTrue(controller.isTransliterationComposing)
        assertEquals("namaste", controller.rawLatinInput)

        // Space press triggers BetaSafeCommitPolicy evaluation
        controller.handleKeyAction(spaceKey)

        // Assert transliteration composition reset
        assertFalse(controller.isTransliterationComposing)
        assertEquals("", controller.rawLatinInput)

        // Assert raw Latin input preserved (ABSTAIN_PRESERVE_RAW)
        assertEquals("namaste ", committedBuffer.toString())
    }

    @Test
    fun test2_AbstainPreserveRaw_OnEnglishLoanword() {
        // English word "meeting" -> recognized by CodeSwitchModel as high-confidence English (Latin intent)
        typeWord("meeting")
        assertTrue(controller.isTransliterationComposing)

        // Space press triggers BetaSafeCommitPolicy
        controller.handleKeyAction(spaceKey)

        // Assert transliteration composition reset
        assertFalse(controller.isTransliterationComposing)

        // Assert verbatim Latin input preserved instead of false Devanagari conversion
        assertEquals("meeting ", committedBuffer.toString())
    }

    @Test
    fun test3_CandidateStripManualSelection_CommitsAndUpdatesHistory() {
        typeWord("mera")
        assertTrue(controller.isTransliterationComposing)

        // Manually select a candidate from suggestion strip
        val selectedCandidate = PredictionCandidate(
            displayText = "मेरी",
            commitText = "मेरी",
            kind = com.aeris.core.model.prediction.CandidateKind.TRANSLITERATION,
            source = "test",
            score = 150,
            languageTag = "hi-IN"
        )
        controller.onSuggestionCandidateClicked(selectedCandidate)

        // Assert candidate committed cleanly with space
        assertFalse(controller.isTransliterationComposing)
        assertEquals("मेरी ", committedBuffer.toString())

        // Verify history tracked in transliteration engine
        val history = controller.transliterationEngine.precedingCommittedWords
        assertTrue("Committed candidate must be recorded in history", history.contains("मेरी"))
        controller.handleKeyAction(backspaceKey)
        assertEquals("मेरी", committedBuffer.toString())
    }

    @Test
    fun hindiAutocommitBackspaceRemovesSpaceThenOneLetterWithoutRestoringRoman() {
        controller.commitPolicy = object : CommitPolicy {
            override fun evaluateCommit(
                rankedCandidates: List<TransliterationCandidate>, rawInput: String,
                mode: String, causalContext: List<String>, scriptIntentEvidence: Float,
                nameIntentEvidence: Float?
            ) = CommitDecision(
                action = CommitAction.AUTOCOMMIT_TOP1, selectedText = "भारत",
                candidateMargin = 1f, scriptIntentEvidence = 1f
            )
        }
        typeWord("bharat")
        controller.handleKeyAction(spaceKey)
        assertEquals("भारत ", committedBuffer.toString())
        controller.handleKeyAction(backspaceKey)
        assertEquals("भारत", committedBuffer.toString())
        assertEquals("", controller.rawLatinInput)
        controller.handleKeyAction(backspaceKey)
        assertEquals("भार", committedBuffer.toString())
    }

    @Test
    fun test4_BackspaceAfterRawPreserved_DeletesCharacters() {
        // Type "namaste" -> F1.2 policy preserves raw Latin "namaste "
        typeWord("namaste")
        controller.handleKeyAction(spaceKey)
        assertEquals("namaste ", committedBuffer.toString())

        // Backspace removes trailing space
        controller.handleKeyAction(backspaceKey)
        assertEquals("namaste", committedBuffer.toString())

        // Subsequent backspace deletes characters incrementally
        controller.handleKeyAction(backspaceKey)
        assertEquals("namast", committedBuffer.toString())
    }

    @Test
    fun test5_EditorRestart_ResetsComposingAndTokenHistory() {
        typeWord("shuru")
        controller.handleKeyAction(spaceKey)
        assertTrue(committedBuffer.isNotEmpty())
        assertTrue(controller.transliterationEngine.precedingCommittedWords.isNotEmpty())

        // Restart session (simulating app switch or field focus change)
        controller.startSession({ createTestInputConnection() }, createEditorInfo())

        // Verify state is clean
        assertFalse(controller.isTransliterationComposing)
        assertEquals("", controller.rawLatinInput)
        assertTrue(
            "Token history must be cleared on editor session restart",
            controller.transliterationEngine.precedingCommittedWords.isEmpty()
        )
    }

    @Test
    fun test6_CustomCommitPolicy_InjectionExercisedDirectly() {
        // Verify custom policy injection behaves predictably in IME path
        var evaluatedCount = 0
        controller.commitPolicy = object : CommitPolicy {
            override fun evaluateCommit(
                rankedCandidates: List<TransliterationCandidate>,
                rawInput: String,
                mode: String,
                causalContext: List<String>,
                scriptIntentEvidence: Float,
                nameIntentEvidence: Float?
            ): CommitDecision {
                evaluatedCount++
                return CommitDecision(
                    action = CommitAction.ABSTAIN_PRESERVE_RAW,
                    selectedText = rawInput,
                    candidateMargin = 0f,
                    scriptIntentEvidence = 1.0f
                )
            }
        }

        typeWord("kuch")
        controller.handleKeyAction(spaceKey)

        assertEquals(1, evaluatedCount)
        assertEquals("kuch ", committedBuffer.toString())
    }
}

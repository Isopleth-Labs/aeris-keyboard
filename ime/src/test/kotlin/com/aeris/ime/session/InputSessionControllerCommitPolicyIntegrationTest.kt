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
import com.aeris.core.model.transliteration.NeuralCandidate
import com.aeris.core.model.transliteration.NeuralCandidateResult
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy
import kotlinx.coroutines.flow.first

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
 * 4. A committed Hindi word must survive deletion of its separator.
 * 5. Editor restart / composing restart: Resetting editor cleans state and history.
 */
class InputSessionControllerCommitPolicyIntegrationTest {

    private lateinit var controller: InputSessionController
    private var composingText = ""
    private var performed = false
    private val actions = mutableListOf<Int>()
    private var acknowledgeDispatchOnly = false
    private var rejectPreview = false
    private var rejectCommit = false
    private var dropCommitReadback = false
    private var skipNextRead = false
    private var blockReads = false
    private var trailingSpace = false
    private var moveBeforePositionRead = false
    private var partialRead = false
    private var readLimit = Int.MAX_VALUE
    private var positionsAvailable = true
    private var extractSuffix = false
    private var extractCalls = 0
    private var detachPreviewOnPositionRead = false
    private var writes = 0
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

    private val connection by lazy { createTestInputConnection() }

    private fun createTestInputConnection(): InputConnection {
        return Proxy.newProxyInstance(
            InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java)
        ) { _, method, args ->
            when (method.name) {
                "setComposingRegion" -> {
                    val start = args[0] as Int
                    val end = args[1] as Int
                    if (end != committedBuffer.length || start !in 0..end) return@newProxyInstance false
                    composingText = committedBuffer.substring(start, end)
                    committedBuffer.delete(start, end)
                    true
                }
                "setComposingText" -> {
                    if (rejectPreview) return@newProxyInstance acknowledgeDispatchOnly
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
                    writes++
                    skipNextRead = dropCommitReadback
                    // Move independently of which reads the adapter elects to issue.
                    if (moveBeforePositionRead && rejectCommit && trailingSpace) {
                        committedBuffer.append(composingText).append(" ")
                        composingText = ""
                        trailingSpace = false
                    }
                    if (rejectCommit) return@newProxyInstance acknowledgeDispatchOnly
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
                    if (skipNextRead || blockReads) {
                        skipNextRead = false
                        return@newProxyInstance null
                    }
                    val n = args[0] as Int
                    val total = committedBuffer.toString() + composingText
                    total.takeLast(if (partialRead) 1 else minOf(n, readLimit))
                }
                "getTextAfterCursor" -> if (trailingSpace) " " else ""
                "getExtractedText" -> {
                    extractCalls++
                    if (!positionsAvailable) return@newProxyInstance null
                    if (detachPreviewOnPositionRead && composingText == "मेरा") {
                        // The editor finishes the replayed preview and moves the
                        // caret before the boundary's absolute position read.
                        detachPreviewOnPositionRead = false
                        committedBuffer.append(composingText)
                        composingText = ""
                        return@newProxyInstance android.view.inputmethod.ExtractedText().apply {
                            startOffset = 0
                            selectionStart = 0
                            selectionEnd = 0
                            partialStartOffset = -1
                        }
                    }
                    val total = committedBuffer.toString() + composingText
                    android.view.inputmethod.ExtractedText().apply {
                        val portion = total.takeLast(10)
                        startOffset = total.length - portion.length
                        selectionStart = portion.length
                        selectionEnd = selectionStart
                        partialStartOffset = -1
                        if (extractSuffix) text = portion
                    }
                }
                "performEditorAction" -> { actions.add(args[0] as Int); performed = true; true }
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
        controller.startSession({ connection }, createEditorInfo())
    }

    @After
    fun tearDown() {
        controller.finishSession()
        RuntimeKeyboardConfigStore.resetToDefaults()
    }

    // A bilingual decision may abstain. Dedicated locked Hindi has a separate display contract.
    private fun useAutomaticMode() {
        controller.transliterationEngine.setMode(TransliterationMode.AUTO)
        RuntimeKeyboardConfigStore.setTransliterationMode(TransliterationMode.AUTO)
    }

    private fun typeWord(word: String) {
        for (ch in word) {
            controller.handleKeyAction(createCharKey(ch))
        }
    }

    @Test
    fun test1_AbstainPreserveRaw_OnConservativePolicy() {
        useAutomaticMode()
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
        useAutomaticMode()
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
        useAutomaticMode()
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
        useAutomaticMode()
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
        useAutomaticMode()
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

    @Test
    fun committedHindiIsNotAnEnglishSpellingCorrection() {
        useAutomaticMode()
        controller.commitPolicy = object : CommitPolicy {
            override fun evaluateCommit(
                rankedCandidates: List<TransliterationCandidate>,
                rawInput: String,
                mode: String,
                causalContext: List<String>,
                scriptIntentEvidence: Float,
                nameIntentEvidence: Float?
            ) = CommitDecision(
                action = CommitAction.AUTOCOMMIT_TOP1,
                selectedText = "घर",
                candidateMargin = 1f,
                scriptIntentEvidence = 0f
            )
        }
        typeWord("ghar")
        controller.handleKeyAction(spaceKey)
        assertEquals("घर ", committedBuffer.toString())
        val cursor = InputSessionController::class.java.getDeclaredField("expectedCursorPosition")
        cursor.isAccessible = true
        assertEquals(committedBuffer.length, cursor.getInt(controller))
        controller.handleKeyAction(backspaceKey)
        assertEquals("घर", committedBuffer.toString())
        assertEquals("", controller.rawLatinInput)
        controller.handleKeyAction(backspaceKey)
        assertEquals("घ", committedBuffer.toString())
    }

    @Test
    fun activeHindiBackspaceRestoresPrefixAndClearsLastToken() {
        typeWord("gh")
        val prefix = composingText
        assertTrue(prefix.any { it in '\u0900'..'\u097f' })
        typeWord("a")
        controller.handleKeyAction(backspaceKey)
        assertEquals(prefix, composingText)
        assertEquals("gh", controller.rawLatinInput)
        repeat(2) { controller.handleKeyAction(backspaceKey) }
        assertEquals("", composingText)
        assertFalse(controller.isTransliterationComposing)
    }

    @Test
    fun explicitHindiKeepsVisibleWordsAndSeparator() {
        val words = listOf(
            "ghar" to "घर", "namaste" to "नमस्ते", "bharat" to "भारत", "mera" to "मेरा",
            "aap" to "आप", "kaise" to "कैसे", "hindi" to "हिंदी", "pani" to "पानी"
        )
        var sentence = ""
        for ((input, expected) in words) {
            typeWord(input)
            assertEquals(input, expected, composingText)
            controller.handleKeyAction(spaceKey)
            sentence += "$expected "
            assertEquals(input, sentence, committedBuffer.toString())
            assertEquals(expected, controller.transliterationEngine.precedingCommittedWords.last())
        }
    }

    @Test
    fun explicitHindiCommitsBeforePunctuationAndDone() {
        typeWord("ghar")
        controller.handleKeyAction(createCharKey('.'))
        assertEquals("घर.", committedBuffer.toString())
        typeWord("mera")
        controller.handleKeyAction(spaceKey.copy(id = KeyId("key_enter"), type = KeyType.ENTER))
        assertEquals("घर.मेरा", committedBuffer.toString())
        assertTrue(performed)
    }

    @Test
    fun explicitHindiPreservesLatestPreviewAndRejectsDelayedInference() {
        typeWord("ghar")
        val result = NeuralCandidateResult(
            sessionGeneration = controller.transliterationSessionGeneration,
            compositionRevision = controller.transliterationRevision,
            requestSequence = controller.transliterationRequestSequence,
            targetLanguage = TransliterationLanguage.HINDI,
            rawLatinInput = "ghar",
            candidates = listOf(NeuralCandidate("घरों", 95))
        )
        assertFalse(controller.applyNeuralCandidateResult(result.copy(rawLatinInput = "other")))
        assertTrue(controller.applyNeuralCandidateResult(result))
        assertEquals("घरों", composingText)
        controller.handleKeyAction(spaceKey)
        assertFalse(controller.applyNeuralCandidateResult(result))
        assertEquals("घरों ", committedBuffer.toString())
        assertEquals("", composingText)
        controller.handleKeyAction(backspaceKey)
        assertEquals("घरों", committedBuffer.toString())
    }

    @Test
    fun explicitRomanChoiceKeepsPreviousHindiAndDoesNotRecompose() {
        typeWord("ghar")
        controller.handleKeyAction(spaceKey)
        typeWord("namaste")
        controller.onSuggestionCandidateClicked(PredictionCandidate(
            displayText = "namaste", commitText = "namaste",
            kind = com.aeris.core.model.prediction.CandidateKind.COMPLETION,
            source = "RAW_LATIN", score = 100, languageTag = "en"
        ))
        assertEquals("घर namaste ", committedBuffer.toString())
        controller.handleKeyAction(backspaceKey)
        assertEquals("घर namaste", committedBuffer.toString())
        assertFalse(controller.isTransliterationComposing)
    }

    @Test
    fun englishModeIsLiteralAfterHindi() {
        typeWord("ghar")
        controller.handleKeyAction(spaceKey)
        RuntimeKeyboardConfigStore.setTransliterationEnabled(false)
        controller.switchToLanguage("en-US")
        typeWord("ghar")
        controller.handleKeyAction(spaceKey)
        assertEquals("घर ghar ", committedBuffer.toString())
    }

    @Test
    fun delayedEditorEchoAfterSpaceDoesNotFinalizeTheNextHindiWord() {
        typeWord("ghar")
        controller.handleKeyAction(spaceKey)
        typeWord("me")
        controller.onUpdateSelection(0, 0, 2, 2)
        controller.onUpdateSelection(2, 2, 3, 3)
        assertEquals("me", controller.rawLatinInput)
        typeWord("ra")
        controller.handleKeyAction(spaceKey)
        assertEquals("घर मेरा ", committedBuffer.toString())
    }

    @Test
    fun visibleRomanPreviewStaysRomanInExplicitMode() {
        typeWord("home")
        val literal = NeuralCandidateResult(
            sessionGeneration = controller.transliterationSessionGeneration,
            compositionRevision = controller.transliterationRevision,
            requestSequence = controller.transliterationRequestSequence,
            targetLanguage = TransliterationLanguage.HINDI,
            rawLatinInput = "home",
            candidates = listOf(NeuralCandidate("home", 95))
        )
        assertTrue(controller.applyNeuralCandidateResult(literal))
        controller.handleKeyAction(spaceKey)
        assertFalse(controller.applyNeuralCandidateResult(literal))
        assertEquals("home ", committedBuffer.toString())
    }

    @Test
    fun rejectedHindiPreviewIsReplacedAtSpaceWithoutDuplicatingThePrefix() {
        typeWord("gha")
        rejectPreview = true
        typeWord("r")
        assertFalse(composingText == "घर")
        rejectPreview = false
        controller.handleKeyAction(spaceKey)
        assertEquals("घर ", committedBuffer.toString())
        assertEquals("घर", controller.transliterationEngine.precedingCommittedWords.last())
        controller.handleKeyAction(backspaceKey)
        assertEquals("घर", committedBuffer.toString())
    }

    @Test
    fun rejectedHindiBoundaryRetainsWordForRetryAndDefersAction() {
        rejectPreview = true
        rejectCommit = true
        typeWord("ghar")
        val enter = spaceKey.copy(id = KeyId("key_enter"), type = KeyType.ENTER)
        controller.handleKeyAction(enter)
        assertFalse(performed)
        assertEquals("ghar", controller.rawLatinInput)
        assertTrue(controller.transliterationEngine.precedingCommittedWords.isEmpty())
        rejectCommit = false
        controller.handleKeyAction(enter)
        assertTrue(performed)
        assertEquals("घर", committedBuffer.toString())
    }

    @Test
    fun rejectedPreviewNeverReplaysIntoAnotherEditor() {
        rejectPreview = true
        typeWord("ghar")
        rejectPreview = false
        controller.startSession({ createTestInputConnection() }, createEditorInfo())
        assertEquals("", committedBuffer.toString())
        assertEquals("", composingText)
        assertEquals("", controller.rawLatinInput)
    }

    @Test
    fun remoteDispatchDoesNotConfirmTheFinalHindiPreview() {
        typeWord("gha")
        acknowledgeDispatchOnly = true
        rejectPreview = true
        typeWord("r")
        assertEquals("घा", composingText)
        controller.handleKeyAction(spaceKey)
        assertEquals("घर ", committedBuffer.toString())
        assertEquals("घर", controller.transliterationEngine.precedingCommittedWords.last())
    }

    @Test
    fun remoteDispatchOfRejectedCommitMustNotSendDone() {
        acknowledgeDispatchOnly = true
        rejectPreview = true
        rejectCommit = true
        typeWord("ghar")
        val enter = spaceKey.copy(id = KeyId("key_enter"), type = KeyType.ENTER)
        controller.handleKeyAction(enter)
        assertFalse(performed)
        assertEquals("ghar", controller.rawLatinInput)
        assertTrue(controller.transliterationEngine.precedingCommittedWords.isEmpty())
        rejectCommit = false
        controller.handleKeyAction(enter)
        assertEquals("घर", committedBuffer.toString())
        assertTrue(performed)
    }

    @Test
    fun rejectedPreviewSurvivesUnchangedSelectionButNotExternalMovement() {
        rejectPreview = true
        typeWord("ghar")
        controller.onUpdateSelection(0, 0, 0, 0)
        assertEquals("ghar", controller.rawLatinInput)
        controller.handleKeyAction(spaceKey)
        assertEquals("घर ", committedBuffer.toString())
        typeWord("ghar")
        controller.onUpdateSelection(3, 3, 1, 1)
        assertEquals("", controller.rawLatinInput)
        assertEquals("घर ", committedBuffer.toString())
    }

    @Test
    fun lostSpaceReadbackDoesNotInsertASecondCopyOnRetry() {
        typeWord("ghar")
        dropCommitReadback = true
        controller.handleKeyAction(spaceKey)
        assertEquals("घर ", committedBuffer.toString())
        assertTrue(controller.transliterationEngine.precedingCommittedWords.isEmpty())
        dropCommitReadback = false
        controller.handleKeyAction(spaceKey)
        assertEquals("घर ", committedBuffer.toString())
        assertEquals("घर", controller.transliterationEngine.precedingCommittedWords.last())
        assertEquals("", controller.rawLatinInput)
    }

    @Test
    fun confirmedWordDoesNotSuppressAnIdenticalFollowingWord() {
        typeWord("ghar")
        controller.handleKeyAction(spaceKey)
        typeWord("ghar")
        controller.handleKeyAction(spaceKey)
        assertEquals("घर घर ", committedBuffer.toString())
    }

    private fun startNoSuggestionsEditor() {
        controller.startSession({ connection }, createEditorInfo().apply {
            inputType = inputType or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        })
        val editor = controller.renderState.value.editorContext
        assertTrue(editor.isSensitive)
        assertTrue(controller.resolveTransliterationPolicy().enabled)
        val policy = controller.resolvePredictionPolicy(editor)
        assertFalse(policy.predictionsAllowed)
        assertFalse(policy.learningAllowed)
        assertFalse(policy.correctionsAllowed)
        typeWord("gha")
        acknowledgeDispatchOnly = true
        rejectPreview = true
        typeWord("r")
        assertEquals("घा", composingText)
    }

    @Test
    fun noSuggestionsSpaceRecoversStalePrefixWithoutSavingHistory() {
        startNoSuggestionsEditor()
        controller.handleKeyAction(spaceKey)
        assertEquals("घर ", committedBuffer.toString())
        assertTrue(controller.transliterationEngine.precedingCommittedWords.isEmpty())
        assertEquals("", controller.rawLatinInput)
    }

    @Test
    fun noSuggestionsDoneWaitsForConfirmationOfReplacement() {
        startNoSuggestionsEditor()
        val enter = spaceKey.copy(id = KeyId("key_enter"), type = KeyType.ENTER)
        rejectCommit = true
        controller.handleKeyAction(enter)
        assertFalse(performed)
        assertEquals("ghar", controller.rawLatinInput)
        rejectCommit = false
        controller.handleKeyAction(enter)
        assertTrue(performed)
        assertEquals("घर", committedBuffer.toString())
        assertTrue(controller.transliterationEngine.precedingCommittedWords.isEmpty())
    }

    @Test
    fun passwordVariationsNeverEnterHindiComposition() {
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) {
            controller.startSession({ connection }, createEditorInfo().apply {
                inputType = InputType.TYPE_CLASS_TEXT or variation
            })
            assertFalse(controller.resolveTransliterationPolicy().enabled)
            assertFalse(controller.isTransliterationComposing)
        }
    }

    private val enterKey = spaceKey.copy(id = KeyId("key_enter"), type = KeyType.ENTER)

    private fun loseSpaceReadback() {
        typeWord("ghar")
        dropCommitReadback = true
        controller.handleKeyAction(spaceKey)
        dropCommitReadback = false
        assertEquals("घर ", committedBuffer.toString())
        assertEquals("ghar", controller.rawLatinInput)
    }

    @Test
    fun lostSpaceThenDoneCommitsOnce() {
        loseSpaceReadback()
        controller.handleKeyAction(enterKey)
        assertEquals("घर ", committedBuffer.toString())
        assertEquals(listOf(EditorInfo.IME_ACTION_DONE), actions)
    }

    @Test
    fun lostSpaceThenSendUsesOriginalBoundary() {
        controller.startSession({ connection }, createEditorInfo().apply { imeOptions = EditorInfo.IME_ACTION_SEND })
        loseSpaceReadback()
        controller.handleKeyAction(enterKey)
        assertEquals("घर ", committedBuffer.toString())
        assertEquals(listOf(EditorInfo.IME_ACTION_SEND), actions)
    }

    @Test
    fun lostSpaceThenMultilineEnterAddsOnlyNewline() {
        controller.startSession({ connection }, createEditorInfo().apply {
            inputType = inputType or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        })
        loseSpaceReadback()
        controller.handleKeyAction(enterKey)
        assertEquals("घर \n", committedBuffer.toString())
        assertTrue(actions.isEmpty())
    }

    @Test
    fun lostSpaceThenLettersBeginANewWord() {
        loseSpaceReadback()
        typeWord("mera")
        controller.handleKeyAction(spaceKey)
        assertEquals("घर मेरा ", committedBuffer.toString())
    }

    @Test
    fun lostSpaceThenBackspaceRemovesSeparator() {
        loseSpaceReadback()
        controller.executeCanonicalBackspace()
        assertEquals("घर", committedBuffer.toString())
        assertEquals("", composingText)
        assertFalse(controller.isTransliterationComposing)
    }

    @Test
    fun lostSpaceThenPunctuationKeepsOriginalSeparator() {
        loseSpaceReadback()
        typeWord(".")
        assertEquals("घर .", committedBuffer.toString())
    }

    @Test
    fun lostSpaceThenSuggestionDoesNotReplacePreviousWord() {
        loseSpaceReadback()
        controller.onSuggestionCandidateClicked(PredictionCandidate(
            displayText = "मेरा", commitText = "मेरा",
            kind = com.aeris.core.model.prediction.CandidateKind.TRANSLITERATION,
            source = "test", score = 150, languageTag = "hi-IN"
        ))
        assertEquals("घर मेरा ", committedBuffer.toString())
        assertEquals(listOf("घर", "मेरा"), controller.transliterationEngine.precedingCommittedWords.takeLast(2))
    }

    @Test
    fun lostSpaceBlocksLateNeuralPreviewEvenIfRevisionMatches() {
        loseSpaceReadback()
        val late = NeuralCandidateResult(
            sessionGeneration = controller.transliterationSessionGeneration,
            compositionRevision = controller.transliterationRevision,
            requestSequence = controller.transliterationRequestSequence,
            targetLanguage = TransliterationLanguage.HINDI,
            rawLatinInput = "ghar", candidates = listOf(NeuralCandidate("ghar", 95))
        )
        assertFalse(controller.applyNeuralCandidateResult(late))
        assertEquals("", composingText)
        controller.handleKeyAction(enterKey)
        assertEquals("घर ", committedBuffer.toString())
        assertEquals(1, actions.size)
    }

    @Test
    fun lostSpaceThenSwitchNeverRefinishesOldWord() {
        loseSpaceReadback()
        controller.switchToLanguage("en-US")
        assertEquals("घर ", committedBuffer.toString())
        assertEquals("", composingText)
        assertFalse(controller.isTransliterationComposing)
    }

    @Test
    fun lostSpaceSurvivesStationaryAndAcceptedCursorEcho() {
        loseSpaceReadback()
        controller.onUpdateSelection(2, 2, 2, 2)
        controller.onUpdateSelection(2, 2, 3, 3)
        controller.handleKeyAction(enterKey)
        assertEquals("घर ", committedBuffer.toString())
        assertEquals(listOf("घर"), controller.transliterationEngine.precedingCommittedWords.toList())
        assertEquals(1, actions.size)
    }

    @Test
    fun lostSpaceExternalMoveDiscardsUnconfirmedWord() {
        loseSpaceReadback()
        controller.onUpdateSelection(3, 3, 0, 0)
        assertFalse(controller.isTransliterationComposing)
        controller.handleKeyAction(enterKey)
        assertEquals(1, writes)
        assertTrue(controller.transliterationEngine.precedingCommittedWords.isEmpty())
    }

    @Test
    fun lostSpaceSessionRestartCannotReplayIntoNewEditor() {
        loseSpaceReadback()
        committedBuffer.clear()
        controller.startSession({ createTestInputConnection() }, createEditorInfo())
        controller.handleKeyAction(enterKey)
        assertEquals("", committedBuffer.toString())
        assertEquals(1, writes)
    }

    @Test
    fun repeatedReadFailuresNeverSubmitOrWriteTwice() {
        loseSpaceReadback()
        blockReads = true
        repeat(3) { controller.handleKeyAction(enterKey) }
        assertTrue(actions.isEmpty())
        assertEquals("ghar", controller.rawLatinInput)
        assertEquals(1, writes)
        blockReads = false
        controller.handleKeyAction(enterKey)
        assertEquals("घर ", committedBuffer.toString())
        assertEquals(1, actions.size)
        assertEquals(1, writes)
    }

    @Test
    fun lostReadOfRejectedSpaceRetriesOriginalBoundaryBeforeDone() {
        typeWord("ghar")
        acknowledgeDispatchOnly = true
        rejectCommit = true
        dropCommitReadback = true
        controller.handleKeyAction(spaceKey)
        assertEquals("", committedBuffer.toString())
        dropCommitReadback = false
        rejectCommit = false
        controller.handleKeyAction(enterKey)
        assertEquals("घर ", committedBuffer.toString())
        assertEquals(2, writes)
        assertEquals(1, actions.size)
    }

    @Test
    fun repeatedWordCannotConfirmRefusedSecondWriteBySuffixAlone() {
        typeWord("ghar")
        controller.handleKeyAction(spaceKey)
        acknowledgeDispatchOnly = true
        rejectPreview = true
        typeWord("ghar")
        rejectCommit = true
        dropCommitReadback = true
        controller.handleKeyAction(spaceKey)
        dropCommitReadback = false
        controller.handleKeyAction(enterKey)
        assertTrue(actions.isEmpty())
        assertEquals("ghar", controller.rawLatinInput)
        rejectCommit = false
        controller.handleKeyAction(enterKey)
        assertEquals("घर घर ", committedBuffer.toString())
        assertEquals(1, actions.size)
    }

    @Test
    fun lostSpaceThenDoneInNoSuggestionsDoesNotRetainHistory() {
        controller.startSession({ connection }, createEditorInfo().apply {
            inputType = inputType or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        })
        loseSpaceReadback()
        controller.handleKeyAction(enterKey)
        assertEquals("घर ", committedBuffer.toString())
        assertEquals(1, actions.size)
        assertTrue(controller.transliterationEngine.precedingCommittedWords.isEmpty())
    }

    @Test
    fun lostSpaceRejectsChangedConnectionWithoutSessionCallback() {
        var current = connection
        controller.startSession({ current }, createEditorInfo())
        loseSpaceReadback()
        current = createTestInputConnection()
        committedBuffer.clear()
        controller.handleKeyAction(enterKey)
        assertEquals("", committedBuffer.toString())
        assertTrue(actions.isEmpty())
        assertFalse(controller.isTransliterationComposing)
    }

    @Test
    fun lostSpaceFollowedByMoveBackToOldPreviewOffsetIsExternal() {
        loseSpaceReadback()
        controller.onUpdateSelection(2, 2, 3, 3)
        controller.onUpdateSelection(3, 3, 2, 2)
        assertFalse(controller.isTransliterationComposing)
        assertTrue(controller.transliterationEngine.precedingCommittedWords.isEmpty())
    }

    @Test
    fun lostSpaceKeepsLettersInOrderDuringFurtherFailedReads() {
        loseSpaceReadback()
        blockReads = true
        typeWord("me")
        assertEquals("घर ", committedBuffer.toString())
        assertEquals("", composingText)
        blockReads = false
        typeWord("ra")
        controller.handleKeyAction(spaceKey)
        assertEquals("घर मेरा ", committedBuffer.toString())
    }

    @Test
    fun initiallyUnavailableReadDoesNotPreventSingleWrite() {
        typeWord("ghar")
        blockReads = true
        controller.handleKeyAction(spaceKey)
        assertEquals("घर ", committedBuffer.toString())
        controller.handleKeyAction(enterKey)
        assertTrue(actions.isEmpty())
        blockReads = false
        controller.handleKeyAction(enterKey)
        assertEquals(1, actions.size)
        assertEquals(1, writes)
    }

    @Test
    fun repeatedWordWithRejectedPreviewAndAppliedWriteIsNotInsertedThreeTimes() {
        typeWord("ghar")
        controller.handleKeyAction(spaceKey)
        acknowledgeDispatchOnly = true
        rejectPreview = true
        typeWord("ghar")
        dropCommitReadback = true
        controller.handleKeyAction(spaceKey)
        dropCommitReadback = false
        controller.handleKeyAction(enterKey)
        assertEquals("घर घर ", committedBuffer.toString())
        assertEquals(2, writes)
        assertEquals(1, actions.size)
    }

    @Test
    fun shortReadIsNotProofOfARejectedWrite() {
        loseSpaceReadback()
        partialRead = true
        controller.handleKeyAction(enterKey)
        assertEquals(1, writes)
        assertTrue(actions.isEmpty())
        partialRead = false
        controller.handleKeyAction(enterKey)
        assertEquals(1, actions.size)
        assertEquals("घर ", committedBuffer.toString())
    }

    @Test
    fun deferredLettersNeverCrossEditorSessions() {
        loseSpaceReadback()
        blockReads = true
        typeWord("me")
        controller.finishSession()
        blockReads = false
        committedBuffer.clear()
        controller.startSession({ createTestInputConnection() }, createEditorInfo())
        controller.handleKeyAction(enterKey)
        assertEquals("", committedBuffer.toString())
        assertEquals("", composingText)
    }

    @Test
    fun canonicalBackspaceWaitsInOrderWhenReadbackIsStillUnavailable() {
        loseSpaceReadback()
        blockReads = true
        controller.executeCanonicalBackspace()
        blockReads = false
        typeWord("m")
        assertEquals("घर", committedBuffer.toString())
        assertEquals("m", controller.rawLatinInput)
    }

    @Test
    fun punctuationThatStartedARejectedBoundaryIsRetained() {
        typeWord("gha")
        rejectPreview = true
        typeWord("r")
        rejectCommit = true
        typeWord(".")
        assertEquals("", committedBuffer.toString())
        rejectCommit = false
        controller.handleKeyAction(enterKey)
        assertEquals("घर.", committedBuffer.toString())
        assertEquals(1, actions.size)
    }

    @Test
    fun equalLengthExistingHindiSpanFinishesWithoutASecondInsertion() {
        typeWord("bharat")
        controller.executeCanonicalBackspace()
        assertEquals("भार", composingText)
        rejectPreview = true
        controller.executeCanonicalBackspace()
        assertEquals("bhar", controller.rawLatinInput)
        controller.handleKeyAction(enterKey)
        assertEquals("भार", committedBuffer.toString())
        assertEquals(1, actions.size)
        assertFalse(controller.isTransliterationComposing)
    }

    @Test
    fun matchingPreviouslyCommittedWordCannotSatisfyNewDone() {
        typeWord("ghar")
        controller.handleKeyAction(spaceKey)
        controller.executeCanonicalBackspace()
        assertEquals("घर", committedBuffer.toString())
        acknowledgeDispatchOnly = true
        rejectPreview = true
        typeWord("ghar")
        rejectCommit = true
        controller.handleKeyAction(enterKey)
        assertTrue(actions.isEmpty())
        assertEquals("ghar", controller.rawLatinInput)
        rejectCommit = false
        controller.handleKeyAction(enterKey)
        assertEquals("घरघर", committedBuffer.toString())
        assertEquals(1, actions.size)
    }

    @Test
    fun missingBaselineCannotConfirmRefusedRepeatFromOldSuffix() {
        typeWord("ghar")
        controller.handleKeyAction(spaceKey)
        acknowledgeDispatchOnly = true
        rejectPreview = true
        typeWord("ghar")
        rejectCommit = true
        blockReads = true
        controller.handleKeyAction(spaceKey)
        blockReads = false
        controller.handleKeyAction(enterKey)
        assertTrue(actions.isEmpty())
        assertEquals("ghar", controller.rawLatinInput)
        rejectCommit = false
        controller.handleKeyAction(enterKey)
        assertEquals("घर घर ", committedBuffer.toString())
        assertEquals(1, actions.size)
    }

    @Test
    fun predictedCursorAfterRefusalCannotRetargetTheRetry() {
        typeWord("ghar")
        acknowledgeDispatchOnly = true
        rejectCommit = true
        dropCommitReadback = true
        controller.handleKeyAction(spaceKey)
        dropCommitReadback = false
        rejectCommit = false
        composingText = ""
        committedBuffer.append("abc")
        controller.onUpdateSelection(2, 2, 3, 3)
        controller.handleKeyAction(enterKey)
        assertEquals("abc", committedBuffer.toString())
        assertTrue(actions.isEmpty())
        assertFalse(controller.isTransliterationComposing)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun settingsResumeAfterBlockedBoundaryWithoutAnotherEmission() = kotlinx.coroutines.test.runTest {
        controller.stopObservingSettings()
        controller = InputSessionController(context = null, coroutineScope = backgroundScope)
        controller.startSession({ connection }, createEditorInfo())
        testScheduler.runCurrent()
        loseSpaceReadback()
        blockReads = true
        RuntimeKeyboardConfigStore.setTransliterationMode(TransliterationMode.AUTO)
        testScheduler.runCurrent()
        assertEquals(TransliterationMode.LOCKED_LANGUAGE, controller.transliterationEngine.activeMode)
        blockReads = false
        controller.handleKeyAction(spaceKey)
        testScheduler.runCurrent()
        assertEquals(TransliterationMode.AUTO, controller.transliterationEngine.activeMode)
        assertEquals("घर ", committedBuffer.toString())
    }

    private fun startAtOffset(offset: Int) {
        committedBuffer.append("x".repeat(offset))
        controller.startSession({ connection }, createEditorInfo().apply {
            initialSelStart = offset
            initialSelEnd = offset
        })
    }

    @Test
    fun legacyEditorDonePastOffset255UsesAbsoluteSelection() {
        startAtOffset(300)
        typeWord("ghar")
        controller.handleKeyAction(enterKey)
        assertEquals("x".repeat(300) + "घर", committedBuffer.toString())
        assertEquals(listOf(EditorInfo.IME_ACTION_DONE), actions)
    }

    @Test
    fun legacyEditorPunctuationPastOffset255DoesNotStall() {
        startAtOffset(300)
        typeWord("ghar.")
        assertEquals("x".repeat(300) + "घर.", committedBuffer.toString())
    }

    @Test
    fun truncatedReadCannotAuthorizeASecondCopyOfAnAppliedRepeat() {
        typeWord("ghar")
        controller.handleKeyAction(spaceKey)
        acknowledgeDispatchOnly = true
        rejectPreview = true
        typeWord("ghar")
        readLimit = 3
        controller.handleKeyAction(spaceKey)
        controller.handleKeyAction(enterKey)
        assertEquals("घर घर ", committedBuffer.toString())
        assertEquals(2, writes)
        assertEquals(1, actions.size)
    }

    @Test
    fun missingPositionDoesNotTurnACappedReadIntoRejection() {
        typeWord("ghar")
        controller.handleKeyAction(spaceKey)
        acknowledgeDispatchOnly = true
        rejectPreview = true
        typeWord("ghar")
        readLimit = 3
        positionsAvailable = false
        controller.handleKeyAction(spaceKey)
        controller.handleKeyAction(enterKey)
        assertEquals(2, writes)
        assertTrue(actions.isEmpty())
        positionsAvailable = true
        controller.handleKeyAction(enterKey)
        assertEquals("घर घर ", committedBuffer.toString())
        assertEquals(1, actions.size)
    }

    @Test
    fun movedCaretAtIdenticalSuffixCannotReleaseDeferredDeletionOrDone() {
        typeWord("ghar")
        acknowledgeDispatchOnly = true
        rejectCommit = true
        dropCommitReadback = true
        controller.handleKeyAction(spaceKey)
        blockReads = true
        controller.executeCanonicalBackspace()
        // The receiving app moves to an existing identical suffix.
        composingText = ""
        committedBuffer.append("घर ")
        controller.onUpdateSelection(2, 2, 3, 3)
        blockReads = false
        dropCommitReadback = false
        rejectCommit = false
        controller.handleKeyAction(enterKey)
        assertEquals("घर ", committedBuffer.toString())
        assertTrue(actions.isEmpty())
        assertTrue(controller.transliterationEngine.precedingCommittedWords.isEmpty())
    }

    @Test
    fun editorWithNoBeforeCursorReadCanConfirmViaIndependentSnapshot() {
        typeWord("ghar")
        blockReads = true
        extractSuffix = true
        controller.handleKeyAction(spaceKey)
        controller.handleKeyAction(enterKey)
        assertEquals("घर ", committedBuffer.toString())
        assertEquals(1, writes)
        assertEquals(1, actions.size)
    }

    @Test
    fun blockedPasteReportsRetryAndDoesNotSaveThePayload() {
        loseSpaceReadback()
        blockReads = true
        assertFalse(controller.commitClipboardText("sample"))
        blockReads = false
        assertTrue(controller.commitClipboardText("retry"))
        assertEquals("घर retry", committedBuffer.toString())
    }

    @Test
    fun blockedEmojiReportsRetryWhenItStartsTheBoundary() {
        typeWord("ghar")
        blockReads = true
        assertFalse(controller.commitEmoji("🙂"))
        blockReads = false
        assertTrue(controller.commitEmoji("🙂"))
        assertEquals("घर🙂", committedBuffer.toString())
    }

    @Test
    fun restartingSameEditorFinishesRetainedCompositionBeforeNextPreview() {
        typeWord("ghar")
        assertEquals("घर", composingText)
        controller.startSession({ connection }, createEditorInfo().apply {
            initialSelStart = 2
            initialSelEnd = 2
        }, restarting = true)
        typeWord("mera")
        assertEquals("घरमेरा", committedBuffer.toString() + composingText)
    }

    @Test
    fun restartCannotFinishAnotherConnectionsComposition() {
        typeWord("ghar")
        controller.startSession({ createTestInputConnection() }, createEditorInfo(), restarting = true)
        assertEquals("", committedBuffer.toString())
        assertEquals("घर", composingText)
    }

    @Test
    fun sensitiveBoundaryNeverRequestsLegacyExtraction() {
        startNoSuggestionsEditor()
        dropCommitReadback = true
        controller.handleKeyAction(spaceKey)
        dropCommitReadback = false
        assertEquals("घर ", committedBuffer.toString())
        blockReads = true
        extractSuffix = true
        controller.handleKeyAction(enterKey)
        assertTrue(actions.isEmpty())
        blockReads = false
        controller.handleKeyAction(enterKey)
        assertEquals(1, actions.size)
        assertEquals(0, extractCalls)
    }

    @Test
    fun snapshotOnlyEditorCanSubmitDoneOnFirstPress() {
        typeWord("ghar")
        blockReads = true
        extractSuffix = true
        controller.handleKeyAction(enterKey)
        assertEquals("घर", committedBuffer.toString())
        assertEquals(1, actions.size)
    }

    @Test
    fun movedCaretWithoutIndependentEvidenceCannotSendDone() {
        positionsAvailable = false
        loseSpaceReadback()
        controller.onUpdateSelection(2, 2, 3, 3)
        controller.handleKeyAction(enterKey)
        assertEquals("घर ", committedBuffer.toString())
        assertTrue(actions.isEmpty())
        assertFalse(controller.isTransliterationComposing)
    }

    @Test
    fun toolInsertionWaitsForPositionWhenPreviewAlreadyMatches() {
        typeWord("ghar")
        positionsAvailable = false
        assertFalse(controller.commitEmoji("🙂"))
        assertEquals("घर", composingText)
        assertTrue(committedBuffer.isEmpty())
        positionsAvailable = true
        assertTrue(controller.commitEmoji("🙂"))
        assertEquals("घर🙂", committedBuffer.toString())
    }

    @Test
    fun cappedDirectReadCanConfirmDoneWithCompleteSnapshot() {
        typeWord("ghar")
        readLimit = 1
        extractSuffix = true
        controller.handleKeyAction(enterKey)
        assertEquals("घर", committedBuffer.toString())
        assertEquals(1, actions.size)
    }

    private fun restartAtBoundary(ic: InputConnection = connection, offset: Int = 3, field: Int = 0) {
        controller.startSession({ ic }, createEditorInfo().apply {
            initialSelStart = offset
            initialSelEnd = offset
            fieldId = field
        }, restarting = true)
    }

    @Test
    fun sameCaretRestartRecoversQueuedBackspace() {
        loseSpaceReadback()
        blockReads = true
        controller.executeCanonicalBackspace()
        blockReads = false
        restartAtBoundary()
        assertEquals("घर", committedBuffer.toString())
        assertEquals(1, writes)
    }

    @Test
    fun sameCaretRestartKeepsLettersWhileReadbackStillUnavailable() {
        loseSpaceReadback()
        blockReads = true
        typeWord("me")
        restartAtBoundary()
        blockReads = false
        typeWord("ra")
        controller.handleKeyAction(spaceKey)
        assertEquals("घर मेरा ", committedBuffer.toString())
        assertEquals(2, writes)
    }

    @Test
    fun restartAtAnotherFieldCannotReleaseQueuedBackspace() {
        loseSpaceReadback()
        blockReads = true
        controller.executeCanonicalBackspace()
        blockReads = false
        restartAtBoundary(field = 91)
        controller.handleKeyAction(enterKey)
        assertEquals("घर ", committedBuffer.toString())
    }

    @Test
    fun restartAtDifferentCaretCannotReleaseQueuedBackspace() {
        loseSpaceReadback()
        blockReads = true
        controller.executeCanonicalBackspace()
        blockReads = false
        restartAtBoundary(offset = 1)
        controller.handleKeyAction(enterKey)
        assertEquals("घर ", committedBuffer.toString())
    }

    private fun selectRoman() {
        controller.onSuggestionCandidateClicked(PredictionCandidate(
            displayText = "ghar", commitText = "ghar",
            kind = com.aeris.core.model.prediction.CandidateKind.COMPLETION,
            source = "RAW_LATIN", score = 100, languageTag = "en"
        ))
    }

    private fun editorFinishesPreview() {
        connection.finishComposingText()
        val caret = committedBuffer.length
        controller.onUpdateSelection(caret, caret, caret, caret, -1, -1)
    }

    @Test
    fun spaceReplacesPreviouslyFinishedPreview() {
        typeWord("ghar")
        editorFinishesPreview()
        controller.handleKeyAction(spaceKey)
        assertEquals("घर ", committedBuffer.toString())
        assertFalse(controller.isTransliterationComposing)
    }

    @Test
    fun spaceRetriesWhenTheEditorRejectsTheFirstCommitAfterReattaching() {
        typeWord("ghar")
        editorFinishesPreview()
        rejectCommit = true
        controller.handleKeyAction(spaceKey)
        assertEquals("घर", composingText)
        rejectCommit = false
        controller.handleKeyAction(spaceKey)
        assertEquals("घर ", committedBuffer.toString())
        assertFalse(controller.isTransliterationComposing)
    }

    @Test
    fun letterReplacesPreviouslyFinishedPreview() {
        typeWord("gha")
        editorFinishesPreview()
        typeWord("r")
        assertTrue(committedBuffer.isEmpty())
        assertEquals("घर", composingText)
    }

    @Test
    fun backspaceShortensPreviouslyFinishedPreview() {
        typeWord("gha")
        val prefix = composingText
        typeWord("r")
        assertEquals("घर", composingText)
        editorFinishesPreview()
        controller.executeCanonicalBackspace()
        assertTrue(committedBuffer.isEmpty())
        assertEquals(prefix, composingText)
        assertEquals("gha", controller.rawLatinInput)
    }

    @Test
    fun spaceReattachesDisplayedPrefixWhenTheFinalPreviewWasRejected() {
        typeWord("gha")
        rejectPreview = true
        typeWord("r")
        assertFalse(composingText == "घर")
        rejectPreview = false
        editorFinishesPreview()
        controller.handleKeyAction(spaceKey)
        assertEquals("घर ", committedBuffer.toString())
    }

    @Test
    fun spaceDoesNotRewriteFinishedPreviewWhenTextChanged() {
        typeWord("ghar")
        editorFinishesPreview()
        committedBuffer.replace(0, committedBuffer.length, "ab")
        controller.handleKeyAction(spaceKey)
        assertEquals("ab", committedBuffer.toString())
        assertEquals(0, writes)
    }

    @Test
    fun doneFinishesVerifiedPreviewWithoutRewritingIt() {
        typeWord("ghar")
        editorFinishesPreview()
        controller.handleKeyAction(enterKey)
        assertEquals("घर", committedBuffer.toString())
        assertEquals(0, writes)
        assertEquals(listOf(EditorInfo.IME_ACTION_DONE), actions)
    }

    @Test
    fun romanChoiceReplacesPreviouslyFinishedPreviewOnly() {
        typeWord("ghar")
        controller.handleKeyAction(spaceKey)
        typeWord("ghar")
        editorFinishesPreview()
        selectRoman()
        assertEquals("घर ghar ", committedBuffer.toString())
    }

    @Test
    fun changedPreviewIsNotOverwrittenByStaleRomanChoice() {
        typeWord("ghar")
        composingText = ""
        committedBuffer.append("ab")
        controller.onUpdateSelection(2, 2, 2, 2, -1, -1)
        selectRoman()
        assertEquals("ab", committedBuffer.toString())
    }

    @Test
    fun moveBeforePositionReadCannotReleaseBackspaceOrDone() {
        typeWord("ghar")
        trailingSpace = true
        moveBeforePositionRead = true
        rejectCommit = true
        acknowledgeDispatchOnly = true
        dropCommitReadback = true
        controller.handleKeyAction(spaceKey)
        blockReads = true
        controller.executeCanonicalBackspace()
        controller.onUpdateSelection(2, 2, 3, 3)
        blockReads = false
        controller.handleKeyAction(enterKey)
        assertEquals("घर ", committedBuffer.toString())
        assertTrue(actions.isEmpty())
    }

    @Test
    fun delayedSelectionCallbackCannotSubmitAnOlderSuffix() {
        typeWord("ghar")
        trailingSpace = true
        moveBeforePositionRead = true
        rejectCommit = true
        acknowledgeDispatchOnly = true
        dropCommitReadback = true
        controller.handleKeyAction(spaceKey)
        blockReads = true
        controller.executeCanonicalBackspace()
        blockReads = false
        controller.handleKeyAction(enterKey)
        assertEquals("घर ", committedBuffer.toString())
        assertTrue(actions.isEmpty())
    }

    @Test
    fun autoRestartPreservesOwnedPreview() {
        useAutomaticMode()
        typeWord("ghar")
        val original = composingText
        assertTrue(original.isNotEmpty())
        restartAtBoundary(offset = original.length)
        typeWord("mera")
        assertEquals(original, committedBuffer.toString())
        assertTrue(composingText.isNotEmpty())
        assertEquals(0, writes)
    }

    @Test
    fun autoRestartNeverFinishesDifferentConnection() {
        useAutomaticMode()
        typeWord("ghar")
        val original = composingText
        restartAtBoundary(createTestInputConnection(), offset = original.length)
        assertEquals("", committedBuffer.toString())
        assertEquals(original, composingText)
        assertEquals(0, writes)
    }

    private fun queueBeforeDelayedEcho(edit: () -> Unit) {
        positionsAvailable = false
        acknowledgeDispatchOnly = true
        loseSpaceReadback()
        blockReads = true
        edit()
        controller.onUpdateSelection(2, 2, 3, 3, -1, -1)
        assertTrue(actions.isEmpty())
        assertEquals(1, writes)
    }

    @Test
    fun confirmedCallbackDrainsQueuedDeletionWithoutAnotherKey() {
        positionsAvailable = false
        acknowledgeDispatchOnly = true
        loseSpaceReadback()
        blockReads = true
        controller.executeCanonicalBackspace()
        blockReads = false
        positionsAvailable = true
        extractSuffix = true
        controller.onUpdateSelection(2, 2, 3, 3, -1, -1)
        assertEquals("घर", committedBuffer.toString())
        assertEquals(1, writes)
        assertTrue(actions.isEmpty())
        assertFalse(controller.needsEditRecovery)
    }

    @Test
    fun delayedSpaceEchoReplaysLettersBeforeDone() {
        queueBeforeDelayedEcho { typeWord("mera") }
        extractSuffix = true
        positionsAvailable = true
        blockReads = false
        controller.handleKeyAction(enterKey)
        assertEquals("घर मेरा", committedBuffer.toString())
        // Done finishes the already visible second span without another commitText.
        assertEquals(1, writes)
        assertEquals(listOf(EditorInfo.IME_ACTION_DONE), actions)
    }

    @Test
    fun delayedSpaceEchoReplaysDeletionExactlyOnce() {
        queueBeforeDelayedEcho { controller.executeCanonicalBackspace() }
        extractSuffix = true
        positionsAvailable = true
        blockReads = false
        controller.handleKeyAction(enterKey)
        assertEquals("घर", committedBuffer.toString())
        assertEquals(1, writes)
        assertEquals(listOf(EditorInfo.IME_ACTION_DONE), actions)
    }

    @Test
    fun delayedEchoDoesNotReleaseEditsFromSuffixAlone() {
        queueBeforeDelayedEcho { typeWord("me") }
        blockReads = false
        controller.handleKeyAction(enterKey)
        assertTrue(actions.isEmpty())
        assertTrue(controller.needsEditRecovery)
        assertEquals("घर ", committedBuffer.toString())
        extractSuffix = true
        positionsAvailable = true
        typeWord("ra")
        controller.handleKeyAction(spaceKey)
        assertEquals("घर मेरा ", committedBuffer.toString())
    }

    @Test
    fun delayedEchoCannotConfirmPreExistingSeparatorEvenWithSnapshot() {
        trailingSpace = true
        queueBeforeDelayedEcho { controller.executeCanonicalBackspace() }
        positionsAvailable = true
        extractSuffix = true
        blockReads = false
        controller.handleKeyAction(enterKey)
        assertEquals("घर ", committedBuffer.toString())
        assertTrue(actions.isEmpty())
    }

    @Test
    fun staleCandidateCannotCommitAfterExternalMove() = kotlinx.coroutines.test.runTest {
        controller.stopObservingSettings()
        controller = InputSessionController(context = null, coroutineScope = backgroundScope)
        controller.startSession({ connection }, createEditorInfo())
        testScheduler.runCurrent()
        typeWord("ghar")
        testScheduler.runCurrent()
        val before = controller.predictionCoordinator.suggestionState.first { it.candidates.isNotEmpty() }
        controller.onUpdateSelection(2, 2, 0, 0)
        controller.onSuggestionCandidateClicked(before.candidates.first())
        testScheduler.runCurrent()
        assertTrue(controller.predictionCoordinator.suggestionState.value.candidates.isEmpty())
        assertTrue(controller.renderState.value.suggestionState.candidates.isEmpty())
        assertEquals(0, writes)
        assertEquals("घर", committedBuffer.toString())
    }

    @Test
    fun detachedWriteInvalidatesSuggestions() = kotlinx.coroutines.test.runTest {
        controller.stopObservingSettings()
        controller = InputSessionController(context = null, coroutineScope = backgroundScope)
        var current = connection
        controller.startSession({ current }, createEditorInfo())
        testScheduler.runCurrent()
        loseSpaceReadback()
        testScheduler.runCurrent()
        controller.predictionCoordinator.suggestionState.first { it.candidates.isNotEmpty() }
        current = createTestInputConnection()
        controller.handleKeyAction(enterKey)
        testScheduler.runCurrent()
        assertTrue(controller.predictionCoordinator.suggestionState.value.candidates.isEmpty())
        assertTrue(controller.renderState.value.suggestionState.candidates.isEmpty())
        assertTrue(actions.isEmpty())
        assertEquals(1, writes)
    }

    @Test
    fun firstLetterAfterAmbiguousEchoSurvivesUntilSnapshot() {
        queueBeforeDelayedEcho { }
        blockReads = false
        typeWord("me")
        assertTrue(controller.needsEditRecovery)
        positionsAvailable = true
        extractSuffix = true
        typeWord("ra")
        controller.handleKeyAction(spaceKey)
        assertEquals("घर मेरा ", committedBuffer.toString())
        assertFalse(controller.needsEditRecovery)
    }

    @Test
    fun delayedSnapshotCanConfirmQueuedBackspaceAfterSameConnectionRestart() {
        queueBeforeDelayedEcho { controller.executeCanonicalBackspace() }
        restartAtBoundary()
        blockReads = false
        positionsAvailable = true
        extractSuffix = true
        controller.handleKeyAction(enterKey)
        assertEquals("घर", committedBuffer.toString())
        assertEquals(listOf(EditorInfo.IME_ACTION_DONE), actions)
    }

    @Test
    fun detachmentDuringReplayDropsRemainingEditsAndBlocksDone() {
        loseSpaceReadback()
        blockReads = true
        typeWord("mera.!")
        assertEquals("घर ", committedBuffer.toString())
        blockReads = false
        detachPreviewOnPositionRead = true
        controller.handleKeyAction(enterKey)
        assertFalse("The replay must reach the moved-caret fixture", detachPreviewOnPositionRead)
        assertEquals("घर मेरा", committedBuffer.toString())
        assertTrue(actions.isEmpty())
        assertTrue(controller.needsEditRecovery)
        assertEquals(1, writes)
        // The next explicit Done acknowledges recovery, not the lost edits.
        controller.handleKeyAction(enterKey)
        assertTrue(actions.isEmpty())
        assertEquals("घर मेरा", committedBuffer.toString())
    }

    @Test
    fun abandonedQueuedEditSignalsRecoveryAndGuardsSubmission() {
        queueBeforeDelayedEcho { typeWord("me") }
        controller.onUpdateSelection(3, 3, 0, 0)
        assertTrue(controller.needsEditRecovery)
        controller.handleKeyAction(enterKey)
        assertTrue(actions.isEmpty())
        assertEquals("घर ", committedBuffer.toString())
        assertEquals(1, writes)
    }
}

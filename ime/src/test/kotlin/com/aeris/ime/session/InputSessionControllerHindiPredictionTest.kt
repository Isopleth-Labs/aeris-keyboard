package com.aeris.ime.session

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.session.EditorLayoutMode
import com.aeris.core.model.session.InputClass
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * End-to-end integration tests for Hindi Script Prediction Core, Candidate Acceptance,
 * and Editor Specific Layout Precedence inside InputSessionController.
 */
class InputSessionControllerHindiPredictionTest {

    private lateinit var controller: InputSessionController

    private val globeKey = CompiledKey(
        id = KeyId("key_globe"),
        type = KeyType.LANGUAGE_SWITCH,
        primaryLabel = "🌐",
        visualBounds = AerisRect(0f, 0f, 40f, 40f),
        touchBounds = AerisRect(0f, 0f, 40f, 40f)
    )

    private fun createEditorInfo(
        inputType: Int,
        imeOptions: Int = EditorInfo.IME_ACTION_DONE,
        packageName: String = "com.aeris.test"
    ): EditorInfo {
        return EditorInfo().apply {
            this.inputType = inputType
            this.imeOptions = imeOptions
            this.packageName = packageName
            this.initialSelStart = 0
            this.initialSelEnd = 0
        }
    }

    @Before
    fun setUp() {
        RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_ENHANCED_INSCRIPT)
        controller = InputSessionController(context = null)
    }

    @After
    fun tearDown() {
        RuntimeKeyboardConfigStore.resetToDefaults()
    }

    @Test
    fun testHindiSwitchAndComposingCandidateAcceptance() {
        // 1. Switch to Hindi
        controller.handleKeyAction(globeKey)
        assertEquals(LayoutPresetId.HINDI_ENHANCED_INSCRIPT, controller.renderState.value.presetId)

        // 2. Simulate typing Hindi characters 'भ' + 'ा'
        val keyBha = CompiledKey(
            id = KeyId("key_bha"),
            type = KeyType.CHARACTER,
            primaryLabel = "भ",
            commitText = "भ",
            visualBounds = AerisRect(0f, 0f, 40f, 40f),
            touchBounds = AerisRect(0f, 0f, 40f, 40f)
        )
        val keyAaMatra = CompiledKey(
            id = KeyId("key_aa_matra"),
            type = KeyType.CHARACTER,
            primaryLabel = "ा",
            commitText = "ा",
            visualBounds = AerisRect(0f, 0f, 40f, 40f),
            touchBounds = AerisRect(0f, 0f, 40f, 40f)
        )

        controller.handleKeyAction(keyBha)
        controller.handleKeyAction(keyAaMatra)

        assertEquals("भा", controller.compositionSession.getActiveComposingToken().text)

        // 3. Accept candidate "भारत"
        val candidate = PredictionCandidate(
            displayText = "भारत",
            commitText = "भारत",
            kind = CandidateKind.COMPLETION,
            source = "hindi_lexicon",
            score = 250,
            languageTag = "hi-IN"
        )

        controller.onSuggestionCandidateClicked(candidate)

        // 4. Verify composing token is cleared and context history updated
        val activeToken = controller.compositionSession.getActiveComposingToken()
        assertFalse(activeToken.isComposingActive)
        assertEquals("", activeToken.text)

        val plan = controller.compositionSession.createCandidateAcceptancePlan(candidate)
        assertEquals("भारत ", plan.textToCommit)
    }

    @Test
    fun testNumericAndPhonePrecedenceSuppressesHindiPrediction() {
        // Switch to Hindi
        controller.handleKeyAction(globeKey)
        assertEquals(LayoutPresetId.HINDI_ENHANCED_INSCRIPT, controller.renderState.value.presetId)

        // 1. PHONE Editor: Suggestions suppressed, prediction disallowed
        val phoneInfo = createEditorInfo(InputType.TYPE_CLASS_PHONE)
        controller.startSession({ null }, phoneInfo)
        val phonePolicy = controller.resolvePredictionPolicy(controller.renderState.value.editorContext)
        assertFalse("PHONE editor must disallow prediction", phonePolicy.predictionsAllowed)
        assertFalse("PHONE editor must disallow learning", phonePolicy.learningAllowed)
        assertEquals(EditorLayoutMode.PHONE, controller.renderState.value.editorContext.layoutMode)

        // 2. NUMBER Editor: Suggestions suppressed, prediction disallowed
        val numberInfo = createEditorInfo(InputType.TYPE_CLASS_NUMBER)
        controller.startSession({ null }, numberInfo)
        val numberPolicy = controller.resolvePredictionPolicy(controller.renderState.value.editorContext)
        assertFalse("NUMBER editor must disallow prediction", numberPolicy.predictionsAllowed)
        assertEquals(EditorLayoutMode.NUMBER, controller.renderState.value.editorContext.layoutMode)

        // 3. NUMERIC_PASSWORD: Suggestions suppressed, prediction disallowed
        val pinInfo = createEditorInfo(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        controller.startSession({ null }, pinInfo)
        val pinPolicy = controller.resolvePredictionPolicy(controller.renderState.value.editorContext)
        assertFalse("PIN editor must disallow prediction", pinPolicy.predictionsAllowed)

        // 4. Return to NORMAL TEXT: Hindi prediction permitted
        val textInfo = createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL)
        controller.startSession({ null }, textInfo)
        val textPolicy = controller.resolvePredictionPolicy(controller.renderState.value.editorContext)
        assertTrue("NORMAL TEXT editor must allow prediction", textPolicy.predictionsAllowed)
        assertEquals("hi-IN", textPolicy.languageTag)
    }

    @Test
    fun testHindiAutocorrectStrictlyDisabled() {
        controller.handleKeyAction(globeKey)
        val policy = controller.resolvePredictionPolicy(controller.renderState.value.editorContext)
        val autocorrect = controller.predictionEngine.evaluateWordCommit("भारत", policy)
        assertNull("Hindi autocorrect must be null (strictly disabled in Phase 2B.1b)", autocorrect)
    }
}

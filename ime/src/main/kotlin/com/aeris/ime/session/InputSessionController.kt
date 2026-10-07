package com.aeris.ime.session

import android.content.Context
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.IndicGlyphMetadata
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.CompiledLayout
import com.aeris.core.model.layout.LayoutOptions
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.render.DynamicPalette
import com.aeris.core.model.render.GestureVisualState
import com.aeris.core.model.render.KeyboardColors
import com.aeris.core.model.render.KeyboardRenderState
import com.aeris.core.model.render.KeyboardTheme
import com.aeris.core.model.render.ThemeMode
import com.aeris.core.model.session.EditorContext
import com.aeris.core.model.session.EditorLayoutMode
import com.aeris.core.model.session.ImeAction
import com.aeris.core.model.session.InputClass
import com.aeris.core.model.session.InputVariation
import com.aeris.core.model.session.LayerType
import com.aeris.core.model.session.ShiftState
import com.aeris.core.model.capitalization.CapitalizationPolicyResolver
import com.aeris.core.model.capitalization.ManualShiftState
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.core.model.prediction.SuggestionState
import com.aeris.engine.gesture.GestureAction
import com.aeris.engine.gesture.GestureEngine
import com.aeris.engine.input.CompositionSession
import com.aeris.engine.input.CompositionSource
import com.aeris.engine.input.InputConnectionAdapter
import com.aeris.engine.input.indic.HindiItransResolver
import com.aeris.engine.input.indic.ItransInputToken
import com.aeris.engine.input.indic.ResolverBoundaryAction
import com.aeris.engine.input.transliteration.HindiTransliterationModel
import com.aeris.engine.input.transliteration.MultilingualTransliterationEngine
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.core.model.transliteration.TransliterationMode
import com.aeris.core.model.transliteration.TransliterationRequest
import com.aeris.core.model.transliteration.TransliterationResult
import com.aeris.core.model.transliteration.TransliterationSessionPolicy
import com.aeris.core.model.transliteration.TransliterationSessionPolicyInput
import com.aeris.core.model.transliteration.TransliterationPolicyReason
import com.aeris.engine.layout.EmergencyLayout
import com.aeris.engine.layout.presets.LayoutPresetRepository
import com.aeris.engine.layout.runtime.LayoutRuntime
import com.aeris.engine.prediction.DefaultPredictionEngine
import com.aeris.engine.prediction.coordinator.PredictionCoordinator
import com.aeris.engine.touch.TouchTargetEngine
import com.aeris.engine.touch.TouchLikelihoodProvider
import com.aeris.engine.touch.TouchObservation
import com.aeris.ime.haptics.AerisHaptics
import com.aeris.ime.haptics.HapticFeedbackType
import com.aeris.ime.sound.KeySoundPlayer
import com.aeris.ime.sound.KeySoundPolicy
import com.aeris.ime.parser.EditorContextParser
import com.aeris.ime.theme.AerisThemeTokens
import com.aeris.ime.observation.AlphaObservationRecorder
import com.aeris.ime.observation.ContinuousTelemetryManager
import com.aeris.ime.observation.TouchTimelineEvent
import com.aeris.ime.observation.TwoThumbRolloverTracer
import com.aeris.core.model.render.PressTonalProfile
import com.aeris.core.model.transliteration.NeuralCandidateResult
import com.aeris.core.model.transliteration.TransliterationInferenceRequest
import com.aeris.engine.input.transliteration.BetaSafeCommitPolicy
import com.aeris.engine.input.transliteration.CodeSwitchModel
import com.aeris.engine.input.transliteration.CommitAction
import com.aeris.engine.input.transliteration.CommitPolicy
import com.aeris.engine.input.transliteration.TransliterationCandidateGenerator
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * F2.15 Pointer-Isolated Session Track.
 * Bounded per-pointer state slots guaranteeing that concurrent two-thumb touches
 * maintain independent coordinates, timestamps, and hysteresis keys.
 */
class PointerSessionTrack {
    var pointerId: Int = -1
    var isActive: Boolean = false
    var downKey: CompiledKey? = null
    var downX: Float = 0f
    var downY: Float = 0f
    var downWidth: Float = 0f
    var downHeight: Float = 0f
    var downDensity: Float = 1.0f
    var downTimeMs: Long = 0L
    var downScreenX: Float = 0f
    var downScreenY: Float = 0f
    var downHardwareNs: Long = 0L
    var downCallbackNs: Long = 0L
    var hysteresisInitialKey: CompiledKey? = null
    var hysteresisActiveKey: CompiledKey? = null
    var hysteresisCandidateKey: CompiledKey? = null
    var hysteresisCandidateStartMs: Long = 0L

    fun reset() {
        pointerId = -1
        isActive = false
        downKey = null
        downX = 0f
        downY = 0f
        downWidth = 0f
        downHeight = 0f
        downDensity = 1.0f
        downTimeMs = 0L
        downScreenX = 0f
        downScreenY = 0f
        downHardwareNs = 0L
        downCallbackNs = 0L
        hysteresisInitialKey = null
        hysteresisActiveKey = null
        hysteresisCandidateKey = null
        hysteresisCandidateStartMs = 0L
    }
}

class InputSessionController(
    private val context: Context? = null,
    private val coroutineScope: CoroutineScope = CoroutineScope(Dispatchers.Default + Job()),
    private val mainDispatcher: CoroutineDispatcher = try { Dispatchers.Main } catch (_: Throwable) { Dispatchers.Default },
    keySoundPlayer: KeySoundPlayer? = null
) {
    internal val keySoundPlayer: KeySoundPlayer? = keySoundPlayer ?: context?.let { ctx ->
        try {
            val audioManager = ctx.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
            com.aeris.ime.sound.SystemKeySoundPlayer(audioManager)
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        const val MAX_POINTER_TRACKS = 10
    }

    private val pointerTracks = Array(MAX_POINTER_TRACKS) { PointerSessionTrack() }

    internal fun getPointerTrack(pointerId: Int): PointerSessionTrack {
        val idx = pointerId.coerceIn(0, MAX_POINTER_TRACKS - 1)
        return pointerTracks[idx]
    }

    private val touchTargetEngine = TouchTargetEngine()
    internal val touchLikelihoodProvider = TouchLikelihoodProvider()
    @Volatile internal var latestTouchObservation: TouchObservation? = null
        private set
    private val currentTransliterationTouches = mutableListOf<TouchObservation>()
    val gestureEngine = GestureEngine()
    private val inputConnectionAdapter = InputConnectionAdapter()
    private val krutiDevResolver = com.aeris.engine.input.indic.KrutiDevUnicodeResolver()
    private val remingtonResolver = com.aeris.engine.input.indic.RemingtonUnicodeResolver()
    internal val hindiItransResolver = HindiItransResolver()
    internal val transliterationEngine = MultilingualTransliterationEngine(
        initialModels = listOf(HindiTransliterationModel()),
        initialLanguage = TransliterationLanguage.HINDI,
        initialMode = TransliterationMode.LOCKED_LANGUAGE
    )
    val rawLatinInput: String get() = transliterationEngine.rawLatinInput
    val isTransliterationComposing: Boolean get() = transliterationEngine.isComposing
    val activeTransliterationLanguage: TransliterationLanguage get() = transliterationEngine.activeLanguage

    internal val compositionSession = CompositionSession()
    internal val predictionEngine = DefaultPredictionEngine()
    internal val predictionCoordinator = PredictionCoordinator(predictionEngine, coroutineScope)

    private var activePresetId = RuntimeKeyboardConfigStore.config.value.presetId
    private var activeLanguageTag: String = RuntimeKeyboardConfigStore.config.value.currentLanguageTag
    private var activeThemeMode = RuntimeKeyboardConfigStore.config.value.themeMode
    private var activeDynamicPalette = RuntimeKeyboardConfigStore.config.value.dynamicPalette
    private var isSystemDark = false
    private var currentLayoutSessionId: Long = 1L
    private var hostView: View? = null
    var onContactInvalidate: ((android.graphics.Rect?) -> Unit)? = null
    var onFullSurfaceInvalidate: ((com.aeris.ime.ui.ContactVisualHotState.FullSurfaceInvalidationSource) -> Unit)? = null
    var manualShiftState: ManualShiftState = ManualShiftState.AUTO
        internal set

    private val _renderState = MutableStateFlow(createInitialState())
    val renderState: StateFlow<KeyboardRenderState> = _renderState.asStateFlow()

    private val activeKeyPointers = java.util.concurrent.ConcurrentHashMap<Int, CompiledKey>()
    private var activePressedKey: CompiledKey? = null
    private var lastDownX: Float = 0f
    private var lastDownY: Float = 0f
    private var lastDownWidth: Float = 0f
    private var lastDownHeight: Float = 0f
    private var lastDownDensity: Float = 1.0f
    private var lastDownTimeMs: Long = 0L
    private var lastDownScreenX: Float = 0f
    private var lastDownScreenY: Float = 0f
    private var lastSpaceTimestamp: Long = 0L
    private var expectedCursorPosition: Int = -1
    private var internalEditBatchDepth: Int = 0
    private val editLock = Any()

    // F2.12B Hardware Delivery Authority & Timing State (Monotonic Nanoseconds)
    private var lastDownHardwareNs: Long = 0L
    private var lastDownCallbackNs: Long = 0L
    private var lastUpHardwareNs: Long = 0L
    private var lastUpCallbackNs: Long = 0L
    private var lastDeliveryMode: String = "DIRECT_MOTION_EVENT"

    // F2.9 Glass Touch Timeline Tracking State (Monotonic Nanoseconds)
    private var actionDownNs: Long = 0L
    private var primaryKeyResolvedNs: Long = 0L
    private var pressedStateSetNs: Long = 0L
    internal var hapticRequestNs: Long = 0L
    private var actionUpNs: Long = 0L
    private var gestureTapAcceptedNs: Long = 0L
    private var handleKeyActionNs: Long = 0L
    private var commitKeyNs: Long = 0L
    private var inputConnectionMutationNs: Long = 0L
    private var pressedStateClearNs: Long = 0L
    private var lastTapUpNs: Long = 0L

    // F2.9 Bounded Drift Hysteresis State
    private var hysteresisInitialKey: CompiledKey? = null
    private var hysteresisActiveKey: CompiledKey? = null
    private var hysteresisCandidateKey: CompiledKey? = null
    private var hysteresisCandidateStartMs: Long = 0L

    internal fun recordTextMutationComplete() {
        val tNow = System.nanoTime()
        commitKeyNs = tNow
        inputConnectionMutationNs = tNow
        val eventUpToTextNs = (tNow - lastUpHardwareNs).coerceAtLeast(0L)
        val softwareUpToTextNs = (tNow - lastUpCallbackNs).coerceAtLeast(0L)
        ContinuousTelemetryManager.recordUpDelivery(eventUpToTextNs, softwareUpToTextNs)

        val eventDownToIcNs = (tNow - lastDownHardwareNs).coerceAtLeast(0L)
        val eventDownToMutationNs = (tNow - lastDownHardwareNs).coerceAtLeast(0L)
        val eventUpToIcNs = eventUpToTextNs
        val eventUpToMutationNs = eventUpToTextNs
        ContinuousTelemetryManager.recordAuthoritativeMutationDelivery(
            eventDownToIcNs = eventDownToIcNs,
            eventDownToMutationNs = eventDownToMutationNs,
            eventUpToIcNs = eventUpToIcNs,
            eventUpToMutationNs = eventUpToMutationNs
        )
    }

    private fun commitTextViaAdapter(text: String) {
        commitKeyNs = System.nanoTime()
        inputConnectionAdapter.commitText(text)
        recordTextMutationComplete()
    }

    val benchmarkManager: HumanTargetTapBenchmarkManager? = context?.let { ctx ->
        HumanTargetTapBenchmarkManager(ctx, touchTargetEngine)
    }

    @Volatile
    private var backspaceRepeatJob: Job? = null
    @Volatile
    var hasRepeatedDuringCurrentHold: Boolean = false
        private set
    @Volatile
    var hasTransferredToSwipeDelete: Boolean = false
        private set
    @Volatile
    private var activeBackspacePointerId: Int = -1
    @Volatile
    var completedRepeatCount: Int = 0
        private set

    internal var transliterationSessionGeneration: Long = 1L
        private set
    internal var transliterationRevision: Long = 0L
        private set
    internal var transliterationRequestSequence: Long = 0L
        private set
    internal var transliterationLastAcceptedSequence: Long = 0L
        private set

    var candidateGenerator: TransliterationCandidateGenerator? = null
    private var activeNeuralInferenceJob: Job? = null
    private var pendingTouchEvidenceJob: Job? = null
    var minNeuralInputLength: Int = 1

    private val codeSwitchModel: CodeSwitchModel = CodeSwitchModel.default()
    var commitPolicy: CommitPolicy = BetaSafeCommitPolicy.default(codeSwitchModel = codeSwitchModel)

    fun resolveTransliterationPolicy(): TransliterationSessionPolicy {
        val config = RuntimeKeyboardConfigStore.config.value
        val editorContext = _renderState.value.editorContext
        val targetLang = com.aeris.core.model.language.LanguageDefinitions.getByTag(activeLanguageTag)?.transliterationLanguage
            ?: config.transliterationTargetLanguage
        val isIndic = com.aeris.core.model.language.LanguageDefinitions.isIndic(activeLanguageTag)
        val translitEnabled = if (isIndic) {
            activePresetId == LayoutPresetId.HINDI_TRANSLITERATION || activePresetId == LayoutPresetId.AERIS_DEFAULT
        } else {
            config.transliterationEnabled
        }
        val input = TransliterationSessionPolicyInput(
            activeLayoutPreset = activePresetId,
            activeLanguageBinding = activeLanguageTag,
            editorLayoutMode = editorContext.layoutMode,
            transliterationEnabled = translitEnabled,
            transliterationMode = TransliterationMode.LOCKED_LANGUAGE,
            lockedTargetLanguage = targetLang
        )
        return TransliterationSessionPolicy.resolve(input)
    }

    internal fun finalizeTransliterationAndReset(separator: String = "") {
        synchronized(editLock) {
            if (transliterationEngine.isComposing) {
                val rawLatin = transliterationEngine.rawLatinInput
                val candidates = transliterationEngine.candidateAlternatives
                val history = transliterationEngine.precedingCommittedWords
                val mode = transliterationEngine.activeMode.name
                val scriptEvidence = codeSwitchModel.estimateScriptIntentEvidence(rawLatin, history)
                val decision = commitPolicy.evaluateCommit(
                    rankedCandidates = candidates,
                    rawInput = rawLatin,
                    mode = mode,
                    causalContext = history,
                    scriptIntentEvidence = scriptEvidence
                )
                val textToCommit = when (decision.action) {
                    CommitAction.AUTOCOMMIT_TOP1 -> decision.selectedText
                    CommitAction.ABSTAIN_PRESERVE_RAW -> rawLatin
                }
                AlphaObservationRecorder.onBoundaryCommit(
                    separator = separator,
                    tokenCommitted = textToCommit.isNotEmpty()
                )
                ContinuousTelemetryManager.onBoundaryCommit(
                    separator = separator,
                    tokenCommitted = textToCommit.isNotEmpty()
                )
                transliterationEngine.recordCommittedToken(textToCommit)
                transliterationEngine.resetEmptyState()
                currentTransliterationTouches.clear()

                if (textToCommit.isNotEmpty()) {
                    inputConnectionAdapter.setComposingText(textToCommit)
                    inputConnectionAdapter.finishComposingText()
                    if (separator.isNotEmpty()) {
                        inputConnectionAdapter.commitText(separator)
                    }
                    compositionSession.replaceActiveComposition(
                        rawLatin, CompositionSource.TRANSLITERATION
                    )
                    val correctionCandidate = if (decision.action == CommitAction.AUTOCOMMIT_TOP1 && textToCommit != rawLatin) {
                        textToCommit
                    } else null
                    val plan = compositionSession.onWordSeparator(separator, correctionCandidate)
                    predictionCoordinator.submitRequest(plan.postRequest)
                    if (expectedCursorPosition >= 0) {
                        expectedCursorPosition += textToCommit.length + separator.length
                    }

                    if (TransliterationDebugTracer.isEnabled) {
                        val boundaryType = if (separator == " ") TransliterationDebugTracer.BoundaryDecision.SPACE else TransliterationDebugTracer.BoundaryDecision.PUNCTUATION
                        TransliterationDebugTracer.recordToken(
                            TransliterationDebugTracer.TokenTraceRecord(
                                rawLatinInput = rawLatin,
                                normalizedRomanInput = rawLatin.lowercase().trim(),
                                boundaryDecision = boundaryType,
                                activeLanguageTag = activeLanguageTag,
                                activeTransliterationMode = transliterationEngine.activeMode.name,
                                neuralGreedyCandidate = textToCommit,
                                beam3Candidates = listOf(textToCommit),
                                localHindiLexiconHitCandidates = emptyList(),
                                finalMergedCandidateList = listOf(textToCommit),
                                selectedOrCommittedCandidate = textToCommit,
                                compositionRevision = transliterationRevision,
                                sessionGeneration = transliterationSessionGeneration
                            )
                        )
                    }
                }
            } else {
                transliterationEngine.resetEmptyState()
            }
            activeNeuralInferenceJob?.cancel()
            activeNeuralInferenceJob = null
            transliterationSessionGeneration++
            transliterationRevision = 0L
            transliterationRequestSequence = 0L
            transliterationLastAcceptedSequence = 0L
        }
    }

    internal fun cancelTransliterationAndReset() {
        synchronized(editLock) {
            activeNeuralInferenceJob?.cancel()
            activeNeuralInferenceJob = null
            if (transliterationEngine.isComposing) {
                transliterationEngine.cancelAndReset()
                inputConnectionAdapter.setComposingText("")
                inputConnectionAdapter.finishComposingText()
                compositionSession.resetComposingState()
                predictionCoordinator.reset()
            } else {
                transliterationEngine.resetEmptyState()
            }
            currentTransliterationTouches.clear()
            transliterationSessionGeneration++
            transliterationRevision = 0L
            transliterationRequestSequence = 0L
            transliterationLastAcceptedSequence = 0L
        }
    }

    fun isTransliterationResultValid(result: TransliterationResult): Boolean {
        val policy = resolveTransliterationPolicy()
        return policy.enabled &&
                result.sessionGeneration == transliterationSessionGeneration &&
                result.compositionRevision == transliterationRevision &&
                result.requestSequence >= transliterationLastAcceptedSequence &&
                result.targetLanguage == policy.effectiveTargetLanguage
    }

    fun applyTransliterationResult(result: TransliterationResult): Boolean {
        if (!isTransliterationResultValid(result)) {
            // Drop with zero UI side effects!
            return false
        }
        transliterationLastAcceptedSequence = result.requestSequence

        if (result.isComposing) {
            inputConnectionAdapter.setComposingText(result.resolvedScriptText)
            val candidates = result.candidateAlternatives.map { tc ->
                PredictionCandidate(
                    displayText = tc.commitText,
                    commitText = tc.commitText,
                    kind = com.aeris.core.model.prediction.CandidateKind.TRANSLITERATION,
                    source = tc.source,
                    score = tc.transliterationScore,
                    languageTag = result.targetLanguage.languageTag,
                    script = result.targetLanguage.scriptTag
                )
            }
            val req = compositionSession.replaceActiveComposition(
                result.resolvedScriptText, CompositionSource.TRANSLITERATION
            ).copy(explicitCandidates = candidates)
            predictionCoordinator.submitRequest(req)
        } else {
            inputConnectionAdapter.setComposingText("")
            inputConnectionAdapter.finishComposingText()
            compositionSession.resetComposingState()
            predictionCoordinator.reset()
        }
        return true
    }

    fun isNeuralCandidateResultValid(result: NeuralCandidateResult): Boolean {
        val policy = resolveTransliterationPolicy()
        return policy.enabled &&
                result.sessionGeneration == transliterationSessionGeneration &&
                result.compositionRevision == transliterationRevision &&
                result.requestSequence >= transliterationLastAcceptedSequence &&
                result.targetLanguage == policy.effectiveTargetLanguage
    }

    fun applyNeuralCandidateResult(result: NeuralCandidateResult): Boolean {
        if (!isNeuralCandidateResultValid(result)) {
            // Drop with zero UI side effects!
            return false
        }
        transliterationLastAcceptedSequence = result.requestSequence

        if (result.candidates.isNotEmpty()) {
            val hasNative = result.candidates.any { nc ->
                nc.text.any { it in '\u0900'..'\u097F' }
            }
            AlphaObservationRecorder.onCandidateUpdate(
                latencyMs = 0L,
                hasNativeCandidate = hasNative
            )
            ContinuousTelemetryManager.onCandidateUpdate(
                latencyMs = 0L,
                hasNativeCandidate = hasNative
            )
            val topCandidate = result.candidates.first()
            inputConnectionAdapter.setComposingText(topCandidate.text)
            transliterationEngine.setComposingScriptText(topCandidate.text)
            val candidates = result.candidates.map { nc ->
                PredictionCandidate(
                    displayText = nc.text,
                    commitText = nc.text,
                    kind = com.aeris.core.model.prediction.CandidateKind.TRANSLITERATION,
                    source = "NEURAL_HYBRID",
                    score = nc.confidenceScore,
                    languageTag = result.targetLanguage.languageTag,
                    script = result.targetLanguage.scriptTag
                )
            }.toMutableList()

            // Smart Mode Hinglish Latin alternative
            val rawLatin = result.rawLatinInput.trim()
            if (rawLatin.isNotEmpty() && candidates.none { it.commitText == rawLatin }) {
                candidates.add(
                    PredictionCandidate(
                        displayText = rawLatin,
                        commitText = rawLatin,
                        kind = com.aeris.core.model.prediction.CandidateKind.COMPLETION,
                        source = "RAW_LATIN",
                        score = 100,
                        languageTag = "en",
                        script = "Latn"
                    )
                )
            }

            val req = compositionSession.replaceActiveComposition(
                topCandidate.text, CompositionSource.TRANSLITERATION
            ).copy(explicitCandidates = candidates)
            predictionCoordinator.submitRequest(req)
            return true
        }
        return false
    }

    private inline fun <T> runInternalEdit(block: () -> T): T {
        synchronized(editLock) {
            internalEditBatchDepth++
            try {
                return block()
            } finally {
                internalEditBatchDepth--
            }
        }
    }

    fun attachHostView(view: View?) {
        this.hostView = view
    }

    init {
        // Observe live config updates
        var lastSeenConfig = RuntimeKeyboardConfigStore.config.value
        coroutineScope.launch {
            RuntimeKeyboardConfigStore.config.collect { config ->
                if (config == lastSeenConfig) return@collect
                lastSeenConfig = config

                val currentOptions = _renderState.value.layoutOptions
                val newOptions = resolveOptionsForContext(_renderState.value.editorContext)
                val layoutOptionsChanged = currentOptions != newOptions
                val presetChanged = activePresetId != config.presetId
                val themeChanged = activeThemeMode != config.themeMode || activeDynamicPalette != config.dynamicPalette
                val targetChanged = transliterationEngine.activeLanguage != config.transliterationTargetLanguage ||
                        transliterationEngine.activeMode != config.transliterationMode

                if (targetChanged) {
                    finalizeTransliterationAndReset()
                    transliterationEngine.setMode(config.transliterationMode, config.transliterationTargetLanguage)
                } else if (presetChanged) {
                    finalizeTransliterationAndReset()
                }

                activePresetId = config.presetId
                activeThemeMode = config.themeMode
                activeDynamicPalette = config.dynamicPalette

                // Real-time gesture engine long-press duration update
                gestureEngine.longPressTimeoutMs = config.longPressDurationMs.toLong()

                // Security: Suppress key popups in sensitive password fields
                val effectivePopup = if (_renderState.value.editorContext.isSensitive) false else config.keyPopupOnPress

                _renderState.update { current ->
                    val colors = if (themeChanged) resolveColors() else current.theme.colors
                    val theme = if (themeChanged) KeyboardTheme(
                        mode = activeThemeMode,
                        dynamicPalette = activeDynamicPalette,
                        isDark = isSystemDark,
                        colors = colors
                    ) else current.theme

                    current.copy(
                        layout = if (layoutOptionsChanged || presetChanged) {
                            try {
                                LayoutRuntime.getLayout(activePresetId, current.layerType, options = newOptions)
                            } catch (_: Exception) {
                                EmergencyLayout.getLayoutFor(current.layerType, newOptions)
                            }
                        } else current.layout,
                        presetId = activePresetId,
                        geometry = LayoutPresetRepository.getGeometry(activePresetId),
                        layoutOptions = newOptions,
                        theme = theme,
                        vibrateOnKeypress = config.vibrateOnKeypress,
                        hapticIntensity = config.hapticIntensity,
                        keyPopupOnPress = effectivePopup,
                        heightPreset = config.heightPreset,
                        pressTonalProfile = config.pressTonalProfile,
                        releaseDurationMs = config.releaseDurationMs,
                        touchDeliveryMode = config.touchDeliveryMode,
                        coreVisualMode = config.coreVisualMode,
                        hapticCandidateV3 = config.hapticCandidateV3,
                        hapticTimingPoint = config.hapticTimingPoint
                    )
                }
            }
        }

        // Forward candidate list and metrics changes to UI render state
        coroutineScope.launch {
            predictionCoordinator.suggestionState.collect { suggestions ->
                _renderState.update { it.copy(suggestionState = suggestions) }
            }
        }
    }

    private fun resolveOptionsForContext(editorContext: EditorContext): LayoutOptions {
        val cfg = RuntimeKeyboardConfigStore.config.value
        val isPassword = editorContext.isSensitive ||
                editorContext.variation == InputVariation.PASSWORD ||
                editorContext.variation == InputVariation.VISIBLE_PASSWORD
        val isEmail = editorContext.variation == InputVariation.EMAIL
        val isUri = editorContext.variation == InputVariation.URI

        return cfg.toLayoutOptions(
            isPasswordContext = isPassword,
            isEmailContext = isEmail,
            isUriContext = isUri,
            layoutMode = editorContext.layoutMode,
            numericConfig = editorContext.numericConfig,
            imeAction = editorContext.imeAction,
            activeLanguageTag = activeLanguageTag,
            enabledLanguageTags = cfg.enabledLanguageTags
        )
    }

    private fun createInitialState(): KeyboardRenderState {
        val initialContext = EditorContext()
        val options = resolveOptionsForContext(initialContext)
        val initialPreset = RuntimeKeyboardConfigStore.config.value.presetId
        val colors = resolveColors()
        val theme = KeyboardTheme(
            mode = activeThemeMode,
            dynamicPalette = activeDynamicPalette,
            isDark = isSystemDark,
            colors = colors
        )
        val layout = try {
            LayoutRuntime.getLayout(initialPreset, LayerType.ALPHA_LOWER, options = options)
        } catch (_: Exception) {
            EmergencyLayout.getLayoutFor(LayerType.ALPHA_LOWER, options)
        }

        return KeyboardRenderState(
            layout = layout,
            presetId = initialPreset,
            geometry = LayoutPresetRepository.getGeometry(initialPreset),
            layoutOptions = options,
            shiftState = ShiftState.OFF,
            layerType = LayerType.ALPHA_LOWER,
            editorContext = initialContext,
            theme = theme,
            vibrateOnKeypress = RuntimeKeyboardConfigStore.config.value.vibrateOnKeypress,
            hapticIntensity = RuntimeKeyboardConfigStore.config.value.hapticIntensity,
            keyPopupOnPress = RuntimeKeyboardConfigStore.config.value.keyPopupOnPress,
            heightPreset = RuntimeKeyboardConfigStore.config.value.heightPreset,
            pressTonalProfile = RuntimeKeyboardConfigStore.config.value.pressTonalProfile,
            releaseDurationMs = RuntimeKeyboardConfigStore.config.value.releaseDurationMs,
            touchDeliveryMode = RuntimeKeyboardConfigStore.config.value.touchDeliveryMode,
            coreVisualMode = RuntimeKeyboardConfigStore.config.value.coreVisualMode,
            hapticCandidateV3 = RuntimeKeyboardConfigStore.config.value.hapticCandidateV3,
            hapticTimingPoint = RuntimeKeyboardConfigStore.config.value.hapticTimingPoint,
            activeToolPanel = com.aeris.core.model.render.ActiveToolPanel.NONE,
            activeGestureVisualState = GestureVisualState.Idle,
            suggestionState = SuggestionState.Idle,
            layoutSessionId = currentLayoutSessionId
        )
    }

    fun startSession(icProvider: () -> InputConnection?, editorInfo: EditorInfo?) {
        inputConnectionAdapter.setInputConnectionProvider(icProvider)
        manualShiftState = ManualShiftState.AUTO
        val context = EditorContextParser.parse(editorInfo)
        AlphaObservationRecorder.onEditorSessionStarted(context)
        this.context?.let { ctx -> ContinuousTelemetryManager.onEditorSessionStarted(ctx, context) }
        val options = resolveOptionsForContext(context)

        // Special editor layout overrides language binding & user text preference
        val isKeypad = context.layoutMode == EditorLayoutMode.PHONE || context.layoutMode == EditorLayoutMode.NUMBER
        val effectivePreset = if (isKeypad) LayoutPresetId.AERIS_DEFAULT else activePresetId

        val reqModes = CapitalizationPolicyResolver.getAndroidRequestedModes(context.capitalizationFlags)
        val cursorCapsMode = if (reqModes != 0) {
            inputConnectionAdapter.getCursorCapsMode(reqModes)
        } else 0
        val fallbackText = if (cursorCapsMode == 0 && context.capitalizationFlags.hasAny) {
            inputConnectionAdapter.getTextBeforeCursor(40)
        } else null
        val initialShiftState = CapitalizationPolicyResolver.resolveEffectiveShiftState(
            editorContext = context,
            manualShiftState = manualShiftState,
            activeLanguageTag = activeLanguageTag,
            cursorCapsMode = cursorCapsMode,
            textBeforeCursorFallback = fallbackText
        )
        val initialLayer = if (initialShiftState.isShifted && !isKeypad) LayerType.ALPHA_UPPER else LayerType.ALPHA_LOWER

        val layout = try {
            LayoutRuntime.getLayout(effectivePreset, initialLayer, options = options)
        } catch (_: Exception) {
            EmergencyLayout.getLayoutFor(initialLayer, options)
        }

        currentLayoutSessionId = System.currentTimeMillis()
        activePressedKey = null
        lastSpaceTimestamp = 0L
        expectedCursorPosition = editorInfo?.initialSelStart ?: -1
        internalEditBatchDepth = 0
        cancelBackspaceRepeat(clearHoldState = true)
        hasRepeatedDuringCurrentHold = false
        hasTransferredToSwipeDelete = false

        val policy = resolvePredictionPolicy(context)
        compositionSession.startNewSession(policy)
        predictionCoordinator.reset()
        krutiDevResolver.reset()
        remingtonResolver.reset()
        hindiItransResolver.reset()
        finalizeTransliterationAndReset()
        transliterationEngine.clearTokenHistory()

        val effectivePopup = if (context.isSensitive || isKeypad) false else RuntimeKeyboardConfigStore.config.value.keyPopupOnPress

        _renderState.update { current ->
            current.copy(
                layout = layout,
                presetId = effectivePreset,
                geometry = LayoutPresetRepository.getGeometry(effectivePreset),
                layoutOptions = options,
                shiftState = initialShiftState,
                layerType = initialLayer,
                editorContext = context,
                keyPopupOnPress = effectivePopup,
                pressedKeyId = null,
                activeGestureVisualState = GestureVisualState.Idle,
                suggestionState = SuggestionState.Idle,
                layoutSessionId = currentLayoutSessionId
            )
        }
    }

    fun finishSession() {
        this.context?.let { ctx -> ContinuousTelemetryManager.onEditorSessionFinished(ctx) }
        inputConnectionAdapter.setInputConnectionProvider { null }
        krutiDevResolver.reset()
        remingtonResolver.reset()
        hindiItransResolver.reset()
        finalizeTransliterationAndReset()
        cancelBackspaceRepeat(clearHoldState = true)
        hasRepeatedDuringCurrentHold = false
        hasTransferredToSwipeDelete = false
        activePressedKey = null
        lastSpaceTimestamp = 0L
        expectedCursorPosition = -1
        internalEditBatchDepth = 0
        compositionSession.resetComposingState()
        predictionCoordinator.reset()
        gestureEngine.onCancel()
        _renderState.update { current ->
            current.copy(
                pressedKeyId = null,
                activeGestureVisualState = GestureVisualState.Idle,
                suggestionState = SuggestionState.Idle,
                activeToolPanel = com.aeris.core.model.render.ActiveToolPanel.NONE
            )
        }
    }

    fun openToolPanel(panel: com.aeris.core.model.render.ActiveToolPanel) {
        _renderState.update { it.copy(activeToolPanel = panel) }
    }

    fun closeToolPanel() {
        _renderState.update { it.copy(activeToolPanel = com.aeris.core.model.render.ActiveToolPanel.NONE) }
    }

    fun commitEmoji(emoji: String) {
        inputConnectionAdapter.commitText(emoji)
    }

    fun commitClipboardText(text: String) {
        inputConnectionAdapter.commitText(text)
    }

    fun onTextToolAction(action: com.aeris.core.model.session.TextEditAction) {
        when (action) {
            com.aeris.core.model.session.TextEditAction.MOVE_LEFT -> inputConnectionAdapter.sendKeyEvent(android.view.KeyEvent.KEYCODE_DPAD_LEFT)
            com.aeris.core.model.session.TextEditAction.MOVE_RIGHT -> inputConnectionAdapter.sendKeyEvent(android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
            com.aeris.core.model.session.TextEditAction.MOVE_UP -> inputConnectionAdapter.sendKeyEvent(android.view.KeyEvent.KEYCODE_DPAD_UP)
            com.aeris.core.model.session.TextEditAction.MOVE_DOWN -> inputConnectionAdapter.sendKeyEvent(android.view.KeyEvent.KEYCODE_DPAD_DOWN)
            com.aeris.core.model.session.TextEditAction.MOVE_HOME -> inputConnectionAdapter.sendKeyEvent(android.view.KeyEvent.KEYCODE_MOVE_HOME)
            com.aeris.core.model.session.TextEditAction.MOVE_END -> inputConnectionAdapter.sendKeyEvent(android.view.KeyEvent.KEYCODE_MOVE_END)
            com.aeris.core.model.session.TextEditAction.SELECT_ALL -> inputConnectionAdapter.performContextMenuAction(android.R.id.selectAll)
            com.aeris.core.model.session.TextEditAction.CUT -> inputConnectionAdapter.performContextMenuAction(android.R.id.cut)
            com.aeris.core.model.session.TextEditAction.COPY -> inputConnectionAdapter.performContextMenuAction(android.R.id.copy)
            com.aeris.core.model.session.TextEditAction.PASTE -> inputConnectionAdapter.performContextMenuAction(android.R.id.paste)
            com.aeris.core.model.session.TextEditAction.DELETE_FORWARD -> inputConnectionAdapter.deleteSurroundingText(0, 1)
            com.aeris.core.model.session.TextEditAction.BACKSPACE -> inputConnectionAdapter.deleteSurroundingText(1, 0)
        }
    }

    fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int) {
        if (internalEditBatchDepth > 0) {
            // Intermediate edit event inside batch -> do not invalidate
            return
        }

        // Expected callback from Aeris edit -> synchronize only, do not reset!
        if (expectedCursorPosition >= 0 && newSelStart == expectedCursorPosition && newSelStart == newSelEnd) {
            return
        }

        if (newSelStart != newSelEnd) {
            // Non-empty selection range active -> external selection -> finalize composing session
            expectedCursorPosition = newSelEnd
            compositionSession.onExternalCursorOrSelectionChange()
            if (activePresetId == LayoutPresetId.HINDI_PHONETIC_ITRANS ||
                activePresetId == LayoutPresetId.HINDI_PHONETIC) {
                hindiItransResolver.reset()
            }
            finalizeTransliterationAndReset()
            recomputeShiftState()
            return
        }

        if (expectedCursorPosition >= 0 && newSelStart != expectedCursorPosition) {
            // External cursor movement or touch jump -> finalize composing session
            expectedCursorPosition = newSelStart
            compositionSession.onExternalCursorOrSelectionChange()
            if (activePresetId == LayoutPresetId.HINDI_PHONETIC_ITRANS ||
                activePresetId == LayoutPresetId.HINDI_PHONETIC) {
                hindiItransResolver.reset()
            }
            finalizeTransliterationAndReset()
            recomputeShiftState()
        } else {
            // Internal edit cursor advance -> sync tracked cursor position
            expectedCursorPosition = newSelStart
        }
    }

    fun updateTheme(isSystemDark: Boolean) {
        this.isSystemDark = isSystemDark
        updateThemeState()
    }

    private fun resolveColors(): KeyboardColors {
        return if (context != null) {
            AerisThemeTokens.resolveTheme(context, activeThemeMode, activeDynamicPalette)
        } else {
            AerisThemeTokens.SAGE
        }
    }

    private fun updateThemeState() {
        val colors = resolveColors()
        val theme = KeyboardTheme(
            mode = activeThemeMode,
            dynamicPalette = activeDynamicPalette,
            isDark = activeThemeMode == ThemeMode.DARK,
            colors = colors
        )
        _renderState.update { current ->
            current.copy(theme = theme)
        }
    }

    private fun updateLayoutForCurrentState() {
        val currentLayer = _renderState.value.layerType
        val geometry = LayoutPresetRepository.getGeometry(activePresetId)
        val options = resolveOptionsForContext(_renderState.value.editorContext)
        val layout = try {
            LayoutRuntime.getLayout(activePresetId, currentLayer, options = options)
        } catch (_: Exception) {
            EmergencyLayout.getLayoutFor(currentLayer, options)
        }

        currentLayoutSessionId++
        gestureEngine.onLayoutChanged(currentLayoutSessionId)

        _renderState.update { current ->
            current.copy(
                layout = layout,
                presetId = activePresetId,
                geometry = geometry,
                layoutOptions = options,
                layoutSessionId = currentLayoutSessionId,
                activeGestureVisualState = GestureVisualState.Idle
            )
        }
    }

    fun startHumanBenchmark() {
        benchmarkManager?.startBenchmark()
        updateBenchmarkRenderState()
    }

    fun startCenterCalibrationTest() {
        benchmarkManager?.startCalibration()
        updateBenchmarkRenderState()
    }

    fun stopHumanBenchmark(): java.io.File? {
        val file = benchmarkManager?.stopBenchmark()
        updateBenchmarkRenderState()
        return file
    }

    fun updateBenchmarkRenderState() {
        val manager = benchmarkManager ?: return
        val active = manager.isBenchmarkActive.value
        _renderState.update {
            it.copy(
                benchmarkActive = active,
                benchmarkTargetKeyId = if (active) manager.currentTargetKeyId.value else null,
                benchmarkTargetLabel = if (active) manager.targetLabel.value else "",
                benchmarkProgress = if (active) manager.progressText.value else ""
            )
        }
    }

    fun startBackspaceRepeat(pointerId: Int = 0) {
        cancelBackspaceRepeat(clearHoldState = false)
        hasRepeatedDuringCurrentHold = false
        hasTransferredToSwipeDelete = false
        activeBackspacePointerId = pointerId
        completedRepeatCount = 0

        backspaceRepeatJob = coroutineScope.launch(mainDispatcher) {
            delay(BackspaceRepeatConstants.INITIAL_REPEAT_DELAY_MS)
            while (isActive) {
                if (hasTransferredToSwipeDelete) break
                completedRepeatCount++
                hasRepeatedDuringCurrentHold = true
                executeCanonicalBackspace()
                val nextInterval = BackspaceRepeatConstants.intervalAfterRepeat(completedRepeatCount)
                delay(nextInterval)
            }
        }
    }

    fun cancelBackspaceRepeat(clearHoldState: Boolean = true) {
        backspaceRepeatJob?.cancel()
        backspaceRepeatJob = null
        if (clearHoldState) {
            activeBackspacePointerId = -1
        }
    }

    internal fun simulateRepeatTickForTesting() {
        if (!hasTransferredToSwipeDelete) {
            completedRepeatCount++
            hasRepeatedDuringCurrentHold = true
            executeCanonicalBackspace()
        }
    }

    fun onTouchDown(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        density: Float = 1.0f,
        pointerId: Int = 0,
        touchMajorPx: Float = 0f,
        touchMinorPx: Float = 0f,
        orientationRad: Float = 0f,
        pressure: Float = 1.0f,
        velocityX: Float = 0f,
        velocityY: Float = 0f,
        screenX: Float = 0f,
        screenY: Float = 0f,
        motionEventDownTimeNs: Long = 0L,
        callbackEntryNs: Long = 0L,
        deliveryMode: String = "DIRECT_MOTION_EVENT"
    ) {
        val track = getPointerTrack(pointerId)
        track.pointerId = pointerId
        track.isActive = true
        track.downX = x
        track.downY = y
        track.downWidth = width
        track.downHeight = height
        track.downDensity = density
        val nowMs = System.currentTimeMillis()
        track.downTimeMs = nowMs
        track.downScreenX = screenX
        track.downScreenY = screenY

        lastDownX = x
        lastDownY = y
        lastDownWidth = width
        lastDownHeight = height
        lastDownDensity = density
        lastDownTimeMs = nowMs
        lastDownScreenX = screenX
        lastDownScreenY = screenY

        val tDown = System.nanoTime()
        actionDownNs = tDown

        val hwDown = if (motionEventDownTimeNs > 0L) motionEventDownTimeNs else tDown
        val cbDown = if (callbackEntryNs > 0L) callbackEntryNs else tDown
        track.downHardwareNs = hwDown
        track.downCallbackNs = cbDown
        lastDownHardwareNs = hwDown
        lastDownCallbackNs = cbDown
        lastDeliveryMode = deliveryMode

        val eventToCallbackNs = (cbDown - hwDown).coerceAtLeast(0L)
        val eventToControllerNs = (tDown - hwDown).coerceAtLeast(0L)

        val currentLayout = _renderState.value.layout
        val key = touchTargetEngine.hitTestKey(x, y, width, height, currentLayout) ?: return
        val tLogicalKey = System.nanoTime()
        primaryKeyResolvedNs = tLogicalKey

        track.downKey = key
        TwoThumbRolloverTracer.recordDown(pointerId, hwDown, key.id, x, y)

        val config = RuntimeKeyboardConfigStore.config.value

        // F2.15R4 Contact Response Pipeline (Minimal Hot Path):
        // hitTestKey() -> pointer slot write -> local visual contact ack -> dirty-rect invalidate
        if (com.aeris.ime.ui.ContactVisualHotState.isContactAckMode(config.coreVisualMode)) {
            val keyIndex = currentLayout.allKeys.indexOfFirst { it.id == key.id }
            if (keyIndex >= 0) {
                val scaleX = width / currentLayout.bounds.width.coerceAtLeast(1f)
                val scaleY = height / currentLayout.bounds.height.coerceAtLeast(1f)
                val dirtyRect = com.aeris.ime.ui.ContactVisualHotState.onPointerDown(
                    pointerId = pointerId,
                    keyIndex = keyIndex,
                    visualBounds = key.visualBounds,
                    scaleX = scaleX,
                    scaleY = scaleY
                )
                if (dirtyRect != null) {
                    val tDrawReq = System.nanoTime()
                    onContactInvalidate?.invoke(dirtyRect)
                    ContinuousTelemetryManager.recordContactToDrawRequest((tDrawReq - hwDown).coerceAtLeast(0L))
                }
            }
        }

        // F2.13 Rollover & Sticking Elimination:
        // Conclude any key previously held on this pointerId cleanly.
        val prevKeyOnPointer = activeKeyPointers.remove(pointerId)
        if (prevKeyOnPointer != null && prevKeyOnPointer.id != key.id) {
            if (prevKeyOnPointer.type == KeyType.BACKSPACE) {
                if (!hasRepeatedDuringCurrentHold && !hasTransferredToSwipeDelete) {
                    executeCanonicalBackspace()
                }
            } else {
                handleKeyAction(prevKeyOnPointer)
            }
        }
        activeKeyPointers[pointerId] = key
        activePressedKey = key

        // Initialize Bounded Hysteresis for this specific pointer
        track.hysteresisInitialKey = key
        track.hysteresisActiveKey = key
        track.hysteresisCandidateKey = null
        track.hysteresisCandidateStartMs = 0L

        hysteresisInitialKey = key
        hysteresisActiveKey = key
        hysteresisCandidateKey = null
        hysteresisCandidateStartMs = 0L

        // F2.13 Haptic Timing Point & Candidate V3 Execution:
        fun fireHaptic() {
            if (config.vibrateOnKeypress && config.hapticIntensity != com.aeris.core.model.config.HapticIntensity.OFF) {
                val handled = AerisHaptics.performHapticV3(context, hostView, config.hapticCandidateV3, isEnabled = true)
                if (!handled) {
                    val hapticType = if (key.type == KeyType.BACKSPACE) HapticFeedbackType.DELETE_COMMIT else HapticFeedbackType.TAP
                    AerisHaptics.performHaptic(hostView, hapticType, config.hapticIntensity, isEnabled = true)
                }
            }
            hapticRequestNs = System.nanoTime()
        }

        val timingPoint = config.hapticTimingPoint
        if (timingPoint == com.aeris.core.model.config.HapticTimingPoint.AFTER_HIT_TEST) {
            fireHaptic()
        }

        // F2.13 Visual Core Mode: ONE_FRAME_ACK vs VISUAL_OFF
        if (config.coreVisualMode == com.aeris.core.model.config.CoreVisualMode.ONE_FRAME_ACK) {
            _renderState.update { it.copy(pressedKeyId = key.id, activeTouchX = x, activeTouchY = y) }
        } else {
            if (_renderState.value.pressedKeyId != null || _renderState.value.activeTouchX != 0f || _renderState.value.activeTouchY != 0f) {
                _renderState.update { it.copy(pressedKeyId = null, activeTouchX = 0f, activeTouchY = 0f) }
            }
        }
        val tVisual = System.nanoTime()
        pressedStateSetNs = tVisual
        val eventToVisualNs = (tVisual - hwDown).coerceAtLeast(0L)

        if (timingPoint == com.aeris.core.model.config.HapticTimingPoint.AFTER_STATE_MUTATION) {
            fireHaptic()
        } else if (timingPoint == com.aeris.core.model.config.HapticTimingPoint.AFTER_INVALIDATION) {
            hostView?.postInvalidate()
            fireHaptic()
        }

        val eventToHapticNs = (hapticRequestNs - hwDown).coerceAtLeast(0L)

        // Record hardware-authoritative delivery metrics
        ContinuousTelemetryManager.recordDownDelivery(
            eventToCallbackNs = eventToCallbackNs,
            eventToControllerNs = eventToControllerNs,
            eventToHapticNs = eventToHapticNs,
            eventToVisualNs = eventToVisualNs
        )

        // Parallel Top-4 probability vector & spatial candidate generation (off tactile hot-path)
        captureMinimumTouchObservation(
            x = x, y = y, width = width, height = height, density = density,
            key = key, currentLayout = currentLayout,
            tLogicalKey = tLogicalKey, tDown = tDown,
            touchMajorPx = touchMajorPx, touchMinorPx = touchMinorPx,
            orientationRad = orientationRad, pressure = pressure,
            velocityX = velocityX, velocityY = velocityY
        )

        if (key.type == KeyType.BACKSPACE) {
            startBackspaceRepeat(pointerId)
        } else {
            cancelBackspaceRepeat(clearHoldState = true)
            hasRepeatedDuringCurrentHold = false
            hasTransferredToSwipeDelete = false
        }

        val xDp = x / density
        val yDp = y / density
        val now = System.currentTimeMillis()

        val initialVariantIdx = if (key.type == KeyType.LANGUAGE_SWITCH) {
            key.longPressVariants.indexOf(activeLanguageTag).coerceAtLeast(0)
        } else 0

        val action = gestureEngine.onTouchDown(
            keyId = key.id,
            keyType = key.type,
            commitText = key.commitText ?: key.primaryLabel,
            variants = key.longPressVariants,
            flickSymbol = key.flickSymbol,
            xDp = xDp,
            yDp = yDp,
            timestampMs = now,
            layoutSessionId = currentLayoutSessionId,
            initialVariantIndex = initialVariantIdx,
            pointerId = pointerId
        )
        handleGestureAction(action)

        val downCpuNs = System.nanoTime() - tDown
        ContinuousTelemetryManager.recordDownHandlerCpu(downCpuNs)

        // Asynchronous non-blocking telemetry and provisional TouchEvidence dispatch offloaded to Default dispatcher
        coroutineScope.launch(Dispatchers.Default) {
            val hitResult = touchTargetEngine.hitTest(x, y, width, height, currentLayout)
            if (hitResult != null) {
                ContinuousTelemetryManager.onTouchDownHit(
                    hitResult = hitResult,
                    downToLogicalKeyNs = tLogicalKey - tDown,
                    downToVisualNs = tVisual - tDown,
                    downToHapticNs = (hapticRequestNs - tDown).coerceAtLeast(0L),
                    context = context
                )
            }

            // Provisional DOWN-stage TouchEvidence (keyId, pointerId, x/y, Top-K spatial, timestamp)
            val provisionalEvidence = touchLikelihoodProvider.computeTouchEvidence(
                physicalX = x,
                physicalY = y,
                surfaceWidth = width,
                surfaceHeight = height,
                layout = currentLayout,
                primaryKeyOverride = key,
                touchMajorPx = touchMajorPx,
                touchMinorPx = touchMinorPx,
                orientationRad = orientationRad,
                velocityX = velocityX,
                velocityY = velocityY
            )?.copy(
                keyId = key.id,
                pointerId = pointerId,
                x = x,
                y = y,
                timestampNs = hwDown
            )
            if (provisionalEvidence != null) {
                predictionCoordinator.onProvisionalTouchEvidence(provisionalEvidence)
                val tMut = System.nanoTime()
                ContinuousTelemetryManager.recordContactToCandidateMutation((tMut - hwDown).coerceAtLeast(0L))
            }
        }
    }

    private fun captureMinimumTouchObservation(
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        density: Float,
        key: CompiledKey,
        currentLayout: CompiledLayout,
        tLogicalKey: Long,
        tDown: Long,
        touchMajorPx: Float,
        touchMinorPx: Float,
        orientationRad: Float,
        pressure: Float,
        velocityX: Float,
        velocityY: Float
    ) {
        val touchEvidence = touchLikelihoodProvider.computeTouchEvidence(
            physicalX = x,
            physicalY = y,
            surfaceWidth = width,
            surfaceHeight = height,
            layout = currentLayout,
            primaryKeyOverride = key,
            touchMajorPx = touchMajorPx,
            touchMinorPx = touchMinorPx,
            orientationRad = orientationRad,
            velocityX = velocityX,
            velocityY = velocityY
        )
        if (touchEvidence != null) {
            latestTouchObservation = TouchObservation(
                evidence = touchEvidence,
                downTimestampMs = lastDownTimeMs,
                resolutionLatencyNs = tLogicalKey - tDown,
                downX = x / density,
                downY = y / density,
                surfaceWidthDp = width / density,
                surfaceHeightDp = height / density,
                hitConfidence = 1.0f,
                touchMajorPx = touchMajorPx,
                touchMinorPx = touchMinorPx,
                orientationRad = orientationRad,
                pressure = pressure,
                velocityX = velocityX,
                velocityY = velocityY
            )
        }
    }

    private fun ensureTouchObservation(driftDp: Float = 0f, pointerId: Int = 0): TouchObservation? {
        val current = latestTouchObservation
        if (current != null) {
            val updated = current.copy(driftDp = driftDp)
            latestTouchObservation = updated
            return updated
        }
        val currentLayout = _renderState.value.layout
        val track = getPointerTrack(pointerId)
        val key = activePressedKey ?: (if (track.isActive) track.hysteresisInitialKey else hysteresisInitialKey)
        val surfW = if (track.isActive && track.downWidth > 0f) track.downWidth else lastDownWidth
        val surfH = if (track.isActive && track.downHeight > 0f) track.downHeight else lastDownHeight
        val refX = if (track.isActive) track.downX else lastDownX
        val refY = if (track.isActive) track.downY else lastDownY
        val refDensity = if (track.isActive) track.downDensity else lastDownDensity
        val refTime = if (track.isActive) track.downTimeMs else lastDownTimeMs

        if (surfW > 0f && surfH > 0f && key != null) {
            val touchEvidence = touchLikelihoodProvider.computeTouchEvidence(
                physicalX = refX,
                physicalY = refY,
                surfaceWidth = surfW,
                surfaceHeight = surfH,
                layout = currentLayout,
                primaryKeyOverride = key
            )
            if (touchEvidence != null) {
                val obs = TouchObservation(
                    evidence = touchEvidence,
                    downTimestampMs = refTime,
                    resolutionLatencyNs = (primaryKeyResolvedNs - actionDownNs).coerceAtLeast(0L),
                    downX = refX / refDensity,
                    downY = refY / refDensity,
                    surfaceWidthDp = surfW / refDensity,
                    surfaceHeightDp = surfH / refDensity,
                    hitConfidence = 1.0f,
                    driftDp = driftDp
                )
                latestTouchObservation = obs
                return obs
            }
        }
        return null
    }

    fun onTouchMove(x: Float, y: Float, density: Float = 1.0f, pointerId: Int = 0) {
        val track = getPointerTrack(pointerId)
        val xDp = x / density
        val yDp = y / density
        val now = System.currentTimeMillis()

        // F2.9 Bounded Drift Hysteresis (Pointer-Isolated):
        // DOWN establishes primary key. Small drift (< 12dp) remains owned by DOWN key.
        // Retarget only if drift > 12dp AND finger penetrates neighboring key with margin >= 6dp AND persists >= 20ms.
        val config = RuntimeKeyboardConfigStore.config.value
        val initialKey = if (track.isActive) track.hysteresisInitialKey else hysteresisInitialKey
        if (config.boundedHysteresisEnabled && initialKey != null) {
            val refDownX = if (track.isActive) track.downX else lastDownX
            val refDownY = if (track.isActive) track.downY else lastDownY
            val dxDp = (x - refDownX) / density
            val dyDp = (y - refDownY) / density
            val driftDp = kotlin.math.hypot(dxDp, dyDp)

            if (driftDp > 12.0f) {
                val surfW = if (track.isActive && track.downWidth > 0f) track.downWidth else if (lastDownWidth > 0f) lastDownWidth else _renderState.value.layout.bounds.width
                val surfH = if (track.isActive && track.downHeight > 0f) track.downHeight else if (lastDownHeight > 0f) lastDownHeight else _renderState.value.layout.bounds.height
                val currentLayout = _renderState.value.layout
                val hitResult = touchTargetEngine.hitTest(x, y, surfW, surfH, currentLayout)
                val candidateKey = hitResult?.key
                val currentActiveKey = if (track.isActive) track.hysteresisActiveKey else hysteresisActiveKey

                if (candidateKey != null && candidateKey.id != currentActiveKey?.id) {
                    val distToInitialCenter = kotlin.math.hypot(x / density - initialKey.touchBounds.centerX, y / density - initialKey.touchBounds.centerY)
                    val distToCandidateCenter = kotlin.math.hypot(x / density - candidateKey.touchBounds.centerX, y / density - candidateKey.touchBounds.centerY)
                    val marginDp = distToInitialCenter - distToCandidateCenter

                    if (marginDp >= 6.0f) {
                        val candidateInTrack = if (track.isActive) track.hysteresisCandidateKey else hysteresisCandidateKey
                        if (candidateInTrack?.id == candidateKey.id) {
                            val candStart = if (track.isActive) track.hysteresisCandidateStartMs else hysteresisCandidateStartMs
                            val elapsed = now - candStart
                            if (elapsed >= 20L) {
                                track.hysteresisActiveKey = candidateKey
                                hysteresisActiveKey = candidateKey
                                activePressedKey = candidateKey
                                _renderState.update { it.copy(pressedKeyId = candidateKey.id) }
                            }
                        } else {
                            track.hysteresisCandidateKey = candidateKey
                            track.hysteresisCandidateStartMs = now
                            hysteresisCandidateKey = candidateKey
                            hysteresisCandidateStartMs = now
                        }
                    }
                }
            }
        }

        val action = gestureEngine.onTouchMove(
            xDp = xDp,
            yDp = yDp,
            timestampMs = now,
            layoutSessionId = currentLayoutSessionId,
            pointerId = pointerId
        )
        handleGestureAction(action)
        TwoThumbRolloverTracer.recordMove(pointerId, System.nanoTime(), x, y, gestureEngine.getPointerState(pointerId))
    }

    fun onTimeTick(currentTimeMs: Long, pointerId: Int = 0) {
        val action = gestureEngine.onTimeTick(currentTimeMs, currentLayoutSessionId, pointerId)
        if (action != null) {
            predictionCoordinator.retractProvisionalEvidence(pointerId)
        }
        handleGestureAction(action)
    }

    fun onFrameAcknowledged(keyId: com.aeris.core.model.key.KeyId) {
        val config = RuntimeKeyboardConfigStore.config.value
        if (config.coreVisualMode == com.aeris.core.model.config.CoreVisualMode.ONE_FRAME_ACK) {
            _renderState.update { current ->
                if (current.pressedKeyId == keyId) {
                    current.copy(pressedKeyId = null, activeTouchX = 0f, activeTouchY = 0f)
                } else {
                    current
                }
            }
        }
    }

    fun onTouchUp(
        x: Float,
        y: Float,
        density: Float = 1.0f,
        motionEventUpTimeNs: Long = 0L,
        callbackEntryNs: Long = 0L,
        pointerId: Int = 0
    ) {
        val track = getPointerTrack(pointerId)
        val tUp = System.nanoTime()
        actionUpNs = tUp

        val hwUp = if (motionEventUpTimeNs > 0L) motionEventUpTimeNs else tUp
        val cbUp = if (callbackEntryNs > 0L) callbackEntryNs else tUp
        lastUpHardwareNs = hwUp
        lastUpCallbackNs = cbUp

        val xDp = x / density
        val yDp = y / density
        val now = System.currentTimeMillis()

        // F2.15R4 Contact Visual Hot-State: Slot clear (< 1 microsecond primitive write)
        val config = RuntimeKeyboardConfigStore.config.value
        val isContactAck = com.aeris.ime.ui.ContactVisualHotState.isContactAckMode(config.coreVisualMode)
        val dirtyRect = if (isContactAck) com.aeris.ime.ui.ContactVisualHotState.onPointerUp(pointerId) else null

        val pointerKey = activeKeyPointers.remove(pointerId) ?: track.downKey ?: activePressedKey
        if (activeKeyPointers.isEmpty()) {
            activePressedKey = null
            if (_renderState.value.pressedKeyId != null || _renderState.value.activeTouchX != 0f || _renderState.value.activeTouchY != 0f) {
                _renderState.update { it.copy(pressedKeyId = null, activeTouchX = 0f, activeTouchY = 0f) }
            }
        } else {
            val remainingKey = activeKeyPointers.values.lastOrNull()
            activePressedKey = remainingKey
            if (config.coreVisualMode == com.aeris.core.model.config.CoreVisualMode.ONE_FRAME_ACK) {
                _renderState.update { it.copy(pressedKeyId = remainingKey?.id) }
            }
        }
        val tVisualClear = System.nanoTime()
        pressedStateClearNs = tVisualClear

        val repeated = hasRepeatedDuringCurrentHold
        val transferredToSwipe = hasTransferredToSwipeDelete
        cancelBackspaceRepeat(clearHoldState = false)

        val refDownX = if (track.isActive) track.downX else lastDownX
        val refDownY = if (track.isActive) track.downY else lastDownY
        val dxDp = (x - refDownX) / density
        val dyDp = (y - refDownY) / density
        val driftDp = kotlin.math.hypot(dxDp, dyDp)
        latestTouchObservation = latestTouchObservation?.copy(driftDp = driftDp)

        // Down-based ownership: GestureEngine naturally preserves the key touched on DOWN (downKeyId).
        // Release drift does not mutate or swap the user's intended target key.
        val action = gestureEngine.onTouchUp(
            xDp = xDp,
            yDp = yDp,
            timestampMs = now,
            layoutSessionId = currentLayoutSessionId,
            pointerId = pointerId
        )
        val tGestureAccepted = System.nanoTime()
        gestureTapAcceptedNs = tGestureAccepted

        val upImmediateCpuNs = tGestureAccepted - tUp
        ContinuousTelemetryManager.recordUpHandlerCpu(upImmediateCpuNs)

        val obs = ensureTouchObservation(driftDp, pointerId)

        val isBenchmark = benchmarkManager?.isBenchmarkActive?.value == true
        if (isBenchmark) {
            val surfW = if (track.isActive && track.downWidth > 0f) track.downWidth else if (lastDownWidth > 0f) lastDownWidth else _renderState.value.layout.bounds.width
            val surfH = if (track.isActive && track.downHeight > 0f) track.downHeight else if (lastDownHeight > 0f) lastDownHeight else _renderState.value.layout.bounds.height
            val trackHystActive = if (track.isActive) track.hysteresisActiveKey else hysteresisActiveKey
            val trackHystInitial = if (track.isActive) track.hysteresisInitialKey else hysteresisInitialKey
            val downKey = trackHystActive ?: trackHystInitial ?: activePressedKey ?: pointerKey
            val resolvedProductionKey = when (action) {
                is GestureAction.TapKey -> _renderState.value.layout.allKeys.firstOrNull { it.id == action.keyId }
                is GestureAction.DoubleTapKey -> _renderState.value.layout.allKeys.firstOrNull { it.id == action.keyId }
                else -> downKey
            } ?: downKey ?: touchTargetEngine.hitTestKey(refDownX, refDownY, surfW, surfH, _renderState.value.layout)

            benchmarkManager?.recordTap(
                downX = refDownX,
                downY = refDownY,
                downTimeMs = if (track.isActive) track.downTimeMs else lastDownTimeMs,
                upX = x,
                upY = y,
                upTimeMs = now,
                density = density,
                surfaceWidth = surfW,
                surfaceHeight = surfH,
                layout = _renderState.value.layout,
                currentProductionKey = resolvedProductionKey,
                latestObservation = obs,
                screenX = if (track.isActive) track.downScreenX else lastDownScreenX,
                screenY = if (track.isActive) track.downScreenY else lastDownScreenY
            )
            updateBenchmarkRenderState()
            track.reset()
            if (activeKeyPointers.isEmpty()) {
                hasRepeatedDuringCurrentHold = false
                hasTransferredToSwipeDelete = false
                activeBackspacePointerId = -1
            }
            return
        }

        val trackActiveKey = if (track.isActive) track.hysteresisActiveKey else hysteresisActiveKey
        val effectiveAction = if (action is GestureAction.TapKey && config.boundedHysteresisEnabled && trackActiveKey != null && trackActiveKey.id != action.keyId) {
            // Apply bounded hysteresis retargeted key
            GestureAction.TapKey(trackActiveKey.id, trackActiveKey.type, trackActiveKey.commitText ?: trackActiveKey.primaryLabel)
        } else {
            action
        }

        val tHandleAction = System.nanoTime()
        handleKeyActionNs = tHandleAction

        handleGestureAction(effectiveAction, backspaceRepeated = repeated, backspaceTransferredToSwipe = transferredToSwipe)
        predictionCoordinator.retractProvisionalEvidence(pointerId)
        if (dirtyRect != null) {
            onContactInvalidate?.invoke(dirtyRect)
        }

        val committedKid = when (effectiveAction) {
            is GestureAction.TapKey -> effectiveAction.keyId
            is GestureAction.DoubleTapKey -> effectiveAction.keyId
            is GestureAction.LongPressActivated -> effectiveAction.keyId
            is GestureAction.CommitVariant -> effectiveAction.keyId
            else -> null
        }
        TwoThumbRolloverTracer.recordUp(pointerId, hwUp, x, y, gestureEngine.getPointerState(pointerId), committedKid, driftDp)

        // Record completed touch timeline to ContinuousTelemetryManager
        val isTapOrDoubleTap = effectiveAction is GestureAction.TapKey || effectiveAction is GestureAction.DoubleTapKey
        if (isTapOrDoubleTap) {
            val prevUp = lastTapUpNs
            lastTapUpNs = tUp
            ContinuousTelemetryManager.recordTouchTimeline(
                TouchTimelineEvent(
                    actionDownNs = actionDownNs,
                    primaryKeyResolvedNs = primaryKeyResolvedNs,
                    pressedStateSetNs = pressedStateSetNs,
                    hapticRequestNs = hapticRequestNs,
                    actionUpNs = actionUpNs,
                    gestureTapAcceptedNs = gestureTapAcceptedNs,
                    handleKeyActionNs = handleKeyActionNs,
                    commitKeyNs = commitKeyNs,
                    inputConnectionMutationNs = inputConnectionMutationNs,
                    pressedStateClearNs = pressedStateClearNs,
                    nextFrameCallbackNs = System.nanoTime(),
                    motionEventDownTimeNs = lastDownHardwareNs,
                    callbackEntryNs = lastDownCallbackNs,
                    motionEventUpTimeNs = lastUpHardwareNs,
                    upCallbackEntryNs = lastUpCallbackNs,
                    deliveryMode = lastDeliveryMode
                ),
                prevUpNs = prevUp
            )

            // Record F2.11 UP Breakdown: UP -> TAP_ACCEPT, UP -> COMMIT, UP -> INPUTCONNECTION
            if (commitKeyNs >= tUp && inputConnectionMutationNs >= commitKeyNs) {
                ContinuousTelemetryManager.recordUpBreakdown(
                    toTapAcceptNs = (gestureTapAcceptedNs - tUp).coerceAtLeast(0L),
                    toCommitNs = (commitKeyNs - tUp).coerceAtLeast(0L),
                    toIcNs = (inputConnectionMutationNs - tUp).coerceAtLeast(0L)
                )
            }
        }

        track.reset()
        if (activeKeyPointers.isEmpty()) {
            hasRepeatedDuringCurrentHold = false
            hasTransferredToSwipeDelete = false
            activeBackspacePointerId = -1
            hysteresisInitialKey = null
            hysteresisActiveKey = null
            hysteresisCandidateKey = null
            hysteresisCandidateStartMs = 0L
        }
    }

    fun onTouchCancel(pointerId: Int = -1) {
        val config = RuntimeKeyboardConfigStore.config.value
        if (com.aeris.ime.ui.ContactVisualHotState.isContactAckMode(config.coreVisualMode)) {
            if (pointerId >= 0) {
                val dirtyRect = com.aeris.ime.ui.ContactVisualHotState.onPointerUp(pointerId)
                if (dirtyRect != null) {
                    onContactInvalidate?.invoke(dirtyRect)
                }
            } else {
                com.aeris.ime.ui.ContactVisualHotState.reset()
                onFullSurfaceInvalidate?.invoke(com.aeris.ime.ui.ContactVisualHotState.FullSurfaceInvalidationSource.GESTURE_CANCEL_GLOBAL)
            }
        }
        if (pointerId >= 0) {
            predictionCoordinator.retractProvisionalEvidence(pointerId)
        } else {
            predictionCoordinator.reset()
        }
        if (pointerId >= 0) {
            TwoThumbRolloverTracer.recordCancel(pointerId, System.nanoTime())
            val track = getPointerTrack(pointerId)
            track.reset()
            activeKeyPointers.remove(pointerId)
            val action = gestureEngine.onCancel(pointerId)
            handleGestureAction(action)
            if (activeKeyPointers.isEmpty()) {
                activePressedKey = null
                cancelBackspaceRepeat(clearHoldState = true)
                hasRepeatedDuringCurrentHold = false
                hasTransferredToSwipeDelete = false
                _renderState.update { it.copy(pressedKeyId = null, activeGestureVisualState = GestureVisualState.Idle) }
            } else {
                val remaining = activeKeyPointers.values.lastOrNull()
                activePressedKey = remaining
                _renderState.update { it.copy(pressedKeyId = remaining?.id) }
            }
        } else {
            for (i in 0 until 10) {
                TwoThumbRolloverTracer.recordCancel(i, System.nanoTime())
            }
            for (i in 0 until MAX_POINTER_TRACKS) {
                pointerTracks[i].reset()
            }
            activeKeyPointers.clear()
            activePressedKey = null
            cancelBackspaceRepeat(clearHoldState = true)
            hasRepeatedDuringCurrentHold = false
            hasTransferredToSwipeDelete = false
            for (i in 0 until GestureEngine.MAX_POINTERS) {
                gestureEngine.onCancel(i)
            }
            _renderState.update { it.copy(pressedKeyId = null, activeGestureVisualState = GestureVisualState.Idle) }
        }
    }

    internal fun handleGestureAction(
        action: GestureAction,
        backspaceRepeated: Boolean = false,
        backspaceTransferredToSwipe: Boolean = false
    ) {
        val config = RuntimeKeyboardConfigStore.config.value

        // Sound dispatch — single policy-gated call per gesture action.
        // Sound is NOT placed inside executeCanonicalBackspace() to avoid repeat-tick spam.
        if (keySoundPlayer != null) {
            val editorCtx = _renderState.value.editorContext
            val isSensitive = editorCtx.isSensitive ||
                editorCtx.variation == InputVariation.PASSWORD ||
                editorCtx.variation == InputVariation.VISIBLE_PASSWORD
            if (KeySoundPolicy.shouldPlaySound(
                    action = action,
                    soundEnabled = config.soundOnKeypress,
                    isSensitiveField = isSensitive,
                    backspaceRepeated = backspaceRepeated,
                    backspaceTransferredToSwipe = backspaceTransferredToSwipe
                )) {
                keySoundPlayer.playStandardKeyClick()
            }
        }

        when (action) {
            is GestureAction.TapKey -> {
                val key = _renderState.value.layout.allKeys.firstOrNull { it.id == action.keyId }
                if (key != null) {
                    if (key.type == KeyType.BACKSPACE) {
                        // Quick tap deletion occurs on release only if:
                        // hasRepeatedDuringCurrentHold == false AND hasTransferredToSwipeDelete == false
                        if (!backspaceRepeated && !backspaceTransferredToSwipe) {
                            executeCanonicalBackspace()
                        }
                    } else {
                        handleKeyAction(key)
                    }
                }
            }
            is GestureAction.DoubleTapKey -> {
                val key = _renderState.value.layout.allKeys.firstOrNull { it.id == action.keyId }
                if (key != null) {
                    if (key.type == KeyType.SHIFT) {
                        AerisHaptics.performHaptic(hostView, HapticFeedbackType.CAPS_LOCK, config.hapticIntensity, config.vibrateOnKeypress)
                        setShiftState(ShiftState.CAPS_LOCKED)
                    } else {
                        AerisHaptics.performHaptic(hostView, HapticFeedbackType.TAP, config.hapticIntensity, config.vibrateOnKeypress)
                        handleKeyAction(key)
                    }
                }
            }
            is GestureAction.StartCursorGlide -> {
                for (p in 0 until 10) predictionCoordinator.retractProvisionalEvidence(p)
                AerisHaptics.performHaptic(hostView, HapticFeedbackType.CURSOR_TICK, config.hapticIntensity, config.vibrateOnKeypress)
                _renderState.update { it.copy(activeGestureVisualState = GestureVisualState.CursorGlide(0f)) }
            }
            is GestureAction.MoveCursor -> {
                _renderState.update { it.copy(activeGestureVisualState = GestureVisualState.CursorGlide(action.deltaX)) }
                if (action.steps > 0) {
                    if (action.isLeft) {
                        inputConnectionAdapter.moveCursorLeft(action.steps)
                    } else {
                        inputConnectionAdapter.moveCursorRight(action.steps)
                    }
                    AerisHaptics.performHaptic(hostView, HapticFeedbackType.CURSOR_TICK, config.hapticIntensity, config.vibrateOnKeypress)
                }
            }
            is GestureAction.EndCursorGlide -> {
                _renderState.update { it.copy(activeGestureVisualState = GestureVisualState.Idle) }
            }
            is GestureAction.StartDeleteSwipe -> {
                for (p in 0 until 10) predictionCoordinator.retractProvisionalEvidence(p)
                cancelBackspaceRepeat(clearHoldState = false)
                hasTransferredToSwipeDelete = true
                AerisHaptics.performHaptic(hostView, HapticFeedbackType.CURSOR_TICK, config.hapticIntensity, config.vibrateOnKeypress)
                _renderState.update { it.copy(activeGestureVisualState = GestureVisualState.DeleteSwipe(1, isArmed = true)) }
            }
            is GestureAction.UpdateDeleteSwipe -> {
                _renderState.update { it.copy(activeGestureVisualState = GestureVisualState.DeleteSwipe(action.wordsToDelete, isArmed = action.wordsToDelete > 0)) }
            }
            is GestureAction.CommitDeleteSwipe -> {
                _renderState.update { it.copy(activeGestureVisualState = GestureVisualState.Idle) }
                val isPassword = _renderState.value.editorContext.isSensitive ||
                        _renderState.value.editorContext.variation == InputVariation.PASSWORD ||
                        _renderState.value.editorContext.variation == InputVariation.VISIBLE_PASSWORD
                if (isPassword) {
                    inputConnectionAdapter.handleBackspace()
                    AerisHaptics.performHaptic(hostView, HapticFeedbackType.TAP, config.hapticIntensity, config.vibrateOnKeypress)
                } else if (action.wordsToDelete > 0) {
                    inputConnectionAdapter.deleteWordsBeforeCursor(action.wordsToDelete)
                    AerisHaptics.performHaptic(hostView, HapticFeedbackType.DELETE_COMMIT, config.hapticIntensity, config.vibrateOnKeypress)
                }
            }
            is GestureAction.CancelDeleteSwipe -> {
                _renderState.update { it.copy(activeGestureVisualState = GestureVisualState.Idle) }
            }
            is GestureAction.LongPressActivated -> {
                val key = _renderState.value.layout.allKeys.firstOrNull { it.id == action.keyId }
                if (key != null && key.longPressVariants.isNotEmpty()) {
                    AerisHaptics.performHaptic(hostView, HapticFeedbackType.LONG_PRESS, config.hapticIntensity, config.vibrateOnKeypress)
                    _renderState.update {
                        it.copy(
                            activeGestureVisualState = GestureVisualState.VariantPopup(
                                anchorKeyId = key.id,
                                anchorVisualBounds = key.visualBounds,
                                variants = key.longPressVariants,
                                selectedIndex = action.initialVariantIndex
                            )
                        )
                    }
                }
            }
            is GestureAction.VariantSelectionChanged -> {
                val key = _renderState.value.layout.allKeys.firstOrNull { it.id == action.keyId }
                if (key != null && key.longPressVariants.isNotEmpty()) {
                    AerisHaptics.performHaptic(hostView, HapticFeedbackType.CURSOR_TICK, config.hapticIntensity, config.vibrateOnKeypress)
                    _renderState.update {
                        it.copy(
                            activeGestureVisualState = GestureVisualState.VariantPopup(
                                anchorKeyId = key.id,
                                anchorVisualBounds = key.visualBounds,
                                variants = key.longPressVariants,
                                selectedIndex = action.selectedIndex
                            )
                        )
                    }
                }
            }
            is GestureAction.CommitVariant -> {
                _renderState.update { it.copy(activeGestureVisualState = GestureVisualState.Idle) }
                val key = _renderState.value.layout.allKeys.firstOrNull { it.id == action.keyId }
                if (key?.type == KeyType.LANGUAGE_SWITCH) {
                    switchToLanguage(action.variant)
                } else {
                    val canonical = IndicGlyphMetadata.classify(action.variant).canonicalCommitText
                    inputConnectionAdapter.commitText(canonical)
                    val req = compositionSession.onCharacterTyped(canonical)
                    predictionCoordinator.submitRequest(req)
                    AerisHaptics.performHaptic(hostView, HapticFeedbackType.TAP, config.hapticIntensity, config.vibrateOnKeypress)
                    if (canonical.any { it.isLetter() }) {
                        if (manualShiftState == ManualShiftState.MANUAL_SHIFTED || manualShiftState == ManualShiftState.FORCE_LOWERCASE) {
                            manualShiftState = ManualShiftState.AUTO
                        }
                    }
                    recomputeShiftState()
                }
            }
            is GestureAction.FlickSymbol -> {
                inputConnectionAdapter.commitText(action.symbol)
                val req = compositionSession.onCharacterTyped(action.symbol)
                predictionCoordinator.submitRequest(req)
                AerisHaptics.performHaptic(hostView, HapticFeedbackType.TAP, config.hapticIntensity, config.vibrateOnKeypress)
            }
            is GestureAction.CancelGesture -> {
                _renderState.update { it.copy(pressedKeyId = null, activeGestureVisualState = GestureVisualState.Idle) }
            }
            is GestureAction.None -> {}
        }
    }

    fun onSuggestionCandidateClicked(candidate: PredictionCandidate) = runInternalEdit {
        val policy = resolvePredictionPolicy(_renderState.value.editorContext)
        if (!policy.predictionsAllowed) return@runInternalEdit

        val curState = _renderState.value.suggestionState
        val indexInList = curState.candidates.indexOfFirst { it.commitText == candidate.commitText }
        AlphaObservationRecorder.onSuggestionCandidateClicked(candidate, indexInList)
        ContinuousTelemetryManager.onSuggestionCandidateClicked(candidate, indexInList)

        val plan = compositionSession.createCandidateAcceptancePlan(candidate, com.aeris.core.model.prediction.SeparatorPolicy.SPACE)
        if (expectedCursorPosition >= 0) {
            expectedCursorPosition = (expectedCursorPosition - plan.charsToDeleteBeforeCursor + plan.textToCommit.length).coerceAtLeast(0)
        }
        inputConnectionAdapter.acceptComposingCandidate(
            text = plan.textToCommit,
            fallbackReplacementLength = plan.charsToDeleteBeforeCursor
        )
        if (policy.learningAllowed && candidate.kind != com.aeris.core.model.prediction.CandidateKind.TRANSLITERATION) {
            predictionEngine.learnWord(candidate.commitText, policy)
        }
        if (activePresetId == LayoutPresetId.HINDI_PHONETIC_ITRANS ||
            activePresetId == LayoutPresetId.HINDI_PHONETIC) {
            hindiItransResolver.reset()
        }
        val translitPolicy = resolveTransliterationPolicy()
        if (translitPolicy.enabled) {
            transliterationEngine.recordCommittedToken(candidate.commitText)
            transliterationEngine.resetEmptyState()
            transliterationSessionGeneration++
            transliterationRevision = 0L
            transliterationRequestSequence = 0L
            transliterationLastAcceptedSequence = 0L
        }
        predictionCoordinator.submitRequest(plan.postAcceptanceRequest)
        AerisHaptics.performHaptic(
            hostView,
            HapticFeedbackType.TAP,
            RuntimeKeyboardConfigStore.config.value.hapticIntensity,
            RuntimeKeyboardConfigStore.config.value.vibrateOnKeypress
        )
        if (candidate.commitText.any { it.isLetter() }) {
            if (manualShiftState == ManualShiftState.MANUAL_SHIFTED || manualShiftState == ManualShiftState.FORCE_LOWERCASE) {
                manualShiftState = ManualShiftState.AUTO
            }
        }
        recomputeShiftState()
    }

    fun clearPersonalVocabulary() {
        predictionEngine.clearPersonalVocabulary()
    }

    val personalVocabularySize: Int
        get() = predictionEngine.personalVocabularySize

    suspend fun querySessionCandidates(prefix: String): List<PredictionCandidate> {
        val policy = resolvePredictionPolicy(_renderState.value.editorContext)
        if (!policy.predictionsAllowed) return emptyList()
        val request = PredictionRequest(
            composingPrefix = prefix,
            policy = policy,
            precedingWords = emptyList(),
            sessionGeneration = transliterationSessionGeneration,
            compositionRevision = transliterationRevision,
            requestSequence = transliterationRequestSequence
        )
        return predictionEngine.predict(request).candidates
    }

    fun executeCanonicalBackspace() = runInternalEdit {
        lastSpaceTimestamp = 0L

        // Transliteration resolver-level undo: pop last Latin token, recompute Indic script
        val translitPolicy = resolveTransliterationPolicy()
        if (translitPolicy.enabled && transliterationEngine.isComposing) {
            activeNeuralInferenceJob?.cancel()
            activeNeuralInferenceJob = null
            val previousLength = transliterationEngine.resolvedScriptText.length
            transliterationRevision++
            transliterationRequestSequence++
            val output = transliterationEngine.onBackspace()
            if (output.isComposing) {
                if (currentTransliterationTouches.isNotEmpty()) {
                    currentTransliterationTouches.removeAt(currentTransliterationTouches.size - 1)
                }
                val result = TransliterationResult(
                    sessionGeneration = transliterationSessionGeneration,
                    compositionRevision = transliterationRevision,
                    requestSequence = transliterationRequestSequence,
                    targetLanguage = translitPolicy.effectiveTargetLanguage ?: TransliterationLanguage.HINDI,
                    rawLatinInput = output.rawLatinInput,
                    resolvedScriptText = output.resolvedScriptText,
                    candidateAlternatives = output.candidateAlternatives,
                    isComposing = true
                )
                applyTransliterationResult(result)
                if (expectedCursorPosition >= 0) {
                    expectedCursorPosition += (output.resolvedScriptText.length - previousLength)
                }

                val generator = candidateGenerator
                if (generator != null && output.rawLatinInput.length >= minNeuralInputLength) {
                    val preceding = compositionSession.getPrecedingWords()
                    val curGen = transliterationSessionGeneration
                    val curRev = transliterationRevision
                    val curSeq = transliterationRequestSequence
                    val targetLang = translitPolicy.effectiveTargetLanguage ?: TransliterationLanguage.HINDI
                    val inferenceReq = TransliterationInferenceRequest(
                        sessionGeneration = curGen,
                        compositionRevision = curRev,
                        requestSequence = curSeq,
                        targetLanguage = targetLang,
                        rawLatinInput = output.rawLatinInput,
                        precedingWords = preceding,
                        topK = 4
                    )
                    activeNeuralInferenceJob = coroutineScope.launch {
                        delay(15)
                        val neuralResult = generator.generateCandidates(inferenceReq)
                        applyNeuralCandidateResult(neuralResult)
                    }
                }
            } else {
                AlphaObservationRecorder.onCompositionCancelled()
                ContinuousTelemetryManager.onCompositionCancelled()
                inputConnectionAdapter.setComposingText("")
                inputConnectionAdapter.finishComposingText()
                compositionSession.resetComposingState()
                predictionCoordinator.reset()
                transliterationEngine.resetEmptyState()
                currentTransliterationTouches.clear()
                if (expectedCursorPosition >= 0) {
                    expectedCursorPosition -= previousLength
                }
            }
            return@runInternalEdit
        }

        // ITRANS resolver-level undo: pop last token, recompute Unicode
        if ((activePresetId == LayoutPresetId.HINDI_PHONETIC_ITRANS ||
             activePresetId == LayoutPresetId.HINDI_PHONETIC) &&
            hindiItransResolver.isComposing) {
            val previousLength = hindiItransResolver.currentResolvedText.length
            val output = hindiItransResolver.onBackspace()
            if (output.isComposing) {
                inputConnectionAdapter.setComposingText(output.resolvedUnicodeText)
                val req = compositionSession.replaceActiveComposition(
                    output.resolvedUnicodeText, CompositionSource.ITRANS
                )
                predictionCoordinator.submitRequest(req)
                if (expectedCursorPosition >= 0) {
                    expectedCursorPosition += (output.resolvedUnicodeText.length - previousLength)
                }
            } else {
                // Composition fully undone
                inputConnectionAdapter.setComposingText("")
                inputConnectionAdapter.finishComposingText()
                compositionSession.resetComposingState()
                if (expectedCursorPosition >= 0) {
                    expectedCursorPosition -= previousLength
                }
            }
            return@runInternalEdit
        }

        krutiDevResolver.onKeyInput("\b")
        remingtonResolver.onKeyInput("\b")
        val plan = compositionSession.onBackspace()
        when (plan) {
            is com.aeris.engine.input.BackspacePlan.RevertAutocorrect -> {
                // Autocorrect Undo: Revert back to original typo token
                if (expectedCursorPosition >= 0) {
                    expectedCursorPosition = (expectedCursorPosition - plan.charsToDelete + plan.textToRestore.length).coerceAtLeast(0)
                }
                inputConnectionAdapter.replaceTextBeforeCursor(plan.charsToDelete, plan.textToRestore)
                predictionCoordinator.submitRequest(plan.postRequest)
            }
            is com.aeris.engine.input.BackspacePlan.DeleteOne -> {
                if (expectedCursorPosition >= 0) expectedCursorPosition = (expectedCursorPosition - 1).coerceAtLeast(0)
                commitKeyNs = System.nanoTime()
                inputConnectionAdapter.handleBackspace()
                recordTextMutationComplete()
                predictionCoordinator.submitRequest(plan.postRequest)
            }
        }
        recomputeShiftState()
    }

    fun handleKeyAction(key: CompiledKey) = runInternalEdit {
        val t0 = System.nanoTime()
        val isBackspace = key.type == KeyType.BACKSPACE
        val isCharacter = key.type == KeyType.CHARACTER
        try {
            val config = RuntimeKeyboardConfigStore.config.value
            val editorContext = _renderState.value.editorContext
            val policy = resolvePredictionPolicy(editorContext)
            val now = System.currentTimeMillis()

        when (key.type) {
            KeyType.CHARACTER -> {
                val rawText = key.commitText ?: key.primaryLabel

                // Transliteration session policy routing:
                // Evaluates active layout preset, English QWERTY transliteration toggle, and target language.
                // Pure policy precedence:
                // EDITOR_LAYOUT_MODE > EXPLICIT NATIVE LAYOUT > DEDICATED TRANSLITERATION PRESET > ENGLISH QWERTY CONFIG
                val translitPolicy = resolveTransliterationPolicy()
                val targetLang = translitPolicy.effectiveTargetLanguage
                if (translitPolicy.enabled && targetLang != null) {
                    if (targetLang != transliterationEngine.activeLanguage) {
                        finalizeTransliterationAndReset()
                        transliterationEngine.setMode(config.transliterationMode, targetLang)
                    }

                    val currentLayer = _renderState.value.layerType
                    val isSymbolLayer = currentLayer.isSymbols

                    // In symbol layers, type literal characters
                    if (isSymbolLayer) {
                        if (expectedCursorPosition >= 0) expectedCursorPosition += rawText.length
                        if (transliterationEngine.isComposing) {
                            finalizeTransliterationAndReset(separator = "")
                        }
                        inputConnectionAdapter.commitText(rawText)
                        val req = compositionSession.onCharacterTyped(rawText, latestTouchObservation)
                        predictionCoordinator.submitRequest(req)
                        return@runInternalEdit
                    }

                    val char = rawText.firstOrNull() ?: return@runInternalEdit

                    // Punctuation boundaries in alpha layer (e.g. '.', ',', '!', '?')
                    if (!char.isLetter()) {
                        if (transliterationEngine.isComposing) {
                            finalizeTransliterationAndReset(separator = "")
                        }
                        if (expectedCursorPosition >= 0) expectedCursorPosition += rawText.length
                        inputConnectionAdapter.commitText(rawText)
                        val req = compositionSession.onCharacterTyped(rawText, latestTouchObservation)
                        predictionCoordinator.submitRequest(req)
                        return@runInternalEdit
                    }

                    transliterationRevision++
                    transliterationRequestSequence++
                    val previousLength = transliterationEngine.resolvedScriptText.length
                    val nextLatin = transliterationEngine.rawLatinInput + char
                    latestTouchObservation?.let { currentTransliterationTouches.add(it) }
                    val request = TransliterationRequest(
                        sessionGeneration = transliterationSessionGeneration,
                        compositionRevision = transliterationRevision,
                        requestSequence = transliterationRequestSequence,
                        targetLanguage = targetLang,
                        rawLatinInput = nextLatin,
                        touchSequence = currentTransliterationTouches.toList()
                    )
                    val result = transliterationEngine.evaluateRequest(request)
                    if (applyTransliterationResult(result)) {
                        transliterationEngine.onCharacterInput(char)
                        if (expectedCursorPosition >= 0) {
                            expectedCursorPosition += (result.resolvedScriptText.length - previousLength)
                        }
                    }

                    // Asynchronous neural inference scheduling with debounce & cancellation
                    val generator = candidateGenerator
                    if (generator != null && nextLatin.length >= minNeuralInputLength) {
                        activeNeuralInferenceJob?.cancel()
                        val preceding = compositionSession.getPrecedingWords()
                        val curGen = transliterationSessionGeneration
                        val curRev = transliterationRevision
                        val curSeq = transliterationRequestSequence
                        val inferenceReq = TransliterationInferenceRequest(
                            sessionGeneration = curGen,
                            compositionRevision = curRev,
                            requestSequence = curSeq,
                            targetLanguage = targetLang,
                            rawLatinInput = nextLatin,
                            precedingWords = preceding,
                            topK = 4
                        )
                        activeNeuralInferenceJob = coroutineScope.launch {
                            delay(15) // Short debounce
                            val neuralResult = generator.generateCandidates(inferenceReq)
                            applyNeuralCandidateResult(neuralResult)
                        }
                    }

                    if (rawText.any { it.isLetter() }) {
                        if (manualShiftState == ManualShiftState.MANUAL_SHIFTED || manualShiftState == ManualShiftState.FORCE_LOWERCASE) {
                            manualShiftState = ManualShiftState.AUTO
                        }
                    }
                    recomputeShiftState()
                    return@runInternalEdit
                }

                // Hindi Phonetic (ITRANS) resolver routing:
                // Latin keystrokes are resolved to Devanagari via stateful composition engine.
                // Uses setComposingText() API instead of delete-and-recommit hacks.
                if (activePresetId == LayoutPresetId.HINDI_PHONETIC_ITRANS ||
                    activePresetId == LayoutPresetId.HINDI_PHONETIC) {
                    val currentLayer = _renderState.value.layerType
                    val isSymbolLayer = currentLayer.isSymbols

                    // In symbol layers, type literal characters (no ITRANS resolution)
                    if (isSymbolLayer) {
                        if (expectedCursorPosition >= 0) expectedCursorPosition += rawText.length
                        // Flush any pending ITRANS composition before committing symbol
                        if (hindiItransResolver.isComposing) {
                            val previousLength = hindiItransResolver.currentResolvedText.length
                            val boundary = hindiItransResolver.onBoundaryAction(
                                ResolverBoundaryAction.PUNCTUATION, separator = ""
                            )
                            if (boundary.textToCommit.isNotEmpty()) {
                                inputConnectionAdapter.setComposingText(boundary.textToCommit)
                                inputConnectionAdapter.finishComposingText()
                                val req = compositionSession.replaceActiveComposition(
                                    boundary.textToCommit, CompositionSource.ITRANS
                                )
                                val plan = compositionSession.onWordSeparator("")
                                predictionCoordinator.submitRequest(plan.postRequest)
                                if (expectedCursorPosition >= 0) {
                                    expectedCursorPosition += (boundary.textToCommit.length - previousLength)
                                }
                            }
                        }
                        inputConnectionAdapter.commitText(rawText)
                        val req = compositionSession.onCharacterTyped(rawText)
                        predictionCoordinator.submitRequest(req)
                        return@runInternalEdit
                    }

                    // Build semantic ItransInputToken from key press
                    val shiftState = _renderState.value.shiftState
                    val char = rawText.firstOrNull() ?: return@runInternalEdit
                    val token = ItransInputToken(
                        character = char,
                        sourceLayer = currentLayer,
                        shiftState = shiftState,
                        isLiteral = false
                    )

                    val previousLength = if (hindiItransResolver.isComposing) hindiItransResolver.currentResolvedText.length else 0
                    val output = hindiItransResolver.onTokenInput(token)
                    if (output.isComposing) {
                        inputConnectionAdapter.setComposingText(output.resolvedUnicodeText)
                        val req = compositionSession.replaceActiveComposition(
                            output.resolvedUnicodeText, CompositionSource.ITRANS
                        )
                        predictionCoordinator.submitRequest(req)
                        if (expectedCursorPosition >= 0) {
                            expectedCursorPosition += (output.resolvedUnicodeText.length - previousLength)
                        }
                    }

                    // One-shot Shift returns to lower state after one semantic ITRANS token
                    if (rawText.any { it.isLetter() }) {
                        if (manualShiftState == ManualShiftState.MANUAL_SHIFTED || manualShiftState == ManualShiftState.FORCE_LOWERCASE) {
                            manualShiftState = ManualShiftState.AUTO
                        }
                    }
                    recomputeShiftState()
                    return@runInternalEdit
                }

                // KrutiDev Unicode resolver routing: transforms legacy typing habits into canonical Unicode Devanagari
                if (activePresetId == LayoutPresetId.HINDI_KRUTIDEV_UNICODE) {
                    val textBeforeCursor = inputConnectionAdapter.getTextBeforeCursor(20) ?: ""
                    val action = krutiDevResolver.onKeyInput(rawText, textBeforeCursor)

                    if (action.charsToDeleteBeforeCursor > 0 || action.textToCommit.isNotEmpty()) {
                        if (expectedCursorPosition >= 0) {
                            expectedCursorPosition = (expectedCursorPosition - action.charsToDeleteBeforeCursor + action.textToCommit.length).coerceAtLeast(0)
                        }
                        if (action.charsToDeleteBeforeCursor > 0) {
                            inputConnectionAdapter.replaceTextBeforeCursor(action.charsToDeleteBeforeCursor, action.textToCommit)
                            recordTextMutationComplete()
                        } else {
                            commitTextViaAdapter(action.textToCommit)
                        }
                        if (action.textToCommit.isNotEmpty()) {
                            val req = compositionSession.onCharacterTyped(action.textToCommit, latestTouchObservation)
                            predictionCoordinator.submitRequest(req)
                        }
                    }

                    if (rawText.any { it.isLetter() }) {
                        if (manualShiftState == ManualShiftState.MANUAL_SHIFTED || manualShiftState == ManualShiftState.FORCE_LOWERCASE) {
                            manualShiftState = ManualShiftState.AUTO
                        }
                    }
                    recomputeShiftState()
                    return@runInternalEdit
                }

                // Remington Unicode resolver routing: transforms Remington GAIL typing into canonical Unicode Devanagari
                if (activePresetId == LayoutPresetId.HINDI_REMINGTON) {
                    val textBeforeCursor = inputConnectionAdapter.getTextBeforeCursor(20) ?: ""
                    val action = remingtonResolver.onKeyInput(rawText, textBeforeCursor)

                    if (action.charsToDeleteBeforeCursor > 0 || action.textToCommit.isNotEmpty()) {
                        if (expectedCursorPosition >= 0) {
                            expectedCursorPosition = (expectedCursorPosition - action.charsToDeleteBeforeCursor + action.textToCommit.length).coerceAtLeast(0)
                        }
                        if (action.charsToDeleteBeforeCursor > 0) {
                            inputConnectionAdapter.replaceTextBeforeCursor(action.charsToDeleteBeforeCursor, action.textToCommit)
                            recordTextMutationComplete()
                        } else {
                            commitTextViaAdapter(action.textToCommit)
                        }
                        if (action.textToCommit.isNotEmpty()) {
                            val req = compositionSession.onCharacterTyped(action.textToCommit, latestTouchObservation)
                            predictionCoordinator.submitRequest(req)
                        }
                    }

                    if (rawText.any { it.isLetter() }) {
                        if (manualShiftState == ManualShiftState.MANUAL_SHIFTED || manualShiftState == ManualShiftState.FORCE_LOWERCASE) {
                            manualShiftState = ManualShiftState.AUTO
                        }
                    }
                    recomputeShiftState()
                    return@runInternalEdit
                }

                val text = IndicGlyphMetadata.classify(rawText).canonicalCommitText

                // 1. Auto-switch after apostrophe (e.g. typing "'" in symbol mode returns to letters)
                if (text == "'" && _renderState.value.layerType.isSymbols && config.autoSwitchAfterApostrophes) {
                    if (expectedCursorPosition >= 0) expectedCursorPosition += text.length
                    commitTextViaAdapter(text)
                    val req = compositionSession.onCharacterTyped(text, latestTouchObservation)
                    predictionCoordinator.submitRequest(req)
                    setLayer(LayerType.ALPHA_LOWER)
                    return@runInternalEdit
                }

                // 2. Auto-space after punctuation & evaluate autocorrect on punctuation commit
                val isPunctuation = text in listOf(",", ".", "!", "?", ":", ";")
                val isAllowedContext = !editorContext.isSensitive &&
                        editorContext.inputClass == InputClass.TEXT &&
                        editorContext.variation != InputVariation.EMAIL &&
                        editorContext.variation != InputVariation.URI

                if (isPunctuation) {
                    val activeToken = compositionSession.getActiveComposingToken().text
                    val correction = if (policy.correctionsAllowed && activeToken.isNotEmpty()) {
                        predictionEngine.evaluateWordCommit(activeToken, policy)?.correction
                    } else null

                    if (policy.learningAllowed && activeToken.isNotEmpty() && correction == null) {
                        predictionEngine.learnWord(activeToken, policy)
                    }

                    val separatorStr = if (config.autoSpaceAfterPunctuation && isAllowedContext) "$text " else text
                    val plan = compositionSession.onWordSeparator(separatorStr, correction)
                    if (expectedCursorPosition >= 0) {
                        expectedCursorPosition = (expectedCursorPosition - plan.charsToDeleteBeforeCursor + plan.textToCommit.length).coerceAtLeast(0)
                    }

                    if (plan.charsToDeleteBeforeCursor > 0) {
                        inputConnectionAdapter.replaceTextBeforeCursor(plan.charsToDeleteBeforeCursor, plan.textToCommit)
                        recordTextMutationComplete()
                    } else {
                        commitTextViaAdapter(plan.textToCommit)
                    }
                    predictionCoordinator.submitRequest(plan.postRequest)

                    recomputeShiftState()
                    return@runInternalEdit
                }

                if (expectedCursorPosition >= 0) expectedCursorPosition += text.length
                commitTextViaAdapter(text)
                val req = compositionSession.onCharacterTyped(text, latestTouchObservation)
                predictionCoordinator.submitRequest(req)

                if (text.any { it.isLetter() }) {
                    if (manualShiftState == ManualShiftState.MANUAL_SHIFTED || manualShiftState == ManualShiftState.FORCE_LOWERCASE) {
                        manualShiftState = ManualShiftState.AUTO
                    }
                }
                recomputeShiftState()
            }
            KeyType.SPACE -> {
                // Transliteration boundary flush on SPACE
                val translitPolicy = resolveTransliterationPolicy()
                if (translitPolicy.enabled && transliterationEngine.isComposing) {
                    finalizeTransliterationAndReset(separator = " ")
                    lastSpaceTimestamp = now
                    return@runInternalEdit
                }

                // ITRANS boundary flush on SPACE
                if ((activePresetId == LayoutPresetId.HINDI_PHONETIC_ITRANS ||
                     activePresetId == LayoutPresetId.HINDI_PHONETIC) &&
                    hindiItransResolver.isComposing) {
                    val previousLength = hindiItransResolver.currentResolvedText.length
                    val boundary = hindiItransResolver.onBoundaryAction(
                        ResolverBoundaryAction.SPACE
                    )
                    if (boundary.textToCommit.isNotEmpty()) {
                        inputConnectionAdapter.setComposingText(boundary.textToCommit)
                        inputConnectionAdapter.finishComposingText()
                        val req = compositionSession.replaceActiveComposition(
                            boundary.textToCommit, CompositionSource.ITRANS
                        )
                        val plan = compositionSession.onWordSeparator(" ")
                        predictionCoordinator.submitRequest(plan.postRequest)
                        if (expectedCursorPosition >= 0) {
                            expectedCursorPosition += (boundary.textToCommit.length - previousLength)
                        }
                    }
                    if (expectedCursorPosition >= 0) expectedCursorPosition++
                    inputConnectionAdapter.handleSpace()
                    lastSpaceTimestamp = now
                    return@runInternalEdit
                }

                // 3. Double-space period shortcut
                val isAllowedForPeriod = !editorContext.isSensitive &&
                        editorContext.inputClass == InputClass.TEXT &&
                        editorContext.variation != InputVariation.EMAIL &&
                        editorContext.variation != InputVariation.URI &&
                        editorContext.variation != InputVariation.PASSWORD

                val timeSinceLastSpace = now - lastSpaceTimestamp
                if (config.doubleSpacePeriod && isAllowedForPeriod && timeSinceLastSpace in 50..450) {
                    // Replace previous space with period + space
                    if (expectedCursorPosition >= 0) expectedCursorPosition = (expectedCursorPosition - 1 + 2).coerceAtLeast(0)
                    inputConnectionAdapter.replaceTextBeforeCursor(1, ". ")
                    val plan = compositionSession.onWordSeparator(". ")
                    predictionCoordinator.submitRequest(plan.postRequest)
                    lastSpaceTimestamp = 0L
                } else {
                    lastSpaceTimestamp = now

                    // Evaluate conservative autocorrect before committing space
                    val activeToken = compositionSession.getActiveComposingToken().text
                    val correction = if (policy.correctionsAllowed && activeToken.isNotEmpty()) {
                        predictionEngine.evaluateWordCommit(activeToken, policy)?.correction
                    } else null

                    if (policy.learningAllowed && activeToken.isNotEmpty() && correction == null) {
                        predictionEngine.learnWord(activeToken, policy)
                    }

                    if (activeToken.isNotEmpty()) {
                        AlphaObservationRecorder.onBoundaryCommit(" ", tokenCommitted = true)
                        ContinuousTelemetryManager.onBoundaryCommit(" ", tokenCommitted = true)
                    }

                    val plan = compositionSession.onWordSeparator(" ", correction)
                    if (expectedCursorPosition >= 0) {
                        expectedCursorPosition = (expectedCursorPosition - plan.charsToDeleteBeforeCursor + plan.textToCommit.length).coerceAtLeast(0)
                    }
                    if (plan.charsToDeleteBeforeCursor > 0) {
                        inputConnectionAdapter.replaceTextBeforeCursor(plan.charsToDeleteBeforeCursor, plan.textToCommit)
                    } else {
                        inputConnectionAdapter.handleSpace()
                    }
                    predictionCoordinator.submitRequest(plan.postRequest)
                }
                recomputeShiftState()
            }
            KeyType.SHIFT -> {
                val currentEffective = _renderState.value.shiftState
                when (manualShiftState) {
                    ManualShiftState.CAPS_LOCKED -> {
                        manualShiftState = ManualShiftState.AUTO
                        recomputeShiftState()
                    }
                    ManualShiftState.MANUAL_SHIFTED -> {
                        manualShiftState = ManualShiftState.AUTO
                        recomputeShiftState()
                    }
                    ManualShiftState.FORCE_LOWERCASE -> {
                        manualShiftState = ManualShiftState.MANUAL_SHIFTED
                        recomputeShiftState()
                    }
                    ManualShiftState.AUTO -> {
                        if (currentEffective.isShifted) {
                            manualShiftState = ManualShiftState.FORCE_LOWERCASE
                            recomputeShiftState()
                        } else {
                            manualShiftState = ManualShiftState.MANUAL_SHIFTED
                            recomputeShiftState()
                        }
                    }
                }
            }
            KeyType.BACKSPACE -> {
                executeCanonicalBackspace()
            }
            KeyType.ENTER -> {
                lastSpaceTimestamp = 0L

                // Transliteration boundary flush on ENTER
                val translitPolicy = resolveTransliterationPolicy()
                if (translitPolicy.enabled && transliterationEngine.isComposing) {
                    finalizeTransliterationAndReset(separator = "")
                    inputConnectionAdapter.handleEnter(editorContext)
                    recomputeShiftState()
                    return@runInternalEdit
                }

                // ITRANS boundary flush on ENTER
                if ((activePresetId == LayoutPresetId.HINDI_PHONETIC_ITRANS ||
                     activePresetId == LayoutPresetId.HINDI_PHONETIC) &&
                    hindiItransResolver.isComposing) {
                    val boundary = hindiItransResolver.onBoundaryAction(
                        ResolverBoundaryAction.ENTER, separator = "\n"
                    )
                    if (boundary.textToCommit.isNotEmpty()) {
                        inputConnectionAdapter.setComposingText(boundary.textToCommit)
                        inputConnectionAdapter.finishComposingText()
                        val req = compositionSession.replaceActiveComposition(
                            boundary.textToCommit, CompositionSource.ITRANS
                        )
                        val plan = compositionSession.onWordSeparator("\n")
                        predictionCoordinator.submitRequest(plan.postRequest)
                    }
                    inputConnectionAdapter.handleEnter(editorContext)
                    recomputeShiftState()
                    return@runInternalEdit
                }

                val activeToken = compositionSession.getActiveComposingToken().text
                val correction = if (policy.correctionsAllowed && activeToken.isNotEmpty()) {
                    predictionEngine.evaluateWordCommit(activeToken, policy)?.correction
                } else null

                if (policy.learningAllowed && activeToken.isNotEmpty() && correction == null) {
                    predictionEngine.learnWord(activeToken, policy)
                }

                if (activeToken.isNotEmpty()) {
                    AlphaObservationRecorder.onBoundaryCommit("\n", tokenCommitted = true)
                    ContinuousTelemetryManager.onBoundaryCommit("\n", tokenCommitted = true)
                }

                val plan = compositionSession.onWordSeparator("\n", correction)
                if (expectedCursorPosition >= 0) {
                    expectedCursorPosition = (expectedCursorPosition - plan.charsToDeleteBeforeCursor + plan.textToCommit.length).coerceAtLeast(0)
                }
                if (plan.charsToDeleteBeforeCursor > 0) {
                    inputConnectionAdapter.replaceTextBeforeCursor(plan.charsToDeleteBeforeCursor, plan.textToCommit)
                } else {
                    inputConnectionAdapter.handleEnter(editorContext)
                }
                predictionCoordinator.submitRequest(plan.postRequest)
                recomputeShiftState()
            }
            KeyType.SYMBOL_SWITCH -> {
                lastSpaceTimestamp = 0L
                if (_renderState.value.layerType.isSymbols) {
                    val targetLayer = if (manualShiftState == ManualShiftState.CAPS_LOCKED ||
                        manualShiftState == ManualShiftState.MANUAL_SHIFTED ||
                        _renderState.value.editorContext.capitalizationFlags.capCharacters) {
                        LayerType.ALPHA_UPPER
                    } else {
                        LayerType.ALPHA_LOWER
                    }
                    setLayer(targetLayer)
                    recomputeShiftState()
                } else {
                    setLayer(LayerType.SYMBOLS_1)
                }
            }
            KeyType.ALT_SYMBOL_SWITCH -> {
                lastSpaceTimestamp = 0L
                val nextLayer = if (_renderState.value.layerType == LayerType.SYMBOLS_1) {
                    LayerType.SYMBOLS_2
                } else {
                    LayerType.SYMBOLS_1
                }
                setLayer(nextLayer)
            }
            KeyType.LANGUAGE_SWITCH -> {
                lastSpaceTimestamp = 0L
                cycleNextLanguage()
            }
            KeyType.ACTION_EMOJI -> {
                lastSpaceTimestamp = 0L
                openToolPanel(com.aeris.core.model.render.ActiveToolPanel.EMOJI)
            }
            else -> {
                lastSpaceTimestamp = 0L
                key.commitText?.let { inputConnectionAdapter.commitText(it) }
            }
        }
        } finally {
            val latencyMs = (System.nanoTime() - t0) / 1_000_000L
            AlphaObservationRecorder.onKeyEvent(
                latencyMs = latencyMs,
                isBackspace = isBackspace,
                isCharacter = isCharacter
            )
            ContinuousTelemetryManager.onKeyEvent(
                latencyMs = latencyMs,
                isBackspace = isBackspace,
                isCharacter = isCharacter
            )
        }
    }

    internal fun recomputeShiftState(textBeforeCursorOverride: CharSequence? = null) {
        val editorContext = _renderState.value.editorContext
        val isKeypad = editorContext.layoutMode.isKeypad
        if (isKeypad) {
            if (_renderState.value.shiftState != ShiftState.OFF) {
                _renderState.update { it.copy(shiftState = ShiftState.OFF) }
            }
            return
        }

        val reqModes = CapitalizationPolicyResolver.getAndroidRequestedModes(editorContext.capitalizationFlags)
        val cursorCapsMode = if (reqModes != 0) {
            inputConnectionAdapter.getCursorCapsMode(reqModes)
        } else 0

        val fallbackText = if (cursorCapsMode == 0 && editorContext.capitalizationFlags.hasAny) {
            textBeforeCursorOverride ?: inputConnectionAdapter.getTextBeforeCursor(40)
        } else null

        val effectiveState = CapitalizationPolicyResolver.resolveEffectiveShiftState(
            editorContext = editorContext,
            manualShiftState = manualShiftState,
            activeLanguageTag = activeLanguageTag,
            cursorCapsMode = cursorCapsMode,
            textBeforeCursorFallback = fallbackText
        )

        applyShiftState(effectiveState)
    }

    private fun applyShiftState(newState: ShiftState) {
        val current = _renderState.value
        val isKeypad = current.editorContext.layoutMode.isKeypad
        if (isKeypad) {
            if (current.shiftState != ShiftState.OFF) {
                _renderState.update { it.copy(shiftState = ShiftState.OFF) }
            }
            return
        }

        val isSymbols = current.layerType.isSymbols
        if (isSymbols) {
            if (current.shiftState != newState) {
                _renderState.update { it.copy(shiftState = newState) }
            }
            return
        }

        val newLayer = if (newState.isShifted) LayerType.ALPHA_UPPER else LayerType.ALPHA_LOWER
        if (current.shiftState == newState && current.layerType == newLayer) {
            return
        }

        if (current.layerType == newLayer) {
            // Layer did not change (e.g. SHIFTED <-> CAPS_LOCKED <-> AUTO_CAP_CHARACTERS)
            _renderState.update { it.copy(shiftState = newState) }
            return
        }

        val options = resolveOptionsForContext(current.editorContext)
        val layout = try {
            LayoutRuntime.getLayout(activePresetId, newLayer, options = options)
        } catch (_: Exception) {
            EmergencyLayout.getLayoutFor(newLayer, options)
        }

        currentLayoutSessionId++
        gestureEngine.onLayoutChanged(currentLayoutSessionId)

        _renderState.update {
            it.copy(
                shiftState = newState,
                layerType = newLayer,
                layout = layout,
                layoutSessionId = currentLayoutSessionId,
                activeGestureVisualState = GestureVisualState.Idle
            )
        }
    }

    internal fun setShiftState(newState: ShiftState) {
        manualShiftState = when (newState) {
            ShiftState.CAPS_LOCKED -> ManualShiftState.CAPS_LOCKED
            ShiftState.SHIFTED -> ManualShiftState.MANUAL_SHIFTED
            ShiftState.OFF -> ManualShiftState.AUTO
            ShiftState.AUTO_CAP_CHARACTERS -> ManualShiftState.AUTO
        }
        applyShiftState(newState)
        onFullSurfaceInvalidate?.invoke(com.aeris.ime.ui.ContactVisualHotState.FullSurfaceInvalidationSource.SHIFT_STATE_TRANSITION)
    }

    private fun setLayer(newLayer: LayerType) {
        onFullSurfaceInvalidate?.invoke(com.aeris.ime.ui.ContactVisualHotState.FullSurfaceInvalidationSource.LAYOUT_SWITCH)
        val shift = if (newLayer.isSymbols) {
            ShiftState.OFF
        } else {
            when (manualShiftState) {
                ManualShiftState.CAPS_LOCKED -> ShiftState.CAPS_LOCKED
                ManualShiftState.MANUAL_SHIFTED -> ShiftState.SHIFTED
                ManualShiftState.FORCE_LOWERCASE -> ShiftState.OFF
                ManualShiftState.AUTO -> if (newLayer == LayerType.ALPHA_UPPER) ShiftState.SHIFTED else ShiftState.OFF
            }
        }
        val options = resolveOptionsForContext(_renderState.value.editorContext)
        val layout = try {
            LayoutRuntime.getLayout(activePresetId, newLayer, options = options)
        } catch (_: Exception) {
            EmergencyLayout.getLayoutFor(newLayer, options)
        }

        currentLayoutSessionId++
        gestureEngine.onLayoutChanged(currentLayoutSessionId)

        _renderState.update { current ->
            current.copy(
                layerType = newLayer,
                shiftState = shift,
                layout = layout,
                layoutSessionId = currentLayoutSessionId,
                activeGestureVisualState = GestureVisualState.Idle
            )
        }
    }

    private fun parseEditorInfo(info: EditorInfo?): EditorContext {
        if (info == null) return EditorContext()

        val inputClass = when (info.inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_NUMBER -> InputClass.NUMBER
            InputType.TYPE_CLASS_PHONE -> InputClass.PHONE
            InputType.TYPE_CLASS_DATETIME -> InputClass.DATETIME
            InputType.TYPE_CLASS_TEXT -> InputClass.TEXT
            else -> InputClass.OTHER
        }

        val variationInt = info.inputType and InputType.TYPE_MASK_VARIATION
        val variation = when (variationInt) {
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> InputVariation.EMAIL
            InputType.TYPE_TEXT_VARIATION_URI -> InputVariation.URI
            InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_NUMBER_VARIATION_PASSWORD -> InputVariation.PASSWORD
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD -> InputVariation.VISIBLE_PASSWORD
            InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS -> InputVariation.POSTAL_ADDRESS
            InputType.TYPE_TEXT_VARIATION_FILTER -> InputVariation.FILTER
            else -> InputVariation.NORMAL
        }

        val actionInt = info.imeOptions and (EditorInfo.IME_MASK_ACTION or EditorInfo.IME_FLAG_NO_ENTER_ACTION)
        val imeAction = when (actionInt) {
            EditorInfo.IME_ACTION_GO -> ImeAction.GO
            EditorInfo.IME_ACTION_SEARCH -> ImeAction.SEARCH
            EditorInfo.IME_ACTION_SEND -> ImeAction.SEND
            EditorInfo.IME_ACTION_NEXT -> ImeAction.NEXT
            EditorInfo.IME_ACTION_DONE -> ImeAction.DONE
            EditorInfo.IME_ACTION_PREVIOUS -> ImeAction.PREVIOUS
            else -> ImeAction.NONE
        }

        val isSensitive = variation == InputVariation.PASSWORD ||
                variation == InputVariation.VISIBLE_PASSWORD ||
                (info.inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0

        return EditorContext(
            inputClass = inputClass,
            variation = variation,
            imeAction = imeAction,
            isMultiline = (info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0,
            isSensitive = isSensitive,
            packageName = info.packageName ?: ""
        )
    }

    fun cycleNextLanguage() {
        val currentContext = _renderState.value.editorContext
        val isKeypad = currentContext.layoutMode == EditorLayoutMode.PHONE ||
                currentContext.layoutMode == EditorLayoutMode.NUMBER ||
                currentContext.inputClass == InputClass.PHONE ||
                currentContext.inputClass == InputClass.NUMBER

        // Invariant: Language switching MUST NEVER override PHONE or NUMBER modes
        if (isKeypad) {
            return
        }

        val config = RuntimeKeyboardConfigStore.config.value
        val enabledList = config.enabledLanguageTags
        if (enabledList.isEmpty()) return

        val currentIndex = enabledList.indexOf(activeLanguageTag)
        val nextIndex = if (currentIndex >= 0) (currentIndex + 1) % enabledList.size else 0
        val nextTag = enabledList[nextIndex]

        switchToLanguage(nextTag)
    }

    fun switchToLanguage(targetTag: String) {
        AlphaObservationRecorder.onLanguageSwitched()
        ContinuousTelemetryManager.onLanguageSwitched()
        val currentContext = _renderState.value.editorContext
        val isKeypad = currentContext.layoutMode == EditorLayoutMode.PHONE ||
                currentContext.layoutMode == EditorLayoutMode.NUMBER ||
                currentContext.inputClass == InputClass.PHONE ||
                currentContext.inputClass == InputClass.NUMBER

        // Invariant: Language switching MUST NEVER override PHONE or NUMBER modes
        if (isKeypad) {
            return
        }

        // 1. Cancel/invalidate old-language inference immediately
        activeNeuralInferenceJob?.cancel()
        activeNeuralInferenceJob = null

        // 2. Increment existing generation/session token
        cancelBackspaceRepeat(clearHoldState = true)
        hasRepeatedDuringCurrentHold = false
        hasTransferredToSwipeDelete = false
        transliterationSessionGeneration++
        transliterationRevision = 0L
        transliterationRequestSequence = 0L
        transliterationLastAcceptedSequence = 0L
        currentLayoutSessionId = System.currentTimeMillis()

        // 3. Finish active composing state EXACTLY ONCE
        if (transliterationEngine.isComposing) {
            val boundary = transliterationEngine.finalizeAndReset(separator = "")
            if (boundary.textToCommit.isNotEmpty()) {
                inputConnectionAdapter.setComposingText(boundary.textToCommit)
            }
        } else if ((activePresetId == LayoutPresetId.HINDI_PHONETIC_ITRANS ||
                    activePresetId == LayoutPresetId.HINDI_PHONETIC) &&
                   hindiItransResolver.isComposing) {
            val boundary = hindiItransResolver.onBoundaryAction(ResolverBoundaryAction.LANGUAGE_SWITCH)
            if (boundary.textToCommit.isNotEmpty()) {
                inputConnectionAdapter.setComposingText(boundary.textToCommit)
            }
        }
        inputConnectionAdapter.finishComposingText()
        compositionSession.resetComposingState()

        // 4. Reset candidate state and resolvers
        transliterationEngine.resetEmptyState()
        currentTransliterationTouches.clear()
        krutiDevResolver.reset()
        remingtonResolver.reset()
        hindiItransResolver.reset()
        predictionCoordinator.reset()
        _renderState.update { it.copy(suggestionState = SuggestionState.Idle) }

        // 5. Change canonical language atomically
        activeLanguageTag = targetTag
        RuntimeKeyboardConfigStore.setCurrentLanguage(targetTag)

        // 6. Resolve new layout preset & engine mode
        val supported = com.aeris.core.model.language.LanguageDefinitions.getByTag(targetTag)
        when (targetTag) {
            "en-US" -> {
                activePresetId = LayoutPresetId.AERIS_DEFAULT
            }
            "hi-IN" -> {
                activePresetId = RuntimeKeyboardConfigStore.config.value.activeHindiPresetId
            }
            "mr-IN", "gu-IN", "pa-IN" -> {
                activePresetId = LayoutPresetId.AERIS_DEFAULT
            }
            else -> {
                activePresetId = LayoutPresetId.AERIS_DEFAULT
            }
        }
        if (supported?.transliterationLanguage != null) {
            transliterationEngine.setMode(TransliterationMode.LOCKED_LANGUAGE, supported.transliterationLanguage)
        }


        // 7. Resolve new language prediction policy and start fresh composition session
        val newPolicy = resolvePredictionPolicy(currentContext)
        compositionSession.startNewSession(newPolicy)

        // 8. Rebuild layout runtime with new preset and resolved shift state
        val reqModes = CapitalizationPolicyResolver.getAndroidRequestedModes(currentContext.capitalizationFlags)
        val cursorCapsMode = if (reqModes != 0) {
            inputConnectionAdapter.getCursorCapsMode(reqModes)
        } else 0
        val fallbackText = if (cursorCapsMode == 0 && currentContext.capitalizationFlags.hasAny) {
            inputConnectionAdapter.getTextBeforeCursor(40)
        } else null
        val targetShiftState = CapitalizationPolicyResolver.resolveEffectiveShiftState(
            editorContext = currentContext,
            manualShiftState = manualShiftState,
            activeLanguageTag = activeLanguageTag,
            cursorCapsMode = cursorCapsMode,
            textBeforeCursorFallback = fallbackText
        )
        val newLayer = if (targetShiftState.isShifted) LayerType.ALPHA_UPPER else LayerType.ALPHA_LOWER
        val options = resolveOptionsForContext(currentContext)
        val layout = try {
            LayoutRuntime.getLayout(activePresetId, newLayer, options = options)
        } catch (_: Exception) {
            EmergencyLayout.getLayoutFor(newLayer, options)
        }

        currentLayoutSessionId++
        gestureEngine.onLayoutChanged(currentLayoutSessionId)

        _renderState.update { current ->
            current.copy(
                presetId = activePresetId,
                geometry = LayoutPresetRepository.getGeometry(activePresetId),
                layout = layout,
                layoutOptions = options,
                layerType = newLayer,
                shiftState = targetShiftState,
                layoutSessionId = currentLayoutSessionId,
                activeGestureVisualState = GestureVisualState.Idle
            )
        }

        // 9. Haptic feedback
        val config = RuntimeKeyboardConfigStore.config.value
        AerisHaptics.performHaptic(hostView, HapticFeedbackType.TAP, config.hapticIntensity, config.vibrateOnKeypress)
    }

    internal fun toggleLanguageProfile() {
        cycleNextLanguage()
    }

    internal fun resolvePredictionPolicy(editorContext: EditorContext): com.aeris.core.model.prediction.PredictionPolicy {
        val isSensitive = editorContext.isSensitive ||
                editorContext.variation == InputVariation.PASSWORD ||
                editorContext.variation == InputVariation.VISIBLE_PASSWORD ||
                editorContext.inputClass == InputClass.NUMBER ||
                editorContext.inputClass == InputClass.PHONE ||
                editorContext.layoutMode == EditorLayoutMode.PHONE ||
                editorContext.layoutMode == EditorLayoutMode.NUMBER

        val isEmailOrUri = editorContext.variation == InputVariation.EMAIL ||
                editorContext.variation == InputVariation.URI

        val isIndic = com.aeris.core.model.language.LanguageDefinitions.isIndic(activeLanguageTag)

        return com.aeris.core.model.prediction.PredictionPolicy(
            predictionsAllowed = !isSensitive && !isEmailOrUri,
            correctionsAllowed = !isSensitive && !isEmailOrUri && !isIndic, // Autocorrect OFF for Indic
            learningAllowed = !isSensitive && !isEmailOrUri && !isIndic, // Learning OFF for Indic
            languageTag = activeLanguageTag
        )
    }

    fun setGeometry(geometry: com.aeris.core.model.layout.KeyGeometry) {
        _renderState.update { it.copy(geometry = geometry) }
    }
}

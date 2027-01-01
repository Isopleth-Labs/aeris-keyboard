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
import com.aeris.engine.gesture.GestureState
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * F2.15 Pointer-Isolated Session Track.
 * Bounded per-pointer state slots guaranteeing that concurrent two-thumb touches
 * maintain independent coordinates, timestamps, and spatial observations.
 */
class PointerSessionTrack {
    var sequence = 0L
    var studyPrompt: HumanTargetTapBenchmarkManager.Prompt? = null
    var observation: TouchObservation? = null
    var downNs = 0L
    var resolvedNs = 0L
    var visualNs = 0L
    var hapticNs = 0L
    var delivery = ""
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
    var downPressure: Float = 0f
    var downTouchMajorPx: Float = 0f
    var downTouchMinorPx: Float = 0f

    fun reset() {
        studyPrompt = null
        observation = null
        hapticNs = 0L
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
        downPressure = 0f
        downTouchMajorPx = 0f
        downTouchMinorPx = 0f
    }
}

class InputSessionController(
    private val context: Context? = null,
    private val coroutineScope: CoroutineScope = CoroutineScope(Dispatchers.Default + Job()),
    private val mainDispatcher: CoroutineDispatcher = try { Dispatchers.Main } catch (_: Throwable) { Dispatchers.Default },
    keySoundPlayer: KeySoundPlayer? = null,
    studyManager: HumanTargetTapBenchmarkManager? = null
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

    internal var bottomInsetDp = 0f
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
    private var contactSequence = 0L
    private val waitingTaps = java.util.PriorityQueue<ReleasedTap>(compareBy { it.sequence })

    private data class ReleasedTap(
        val sequence: Long,
        val action: GestureAction,
        val acceptedKey: CompiledKey?,
        val acceptedLayer: LayerType,
        val observation: TouchObservation?,
        val timeline: TouchTimelineEvent,
        val previousUp: Long,
        val repeated: Boolean,
        val transferred: Boolean
    )

    private fun clearContacts() {
        waitingTaps.clear()
        activeKeyPointers.clear()
        latestTouchObservation = null
        lastTapUpNs = 0L
        for (i in pointerTracks.indices) {
            pointerTracks[i].reset()
            gestureEngine.onCancel(i)
        }
        com.aeris.ime.ui.ContactVisualHotState.reset()
    }

    private var lastSpaceTimestamp: Long = 0L
    private var expectedCursorPosition: Int = -1
    private var internalEditBatchDepth: Int = 0

    // Only cursor offsets, bounded to recent unacknowledged edits in this session.
    private val pendingCursors = IntArray(16)
    private var cursorCount = 0

    private fun rememberCursorChange(from: Int, to: Int) {
        if (from < 0 || to < 0 || from == to) return
        if (cursorCount == 0 || pendingCursors[cursorCount - 1] != from) {
            pendingCursors[0] = from
            cursorCount = 1
        }
        if (cursorCount == pendingCursors.size) {
            pendingCursors.copyInto(pendingCursors, 0, 1, cursorCount)
            cursorCount--
        }
        pendingCursors[cursorCount++] = to
    }

    private fun consumeEarlierEcho(from: Int, to: Int): Boolean {
        // Match the transition, not just an old destination. A user can move back to it.
        if (cursorCount < 2 || pendingCursors[0] != from || from == to) return false
        for (index in 1 until cursorCount) {
            if (pendingCursors[index] != to) continue
            pendingCursors.copyInto(pendingCursors, 0, index, cursorCount)
            cursorCount -= index
            return true
        }
        return false
    }
    private val editLock = Any()

    // F2.12B Hardware Delivery Authority & Timing State (Monotonic Nanoseconds)
    private var dispatchTimeline: TouchTimelineEvent? = null
    private var commitKeyNs: Long = 0L
    private var inputConnectionMutationNs: Long = 0L
    private var lastTapUpNs: Long = 0L


    internal fun recordTextMutationComplete() {
        val tNow = System.nanoTime()
        val event = dispatchTimeline ?: return
        if (commitKeyNs == 0L) commitKeyNs = tNow
        inputConnectionMutationNs = tNow
        val eventUpToTextNs = (tNow - event.motionEventUpTimeNs).coerceAtLeast(0L)
        val softwareUpToTextNs = (tNow - event.upCallbackEntryNs).coerceAtLeast(0L)
        ContinuousTelemetryManager.recordUpDelivery(softwareUpToTextNs)

        val eventDownToIcNs = (tNow - event.motionEventDownTimeNs).coerceAtLeast(0L)
        val eventDownToMutationNs = (tNow - event.motionEventDownTimeNs).coerceAtLeast(0L)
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

    val benchmarkManager: HumanTargetTapBenchmarkManager? = studyManager ?: context?.let { ctx ->
        HumanTargetTapBenchmarkManager(ctx.filesDir, android.os.Build.MODEL, touchTargetEngine)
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

    // Keep the last accepted dispatch separately from the resolver, which can advance first.
    private var dispatchedHindiPreview = ""
    private var editorFinishedPreview = false
    private data class EditorOwner(val packageName: String, val fieldId: Int, val inputType: Int, val options: Int)
    private var currentEditorOwner: EditorOwner? = null
    // Cleared with the composition generation on editor change, cancellation or completion.
    private sealed interface DeferredEdit {
        data object Backspace : DeferredEdit
        class Tap(val key: CompiledKey, val layer: LayerType) : DeferredEdit
    }

    private class PendingHindi(val write: InputConnectionAdapter.HindiBoundary) {
        // Only accepted edits in this composition. Never defer an editor action.
        val edits = ArrayDeque<DeferredEdit>()
        var ambiguous = false
    }
    private var pendingHindiBoundary: PendingHindi? = null
    private var detachedSuggestions = false
    // A settled boundary and an abandoned boundary both clear pendingHindiBoundary.
    private var detachedCaretRevision = 0L
    internal var needsEditRecovery = false
        private set

    // No editor content in the signal. Do not replay a queue after losing ownership.
    private fun signalEditRecovery() {
        if (needsEditRecovery) return
        needsEditRecovery = true
        val ctx = context ?: return
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            android.widget.Toast.makeText(ctx, com.aeris.ime.R.string.edit_recovery, android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun abandonAtDetachedCaret() {
        detachedCaretRevision++
        if (pendingHindiBoundary?.edits?.isNotEmpty() == true) signalEditRecovery()
        abandonTransliteration()
        detachedSuggestions = true
        predictionCoordinator.reset()
        _renderState.update { it.copy(suggestionState = SuggestionState.Idle) }
    }
    private var hindiDeletionRevision = -1L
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
            transliterationMode = config.transliterationMode,
            lockedTargetLanguage = targetLang
        )
        return TransliterationSessionPolicy.resolve(input)
    }

    // The dedicated locked preset is an explicit script choice. Only automatic or
    // other sessions should reinterpret the preview via the bilingual commit policy.
    private fun isExplicitHindi() =
        activeLanguageTag == "hi-IN" && activePresetId == LayoutPresetId.HINDI_TRANSLITERATION &&
            transliterationEngine.activeLanguage == TransliterationLanguage.HINDI &&
            transliterationEngine.activeMode == TransliterationMode.LOCKED_LANGUAGE &&
            RuntimeKeyboardConfigStore.config.value.transliterationMode == TransliterationMode.LOCKED_LANGUAGE

    private fun reattachFinishedPreview(): Boolean {
        if (!editorFinishedPreview) return true
        if (!inputConnectionAdapter.reattachPreview(
                dispatchedHindiPreview, expectedCursorPosition, _renderState.value.editorContext.isSensitive
            )) return false
        editorFinishedPreview = false
        return true
    }

    private fun showTransliterationPreview(text: String) {
        if (isExplicitHindi()) {
            if (pendingHindiBoundary != null) return
            if (inputConnectionAdapter.dispatchPreview(text)) {
                if (expectedCursorPosition >= 0) expectedCursorPosition += text.length - dispatchedHindiPreview.length
                editorFinishedPreview = false
                dispatchedHindiPreview = text
            }
        } else {
            inputConnectionAdapter.setComposingText(text)
        }
    }

    private fun reconcileHindiBoundary(): Boolean {
        val pending = pendingHindiBoundary ?: return true
        if (!finalizeTransliterationAndReset()) return false
        // The original boundary has been recorded exactly once. Process blocked
        // edits in accepted order before the new action, without re-firing haptics.
        val replayOwner = detachedCaretRevision
        while (pending.edits.isNotEmpty()) {
            when (val edit = pending.edits.removeFirst()) {
                DeferredEdit.Backspace -> executeCanonicalBackspace()
                is DeferredEdit.Tap -> handleKeyAction(edit.key, edit.layer)
            }
            // A replayed boundary can detach rather than create a new pending
            // write. The remaining accepted edits still belong to the old caret.
            if (detachedCaretRevision != replayOwner) {
                pending.edits.clear()
                signalEditRecovery()
                return false
            }
            pendingHindiBoundary?.let {
                it.edits.addAll(pending.edits)
                return false
            }
        }
        return true
    }

    internal fun finalizeTransliterationAndReset(separator: String = ""): Boolean {
        synchronized(editLock) {
            val pending = pendingHindiBoundary?.write
            val boundarySeparator = pending?.separator ?: separator
            if (transliterationEngine.isComposing) {
                val displayedLength = transliterationEngine.resolvedScriptText.length
                val rawLatin = transliterationEngine.rawLatinInput
                val keepPreview = pending != null || (isExplicitHindi() && displayedLength > 0)
                val textToCommit = if (keepPreview) {
                    pending?.word ?: transliterationEngine.resolvedScriptText
                } else {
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
                    when (decision.action) {
                        CommitAction.AUTOCOMMIT_TOP1 -> decision.selectedText
                        CommitAction.ABSTAIN_PRESERVE_RAW -> rawLatin
                    }
                }
                if (keepPreview) {
                    // NO_SUGGESTIONS can still be an explicit Hindi text field.
                    // Never query a password or keypad even for a stale composition.
                    val editor = _renderState.value.editorContext
                    if (editor.layoutMode == EditorLayoutMode.PASSWORD || editor.layoutMode.isKeypad) return false
                    val generation = transliterationSessionGeneration
                    val revision = transliterationRevision
                    val boundary = pending ?: InputConnectionAdapter.HindiBoundary(
                        textToCommit, boundarySeparator, expectedCursorPosition - dispatchedHindiPreview.length
                    )
                    val result = inputConnectionAdapter.finishHindiPreview(
                        boundary, editor.isSensitive, dispatchedHindiPreview.takeIf { editorFinishedPreview }
                    ) { editorFinishedPreview = false }
                    if (generation != transliterationSessionGeneration || revision != transliterationRevision) return false
                    if (result == InputConnectionAdapter.BoundaryResult.AMBIGUOUS) {
                        // The edit that caused this retry may itself need queueing.
                        pendingHindiBoundary?.ambiguous = true
                        signalEditRecovery()
                        return false
                    }
                    if (result == InputConnectionAdapter.BoundaryResult.DETACHED) {
                        signalEditRecovery()
                        abandonAtDetachedCaret()
                        compositionSession.resetComposingState()
                        return false
                    }
                    if (result != InputConnectionAdapter.BoundaryResult.CONFIRMED) {
                        if (pending == null) pendingHindiBoundary = PendingHindi(boundary)
                        return false
                    }
                    needsEditRecovery = false
                    if (editor.isSensitive) {
                        // No token history, suggestion request, telemetry or debug trace.
                        if (expectedCursorPosition >= 0) {
                            expectedCursorPosition += textToCommit.length + boundarySeparator.length - dispatchedHindiPreview.length
                        }
                        abandonTransliteration()
                        compositionSession.resetComposingState()
                        predictionCoordinator.reset()
                        return true
                    }
                }
                AlphaObservationRecorder.onBoundaryCommit(
                    separator = boundarySeparator,
                    tokenCommitted = textToCommit.isNotEmpty()
                )
                ContinuousTelemetryManager.onBoundaryCommit(
                    separator = boundarySeparator,
                    tokenCommitted = textToCommit.isNotEmpty()
                )
                transliterationEngine.recordCommittedToken(textToCommit)
                transliterationEngine.resetEmptyState()
                currentTransliterationTouches.clear()

                if (textToCommit.isNotEmpty()) {
                    if (!keepPreview) {
                        inputConnectionAdapter.setComposingText(textToCommit)
                        inputConnectionAdapter.finishComposingText()
                        if (boundarySeparator.isNotEmpty()) inputConnectionAdapter.commitText(boundarySeparator)
                    }
                    // A transliterated word is already committed in its target script.
                    // Registering it as an English typo makes Backspace restore Latin.
                    val hindi = transliterationEngine.activeLanguage == TransliterationLanguage.HINDI
                    compositionSession.replaceActiveComposition(
                        if (hindi) textToCommit else rawLatin, CompositionSource.TRANSLITERATION
                    )
                    val correction = textToCommit.takeIf { !hindi && it != rawLatin }
                    val plan = compositionSession.onWordSeparator(boundarySeparator, correction)
                    predictionCoordinator.submitRequest(plan.postRequest)
                    if (expectedCursorPosition >= 0) {
                        val previousSpan = if (keepPreview) dispatchedHindiPreview.length else displayedLength
                        expectedCursorPosition += textToCommit.length + boundarySeparator.length - previousSpan
                    }

                    if (TransliterationDebugTracer.isEnabled) {
                        val boundaryType = if (boundarySeparator == " ") TransliterationDebugTracer.BoundaryDecision.SPACE else TransliterationDebugTracer.BoundaryDecision.PUNCTUATION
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
            invalidateTransliterationRequests()
            return true
        }
    }

    // A rejected preview belongs only to its original editor and cursor.
    // Never replay it after an external selection change or into a new field.
    private fun abandonTransliteration() = synchronized(editLock) {
        activeNeuralInferenceJob?.cancel()
        activeNeuralInferenceJob = null
        transliterationEngine.resetEmptyState()
        currentTransliterationTouches.clear()
        invalidateTransliterationRequests()
    }

    private fun invalidateTransliterationRequests() {
        transliterationSessionGeneration++
        transliterationRevision = 0L
        transliterationRequestSequence = 0L
        transliterationLastAcceptedSequence = 0L
        dispatchedHindiPreview = ""
        editorFinishedPreview = false
        val wasPending = pendingHindiBoundary != null
        pendingHindiBoundary = null
        hindiDeletionRevision = -1L
        if (wasPending) boundarySettled.value = transliterationSessionGeneration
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
            invalidateTransliterationRequests()
        }
    }

    fun isTransliterationResultValid(result: TransliterationResult): Boolean {
        val policy = resolveTransliterationPolicy()
        return pendingHindiBoundary == null && policy.enabled &&
                result.sessionGeneration == transliterationSessionGeneration &&
                result.compositionRevision == transliterationRevision &&
                result.requestSequence >= transliterationLastAcceptedSequence &&
                result.targetLanguage == policy.effectiveTargetLanguage
    }

    private fun withRomanChoice(
        candidates: List<PredictionCandidate>, raw: String, explicit: Boolean
    ): List<PredictionCandidate> {
        val roman = raw.trim()
        if (roman.isEmpty() || candidates.firstOrNull()?.commitText == roman) return candidates
        if (!explicit && candidates.any { it.commitText == roman }) return candidates
        val choice = PredictionCandidate(
            displayText = roman, commitText = roman,
            kind = com.aeris.core.model.prediction.CandidateKind.COMPLETION,
            source = "RAW_LATIN", score = 100, languageTag = "en", script = "Latn"
        )
        // Keep the displayed Hindi choice in the centre and the literal spelling on the left.
        if (!explicit) return candidates + choice
        return listOf(choice) + candidates.filterNot { it.commitText == roman }
    }

    fun applyTransliterationResult(result: TransliterationResult): Boolean {
        if (!isTransliterationResultValid(result)) {
            // Drop with zero UI side effects!
            return false
        }
        if (!reattachFinishedPreview()) return false
        transliterationLastAcceptedSequence = result.requestSequence

        if (result.isComposing) {
            showTransliterationPreview(result.resolvedScriptText)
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
            ).copy(explicitCandidates = if (isExplicitHindi()) {
                withRomanChoice(candidates, result.rawLatinInput, explicit = true)
            } else candidates)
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
        return pendingHindiBoundary == null && policy.enabled && transliterationEngine.isComposing &&
                result.rawLatinInput == transliterationEngine.rawLatinInput &&
                result.sessionGeneration == transliterationSessionGeneration &&
                result.compositionRevision == transliterationRevision &&
                result.requestSequence >= transliterationLastAcceptedSequence &&
                result.targetLanguage == policy.effectiveTargetLanguage
    }

    private suspend fun deliverNeuralResult(result: NeuralCandidateResult) {
        val dispatcher = if (context != null) mainDispatcher else kotlin.coroutines.EmptyCoroutineContext
        kotlinx.coroutines.withContext(dispatcher) {
            applyNeuralCandidateResult(result)
        }
    }

    fun applyNeuralCandidateResult(result: NeuralCandidateResult): Boolean = runInternalEdit {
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
            val previous = transliterationEngine.resolvedScriptText
            val preview = if (result.targetLanguage == TransliterationLanguage.HINDI &&
                result.compositionRevision == hindiDeletionRevision &&
                previous.any { it in '\u0900'..'\u097F' } && topCandidate.text.none { it in '\u0900'..'\u097F' }
            ) previous else topCandidate.text
            if (preview != previous) {
                if (!reattachFinishedPreview()) return false
                showTransliterationPreview(preview)
                transliterationEngine.setComposingScriptText(preview)
                if (!isExplicitHindi() && expectedCursorPosition >= 0) expectedCursorPosition += preview.length - previous.length
            }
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
            }

            // A Roman rerank after deletion must leave the visible prefix selectable.
            val explicit = isExplicitHindi()
            val choices = if (explicit && preview != topCandidate.text) {
                val retained = candidates.first().copy(
                    displayText = preview, commitText = preview, source = "HINDI_PREVIEW"
                )
                listOf(retained) + candidates.filterNot { it.commitText == preview }
            } else candidates
            val req = compositionSession.replaceActiveComposition(
                preview, CompositionSource.TRANSLITERATION
            ).copy(explicitCandidates = withRomanChoice(choices, result.rawLatinInput, explicit))
            predictionCoordinator.submitRequest(req)
            return true
        }
        return false
    }

    private inline fun <T> runInternalEdit(block: () -> T): T {
        synchronized(editLock) {
            val before = expectedCursorPosition
            internalEditBatchDepth++
            try {
                return block()
            } finally {
                internalEditBatchDepth--
                if (internalEditBatchDepth == 0) rememberCursorChange(before, expectedCursorPosition)
            }
        }
    }

    fun attachHostView(view: View?) {
        this.hostView = view
    }

    private val configJob: Job
    private val boundarySettled = MutableStateFlow(0L)

    internal fun stopObservingSettings() {
        configJob.cancel()
    }

    init {
        // Serialize config-driven layout and composition changes with editor/touch events.
        // Prediction and inference keep their existing worker dispatchers.
        var lastSeenConfig = RuntimeKeyboardConfigStore.config.value
        gestureEngine.longPressTimeoutMs = lastSeenConfig.longPressDurationMs.toLong()
        val settingsContext = if (context != null) Dispatchers.Main.immediate else kotlin.coroutines.EmptyCoroutineContext
        configJob = coroutineScope.launch(settingsContext) {
            // Revisit settings that had to wait for a pending write, even
            // when the store never emits another configuration.
            RuntimeKeyboardConfigStore.config.combine(boundarySettled) { config, _ -> config }.collect { config ->
                if (config == lastSeenConfig) return@collect
                val currentOptions = _renderState.value.layoutOptions
                val newOptions = resolveOptionsForContext(_renderState.value.editorContext)
                val layoutOptionsChanged = currentOptions != newOptions
                val presetChanged = activePresetId != config.presetId
                val themeChanged = activeThemeMode != config.themeMode || activeDynamicPalette != config.dynamicPalette
                val targetChanged = transliterationEngine.activeLanguage != config.transliterationTargetLanguage ||
                        transliterationEngine.activeMode != config.transliterationMode

                if (targetChanged || presetChanged) {
                    if (!reconcileHindiBoundary() || !finalizeTransliterationAndReset()) return@collect
                    if (targetChanged) transliterationEngine.setMode(config.transliterationMode, config.transliterationTargetLanguage)
                }

                lastSeenConfig = config
                activePresetId = config.presetId
                activeThemeMode = config.themeMode
                activeDynamicPalette = config.dynamicPalette

                // Real-time gesture engine long-press duration update
                gestureEngine.longPressTimeoutMs = config.longPressDurationMs.toLong()

                // Security: Suppress key popups in sensitive password fields
                val effectivePopup = if (_renderState.value.editorContext.isSensitive) false else config.keyPopupOnPress

                _renderState.update { current ->
                    val isKeypad = current.editorContext.layoutMode.isKeypad
                    val effectivePreset = if (isKeypad) LayoutPresetId.AERIS_DEFAULT else activePresetId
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
                                LayoutRuntime.getLayout(effectivePreset, current.layerType, options = newOptions)
                            } catch (_: Exception) {
                                EmergencyLayout.getLayoutFor(current.layerType, newOptions)
                            }
                        } else current.layout,
                        presetId = effectivePreset,
                        geometry = LayoutPresetRepository.getGeometry(effectivePreset, newOptions.geometryProfile),
                        layoutOptions = newOptions,
                        theme = theme,
                        vibrateOnKeypress = config.vibrateOnKeypress,
                        hapticIntensity = config.hapticIntensity,
                        keyPopupOnPress = effectivePopup,
                        heightPreset = config.heightPreset,
                        showSuggestionStrip = config.showSuggestionStrip,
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
                _renderState.update {
                    if (suggestions === predictionCoordinator.suggestionState.value) it.copy(suggestionState = suggestions)
                    else it
                }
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
            geometry = LayoutPresetRepository.getGeometry(initialPreset, options.geometryProfile),
            layoutOptions = options,
            shiftState = ShiftState.OFF,
            layerType = LayerType.ALPHA_LOWER,
            editorContext = initialContext,
            theme = theme,
            vibrateOnKeypress = RuntimeKeyboardConfigStore.config.value.vibrateOnKeypress,
            hapticIntensity = RuntimeKeyboardConfigStore.config.value.hapticIntensity,
            keyPopupOnPress = RuntimeKeyboardConfigStore.config.value.keyPopupOnPress,
            heightPreset = RuntimeKeyboardConfigStore.config.value.heightPreset,
            showSuggestionStrip = RuntimeKeyboardConfigStore.config.value.showSuggestionStrip,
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

    fun startSession(icProvider: () -> InputConnection?, editorInfo: EditorInfo?, restarting: Boolean = false) {
        val owner = editorInfo?.packageName?.let {
            EditorOwner(it, editorInfo.fieldId, editorInfo.inputType, editorInfo.imeOptions)
        }
        val sameField = restarting && owner != null && owner == currentEditorOwner
        val pending = pendingHindiBoundary
        if (sameField && pending != null &&
            editorInfo.initialSelStart == editorInfo.initialSelEnd &&
            pending.write.canResume(icProvider(), editorInfo.initialSelEnd)) {
            // Do not reset the queued edits or the composition they belong to.
            // The same editor may still be unable to confirm the write.
            clearContacts()
            inputConnectionAdapter.setInputConnectionProvider(icProvider)
            runInternalEdit { reconcileHindiBoundary() }
            return
        }
        if (sameField && pending != null && pending.edits.isNotEmpty()) signalEditRecovery()
        if (sameField && transliterationEngine.isComposing) {
            inputConnectionAdapter.finishRetainedPreview(icProvider())
        }
        clearContacts()
        if (benchmarkManager?.isBenchmarkActive?.value == true) stopHumanBenchmark()
        abandonTransliteration()
        currentEditorOwner = owner
        needsEditRecovery = false
        detachedSuggestions = false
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
        cursorCount = 0
        cancelBackspaceRepeat(clearHoldState = true)
        hasRepeatedDuringCurrentHold = false
        hasTransferredToSwipeDelete = false

        val policy = resolvePredictionPolicy(context)
        compositionSession.startNewSession(policy)
        predictionCoordinator.reset()
        krutiDevResolver.reset()
        remingtonResolver.reset()
        hindiItransResolver.reset()
        transliterationEngine.clearTokenHistory()

        val effectivePopup = if (context.isSensitive || isKeypad) false else RuntimeKeyboardConfigStore.config.value.keyPopupOnPress

        _renderState.update { current ->
            current.copy(
                layout = layout,
                presetId = effectivePreset,
                geometry = LayoutPresetRepository.getGeometry(effectivePreset, options.geometryProfile),
                layoutOptions = options,
                shiftState = initialShiftState,
                layerType = initialLayer,
                editorContext = context,
                activeToolPanel = com.aeris.core.model.render.ActiveToolPanel.NONE,
                keyPopupOnPress = effectivePopup,
                pressedKeyId = null,
                activeGestureVisualState = GestureVisualState.Idle,
                suggestionState = SuggestionState.Idle,
                layoutSessionId = currentLayoutSessionId
            )
        }
    }

    fun finishSession() {
        clearContacts()
        if (benchmarkManager?.isBenchmarkActive?.value == true) stopHumanBenchmark()
        this.context?.let { ctx -> ContinuousTelemetryManager.onEditorSessionFinished(ctx) }
        currentEditorOwner = null
        inputConnectionAdapter.setInputConnectionProvider { null }
        krutiDevResolver.reset()
        remingtonResolver.reset()
        hindiItransResolver.reset()
        abandonTransliteration()
        cancelBackspaceRepeat(clearHoldState = true)
        hasRepeatedDuringCurrentHold = false
        hasTransferredToSwipeDelete = false
        activePressedKey = null
        lastSpaceTimestamp = 0L
        expectedCursorPosition = -1
        internalEditBatchDepth = 0
        cursorCount = 0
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

    fun commitEmoji(emoji: String) = insertToolText(emoji)

    fun commitClipboardText(text: String) = insertToolText(text)

    private fun insertToolText(text: String): Boolean = runInternalEdit {
        if (text.isEmpty() || !reconcileHindiBoundary()) return@runInternalEdit false
        lastSpaceTimestamp = 0L
        if (transliterationEngine.isComposing) {
            // The finalizer accounts for replacement of the displayed span.
            if (!finalizeTransliterationAndReset()) return@runInternalEdit false
        } else if (hindiItransResolver.isComposing) {
            val previous = hindiItransResolver.currentResolvedText.length
            val word = hindiItransResolver.onBoundaryAction(ResolverBoundaryAction.PUNCTUATION).textToCommit
            inputConnectionAdapter.setComposingText(word)
            inputConnectionAdapter.finishComposingText()
            if (expectedCursorPosition >= 0) expectedCursorPosition += word.length - previous
        } else {
            inputConnectionAdapter.finishComposingText()
        }
        // Tool contents must never become prediction or learning input.
        compositionSession.resetComposingState()
        predictionCoordinator.reset()
        _renderState.update { it.copy(suggestionState = SuggestionState.Idle) }
        inputConnectionAdapter.commitText(text)
        if (expectedCursorPosition >= 0) expectedCursorPosition += text.length
        recomputeShiftState()
        true
    }

    fun onTextToolAction(action: com.aeris.core.model.session.TextEditAction) {
        if (!reconcileHindiBoundary()) return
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

    private fun releaseCompositionAfterCursorMove() {
        // Never query or replace the pending token at an unrelated cursor.
        if (pendingHindiBoundary != null || (transliterationEngine.isComposing && isExplicitHindi())) {
            inputConnectionAdapter.finishRetainedPreview()
            abandonAtDetachedCaret()
        } else {
            finalizeTransliterationAndReset()
        }
    }

    fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int? = null, candidatesEnd: Int? = null
    ) {
        if (internalEditBatchDepth > 0) {
            // Intermediate edit event inside batch -> do not invalidate
            return
        }

        if (newSelStart == newSelEnd) {
            if (dispatchedHindiPreview.isNotEmpty() && newSelEnd == expectedCursorPosition &&
                candidatesStart != null && candidatesEnd != null) {
                editorFinishedPreview = candidatesStart == -1 && candidatesEnd == -1
            }
            val boundary = pendingHindiBoundary?.write
            if (boundary != null && expectedCursorPosition >= 0) {
                val after = boundary.end
                // A move back FROM the new position is external even when it
                // lands exactly at the previous preview offset.
                if (newSelStart == after) {
                    // An unrelated move can land at the predicted offset too.
                    // Allow confirmation there, never a blind replacement.
                    if (oldSelStart != after) boundary.confirmOnly = true
                    // An editor may recover before the next tap. Only a verified
                    // read can release accepted edits, never the callback itself.
                    if (boundary.confirmOnly && pendingHindiBoundary?.edits?.isNotEmpty() == true) {
                        runInternalEdit { reconcileHindiBoundary() }
                    }
                    return
                }
                if (oldSelStart == after && oldSelEnd == after) {
                    expectedCursorPosition = after
                    cursorCount = 0
                }
            }
            // A remote editor may decline a length-changing preview and echo
            // its unchanged cursor. Only an actual move invalidates that retry.
            if (oldSelStart == newSelStart && oldSelEnd == newSelEnd &&
                transliterationEngine.isComposing && isExplicitHindi()) return
            if (expectedCursorPosition >= 0 && newSelStart == expectedCursorPosition) {
                cursorCount = 0
                return
            }
            if (oldSelStart == oldSelEnd && consumeEarlierEcho(oldSelStart, newSelStart)) return
        }
        cursorCount = 0

        // A queued edit and its blocking contact belong to the previous selection.
        // Preserve expected editor echoes and duplicate notifications during fast typing.
        val moved = oldSelStart != newSelStart || oldSelEnd != newSelEnd
        val firstCursorSync = expectedCursorPosition < 0 && oldSelStart < 0 && newSelStart == newSelEnd
        if (moved && !firstCursorSync) {
            lastSpaceTimestamp = 0L
            if (waitingTaps.isNotEmpty()) onTouchCancel()
        }

        if (newSelStart != newSelEnd) {
            // Non-empty selection range active -> external selection -> finalize composing session
            expectedCursorPosition = newSelEnd
            compositionSession.onExternalCursorOrSelectionChange()
            if (activePresetId == LayoutPresetId.HINDI_PHONETIC_ITRANS ||
                activePresetId == LayoutPresetId.HINDI_PHONETIC) {
                hindiItransResolver.reset()
            }
            releaseCompositionAfterCursorMove()
            recomputeShiftState()
            return
        }

        if ((expectedCursorPosition >= 0 && newSelStart != expectedCursorPosition) ||
            (pendingHindiBoundary != null && moved && !firstCursorSync)) {
            // External cursor movement or touch jump -> finalize composing session
            expectedCursorPosition = newSelStart
            compositionSession.onExternalCursorOrSelectionChange()
            if (activePresetId == LayoutPresetId.HINDI_PHONETIC_ITRANS ||
                activePresetId == LayoutPresetId.HINDI_PHONETIC) {
                hindiItransResolver.reset()
            }
            releaseCompositionAfterCursorMove()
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
        val options = resolveOptionsForContext(_renderState.value.editorContext)
        val geometry = LayoutPresetRepository.getGeometry(activePresetId, options.geometryProfile)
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

    fun startHumanBenchmark() = startStudy(BenchmarkMode.STANDARD_300)
    fun startCenterCalibrationTest() = startStudy(BenchmarkMode.CENTER_CALIBRATION_240)
    fun startBlindBottomRowBenchmark() = startStudy(BenchmarkMode.BLIND_BOTTOM_ROW_200)
    fun startExteriorEdgeBenchmark() = startStudy(BenchmarkMode.EXTERIOR_EDGE_120)

    private fun startStudy(mode: BenchmarkMode): Boolean {
        val state = _renderState.value
        if (state.editorContext.isSensitive || state.editorContext.layoutMode.isKeypad || state.railHeightDp <= 0f) return false
        if (benchmarkManager?.startBenchmark(mode, state.layout, state.layoutOptions.geometryProfile) != true) return false
        updateBenchmarkRenderState()
        return true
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
                if (completedRepeatCount == 1) drainReleasedTaps()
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
        if (pointerId !in pointerTracks.indices) return
        val track = getPointerTrack(pointerId)
        if (track.isActive) onTouchCancel(pointerId)
        track.studyPrompt = benchmarkManager?.prompt
        if (track.studyPrompt != null && pointerTracks.any { it.isActive && it.studyPrompt != null }) {
            benchmarkManager?.markOverlap()
        }
        track.sequence = ++contactSequence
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
        track.downPressure = pressure
        track.downTouchMajorPx = touchMajorPx
        track.downTouchMinorPx = touchMinorPx

        val tDown = System.nanoTime()
        track.downNs = tDown

        val hwDown = if (motionEventDownTimeNs > 0L) motionEventDownTimeNs else tDown
        val cbDown = if (callbackEntryNs > 0L) callbackEntryNs else tDown
        track.downHardwareNs = hwDown
        track.downCallbackNs = cbDown
        track.delivery = deliveryMode
        val eventToCallbackNs = (cbDown - hwDown).coerceAtLeast(0L)
        val eventToControllerNs = (tDown - hwDown).coerceAtLeast(0L)

        val currentLayout = _renderState.value.layout
        val key = touchTargetEngine.hitTestKey(x, y, width, height, currentLayout)
        if (key == null) {
            // A study miss counts only on release. It never owns a key or enters the gesture queue.
            if (benchmarkManager?.isBenchmarkActive?.value == true) return
            track.reset()
            return
        }
        val tLogicalKey = System.nanoTime()
        track.resolvedNs = tLogicalKey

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
        activeKeyPointers[pointerId] = key
        activePressedKey = key

        // Keep the physical owner unchanged through release.
        // One request per normal DOWN. Lab selections never replace the user's intensity.
        val requestStart = System.nanoTime()
        val accepted = AerisHaptics.performHaptic(
            hostView, HapticFeedbackType.TAP, config.hapticIntensity, config.vibrateOnKeypress
        )
        val requestNs = if (accepted) requestStart else 0L
        track.hapticNs = requestNs

        // F2.13 Visual Core Mode: ONE_FRAME_ACK vs VISUAL_OFF
        if (config.coreVisualMode == com.aeris.core.model.config.CoreVisualMode.ONE_FRAME_ACK) {
            _renderState.update { it.copy(pressedKeyId = key.id, activeTouchX = x, activeTouchY = y) }
        } else {
            if (_renderState.value.pressedKeyId != null || _renderState.value.activeTouchX != 0f || _renderState.value.activeTouchY != 0f) {
                _renderState.update { it.copy(pressedKeyId = null, activeTouchX = 0f, activeTouchY = 0f) }
            }
        }
        val tVisual = System.nanoTime()
        track.visualNs = tVisual
        val eventToVisualNs = (tVisual - hwDown).coerceAtLeast(0L)

        val eventToHapticNs = if (accepted) (requestNs - hwDown).coerceAtLeast(0L) else -1L

        // Record hardware-authoritative delivery metrics
        ContinuousTelemetryManager.recordDownDelivery(
            eventToCallbackNs = eventToCallbackNs,
            eventToControllerNs = eventToControllerNs,
            eventToHapticNs = eventToHapticNs,
            eventToVisualNs = eventToVisualNs
        )

        // One synchronous evidence snapshot, after the visual and tactile requests.
        track.observation = captureMinimumTouchObservation(
            track = track,
            x = x, y = y, width = width, height = height, density = density,
            key = key, currentLayout = currentLayout,
            tLogicalKey = tLogicalKey, tDown = tDown,
            touchMajorPx = touchMajorPx, touchMinorPx = touchMinorPx,
            orientationRad = orientationRad, pressure = pressure,
            velocityX = velocityX, velocityY = velocityY
        )

        latestTouchObservation = track.observation
        if (key.type == KeyType.BACKSPACE) startBackspaceRepeat(pointerId)

        val xDp = x / density
        val yDp = y / density
        val now = nowMs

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
        if (action != GestureAction.None) handleGestureAction(action)

        val downCpuNs = System.nanoTime() - tDown
        ContinuousTelemetryManager.recordDownHandlerCpu(downCpuNs)

        // Keep optional hit diagnostics off the input thread and scoped to this editor.
        if (!config.internalAlphaDiagnostics) return
        val token = ContinuousTelemetryManager.sessionToken
        coroutineScope.launch(Dispatchers.Default) {
            val hitResult = touchTargetEngine.hitTest(x, y, width, height, currentLayout)
            if (hitResult != null && token === ContinuousTelemetryManager.sessionToken) {
                ContinuousTelemetryManager.onTouchDownHit(
                    hitResult = hitResult,
                    downToLogicalKeyNs = tLogicalKey - tDown,
                    downToVisualNs = tVisual - tDown,
                    downToHapticNs = if (accepted) requestNs - tDown else -1L,
                    context = context
                )
            }

        }
    }

    private fun captureMinimumTouchObservation(
        track: PointerSessionTrack,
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
    ): TouchObservation? {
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
        if (touchEvidence == null) return null
        // Compute spatial evidence once, before UP. The handoff cannot race a later retraction.
        val evidence = touchEvidence.copy(
            keyId = key.id, pointerId = track.pointerId, x = x, y = y, timestampNs = track.downHardwareNs
        )
        predictionCoordinator.onProvisionalTouchEvidence(evidence)
        return TouchObservation(
            evidence = evidence, downTimestampMs = track.downTimeMs, resolutionLatencyNs = tLogicalKey - tDown,
            downX = x / density, downY = y / density, surfaceWidthDp = width / density,
            surfaceHeightDp = height / density, hitConfidence = 1f, touchMajorPx = touchMajorPx,
            touchMinorPx = touchMinorPx, orientationRad = orientationRad, pressure = pressure,
            velocityX = velocityX, velocityY = velocityY
        )
    }

    fun onTouchMove(x: Float, y: Float, density: Float = 1.0f, pointerId: Int = 0) {
        if (pointerId !in pointerTracks.indices) return
        val track = getPointerTrack(pointerId)
        if (!track.isActive || track.downKey == null) {
            return
        }
        val xDp = x / density
        val yDp = y / density
        val now = System.currentTimeMillis()

        // Motion belongs to the gesture recognizer. Never replace the DOWN owner.
        val action = gestureEngine.onTouchMove(
            xDp = xDp,
            yDp = yDp,
            timestampMs = now,
            layoutSessionId = currentLayoutSessionId,
            pointerId = pointerId
        )
        if (action != GestureAction.None) handleGestureAction(action)
        if (action is GestureAction.StartCursorGlide || action is GestureAction.StartDeleteSwipe) {
            drainReleasedTaps()
        }
        TwoThumbRolloverTracer.recordMove(pointerId, System.nanoTime(), x, y, gestureEngine.getPointerState(pointerId))
    }

    fun onTimeTick(currentTimeMs: Long, pointerId: Int = 0) {
        if (pointerId !in pointerTracks.indices || !pointerTracks[pointerId].isActive) return
        val action = gestureEngine.onTimeTick(currentTimeMs, currentLayoutSessionId, pointerId)
        if (action != GestureAction.None) {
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
        if (pointerId !in pointerTracks.indices) return
        val track = getPointerTrack(pointerId)
        if (track.isActive && track.downKey == null && benchmarkManager?.isBenchmarkActive?.value == true) {
            benchmarkManager.recordTap(
                track.downX, track.downY, track.downTimeMs, x, y, System.currentTimeMillis(),
                track.downDensity, track.downWidth, track.downHeight, _renderState.value.layout, null,
                screenX = track.downScreenX, screenY = track.downScreenY, pressure = track.downPressure,
                touchMajorPx = track.downTouchMajorPx, touchMinorPx = track.downTouchMinorPx,
                downPrompt = track.studyPrompt
            )
            updateBenchmarkRenderState()
        }
        if (!track.isActive || track.downKey == null) {
            track.reset()
            return
        }
        val tUp = System.nanoTime()

        val hwUp = if (motionEventUpTimeNs > 0L) motionEventUpTimeNs else tUp
        val cbUp = if (callbackEntryNs > 0L) callbackEntryNs else tUp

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
        if (dirtyRect != null) onContactInvalidate?.invoke(dirtyRect)
        val ownsDelete = pointerId == activeBackspacePointerId
        val repeated = ownsDelete && hasRepeatedDuringCurrentHold
        val transferredToSwipe = ownsDelete && hasTransferredToSwipeDelete
        if (ownsDelete) cancelBackspaceRepeat()
        val refDownX = track.downX
        val refDownY = track.downY
        val dxDp = (x - refDownX) / density
        val dyDp = (y - refDownY) / density
        val driftDp = kotlin.math.hypot(dxDp, dyDp)
        val obs = track.observation?.copy(driftDp = driftDp)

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

        val upImmediateCpuNs = tGestureAccepted - tUp
        ContinuousTelemetryManager.recordUpHandlerCpu(upImmediateCpuNs)

        predictionCoordinator.retractProvisionalEvidence(pointerId)

        // A contact started during capture must never type into the editor after STOP.
        val isBenchmark = track.studyPrompt != null || benchmarkManager?.isBenchmarkActive?.value == true
        if (isBenchmark) {
            val surfW = track.downWidth
            val surfH = track.downHeight
            val downKey = pointerKey
            val resolvedProductionKey = when (action) {
                is GestureAction.TapKey -> _renderState.value.layout.allKeys.firstOrNull { it.id == action.keyId }
                is GestureAction.DoubleTapKey -> _renderState.value.layout.allKeys.firstOrNull { it.id == action.keyId }
                else -> downKey
            } ?: downKey ?: touchTargetEngine.hitTestKey(refDownX, refDownY, surfW, surfH, _renderState.value.layout)

            benchmarkManager?.recordTap(
                downX = refDownX,
                downY = refDownY,
                downTimeMs = track.downTimeMs,
                upX = x,
                upY = y,
                upTimeMs = now,
                density = density,
                surfaceWidth = surfW,
                surfaceHeight = surfH,
                layout = _renderState.value.layout,
                currentProductionKey = resolvedProductionKey,
                latestObservation = obs,
                screenX = track.downScreenX,
                screenY = track.downScreenY,
                pressure = track.downPressure,
                touchMajorPx = track.downTouchMajorPx,
                touchMinorPx = track.downTouchMinorPx,
                downPrompt = track.studyPrompt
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

        val isTap = action is GestureAction.TapKey || action is GestureAction.DoubleTapKey
        val releasedId = when (action) {
            is GestureAction.TapKey -> action.keyId
            is GestureAction.DoubleTapKey -> action.keyId
            is GestureAction.CommitVariant -> action.keyId
            else -> null
        }
        TwoThumbRolloverTracer.recordUp(pointerId, hwUp, x, y, gestureEngine.getPointerState(pointerId), releasedId, driftDp)
        if (isTap) {
            val timeline = TouchTimelineEvent(
                actionDownNs = track.downNs, primaryKeyResolvedNs = track.resolvedNs,
                pressedStateSetNs = track.visualNs, hapticRequestNs = track.hapticNs,
                actionUpNs = tUp, gestureTapAcceptedNs = tGestureAccepted, handleKeyActionNs = 0L,
                commitKeyNs = 0L, inputConnectionMutationNs = 0L, pressedStateClearNs = tVisualClear,
                nextFrameCallbackNs = 0L, // Choreographer records actual callbacks separately.
                motionEventDownTimeNs = track.downHardwareNs, callbackEntryNs = track.downCallbackNs,
                motionEventUpTimeNs = hwUp, upCallbackEntryNs = cbUp, deliveryMode = track.delivery
            )
            // Switching layers invalidates active gestures. It must not overtake a pending edit.
            val ordered = when (pointerKey?.type) {
                KeyType.CHARACTER, KeyType.SPACE, KeyType.SYMBOL_SWITCH, KeyType.ALT_SYMBOL_SWITCH -> true
                KeyType.BACKSPACE -> !repeated && !transferredToSwipe && !_renderState.value.editorContext.layoutMode.isKeypad
                else -> false
            }
            val defer = ordered && (waitingTaps.isNotEmpty() || hasEarlierTap(track.sequence) ||
                switchWouldCancelContact(pointerKey?.type))
            val acceptedKey = if (defer && pointerKey?.id == releasedId) pointerKey else null
            val tap = ReleasedTap(
                track.sequence, action, acceptedKey, _renderState.value.layerType,
                obs, timeline, lastTapUpNs, repeated, transferredToSwipe
            )
            lastTapUpNs = tUp
            track.reset()
            if (defer) waitingTaps.add(tap) else dispatchTap(tap)
        } else {
            track.reset()
            latestTouchObservation = obs
            handleGestureAction(action, repeated, transferredToSwipe)
        }
        drainReleasedTaps()
        if (activeKeyPointers.isEmpty()) {
            hasRepeatedDuringCurrentHold = false
            hasTransferredToSwipeDelete = false
            activeBackspacePointerId = -1
        }
    }

    // Preserve DOWN order for quick edits in either release order. A space or
    // delete stops blocking as soon as it becomes a gesture or a repeating hold.
    private fun hasEarlierTap(sequence: Long) = pointerTracks.any { track ->
        if (!track.isActive || track.sequence >= sequence) return@any false
        when (track.downKey?.type) {
            KeyType.CHARACTER -> true
            KeyType.SPACE, KeyType.BACKSPACE ->
                !_renderState.value.editorContext.layoutMode.isKeypad &&
                    gestureEngine.getPointerState(track.pointerId) == GestureState.PRESSED &&
                    !(track.pointerId == activeBackspacePointerId && hasRepeatedDuringCurrentHold)
            else -> false
        }
    }

    // A layer swap resets the gesture session for every pointer. Keep the current
    // layout alive until the last overlapping edit is released or cancelled.
    private fun switchWouldCancelContact(type: KeyType?): Boolean =
        (type == KeyType.SYMBOL_SWITCH || type == KeyType.ALT_SYMBOL_SWITCH) &&
            activeKeyPointers.values.any {
                it.type == KeyType.CHARACTER || it.type == KeyType.SPACE || it.type == KeyType.BACKSPACE
            }

    private fun drainReleasedTaps() {
        while (true) {
            val next = waitingTaps.peek() ?: break
            if (hasEarlierTap(next.sequence) || switchWouldCancelContact(next.acceptedKey?.type)) break
            dispatchTap(waitingTaps.remove())
        }
    }

    private fun dispatchTap(tap: ReleasedTap) {
        latestTouchObservation = tap.observation
        dispatchTimeline = tap.timeline
        commitKeyNs = 0L
        inputConnectionMutationNs = 0L
        val handleNs = System.nanoTime()
        try {
            val accepted = tap.acceptedKey
            val current = _renderState.value
            // Retain DOWN ownership, but let an earlier letter consume one-shot Shift.
            // Only substitute the same physical ID on a case-only alphabet transition.
            val key = if (accepted?.type == KeyType.CHARACTER &&
                (current.layerType == LayerType.ALPHA_LOWER || current.layerType == LayerType.ALPHA_UPPER)) {
                current.layout.findKeyById(accepted.id)?.takeIf {
                    it.type == KeyType.CHARACTER && it.primaryLabel.equals(accepted.primaryLabel, ignoreCase = true)
                } ?: accepted
            } else accepted
            handleGestureAction(tap.action, tap.repeated, tap.transferred, key, tap.acceptedLayer)
        } finally {
            dispatchTimeline = null
        }
        val event = tap.timeline.copy(
            handleKeyActionNs = handleNs, commitKeyNs = commitKeyNs,
            inputConnectionMutationNs = inputConnectionMutationNs
        )
        ContinuousTelemetryManager.recordTouchTimeline(event, tap.previousUp)
        if (commitKeyNs >= event.actionUpNs && inputConnectionMutationNs >= commitKeyNs) {
            ContinuousTelemetryManager.recordUpBreakdown(
                toTapAcceptNs = event.gestureTapAcceptedNs - event.actionUpNs,
                toCommitNs = commitKeyNs - event.actionUpNs,
                toIcNs = inputConnectionMutationNs - event.actionUpNs
            )
        }
    }

    fun onTouchCancel(pointerId: Int = -1) {
        if (pointerId >= MAX_POINTER_TRACKS) return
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
            if (activeBackspacePointerId == pointerId) cancelBackspaceRepeat()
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
            drainReleasedTaps()
        } else {
            waitingTaps.clear()
            latestTouchObservation = null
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
        backspaceTransferredToSwipe: Boolean = false,
        acceptedKey: CompiledKey? = null,
        acceptedLayer: LayerType = _renderState.value.layerType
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
                val key = acceptedKey ?: _renderState.value.layout.allKeys.firstOrNull { it.id == action.keyId }
                if (key != null) {
                    if (key.type == KeyType.BACKSPACE) {
                        // Quick tap deletion occurs on release only if:
                        // hasRepeatedDuringCurrentHold == false AND hasTransferredToSwipeDelete == false
                        if (!backspaceRepeated && !backspaceTransferredToSwipe) {
                            executeCanonicalBackspace()
                        }
                    } else {
                        handleKeyAction(key, acceptedLayer)
                    }
                }
            }
            is GestureAction.DoubleTapKey -> {
                val key = acceptedKey ?: _renderState.value.layout.allKeys.firstOrNull { it.id == action.keyId }
                if (key != null) {
                    if (key.type == KeyType.SHIFT) {
                        AerisHaptics.performHaptic(hostView, HapticFeedbackType.CAPS_LOCK, config.hapticIntensity, config.vibrateOnKeypress)
                        setShiftState(ShiftState.CAPS_LOCKED)
                    } else if (key.type == KeyType.BACKSPACE) {
                        if (!backspaceRepeated && !backspaceTransferredToSwipe) executeCanonicalBackspace()
                    } else {
                        // Both contacts already received their own DOWN impulse.
                        handleKeyAction(key, acceptedLayer)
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
        if (detachedSuggestions && candidate !in predictionCoordinator.suggestionState.value.candidates) {
            return@runInternalEdit
        }
        if (!reconcileHindiBoundary()) return@runInternalEdit
        val policy = resolvePredictionPolicy(_renderState.value.editorContext)
        if (!policy.predictionsAllowed) return@runInternalEdit

        if (transliterationEngine.isComposing && !reattachFinishedPreview()) return@runInternalEdit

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
            // Android excludes the composing span from deleteSurroundingText.
            fallbackReplacementLength = if (transliterationEngine.isComposing) 0 else plan.charsToDeleteBeforeCursor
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
            activeNeuralInferenceJob?.cancel()
            activeNeuralInferenceJob = null
            currentTransliterationTouches.clear()
            transliterationEngine.recordCommittedToken(candidate.commitText)
            transliterationEngine.resetEmptyState()
            invalidateTransliterationRequests()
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
        if (!reconcileHindiBoundary()) {
            pendingHindiBoundary?.edits?.addLast(DeferredEdit.Backspace)
            return@runInternalEdit
        }
        lastSpaceTimestamp = 0L

        // Transliteration resolver-level undo: pop last Latin token, recompute Indic script
        val translitPolicy = resolveTransliterationPolicy()
        if (translitPolicy.enabled && transliterationEngine.isComposing) {
            if (!reattachFinishedPreview()) return@runInternalEdit
            activeNeuralInferenceJob?.cancel()
            activeNeuralInferenceJob = null
            val previousLength = transliterationEngine.resolvedScriptText.length
            transliterationRevision++
            transliterationRequestSequence++
            hindiDeletionRevision = transliterationRevision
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
                if (!isExplicitHindi() && expectedCursorPosition >= 0) {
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
                        deliverNeuralResult(neuralResult)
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
                    expectedCursorPosition -= if (isExplicitHindi()) dispatchedHindiPreview.length else previousLength
                }
                dispatchedHindiPreview = ""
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

    fun handleKeyAction(key: CompiledKey) = handleKeyAction(key, _renderState.value.layerType)

    private fun finishBeforeCharacter(key: CompiledKey, layer: LayerType): Boolean {
        if (finalizeTransliterationAndReset()) return true
        pendingHindiBoundary?.edits?.addLast(DeferredEdit.Tap(key, layer))
        return false
    }

    // A queued switch can change the visible layer after a tap was accepted.
    private fun handleKeyAction(key: CompiledKey, acceptedLayer: LayerType) = runInternalEdit {
        val t0 = System.nanoTime()
        val pending = pendingHindiBoundary
        if (pending == null && needsEditRecovery) {
            needsEditRecovery = false
            if (key.type == KeyType.ENTER) return@runInternalEdit
        }
        if (pending != null) {
            val retrySpace = key.type == KeyType.SPACE && pending.write.separator == " " && pending.edits.isEmpty()
            if (!reconcileHindiBoundary()) {
                if (key.type == KeyType.ENTER && pendingHindiBoundary === pending) {
                    if (pending.edits.isNotEmpty()) signalEditRecovery()
                    if (pending.ambiguous && pending.edits.isEmpty()) {
                        abandonAtDetachedCaret()
                        compositionSession.resetComposingState()
                    }
                }
                if (key.type == KeyType.CHARACTER || key.type == KeyType.BACKSPACE ||
                    (key.type == KeyType.SPACE && !retrySpace)) {
                    pendingHindiBoundary?.edits?.addLast(DeferredEdit.Tap(key, acceptedLayer))
                }
                return@runInternalEdit
            }
            if (retrySpace) return@runInternalEdit
        }
        val isBackspace = key.type == KeyType.BACKSPACE
        val isCharacter = key.type == KeyType.CHARACTER
        try {
            val config = RuntimeKeyboardConfigStore.config.value
            val editorContext = _renderState.value.editorContext
            val policy = resolvePredictionPolicy(editorContext)
            // Queue delivery can collapse two releases into one callback. Use monotonic UP time.
            val now = (dispatchTimeline?.motionEventUpTimeNs ?: System.nanoTime()) / 1_000_000L

        when (key.type) {
            KeyType.CHARACTER -> {
                // Only consecutive spaces qualify. A fast intervening word must never
                // have its last character overwritten by the double-space shortcut.
                lastSpaceTimestamp = 0L
                val rawText = key.commitText ?: key.primaryLabel

                // Transliteration session policy routing:
                // Evaluates active layout preset, English QWERTY transliteration toggle, and target language.
                // Pure policy precedence:
                // EDITOR_LAYOUT_MODE > EXPLICIT NATIVE LAYOUT > DEDICATED TRANSLITERATION PRESET > ENGLISH QWERTY CONFIG
                val translitPolicy = resolveTransliterationPolicy()
                val targetLang = translitPolicy.effectiveTargetLanguage
                if (translitPolicy.enabled && targetLang != null) {
                    if (targetLang != transliterationEngine.activeLanguage) {
                        if (!finishBeforeCharacter(key, acceptedLayer)) return@runInternalEdit
                        transliterationEngine.setMode(config.transliterationMode, targetLang)
                    }

                    val isSymbolLayer = acceptedLayer.isSymbols

                    // In symbol layers, type literal characters
                    if (isSymbolLayer) {
                        if (transliterationEngine.isComposing && !finishBeforeCharacter(key, acceptedLayer)) return@runInternalEdit
                        if (expectedCursorPosition >= 0) expectedCursorPosition += rawText.length
                        inputConnectionAdapter.commitText(rawText)
                        val req = compositionSession.onCharacterTyped(rawText, latestTouchObservation)
                        predictionCoordinator.submitRequest(req)
                        return@runInternalEdit
                    }

                    val char = rawText.firstOrNull() ?: return@runInternalEdit

                    // Punctuation boundaries in alpha layer (e.g. '.', ',', '!', '?')
                    if (!char.isLetter()) {
                        if (transliterationEngine.isComposing) {
                            if (!finishBeforeCharacter(key, acceptedLayer)) return@runInternalEdit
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
                    hindiDeletionRevision = -1L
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
                        // Preserve the exact touch-aware preview sent to the editor.
                        if (isExplicitHindi()) transliterationEngine.setComposingScriptText(result.resolvedScriptText)
                        else if (expectedCursorPosition >= 0) {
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
                            deliverNeuralResult(neuralResult)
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
                    val isSymbolLayer = acceptedLayer.isSymbols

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
                        sourceLayer = acceptedLayer,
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
                if (text == "'" && acceptedLayer.isSymbols && config.autoSwitchAfterApostrophes) {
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
                recomputeShiftState(justTypedLetter = text.any { it.isLetter() })
            }
            KeyType.SPACE -> {
                // Transliteration boundary flush on SPACE
                val translitPolicy = resolveTransliterationPolicy()
                if (translitPolicy.enabled && transliterationEngine.isComposing) {
                    if (!finalizeTransliterationAndReset(separator = " ")) return@runInternalEdit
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
                if (config.doubleSpacePeriod && isAllowedForPeriod && lastSpaceTimestamp != 0L && timeSinceLastSpace in 50..450) {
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
                    if (!finalizeTransliterationAndReset()) return@runInternalEdit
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

    internal fun recomputeShiftState(textBeforeCursorOverride: CharSequence? = null, justTypedLetter: Boolean = false) {
        val current = _renderState.value
        val editorContext = current.editorContext
        val isKeypad = editorContext.layoutMode.isKeypad
        if (isKeypad) {
            if (current.shiftState != ShiftState.OFF) {
                _renderState.update { it.copy(shiftState = ShiftState.OFF) }
            }
            return
        }

        // F2.17.3 Fast-path: When typing continuous letters in standard lowercase,
        // bypass blocking synchronous InputConnection IPC roundtrips (getCursorCapsMode & getTextBeforeCursor)
        if (justTypedLetter && manualShiftState == ManualShiftState.AUTO && !editorContext.capitalizationFlags.capCharacters) {
            if (current.shiftState == ShiftState.OFF && current.layerType == LayerType.ALPHA_LOWER) {
                return
            }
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

        // Case changes preserve physical IDs and positions. Keep the other thumb alive.
        if (activeKeyPointers.isEmpty()) {
            currentLayoutSessionId++
            gestureEngine.onLayoutChanged(currentLayoutSessionId)
        }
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

        if (!reconcileHindiBoundary()) return

        // 1. Cancel/invalidate old-language inference immediately
        activeNeuralInferenceJob?.cancel()
        activeNeuralInferenceJob = null

        // 2. Increment existing generation/session token
        cancelBackspaceRepeat(clearHoldState = true)
        hasRepeatedDuringCurrentHold = false
        hasTransferredToSwipeDelete = false
        invalidateTransliterationRequests()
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
                geometry = LayoutPresetRepository.getGeometry(activePresetId, options.geometryProfile),
                layout = layout,
                layoutOptions = options,
                layerType = newLayer,
                shiftState = targetShiftState,
                layoutSessionId = currentLayoutSessionId,
                activeGestureVisualState = GestureVisualState.Idle
            )
        }

        // A globe tap already received its DOWN tick. Keep feedback for non-keyboard switches.
        if (dispatchTimeline == null) {
            val config = RuntimeKeyboardConfigStore.config.value
            AerisHaptics.performHaptic(hostView, HapticFeedbackType.TAP, config.hapticIntensity, config.vibrateOnKeypress)
        }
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

    @androidx.annotation.VisibleForTesting
    internal fun updateLayoutForTesting(layout: com.aeris.core.model.layout.CompiledLayout) {
        _renderState.update { it.copy(layout = layout) }
    }

    fun setGeometry(geometry: com.aeris.core.model.layout.KeyGeometry) {
        _renderState.update { it.copy(geometry = geometry) }
    }
}

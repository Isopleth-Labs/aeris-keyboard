package com.aeris.ime.session

import android.content.Context
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.LayoutOptions
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.render.DynamicPalette
import com.aeris.core.model.render.GestureVisualState
import com.aeris.core.model.render.KeyboardColors
import com.aeris.core.model.render.KeyboardRenderState
import com.aeris.core.model.render.KeyboardTheme
import com.aeris.core.model.render.ThemeMode
import com.aeris.core.model.session.EditorContext
import com.aeris.core.model.session.ImeAction
import com.aeris.core.model.session.InputClass
import com.aeris.core.model.session.InputVariation
import com.aeris.core.model.session.LayerType
import com.aeris.core.model.session.ShiftState
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.SuggestionState
import com.aeris.engine.gesture.GestureAction
import com.aeris.engine.gesture.GestureEngine
import com.aeris.engine.input.CompositionSession
import com.aeris.engine.input.InputConnectionAdapter
import com.aeris.engine.layout.EmergencyLayout
import com.aeris.engine.layout.presets.LayoutPresetRepository
import com.aeris.engine.layout.runtime.LayoutRuntime
import com.aeris.engine.prediction.DefaultPredictionEngine
import com.aeris.engine.prediction.coordinator.PredictionCoordinator
import com.aeris.engine.touch.TouchTargetEngine
import com.aeris.ime.haptics.AerisHaptics
import com.aeris.ime.haptics.HapticFeedbackType
import com.aeris.ime.theme.AerisThemeTokens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class InputSessionController(
    private val context: Context? = null
) {

    private val touchTargetEngine = TouchTargetEngine()
    val gestureEngine = GestureEngine()
    private val inputConnectionAdapter = InputConnectionAdapter()
    private val coroutineScope = CoroutineScope(Dispatchers.Main + Job())

    private val compositionSession = CompositionSession()
    private val predictionEngine = DefaultPredictionEngine()
    private val predictionCoordinator = PredictionCoordinator(predictionEngine, coroutineScope)

    private var activePresetId = RuntimeKeyboardConfigStore.config.value.presetId
    private var activeThemeMode = RuntimeKeyboardConfigStore.config.value.themeMode
    private var activeDynamicPalette = RuntimeKeyboardConfigStore.config.value.dynamicPalette
    private var isSystemDark = false
    private var currentLayoutSessionId: Long = 1L
    private var hostView: View? = null

    private val _renderState = MutableStateFlow(createInitialState())
    val renderState: StateFlow<KeyboardRenderState> = _renderState.asStateFlow()

    private var activePressedKey: CompiledKey? = null
    private var lastSpaceTimestamp: Long = 0L

    fun attachHostView(view: View?) {
        this.hostView = view
    }

    init {
        // Observe live config updates
        coroutineScope.launch {
            RuntimeKeyboardConfigStore.config.collect { config ->
                val currentOptions = _renderState.value.layoutOptions
                val newOptions = resolveOptionsForContext(_renderState.value.editorContext)
                val layoutOptionsChanged = currentOptions != newOptions
                val presetChanged = activePresetId != config.presetId
                val themeChanged = activeThemeMode != config.themeMode || activeDynamicPalette != config.dynamicPalette

                activePresetId = config.presetId
                activeThemeMode = config.themeMode
                activeDynamicPalette = config.dynamicPalette

                // Real-time gesture engine long-press duration update
                gestureEngine.longPressTimeoutMs = config.longPressDurationMs.toLong()

                // Security: Suppress key popups in sensitive password fields
                val effectivePopup = if (_renderState.value.editorContext.isSensitive) false else config.keyPopupOnPress

                _renderState.update { current ->
                    current.copy(
                        layoutOptions = newOptions,
                        vibrateOnKeypress = config.vibrateOnKeypress,
                        hapticIntensity = config.hapticIntensity,
                        keyPopupOnPress = effectivePopup
                    )
                }

                if (themeChanged) {
                    updateThemeState()
                }
                if (presetChanged || layoutOptionsChanged) {
                    updateLayoutForCurrentState()
                }
            }
        }

        // Observe live prediction suggestions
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
            isUriContext = isUri
        )
    }

    private fun createInitialState(): KeyboardRenderState {
        val initialContext = EditorContext()
        val options = resolveOptionsForContext(initialContext)
        val colors = resolveColors()
        val theme = KeyboardTheme(
            mode = activeThemeMode,
            dynamicPalette = activeDynamicPalette,
            isDark = isSystemDark,
            colors = colors
        )
        val layout = try {
            LayoutRuntime.getLayout(activePresetId, LayerType.ALPHA_LOWER, options = options)
        } catch (_: Exception) {
            EmergencyLayout.getLayoutFor(LayerType.ALPHA_LOWER, options)
        }

        return KeyboardRenderState(
            layout = layout,
            presetId = activePresetId,
            geometry = LayoutPresetRepository.getGeometry(activePresetId),
            layoutOptions = options,
            shiftState = ShiftState.OFF,
            layerType = LayerType.ALPHA_LOWER,
            editorContext = initialContext,
            theme = theme,
            vibrateOnKeypress = RuntimeKeyboardConfigStore.config.value.vibrateOnKeypress,
            hapticIntensity = RuntimeKeyboardConfigStore.config.value.hapticIntensity,
            keyPopupOnPress = RuntimeKeyboardConfigStore.config.value.keyPopupOnPress,
            activeGestureVisualState = GestureVisualState.Idle,
            suggestionState = SuggestionState.Idle,
            layoutSessionId = currentLayoutSessionId
        )
    }

    fun startSession(icProvider: () -> InputConnection?, editorInfo: EditorInfo?) {
        inputConnectionAdapter.setInputConnectionProvider(icProvider)
        val context = parseEditorInfo(editorInfo)

        val isSensitive = context.isSensitive ||
                context.variation == InputVariation.PASSWORD ||
                context.variation == InputVariation.VISIBLE_PASSWORD
        compositionSession.startNewSession(isSensitive)
        predictionCoordinator.reset()

        val initialLayer = if (context.inputClass == InputClass.NUMBER || context.inputClass == InputClass.PHONE) {
            LayerType.SYMBOLS_1
        } else {
            LayerType.ALPHA_LOWER
        }

        val options = resolveOptionsForContext(context)
        val effectivePopup = if (context.isSensitive) false else RuntimeKeyboardConfigStore.config.value.keyPopupOnPress

        currentLayoutSessionId++
        gestureEngine.onLayoutChanged(currentLayoutSessionId)

        _renderState.update { current ->
            val layout = try {
                LayoutRuntime.getLayout(activePresetId, initialLayer, options = options)
            } catch (_: Exception) {
                EmergencyLayout.getLayoutFor(initialLayer, options)
            }
            current.copy(
                layout = layout,
                presetId = activePresetId,
                geometry = LayoutPresetRepository.getGeometry(activePresetId),
                layoutOptions = options,
                pressedKeyId = null,
                shiftState = ShiftState.OFF,
                layerType = initialLayer,
                editorContext = context,
                keyPopupOnPress = effectivePopup,
                layoutSessionId = currentLayoutSessionId,
                activeGestureVisualState = GestureVisualState.Idle,
                suggestionState = SuggestionState.Idle
            )
        }
    }

    fun finishSession() {
        inputConnectionAdapter.setInputConnection(null)
        activePressedKey = null
        lastSpaceTimestamp = 0L
        compositionSession.resetComposingState()
        predictionCoordinator.reset()
        gestureEngine.onCancel()
        _renderState.update { current ->
            current.copy(
                pressedKeyId = null,
                activeGestureVisualState = GestureVisualState.Idle,
                suggestionState = SuggestionState.Idle
            )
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

    fun onTouchDown(x: Float, y: Float, width: Float, height: Float, density: Float = 1.0f) {
        val currentLayout = _renderState.value.layout
        val hitResult = touchTargetEngine.hitTest(x, y, width, height, currentLayout)
        val key = hitResult?.key ?: return
        activePressedKey = key

        _renderState.update { it.copy(pressedKeyId = key.id) }

        val xDp = x / density
        val yDp = y / density
        val now = System.currentTimeMillis()

        val action = gestureEngine.onTouchDown(
            keyId = key.id,
            keyType = key.type,
            commitText = key.commitText ?: key.primaryLabel,
            variants = key.longPressVariants,
            flickSymbol = key.flickSymbol,
            xDp = xDp,
            yDp = yDp,
            timestampMs = now,
            layoutSessionId = currentLayoutSessionId
        )
        handleGestureAction(action)
    }

    fun onTouchMove(x: Float, y: Float, density: Float = 1.0f) {
        val xDp = x / density
        val yDp = y / density
        val now = System.currentTimeMillis()

        val action = gestureEngine.onTouchMove(
            xDp = xDp,
            yDp = yDp,
            timestampMs = now,
            layoutSessionId = currentLayoutSessionId
        )
        handleGestureAction(action)
    }

    fun onTimeTick(currentTimeMs: Long) {
        val action = gestureEngine.onTimeTick(currentTimeMs, currentLayoutSessionId)
        handleGestureAction(action)
    }

    fun onTouchUp(x: Float, y: Float, density: Float = 1.0f) {
        val xDp = x / density
        val yDp = y / density
        val now = System.currentTimeMillis()

        activePressedKey = null
        _renderState.update { it.copy(pressedKeyId = null) }

        val action = gestureEngine.onTouchUp(
            xDp = xDp,
            yDp = yDp,
            timestampMs = now,
            layoutSessionId = currentLayoutSessionId
        )
        handleGestureAction(action)
    }

    fun onTouchCancel() {
        activePressedKey = null
        val action = gestureEngine.onCancel()
        handleGestureAction(action)
        _renderState.update { it.copy(pressedKeyId = null, activeGestureVisualState = GestureVisualState.Idle) }
    }

    private fun handleGestureAction(action: GestureAction) {
        val config = RuntimeKeyboardConfigStore.config.value
        when (action) {
            is GestureAction.TapKey -> {
                val key = _renderState.value.layout.allKeys.firstOrNull { it.id == action.keyId }
                if (key != null) {
                    AerisHaptics.performHaptic(hostView, HapticFeedbackType.TAP, config.hapticIntensity, config.vibrateOnKeypress)
                    handleKeyAction(key)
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
                inputConnectionAdapter.commitText(action.variant)
                val req = compositionSession.onCharacterTyped(action.variant)
                predictionCoordinator.submitRequest(req)
                AerisHaptics.performHaptic(hostView, HapticFeedbackType.TAP, config.hapticIntensity, config.vibrateOnKeypress)
                if (_renderState.value.shiftState == ShiftState.SHIFTED) {
                    setShiftState(ShiftState.OFF)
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

    fun onSuggestionCandidateClicked(candidate: PredictionCandidate) {
        val isSensitive = _renderState.value.editorContext.isSensitive
        if (isSensitive) return

        val plan = compositionSession.createCandidateAcceptancePlan(candidate, addTrailingSpace = true)
        if (plan.charsToDeleteBeforeCursor > 0) {
            inputConnectionAdapter.deleteCharactersBeforeCursor(plan.charsToDeleteBeforeCursor)
        }
        inputConnectionAdapter.commitText(plan.textToCommit)
        predictionEngine.learnWord(candidate.commitText, isSensitive)
        predictionCoordinator.submitRequest(plan.postAcceptanceRequest)
        AerisHaptics.performHaptic(
            hostView,
            HapticFeedbackType.TAP,
            RuntimeKeyboardConfigStore.config.value.hapticIntensity,
            RuntimeKeyboardConfigStore.config.value.vibrateOnKeypress
        )
    }

    private fun handleKeyAction(key: CompiledKey) {
        val config = RuntimeKeyboardConfigStore.config.value
        val editorContext = _renderState.value.editorContext
        val now = System.currentTimeMillis()

        when (key.type) {
            KeyType.CHARACTER -> {
                val text = key.commitText ?: key.primaryLabel

                // 1. Auto-switch after apostrophe (e.g. typing "'" in symbol mode returns to letters)
                if (text == "'" && _renderState.value.layerType.isSymbols && config.autoSwitchAfterApostrophes) {
                    inputConnectionAdapter.commitText(text)
                    val req = compositionSession.onCharacterTyped(text)
                    predictionCoordinator.submitRequest(req)
                    setLayer(LayerType.ALPHA_LOWER)
                    return
                }

                // 2. Auto-space after punctuation
                val isPunctuation = text in listOf(",", ".", "!", "?", ":", ";")
                val isAllowedContext = !editorContext.isSensitive &&
                        editorContext.inputClass == InputClass.TEXT &&
                        editorContext.variation != InputVariation.EMAIL &&
                        editorContext.variation != InputVariation.URI

                if (isPunctuation && config.autoSpaceAfterPunctuation && isAllowedContext) {
                    inputConnectionAdapter.commitText("$text ")
                    val req = compositionSession.onWordSeparator(text)
                    predictionCoordinator.submitRequest(req)
                    if (text in listOf(".", "!", "?")) {
                        setShiftState(ShiftState.SHIFTED)
                    }
                    return
                }

                inputConnectionAdapter.commitText(text)
                val req = if (isPunctuation) compositionSession.onWordSeparator(text) else compositionSession.onCharacterTyped(text)
                predictionCoordinator.submitRequest(req)

                // Auto-revert Shift if in single SHIFTED mode
                if (_renderState.value.shiftState == ShiftState.SHIFTED) {
                    setShiftState(ShiftState.OFF)
                }
            }
            KeyType.SPACE -> {
                // 3. Double-space period shortcut
                val isAllowedForPeriod = !editorContext.isSensitive &&
                        editorContext.inputClass == InputClass.TEXT &&
                        editorContext.variation != InputVariation.EMAIL &&
                        editorContext.variation != InputVariation.URI &&
                        editorContext.variation != InputVariation.PASSWORD

                val timeSinceLastSpace = now - lastSpaceTimestamp
                if (config.doubleSpacePeriod && isAllowedForPeriod && timeSinceLastSpace in 50..450) {
                    // Replace previous space with period + space
                    inputConnectionAdapter.handleBackspace()
                    inputConnectionAdapter.commitText(". ")
                    val req = compositionSession.onWordSeparator(". ")
                    predictionCoordinator.submitRequest(req)
                    setShiftState(ShiftState.SHIFTED)
                    lastSpaceTimestamp = 0L
                } else {
                    lastSpaceTimestamp = now
                    inputConnectionAdapter.handleSpace()
                    val req = compositionSession.onWordSeparator(" ")
                    predictionCoordinator.submitRequest(req)
                }
            }
            KeyType.SHIFT -> {
                when (_renderState.value.shiftState) {
                    ShiftState.OFF -> setShiftState(ShiftState.SHIFTED)
                    ShiftState.SHIFTED -> setShiftState(ShiftState.OFF)
                    ShiftState.CAPS_LOCKED -> setShiftState(ShiftState.OFF)
                }
            }
            KeyType.BACKSPACE -> {
                lastSpaceTimestamp = 0L
                inputConnectionAdapter.handleBackspace()
                val req = compositionSession.onBackspace()
                predictionCoordinator.submitRequest(req)
            }
            KeyType.ENTER -> {
                lastSpaceTimestamp = 0L
                inputConnectionAdapter.handleEnter(editorContext)
                val req = compositionSession.onWordSeparator("\n")
                predictionCoordinator.submitRequest(req)
            }
            KeyType.SYMBOL_SWITCH -> {
                lastSpaceTimestamp = 0L
                val nextLayer = if (_renderState.value.layerType.isSymbols) {
                    LayerType.ALPHA_LOWER
                } else {
                    LayerType.SYMBOLS_1
                }
                setLayer(nextLayer)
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
            else -> {
                lastSpaceTimestamp = 0L
                key.commitText?.let { inputConnectionAdapter.commitText(it) }
            }
        }
    }

    private fun setShiftState(newState: ShiftState) {
        val newLayer = if (newState.isShifted) LayerType.ALPHA_UPPER else LayerType.ALPHA_LOWER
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
                shiftState = newState,
                layerType = newLayer,
                layout = layout,
                layoutSessionId = currentLayoutSessionId,
                activeGestureVisualState = GestureVisualState.Idle
            )
        }
    }

    private fun setLayer(newLayer: LayerType) {
        val shift = if (newLayer == LayerType.ALPHA_UPPER) ShiftState.SHIFTED else ShiftState.OFF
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

    fun setGeometry(geometry: com.aeris.core.model.layout.KeyGeometry) {
        _renderState.update { it.copy(geometry = geometry) }
    }
}

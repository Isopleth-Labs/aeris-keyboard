package com.aeris.ime.service

import android.content.res.Configuration
import android.inputmethodservice.InputMethodService
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.config.TouchDeliveryMode
import com.aeris.ime.lifecycle.ImeComposeLifecycleOwner
import com.aeris.ime.session.InputSessionController
import com.aeris.ime.ui.AerisKeyboardRoot
import com.aeris.runtime.transliteration.MultilingualTransliterationEngine
import com.aeris.runtime.transliteration.ProductionTransliterationEngineFactory

class AerisInputMethodService : InputMethodService() {

    private val lifecycleOwner = ImeComposeLifecycleOwner()
    private lateinit var sessionController: InputSessionController
    private var transliterationEngine: MultilingualTransliterationEngine? = null

    private val alphaObservationReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: android.content.Intent?) {
            when (intent?.action) {
                "com.aeris.keyboard.action.START_ALPHA_OBSERVATION" -> {
                    com.aeris.ime.observation.AlphaObservationRecorder.startObservation(this@AerisInputMethodService)
                    android.util.Log.i("AerisAlphaReceiver", "Alpha observation STARTED via broadcast")
                }
                "com.aeris.keyboard.action.STOP_ALPHA_OBSERVATION" -> {
                    val file = com.aeris.ime.observation.AlphaObservationRecorder.stopObservation(this@AerisInputMethodService)
                    android.util.Log.i("AerisAlphaReceiver", "Alpha observation STOPPED via broadcast. Exported to: ${file?.absolutePath}")
                }
                "com.aeris.keyboard.action.STATUS_ALPHA_OBSERVATION" -> {
                    val isRec = com.aeris.ime.observation.AlphaObservationRecorder.isRecording.get()
                    val tokens = com.aeris.ime.observation.AlphaObservationRecorder.completedTokenCount.get()
                    android.util.Log.i("AerisAlphaReceiver", "Alpha observation STATUS: recording=$isRec, tokens=$tokens")
                }
                "com.aeris.keyboard.action.EXPORT_DIAGNOSTICS" -> {
                    val file = com.aeris.ime.observation.ContinuousTelemetryManager.exportDiagnostics(this@AerisInputMethodService)
                    android.util.Log.i("AerisAlphaReceiver", "Continuous telemetry EXPORTED to: ${file?.absolutePath}")
                }
                "com.aeris.keyboard.action.RESET_DIAGNOSTICS" -> {
                    com.aeris.ime.observation.ContinuousTelemetryManager.resetDiagnostics(this@AerisInputMethodService)
                    android.util.Log.i("AerisAlphaReceiver", "Continuous telemetry RESET via broadcast")
                }
                "com.aeris.keyboard.action.START_HUMAN_BENCHMARK" -> {
                    val mode = intent?.getStringExtra("mode")
                    when (mode) {
                        "calibration", "center_calibration" -> {
                            sessionController.startCenterCalibrationTest()
                            android.util.Log.i("AerisAlphaReceiver", "Center calibration test STARTED via START_HUMAN_BENCHMARK")
                        }
                        "blind_bottom_row" -> {
                            sessionController.startBlindBottomRowBenchmark()
                            android.util.Log.i("AerisAlphaReceiver", "Blind bottom row benchmark STARTED via START_HUMAN_BENCHMARK")
                        }
                        "exterior_edge" -> {
                            sessionController.startExteriorEdgeBenchmark()
                            android.util.Log.i("AerisAlphaReceiver", "Exterior edge benchmark STARTED via START_HUMAN_BENCHMARK")
                        }
                        else -> {
                            sessionController.startHumanBenchmark()
                            android.util.Log.i("AerisAlphaReceiver", "Human benchmark STARTED via broadcast")
                        }
                    }
                }
                "com.aeris.keyboard.action.START_CALIBRATION_TEST" -> {
                    sessionController.startCenterCalibrationTest()
                    android.util.Log.i("AerisAlphaReceiver", "Center calibration test STARTED via broadcast")
                }
                "com.aeris.keyboard.action.START_BLIND_BOTTOM_ROW" -> {
                    sessionController.startBlindBottomRowBenchmark()
                    android.util.Log.i("AerisAlphaReceiver", "Blind bottom row benchmark STARTED via broadcast")
                }
                "com.aeris.keyboard.action.START_EXTERIOR_EDGE" -> {
                    sessionController.startExteriorEdgeBenchmark()
                    android.util.Log.i("AerisAlphaReceiver", "Exterior edge benchmark STARTED via broadcast")
                }
                "com.aeris.keyboard.action.STOP_HUMAN_BENCHMARK" -> {
                    val file = sessionController.stopHumanBenchmark()
                    android.util.Log.i("AerisAlphaReceiver", "Human benchmark STOPPED via broadcast. Exported to: ${file?.absolutePath}")
                }
                "com.aeris.keyboard.action.STATUS_HUMAN_BENCHMARK" -> {
                    val active = sessionController.benchmarkManager?.isBenchmarkActive?.value ?: false
                    val progress = sessionController.benchmarkManager?.progressText?.value ?: "inactive"
                    android.util.Log.i("AerisAlphaReceiver", "Human benchmark STATUS: active=$active, progress=$progress")
                }
                "com.aeris.keyboard.action.SET_TOUCH_DELIVERY_MODE" -> {
                    val modeStr = intent?.getStringExtra("mode")
                    val mode = if (modeStr == "COMPOSE_POINTER_INPUT") {
                        TouchDeliveryMode.COMPOSE_POINTER_INPUT
                    } else {
                        TouchDeliveryMode.DIRECT_MOTION_EVENT
                    }
                    RuntimeKeyboardConfigStore.setTouchDeliveryMode(mode)
                    android.util.Log.i("AerisAlphaReceiver", "Touch delivery mode SET to: $mode")
                }
                "com.aeris.keyboard.action.GET_TOUCH_DELIVERY_MODE" -> {
                    val mode = RuntimeKeyboardConfigStore.config.value.touchDeliveryMode
                    android.util.Log.i("AerisAlphaReceiver", "Current touch delivery mode: $mode")
                }
                "com.aeris.keyboard.action.RESET_DELIVERY_METRICS" -> {
                    com.aeris.ime.observation.ContinuousTelemetryManager.resetDiagnostics(this@AerisInputMethodService)
                    android.util.Log.i("AerisAlphaReceiver", "Delivery metrics RESET")
                }
                "com.aeris.keyboard.action.SET_CORE_VISUAL_MODE" -> {
                    val modeStr = intent?.getStringExtra("mode")
                    val mode = when (modeStr) {
                        "VISUAL_OFF", "C0", "Candidate 0" -> com.aeris.core.model.config.CoreVisualMode.VISUAL_OFF
                        "CONTACT_ACK_V2", "C2", "Candidate 2" -> com.aeris.core.model.config.CoreVisualMode.CONTACT_ACK_V2
                        "CONTACT_ACK_V3", "C3", "Candidate 3" -> com.aeris.core.model.config.CoreVisualMode.CONTACT_ACK_V3
                        "CONTACT_ACK_V1", "C1" -> com.aeris.core.model.config.CoreVisualMode.CONTACT_ACK_V1
                        else -> com.aeris.core.model.config.CoreVisualMode.VISUAL_OFF
                    }
                    RuntimeKeyboardConfigStore.setCoreVisualMode(mode)
                    android.util.Log.i("AerisAlphaReceiver", "Core visual mode SET to: $mode")
                }
                "com.aeris.keyboard.action.SET_HAPTIC_CANDIDATE" -> {
                    val candStr = intent?.getStringExtra("candidate") ?: "A"
                    val candidate = when (candStr.uppercase()) {
                        "B" -> com.aeris.core.model.config.HapticCandidateV3.B
                        "C" -> com.aeris.core.model.config.HapticCandidateV3.C
                        "D" -> com.aeris.core.model.config.HapticCandidateV3.D
                        "E" -> com.aeris.core.model.config.HapticCandidateV3.E
                        else -> com.aeris.core.model.config.HapticCandidateV3.A
                    }
                    RuntimeKeyboardConfigStore.setHapticCandidateV3(candidate)
                    android.util.Log.i("AerisAlphaReceiver", "Haptic candidate SET to: $candidate")
                }
                "com.aeris.keyboard.action.SET_HAPTIC_TIMING_POINT" -> {
                    val pointStr = intent?.getStringExtra("point") ?: "AFTER_HIT_TEST"
                    val point = when (pointStr.uppercase()) {
                        "AFTER_STATE_MUTATION", "B" -> com.aeris.core.model.config.HapticTimingPoint.AFTER_STATE_MUTATION
                        "AFTER_INVALIDATION", "C" -> com.aeris.core.model.config.HapticTimingPoint.AFTER_INVALIDATION
                        else -> com.aeris.core.model.config.HapticTimingPoint.AFTER_HIT_TEST
                    }
                    RuntimeKeyboardConfigStore.setHapticTimingPoint(point)
                    android.util.Log.i("AerisAlphaReceiver", "Haptic timing point SET to: $point")
                }
                "com.aeris.keyboard.action.GET_PRESS_CORE_STATUS" -> {
                    val cfg = RuntimeKeyboardConfigStore.config.value
                    android.util.Log.i("AerisAlphaReceiver", "Press Core Status: delivery=${cfg.touchDeliveryMode}, visual=${cfg.coreVisualMode}, haptic=USER, timing=AFTER_HIT_TEST, height=${cfg.heightPreset}, numbers=${cfg.showNumberRow}, emoji=${cfg.showEmojiKey}, popup=${cfg.keyPopupOnPress}, theme=${cfg.themeMode}, intensity=${cfg.hapticIntensity}, enabled=${cfg.vibrateOnKeypress}")
                }
                "com.aeris.keyboard.action.SET_GEOMETRY_PROFILE" -> {
                    val profStr = intent?.getStringExtra("profile") ?: "G1"
                    val profile = when (profStr.uppercase()) {
                        "G0", "G0_CURRENT", "BASE" -> com.aeris.core.model.layout.GeometryProfile.G0_CURRENT
                        "G2", "G2_ERGO_DENSE", "ERGO" -> com.aeris.core.model.layout.GeometryProfile.G2_ERGO_DENSE
                        else -> com.aeris.core.model.layout.GeometryProfile.G1_BALANCED_DENSE
                    }
                    RuntimeKeyboardConfigStore.setGeometryProfile(profile)
                    android.util.Log.i("AerisAlphaReceiver", "Geometry profile SET to: $profile")
                }
                "com.aeris.keyboard.action.GET_GEOMETRY_PROFILE" -> {
                    val prof = RuntimeKeyboardConfigStore.config.value.geometryProfile
                    android.util.Log.i("AerisAlphaReceiver", "Current geometry profile: $prof")
                }
                "com.aeris.keyboard.action.QUERY_DORMANCY" -> {
                    val p = com.aeris.ime.ui.tools.ToolsDormancyInstrumentation.toolsPanelRecompositionCount.get()
                    val g = com.aeris.ime.ui.tools.ToolsDormancyInstrumentation.toolsGridRecompositionCount.get()
                    val l = com.aeris.ime.ui.tools.ToolsDormancyInstrumentation.measureLayoutPassCount.get()
                    android.util.Log.i("AerisToolsDormancy", "DORMANCY_METRICS: panel=$p, grid=$g, layout=$l")
                }
                "com.aeris.keyboard.action.EXPORT_RUNTIME_GEOMETRY" -> {
                    try {
                        val renderState = sessionController.renderState.value
                        val profile = renderState.layoutOptions.geometryProfile
                        val layout = renderState.layout
                        val dm = resources.displayMetrics
                        val windowGeo = com.aeris.ime.debug.RuntimeGeometryExporter.WindowGeometry(
                            displayWidthPx = dm.widthPixels,
                            displayHeightPx = dm.heightPixels,
                            density = dm.density,
                            fontScale = resources.configuration.fontScale,
                            railDp = renderState.railHeightDp,
                            chinDp = sessionController.bottomInsetDp
                        )
                        val json = com.aeris.ime.debug.RuntimeGeometryExporter.exportLayoutToJson(
                            layout = layout,
                            profile = profile,
                            options = renderState.layoutOptions,
                            editorMode = renderState.editorContext.layoutMode,
                            windowGeo = windowGeo
                        )
                        val ownership = com.aeris.ime.debug.RuntimeGeometryExporter.auditEffectiveTouchOwnership(
                            layout = layout,
                            surfaceWidthPx = dm.widthPixels.toFloat(),
                            surfaceHeightPx = layout.keybedHeightDp * dm.density
                        )
                        json.put("effective_touch_ownership", ownership)
                        val outName = if (profile == com.aeris.core.model.layout.GeometryProfile.G2_ERGO_DENSE) "G2_LIVE_COMPILED_LAYOUT.json" else "G1_LIVE_COMPILED_LAYOUT.json"
                        val outFile = java.io.File(filesDir, outName)
                        outFile.writeText(json.toString(2))
                        android.util.Log.i("AerisGeometryExporter", "Exported live geometry to ${outFile.absolutePath} (profile=$profile, keys=${layout.allKeys.size})")
                    } catch (e: Exception) {
                        android.util.Log.e("AerisGeometryExporter", "Failed to export runtime geometry", e)
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        // Load persistent runtime config (theme, height preset, languages) across process restarts
        try {
            val prefs = getSharedPreferences("aeris_runtime_config", android.content.Context.MODE_PRIVATE)
            prefs.getString("config_json", null)?.let { json ->
                RuntimeKeyboardConfigStore.loadFromSerialized(json)
            }
        } catch (_: Exception) {}

        com.aeris.ime.observation.ContinuousTelemetryManager.initialize(this)
        com.aeris.ime.haptics.AerisHaptics.initialize(this)
        val audioManager = getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
        sessionController = InputSessionController(
            context = this,
            keySoundPlayer = com.aeris.ime.sound.SystemKeySoundPlayer(audioManager)
        )
        lifecycleOwner.onCreate()

        com.aeris.ime.observation.AlphaObservationRecorder.registerCrashHandler()
        val filter = android.content.IntentFilter().apply {
            addAction("com.aeris.keyboard.action.START_ALPHA_OBSERVATION")
            addAction("com.aeris.keyboard.action.STOP_ALPHA_OBSERVATION")
            addAction("com.aeris.keyboard.action.STATUS_ALPHA_OBSERVATION")
            addAction("com.aeris.keyboard.action.EXPORT_DIAGNOSTICS")
            addAction("com.aeris.keyboard.action.RESET_DIAGNOSTICS")
            addAction("com.aeris.keyboard.action.START_HUMAN_BENCHMARK")
            addAction("com.aeris.keyboard.action.START_CALIBRATION_TEST")
            addAction("com.aeris.keyboard.action.STOP_HUMAN_BENCHMARK")
            addAction("com.aeris.keyboard.action.STATUS_HUMAN_BENCHMARK")
            addAction("com.aeris.keyboard.action.SET_TOUCH_DELIVERY_MODE")
            addAction("com.aeris.keyboard.action.GET_TOUCH_DELIVERY_MODE")
            addAction("com.aeris.keyboard.action.RESET_DELIVERY_METRICS")
            addAction("com.aeris.keyboard.action.SET_CORE_VISUAL_MODE")
            addAction("com.aeris.keyboard.action.SET_HAPTIC_CANDIDATE")
            addAction("com.aeris.keyboard.action.SET_HAPTIC_TIMING_POINT")
            addAction("com.aeris.keyboard.action.GET_PRESS_CORE_STATUS")
            addAction("com.aeris.keyboard.action.SET_GEOMETRY_PROFILE")
            addAction("com.aeris.keyboard.action.GET_GEOMETRY_PROFILE")
            addAction("com.aeris.keyboard.action.QUERY_DORMANCY")
            addAction("com.aeris.keyboard.action.RESET_DORMANCY")
            addAction("com.aeris.keyboard.action.EXPORT_RUNTIME_GEOMETRY")
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(alphaObservationReceiver, filter, android.content.Context.RECEIVER_EXPORTED)
        } else {
            registerReceiver(alphaObservationReceiver, filter)
        }

        // Wire production transliteration engine asynchronously off main thread
        val engine = ProductionTransliterationEngineFactory.createProductionEngine(this)
        transliterationEngine = engine
        sessionController.candidateGenerator = engine
    }


    override fun onEvaluateInputViewShown(): Boolean {
        return true
    }

    override fun onEvaluateFullscreenMode(): Boolean {
        return false
    }

    override fun onCreateInputView(): View {
        window?.window?.decorView?.let { lifecycleOwner.attachToView(it) }
        return ComposeView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnLifecycleDestroyed(lifecycleOwner))
            lifecycleOwner.attachToView(this)
            setContent {
                AerisKeyboardRoot(sessionController = sessionController, showPreviewSuggestions = false)
            }
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        lifecycleOwner.onResume()

        val isNightMode = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        sessionController.updateTheme(isNightMode)
        sessionController.startSession({ currentInputConnection }, info)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        try {
            val prefs = getSharedPreferences("aeris_runtime_config", android.content.Context.MODE_PRIVATE)
            val json = RuntimeKeyboardConfigStore.serializeConfig()
            prefs.edit().putString("config_json", json).apply()
        } catch (_: Exception) {}
        lifecycleOwner.onPause()
        sessionController.finishSession()
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        sessionController.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val isNightMode = (newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        sessionController.updateTheme(isNightMode)
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(alphaObservationReceiver)
        } catch (_: Exception) {}
        sessionController.stopObservingSettings()
        lifecycleOwner.onDestroy()
        transliterationEngine?.unloadCurrentModel()
        transliterationEngine = null
    }
}


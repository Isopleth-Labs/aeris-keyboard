package com.aeris.core.model.config

import com.aeris.core.model.layout.LayoutOptions
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.render.DynamicPalette
import com.aeris.core.model.render.PressBubbleStyle
import com.aeris.core.model.render.PressIntensity
import com.aeris.core.model.render.PressTonalProfile
import com.aeris.core.model.render.ThemeMode
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.core.model.transliteration.TransliterationMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

import com.aeris.core.model.language.LanguageDefinitions
import kotlinx.serialization.json.Json

@Serializable
enum class HapticIntensity(val displayName: String) {
    OFF("Off"),
    LIGHT("Light"),
    MEDIUM("Medium"),
    BALANCED("Balanced"),
    PRECISE("Precise"),
    STRONG("Strong"),
    SYSTEM("System")
}

@Serializable
enum class TouchDeliveryMode(val displayName: String) {
    COMPOSE_POINTER_INPUT("Compose pointerInput"),
    DIRECT_MOTION_EVENT("Direct MotionEvent")
}

@Serializable
enum class CoreVisualMode(val displayName: String) {
    VISUAL_OFF("Candidate 0"),
    CONTACT_ACK_V1("Contact Ack V1"),
    CONTACT_ACK_V2("Candidate 2"),
    CONTACT_ACK_V3("Candidate 3"),
    ONE_FRAME_ACK("1-Frame Ack")
}

@Serializable
enum class HapticCandidateV3(val id: String, val displayName: String, val technicalSummary: String) {
    A("A", "Candidate A", "System KEYBOARD_PRESS / TAP"),
    B("B", "Candidate B", "Predefined EFFECT_CLICK"),
    C("C", "Candidate C", "One-Shot 8ms"),
    D("D", "Candidate D", "One-Shot 12ms"),
    E("E", "Candidate E", "One-Shot 16ms")
}

@Serializable
enum class HapticTimingPoint(val displayName: String) {
    AFTER_HIT_TEST("Immediate (After HitTest)"),
    AFTER_STATE_MUTATION("After State Mutation"),
    AFTER_INVALIDATION("After Invalidation Request")
}

@Serializable
data class RuntimeKeyboardConfig(
    val presetId: LayoutPresetId = LayoutPresetId.AERIS_DEFAULT,
    val activeHindiPresetId: LayoutPresetId = LayoutPresetId.HINDI_TRANSLITERATION,
    val enabledLanguageTags: List<String> = LanguageDefinitions.DEFAULT_ENABLED_LANGUAGE_TAGS,
    val currentLanguageTag: String = LanguageDefinitions.DEFAULT_CURRENT_LANGUAGE_TAG,
    val transliterationEnabled: Boolean = false,
    val hinglishSuggestions: Boolean = true,
    val transliterationTargetLanguage: TransliterationLanguage = TransliterationLanguage.HINDI,
    val transliterationMode: TransliterationMode = TransliterationMode.LOCKED_LANGUAGE,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicPalette: DynamicPalette = DynamicPalette.SAGE,
    val showNumberRow: Boolean = true,
    val heightPreset: KeyboardHeightPreset = KeyboardHeightPreset.STANDARD,
    val showNumberRowForPasswords: Boolean = true,
    val showEmojiKey: Boolean = true,
    val showLanguageSwitchKey: Boolean = false,
    val showCommaKey: Boolean = true,
    val showPeriodKey: Boolean = true,
    val doubleSpacePeriod: Boolean = true,
    val autoSpaceAfterPunctuation: Boolean = false,
    val autoSwitchAfterApostrophes: Boolean = true,
    val autoCapitalization: Boolean = true,
    val showSuggestionStrip: Boolean = true,
    val vibrateOnKeypress: Boolean = true,
    val hapticIntensity: HapticIntensity = HapticIntensity.LIGHT,
    val soundOnKeypress: Boolean = false,
    val keyPopupOnPress: Boolean = false,
    val longPressDurationMs: Float = 300f,
    val internalAlphaDiagnostics: Boolean = true,
    val pressTonalProfile: PressTonalProfile = PressTonalProfile.VERY_SUBTLE,
    val releaseDurationMs: Int = 0,
    val boundedHysteresisEnabled: Boolean = false,
    val pressBubbleStyle: PressBubbleStyle = PressBubbleStyle.OFF,
    val pressIntensity: PressIntensity = PressIntensity.SOFT,
    val bubbleFadeDurationMs: Int = 0,
    val touchDeliveryMode: TouchDeliveryMode = TouchDeliveryMode.COMPOSE_POINTER_INPUT,
    val coreVisualMode: CoreVisualMode = CoreVisualMode.CONTACT_ACK_V2,
    val hapticCandidateV3: HapticCandidateV3 = HapticCandidateV3.A,
    val hapticTimingPoint: HapticTimingPoint = HapticTimingPoint.AFTER_HIT_TEST,
    val geometryProfile: com.aeris.core.model.layout.GeometryProfile = com.aeris.core.model.layout.GeometryProfile.G1_BALANCED_DENSE
) {
    fun toLayoutOptions(
        isPasswordContext: Boolean = false,
        isEmailContext: Boolean = false,
        isUriContext: Boolean = false,
        layoutMode: com.aeris.core.model.session.EditorLayoutMode = com.aeris.core.model.session.EditorLayoutMode.TEXT,
        numericConfig: com.aeris.core.model.session.NumericConfig = com.aeris.core.model.session.NumericConfig(),
        imeAction: com.aeris.core.model.session.ImeAction = com.aeris.core.model.session.ImeAction.NONE,
        activeLanguageTag: String = currentLanguageTag,
        enabledLanguageTags: List<String> = this.enabledLanguageTags
    ): LayoutOptions {
        return LayoutOptions(
            showNumberRow = showNumberRow,
            showNumberRowForPasswords = showNumberRowForPasswords,
            showEmojiKey = showEmojiKey,
            showLanguageSwitchKey = showLanguageSwitchKey,
            showCommaKey = showCommaKey,
            showPeriodKey = showPeriodKey,
            isPasswordContext = isPasswordContext,
            isEmailContext = isEmailContext,
            isUriContext = isUriContext,
            layoutMode = layoutMode,
            numericConfig = numericConfig,
            imeAction = imeAction,
            activeLanguageTag = activeLanguageTag,
            enabledLanguageTags = enabledLanguageTags,
            geometryProfile = geometryProfile,
            heightPreset = heightPreset
        )
    }
}

// Shared by the settings activity and the IME in the same application process.
object RuntimeKeyboardConfigStore {

    private var persist: ((String) -> Unit)? = null

    @Synchronized
    fun initializePersistence(read: () -> String?, write: (String) -> Unit) {
        if (persist != null) return
        val restored = runCatching { read()?.let(::deserializeConfig) }.getOrNull()
        if (restored != null) _config.value = restored
        persist = write
    }

    @Synchronized
    private fun update(change: (RuntimeKeyboardConfig) -> RuntimeKeyboardConfig) {
        val next = change(_config.value)
        if (next == _config.value) return
        _config.value = next
        persist?.invoke(serializeConfig())
    }

    private val _config = MutableStateFlow(RuntimeKeyboardConfig())
    val config: StateFlow<RuntimeKeyboardConfig> = _config.asStateFlow()

    /**
     * Preserves existing user's selected Hindi layout during migration while
     * defaulting new installs to HINDI_TRANSLITERATION.
     */
    fun migrateConfig(existingConfig: RuntimeKeyboardConfig?, isNewInstall: Boolean): RuntimeKeyboardConfig {
        if (isNewInstall || existingConfig == null) {
            return RuntimeKeyboardConfig(
                activeHindiPresetId = LayoutPresetId.HINDI_TRANSLITERATION
            )
        }
        // Preserve existing user's chosen layout (e.g. INScript, KrutiDev, Remington, ITRANS)
        return existingConfig
    }

    fun applyMigratedConfig(migrated: RuntimeKeyboardConfig) {
        update { migrated }
    }

    fun setThemeMode(mode: ThemeMode) {
        update { it.copy(themeMode = mode) }
    }

    fun setDynamicPalette(palette: DynamicPalette) {
        update { it.copy(dynamicPalette = palette, themeMode = ThemeMode.DYNAMIC) }
    }

    fun setPreset(preset: LayoutPresetId) {
        update { it.copy(presetId = preset) }
    }

    fun setActiveHindiPreset(preset: LayoutPresetId) {
        update { current ->
            val updatedPreset = if (current.currentLanguageTag == "hi-IN") preset else current.presetId
            current.copy(activeHindiPresetId = preset, presetId = updatedPreset)
        }
    }

    fun setShowNumberRow(show: Boolean) {
        update { it.copy(showNumberRow = show) }
    }

    fun setHeightPreset(preset: KeyboardHeightPreset) {
        update { it.copy(heightPreset = preset) }
    }

    fun setShowNumberRowForPasswords(show: Boolean) {
        update { it.copy(showNumberRowForPasswords = show) }
    }

    fun setShowEmojiKey(show: Boolean) {
        update { it.copy(showEmojiKey = show) }
    }

    fun setShowLanguageSwitchKey(show: Boolean) {
        update { it.copy(showLanguageSwitchKey = show) }
    }

    fun setShowCommaKey(show: Boolean) {
        update { it.copy(showCommaKey = show) }
    }

    fun setShowPeriodKey(show: Boolean) {
        update { it.copy(showPeriodKey = show) }
    }

    fun setDoubleSpacePeriod(enabled: Boolean) {
        update { it.copy(doubleSpacePeriod = enabled) }
    }

    fun setAutoSpaceAfterPunctuation(enabled: Boolean) {
        update { it.copy(autoSpaceAfterPunctuation = enabled) }
    }

    fun setAutoSwitchAfterApostrophes(enabled: Boolean) {
        update { it.copy(autoSwitchAfterApostrophes = enabled) }
    }

    fun setAutoCapitalization(enabled: Boolean) {
        update { it.copy(autoCapitalization = enabled) }
    }

    fun setShowSuggestionStrip(enabled: Boolean) {
        update { it.copy(showSuggestionStrip = enabled) }
    }

    fun setVibrateOnKeypress(vibrate: Boolean) {
        update { it.copy(vibrateOnKeypress = vibrate) }
    }

    fun setHapticIntensity(intensity: HapticIntensity) {
        update { it.copy(hapticIntensity = intensity) }
    }

    fun setInternalAlphaDiagnostics(enabled: Boolean) {
        update { it.copy(internalAlphaDiagnostics = enabled) }
    }

    fun setKeyPopupOnPress(popup: Boolean) {
        update { it.copy(keyPopupOnPress = popup) }
    }

    fun setLongPressDuration(duration: Float) {
        update { it.copy(longPressDurationMs = duration) }
    }

    fun setSoundOnKeypress(enabled: Boolean) {
        update { it.copy(soundOnKeypress = enabled) }
    }

    fun setPressTonalProfile(profile: PressTonalProfile) {
        update { it.copy(pressTonalProfile = profile) }
    }

    fun setReleaseDurationMs(durationMs: Int) {
        update { it.copy(releaseDurationMs = durationMs) }
    }

    fun setBoundedHysteresisEnabled(enabled: Boolean) {
        update { it.copy(boundedHysteresisEnabled = enabled) }
    }

    fun setPressBubbleStyle(style: PressBubbleStyle) {
        update { it.copy(pressBubbleStyle = style) }
    }

    fun setPressIntensity(intensity: PressIntensity) {
        update { it.copy(pressIntensity = intensity) }
    }

    fun setBubbleFadeDurationMs(durationMs: Int) {
        update { it.copy(bubbleFadeDurationMs = durationMs) }
    }

    fun setTouchDeliveryMode(mode: TouchDeliveryMode) {
        update { it.copy(touchDeliveryMode = mode) }
    }

    fun setCoreVisualMode(mode: CoreVisualMode) {
        update { it.copy(coreVisualMode = mode) }
    }

    fun setHapticCandidateV3(candidate: HapticCandidateV3) {
        update { it.copy(hapticCandidateV3 = candidate) }
    }

    fun setHapticTimingPoint(point: HapticTimingPoint) {
        update { it.copy(hapticTimingPoint = point) }
    }

    fun setHinglishSuggestions(enabled: Boolean) {
        update { it.copy(hinglishSuggestions = enabled) }
    }

    fun setTransliterationEnabled(enabled: Boolean) {
        update { it.copy(transliterationEnabled = enabled) }
    }

    fun setTransliterationTargetLanguage(language: TransliterationLanguage) {
        update { it.copy(transliterationTargetLanguage = language) }
    }

    fun setTransliterationMode(mode: TransliterationMode) {
        update { it.copy(transliterationMode = mode) }
    }

    fun setLanguageEnabled(tag: String, enabled: Boolean) {
        update { current ->
            val updatedList = if (enabled) {
                if (current.enabledLanguageTags.contains(tag)) current.enabledLanguageTags
                else current.enabledLanguageTags + tag
            } else {
                if (current.enabledLanguageTags.size <= 1) {
                    // INVARIANT: At least one typing language must remain enabled!
                    current.enabledLanguageTags
                } else {
                    current.enabledLanguageTags.filter { it != tag }
                }
            }

            // If current language was disabled, choose deterministic fallback from remaining enabled order
            val newCurrentTag = if (updatedList.contains(current.currentLanguageTag)) {
                current.currentLanguageTag
            } else {
                updatedList.first()
            }

            val supported = LanguageDefinitions.getByTag(newCurrentTag)
            val isIndic = supported?.transliterationLanguage != null

            val targetPreset = when (newCurrentTag) {
                "hi-IN" -> current.activeHindiPresetId
                else -> LayoutPresetId.AERIS_DEFAULT
            }

            current.copy(
                enabledLanguageTags = updatedList,
                currentLanguageTag = newCurrentTag,
                presetId = targetPreset,
                transliterationEnabled = isIndic,
                transliterationTargetLanguage = supported?.transliterationLanguage ?: current.transliterationTargetLanguage
            )
        }
    }

    fun setCurrentLanguage(tag: String) {
        update { current ->
            if (!current.enabledLanguageTags.contains(tag)) {
                current
            } else {
                val supported = LanguageDefinitions.getByTag(tag)
                val isIndic = supported?.transliterationLanguage != null
                val targetPreset = when (tag) {
                    "hi-IN" -> current.activeHindiPresetId
                    else -> LayoutPresetId.AERIS_DEFAULT
                }
                current.copy(
                    currentLanguageTag = tag,
                    presetId = targetPreset,
                    transliterationEnabled = isIndic,
                    transliterationTargetLanguage = supported?.transliterationLanguage ?: current.transliterationTargetLanguage
                )
            }
        }
    }

    fun setEnabledLanguages(tags: List<String>) {
        update { current ->
            val valid = tags.filter { LanguageDefinitions.getByTag(it) != null }.distinct()
            if (valid.isEmpty()) return@update current
            val newCurrent = if (valid.contains(current.currentLanguageTag)) {
                current.currentLanguageTag
            } else {
                valid.first()
            }
            val supported = LanguageDefinitions.getByTag(newCurrent)
            val isIndic = supported?.transliterationLanguage != null
            val targetPreset = when (newCurrent) {
                "hi-IN" -> current.activeHindiPresetId
                else -> LayoutPresetId.AERIS_DEFAULT
            }
            current.copy(
                enabledLanguageTags = valid,
                currentLanguageTag = newCurrent,
                presetId = targetPreset,
                transliterationEnabled = isIndic,
                transliterationTargetLanguage = supported?.transliterationLanguage ?: current.transliterationTargetLanguage
            )
        }
    }

    fun serializeConfig(config: RuntimeKeyboardConfig = _config.value): String {
        return Json.encodeToString(RuntimeKeyboardConfig.serializer(), config)
    }

    fun deserializeConfig(json: String): RuntimeKeyboardConfig {
        return Json.decodeFromString(RuntimeKeyboardConfig.serializer(), json)
    }

    fun loadFromSerialized(json: String) {
        val loaded = deserializeConfig(json)
        update { loaded }
    }

    fun setGeometryProfile(profile: com.aeris.core.model.layout.GeometryProfile) {
        update { it.copy(geometryProfile = profile) }
    }

    fun resetToDefaults() {
        update { RuntimeKeyboardConfig() }
    }
}

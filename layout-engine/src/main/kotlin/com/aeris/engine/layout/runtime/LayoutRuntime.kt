package com.aeris.engine.layout.runtime

import com.aeris.core.model.layout.CompiledLayout
import com.aeris.core.model.layout.LayoutOptions
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.session.EditorLayoutMode
import com.aeris.core.model.session.LayerType
import com.aeris.engine.layout.EmergencyLayout
import com.aeris.engine.layout.presets.LayoutPresetRepository

/**
 * Executes the complete Layout Runtime pipeline:
 * LayoutDefinition ➔ LayoutValidator ➔ LayoutResolver ➔ LanguageBindingResolver ➔ LayoutCompiler ➔ CompiledLayout
 *
 * For PHONE and NUMBER editor modes, resolves dedicated, unbloated telephony and numeric keypads.
 * Falls back immediately to EmergencyLayout if any stage fails.
 */
object LayoutRuntime {

    private val layoutCache = mutableMapOf<String, CompiledLayout>()

    fun getLayout(
        presetId: LayoutPresetId,
        layerType: LayerType,
        locale: String = "en_US",
        options: LayoutOptions = LayoutOptions()
    ): CompiledLayout {
        if (options.layoutMode == EditorLayoutMode.PHONE) {
            val phoneCacheKey = "phone_${options.imeAction.name}"
            return layoutCache.getOrPut(phoneCacheKey) {
                LayoutPresetRepository.createPhoneLayout(options, options.imeAction)
            }
        }

        if (options.layoutMode == EditorLayoutMode.NUMBER) {
            val numCacheKey = "num_${options.numericConfig.isSigned}_${options.numericConfig.isDecimal}_${options.numericConfig.decimalSeparator}_${options.imeAction.name}"
            return layoutCache.getOrPut(numCacheKey) {
                LayoutPresetRepository.createNumberLayout(options, options.numericConfig, options.imeAction)
            }
        }

        val effectiveLocale = if (locale != "en_US") locale else options.activeLanguageTag
        val cacheKey = "${presetId.name}_${layerType.name}_${effectiveLocale}_${options.enabledLanguageTags.joinToString(",")}_${options.effectiveShowNumberRow}_${options.showLanguageSwitchKey}_${options.showCommaKey}_${options.showPeriodKey}_${options.isEmailContext}_${options.isUriContext}_${options.isPasswordContext}_${options.imeAction.name}"
        layoutCache[cacheKey]?.let { return it }

        return try {
            val definition = LayoutPresetRepository.getPreset(presetId, options)

            // Stage 1: Validation
            val validated = LayoutValidator.validate(definition).getOrThrow()

            // Stage 2: Resolution (Geometry & Weight distribution)
            val resolvedLayers = LayoutResolver.resolve(validated)
            val targetLayer = resolvedLayers[layerType]
                ?: throw IllegalStateException("Layer $layerType not found in resolved layers")

            // Stage 3: Language Binding
            val boundLayer = LanguageBindingResolver.bind(targetLayer, effectiveLocale)

            // Stage 4: Compilation (Visual Bounds + Effective Touch Targets)
            val compiled = LayoutCompiler.compile(boundLayer, presetId, effectiveLocale)

            layoutCache[cacheKey] = compiled
            compiled
        } catch (_: Exception) {
            // Immutable fallback to hardcoded EmergencyLayout
            EmergencyLayout.getLayoutFor(layerType, options)
        }
    }

    fun clearCache() {
        layoutCache.clear()
    }
}

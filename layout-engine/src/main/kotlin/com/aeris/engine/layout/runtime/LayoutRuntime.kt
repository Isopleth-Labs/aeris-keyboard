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

    private data class LayoutKey(
        val preset: LayoutPresetId,
        val layer: LayerType,
        val locale: String,
        val options: LayoutOptions
    )

    private val layoutCache = java.util.concurrent.ConcurrentHashMap<LayoutKey, CompiledLayout>()

    fun getLayout(
        presetId: LayoutPresetId,
        layerType: LayerType,
        locale: String = "en_US",
        options: LayoutOptions = LayoutOptions()
    ): CompiledLayout {
        val effectiveLocale = if (locale != "en_US") locale else options.activeLanguageTag
        // Include the complete value object so newly added flags cannot alias old layouts.
        val snapshot = options.copy(enabledLanguageTags = options.enabledLanguageTags.toList())
        val cacheKey = LayoutKey(presetId, layerType, effectiveLocale, snapshot)
        layoutCache[cacheKey]?.let { return it }
        if (snapshot.layoutMode.isKeypad) {
            return layoutCache.getOrPut(cacheKey) {
                if (snapshot.layoutMode == EditorLayoutMode.PHONE) {
                    LayoutPresetRepository.createPhoneLayout(snapshot, snapshot.imeAction)
                } else {
                    LayoutPresetRepository.createNumberLayout(snapshot, snapshot.numericConfig, snapshot.imeAction)
                }
            }
        }

        return try {
            val definition = LayoutPresetRepository.getPreset(presetId, snapshot)

            // Stage 1: Validation
            val validated = LayoutValidator.validate(definition).getOrThrow()

            // Stage 2: Resolution (Geometry & Weight distribution)
            val resolvedLayers = LayoutResolver.resolve(validated, snapshot.heightPreset)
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

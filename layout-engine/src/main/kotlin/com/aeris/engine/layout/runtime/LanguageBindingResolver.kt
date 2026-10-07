package com.aeris.engine.layout.runtime

import com.aeris.core.model.key.KeyType
import com.aeris.core.model.session.LayerType

object LanguageBindingResolver {

    /**
     * Binds locale/layer specific text to resolved keys.
     */
    fun bind(layer: ResolvedLayer, locale: String = "en_US"): ResolvedLayer {
        val updatedRows = layer.rows.map { row ->
            val updatedKeys = row.keys.map { key ->
                val def = key.definition
                val commitText = when {
                    def.commitText != null -> def.commitText
                    def.type == KeyType.CHARACTER -> com.aeris.core.model.key.IndicGlyphMetadata.classify(def.label).canonicalCommitText
                    def.type == KeyType.SPACE -> " "
                    def.type == KeyType.ENTER -> "\n"
                    else -> null
                }
                key.copy(definition = def.copy(commitText = commitText))
            }
            row.copy(keys = updatedKeys)
        }

        return layer.copy(rows = updatedRows)
    }
}

package com.aeris.engine.layout.runtime

import com.aeris.core.model.layout.LayoutDefinition
import com.aeris.core.model.session.LayerType

class LayoutValidationException(message: String) : Exception(message)

object LayoutValidator {

    fun validate(definition: LayoutDefinition): Result<LayoutDefinition> {
        return try {
            if (definition.layers.isEmpty()) {
                throw LayoutValidationException("Layout '${definition.name}' must have at least one layer")
            }

            if (!definition.layers.containsKey(LayerType.ALPHA_LOWER)) {
                throw LayoutValidationException("Layout '${definition.name}' is missing mandatory ALPHA_LOWER layer")
            }

            val geometry = definition.geometry
            if (geometry.keyHeightDp <= 0f) {
                throw LayoutValidationException("Invalid keyHeightDp: ${geometry.keyHeightDp}")
            }
            if (geometry.horizontalGapDp < 0f || geometry.verticalGapDp < 0f) {
                throw LayoutValidationException("Gaps cannot be negative")
            }

            for ((layerType, layerDef) in definition.layers) {
                if (layerDef.rows.isEmpty()) {
                    throw LayoutValidationException("Layer $layerType has no rows")
                }

                val keyIds = mutableSetOf<String>()
                for (row in layerDef.rows) {
                    if (row.keys.isEmpty()) {
                        throw LayoutValidationException("Row in $layerType is empty")
                    }
                    for (key in row.keys) {
                        if (key.id.value.isBlank()) {
                            throw LayoutValidationException("Key id cannot be blank in $layerType")
                        }
                        if (!keyIds.add(key.id.value)) {
                            throw LayoutValidationException("Duplicate key id '${key.id.value}' in $layerType")
                        }
                        if (key.weight <= 0f) {
                            throw LayoutValidationException("Key '${key.id.value}' has invalid weight: ${key.weight}")
                        }
                    }
                }
            }

            Result.success(definition)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

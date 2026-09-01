package com.aeris.core.model.layout

import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import kotlinx.serialization.Serializable

@Serializable
data class CompiledRow(
    val rowId: String,
    val bounds: AerisRect,
    val keys: List<CompiledKey>
)

@Serializable
data class CompiledLayout(
    val id: String,
    val name: String,
    val localeTag: String,
    val bounds: AerisRect,
    val rows: List<CompiledRow>
) {
    val allKeys: List<CompiledKey> by lazy {
        rows.flatMap { it.keys }
    }

    fun findKeyById(keyId: KeyId): CompiledKey? {
        return allKeys.firstOrNull { it.id == keyId }
    }
}

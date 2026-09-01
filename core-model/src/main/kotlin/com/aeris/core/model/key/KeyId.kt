package com.aeris.core.model.key

import kotlinx.serialization.Serializable

@Serializable
@JvmInline
value class KeyId(val value: String) {
    override fun toString(): String = value
}

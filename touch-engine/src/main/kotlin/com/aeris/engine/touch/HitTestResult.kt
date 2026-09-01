package com.aeris.engine.touch

import com.aeris.core.model.key.CompiledKey

data class HitTestResult(
    val key: CompiledKey,
    val distance: Float,
    val confidence: Float
)

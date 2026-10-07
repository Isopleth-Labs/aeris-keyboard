package com.aeris.runtime.transliteration

import ai.onnxruntime.OrtEnvironment

/**
 * Process-wide ONNX Runtime Environment for Aeris.
 * Per production architecture invariant:
 * Maintain one process-wide OrtEnvironment.
 * Never close the shared environment during normal language switching.
 */
object ProcessWideOrtEnvironment {
    val environment: OrtEnvironment by lazy {
        OrtEnvironment.getEnvironment()
    }
}

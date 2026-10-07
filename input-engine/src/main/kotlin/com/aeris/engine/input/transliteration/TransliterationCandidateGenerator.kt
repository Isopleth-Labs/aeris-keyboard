package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.NeuralCandidateResult
import com.aeris.core.model.transliteration.TransliterationInferenceRequest

/**
 * Platform-neutral, cancellable asynchronous candidate generator contract.
 *
 * Implemented by neural transliteration runtimes (e.g. on-device LiteRT, ONNX Runtime).
 * Must not carry any platform-specific (Android/TFLite/ONNX) dependencies inside `:input-engine`.
 *
 * Requirements:
 * - Cancellable via standard Kotlin coroutine cancellation.
 * - Retains and echoes the request's (sessionGeneration, compositionRevision, requestSequence).
 * - Late results must be dropped by the session coordinator with zero UI side effects.
 */
interface TransliterationCandidateGenerator {

    /**
     * Asynchronously generates ranked candidate transliterations for the given [request].
     */
    suspend fun generateCandidates(
        request: TransliterationInferenceRequest
    ): NeuralCandidateResult
}

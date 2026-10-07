package com.aeris.runtime.transliteration

import com.aeris.core.model.transliteration.NeuralCandidate
import com.aeris.core.model.transliteration.NeuralCandidateResult
import com.aeris.core.model.transliteration.TransliterationInferenceRequest
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.engine.input.transliteration.TransliterationCandidateGenerator
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.Collections
import java.util.LinkedHashMap
import kotlin.coroutines.coroutineContext

/**
 * Cache key containing only invariant model & query parameters.
 * Session coordinates (sessionGeneration, compositionRevision, requestSequence)
 * must NEVER be part of the cache key or cached results.
 */
data class NeuralCandidateCacheKey(
    val modelVersion: String,
    val targetLanguage: TransliterationLanguage,
    val normalizedRomanInput: String,
    val beamSize: Int,
    val topK: Int
)

/**
 * Thread-safe, bounded LRU cache storing only immutable model content (List<NeuralCandidate>).
 */
class NeuralCandidateLruCache(
    private val maxEntries: Int = 256
) {
    private val map: MutableMap<NeuralCandidateCacheKey, List<NeuralCandidate>> =
        Collections.synchronizedMap(
            object : LinkedHashMap<NeuralCandidateCacheKey, List<NeuralCandidate>>(maxEntries, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<NeuralCandidateCacheKey, List<NeuralCandidate>>?): Boolean {
                    return size > maxEntries
                }
            }
        )

    fun get(key: NeuralCandidateCacheKey): List<NeuralCandidate>? = map[key]

    fun put(key: NeuralCandidateCacheKey, candidates: List<NeuralCandidate>) {
        map[key] = candidates
    }

    fun size(): Int = map.size

    fun clear() {
        map.clear()
    }

    /**
     * Estimates approximate heap footprint of cached entries in bytes:
     * - CacheKey objects: ~48 bytes + String bytes
     * - NeuralCandidate objects: ~32 bytes + UTF-16 String bytes
     * - Map entry node overhead: ~32 bytes
     */
    fun estimateHeapSizeBytes(): Long {
        var totalBytes = 0L
        synchronized(map) {
            for ((key, list) in map) {
                // Key overhead
                totalBytes += 80L + (key.normalizedRomanInput.length * 2L) + (key.modelVersion.length * 2L)
                // List & candidate entries
                totalBytes += 32L // list overhead
                for (cand in list) {
                    totalBytes += 48L + (cand.text.length * 2L)
                }
            }
        }
        return totalBytes
    }
}

/**
 * Android runtime candidate generator implementing the platform-neutral
 * [TransliterationCandidateGenerator] interface.
 *
 * Responsibilities:
 * - Executes cancellable asynchronous neural inference off the main/touch thread.
 * - Respects the prefix length threshold [minInputLength]: inputs shorter than this
 *   bypass expensive neural decoding, allowing instant Akshara prefix rendering.
 * - Caches immutable [NeuralCandidate] model outputs without leaking caller session state.
 * - On cache hit, wraps cached candidates in a FRESH [NeuralCandidateResult] with caller's
 *   exact session coordinates so stale guards run normally.
 */
class AndroidNeuralCandidateGenerator(
    private val inferenceBackend: NeuralInferenceBackend,
    private val minInputLength: Int = 3,
    private val modelVersion: String = "indicxlit-v1-int8",
    private val beamSize: Int = 1,
    private val cache: NeuralCandidateLruCache? = NeuralCandidateLruCache(maxEntries = 256),
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default
) : TransliterationCandidateGenerator {

    override suspend fun generateCandidates(
        request: TransliterationInferenceRequest
    ): NeuralCandidateResult = withContext(dispatcher) {
        coroutineContext.ensureActive()

        val raw = request.rawLatinInput.trim()
        if (raw.length < minInputLength) {
            return@withContext NeuralCandidateResult(
                sessionGeneration = request.sessionGeneration,
                compositionRevision = request.compositionRevision,
                requestSequence = request.requestSequence,
                targetLanguage = request.targetLanguage,
                rawLatinInput = request.rawLatinInput,
                candidates = emptyList()
            )
        }

        val normalized = raw.lowercase()
        val cacheKey = NeuralCandidateCacheKey(
            modelVersion = modelVersion,
            targetLanguage = request.targetLanguage,
            normalizedRomanInput = normalized,
            beamSize = beamSize,
            topK = request.topK
        )

        // Check immutable content cache
        val cached = cache?.get(cacheKey)
        if (cached != null) {
            // Re-wrap with caller's ACTIVE session coordinates
            return@withContext NeuralCandidateResult(
                sessionGeneration = request.sessionGeneration,
                compositionRevision = request.compositionRevision,
                requestSequence = request.requestSequence,
                targetLanguage = request.targetLanguage,
                rawLatinInput = request.rawLatinInput,
                candidates = cached
            )
        }

        coroutineContext.ensureActive()
        val candidates = inferenceBackend.inferCandidates(
            language = request.targetLanguage,
            rawLatin = raw,
            topK = request.topK,
            precedingWords = request.precedingWords
        )

        coroutineContext.ensureActive()

        // Populate cache with immutable candidate list only
        if (candidates.isNotEmpty()) {
            cache?.put(cacheKey, candidates)
        }

        NeuralCandidateResult(
            sessionGeneration = request.sessionGeneration,
            compositionRevision = request.compositionRevision,
            requestSequence = request.requestSequence,
            targetLanguage = request.targetLanguage,
            rawLatinInput = request.rawLatinInput,
            candidates = candidates
        )
    }

    val cacheSize: Int get() = cache?.size() ?: 0
    val cacheEstimatedHeapBytes: Long get() = cache?.estimateHeapSizeBytes() ?: 0L
}

/**
 * Abstraction for underlying on-device neural inference backends (e.g. ONNX Runtime Android, LiteRT).
 * Owns an explicit lifecycle with mandatory close() for native session and tensor cleanup.
 */
interface NeuralInferenceBackend : AutoCloseable {
    fun inferCandidates(
        language: TransliterationLanguage,
        rawLatin: String,
        topK: Int,
        precedingWords: List<String>
    ): List<NeuralCandidate>

    override fun close() {}
}

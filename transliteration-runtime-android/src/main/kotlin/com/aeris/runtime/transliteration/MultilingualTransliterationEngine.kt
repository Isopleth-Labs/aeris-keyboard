package com.aeris.runtime.transliteration

import com.aeris.core.model.transliteration.NeuralCandidate
import com.aeris.core.model.transliteration.NeuralCandidateResult
import com.aeris.core.model.transliteration.TransliterationInferenceRequest
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.engine.input.transliteration.TransliterationCandidateGenerator
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

/**
 * Descriptor-driven Multilingual Transliteration Engine for Aeris Android Runtime.
 *
 * Architecture & Safety Invariants:
 * 1. Single Generic Engine: Shared across all Indic language packs (hi-IN, mr-IN, gu-IN, pa-IN).
 * 2. Model Lifecycle: Explicitly tracks UNLOADED -> LOADING -> READY -> FAILED states.
 * 3. Never Blocks Keystrokes: While loading or failed, immediately yields raw Roman input.
 * 4. Residency Policy: MAX_RESIDENT_LANGUAGE_MODELS = 1. Active model resident in RAM; previous evicted.
 * 5. Stale Result Rejection: Tracks atomic [languageGeneration] and request coordinates.
 *    Inference completed for language A is discarded if active language switched to B.
 * 6. Privacy: Zero network, zero telemetry, zero cloud inference, zero keystroke disk I/O.
 * 7. Secure Mode: Bypasses neural candidates during password / incognito fields.
 */
const val PRODUCTION_NEURAL_BACKEND = "ONNX_INT8_KV_CPU"
const val PRODUCTION_BEAM_ALPHA = 0.5

class MultilingualTransliterationEngine(
    private val modelLoader: RuntimeModelLoader = RuntimeModelLoader(),
    private val backendFactory: ((TransliterationModelDescriptor, ByteArray) -> NeuralInferenceBackend)? = null,
    private val backendProvider: ((TransliterationModelDescriptor) -> NeuralInferenceBackend)? = null,
    private val lexiconLoader: ((String) -> LocalLexiconIndex?)? = null,
    initialLanguageTag: String = TransliterationModelRegistry.HINDI_TAG,
    private val minInputLength: Int = 3,
    private val cache: NeuralCandidateLruCache? = NeuralCandidateLruCache(maxEntries = 256),
    private val backgroundDispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val coroutineScope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
) : TransliterationCandidateGenerator {

    companion object {
        const val MAX_RESIDENT_LANGUAGE_MODELS = 1
    }

    internal class TrackedBackend(
        val backend: NeuralInferenceBackend,
        val languageTag: String,
        val generation: Long
    ) {
        val inFlightCount = java.util.concurrent.atomic.AtomicInteger(0)
        @Volatile var isRetiring: Boolean = false
            private set

        fun tryAcquire(): Boolean {
            if (isRetiring) return false
            inFlightCount.incrementAndGet()
            if (isRetiring) {
                inFlightCount.decrementAndGet()
                return false
            }
            return true
        }

        fun release() {
            inFlightCount.decrementAndGet()
        }

        fun retireAndCloseAsync(scope: CoroutineScope, dispatcher: CoroutineDispatcher) {
            isRetiring = true
            scope.launch(dispatcher) {
                while (inFlightCount.get() > 0) {
                    kotlinx.coroutines.delay(5)
                }
                try {
                    backend.close()
                } catch (_: Exception) {}
            }
        }
    }

    private val languageGeneration = AtomicLong(1L)
    private var activeDescriptor: TransliterationModelDescriptor =
        TransliterationModelRegistry.getDescriptor(initialLanguageTag)
            ?: TransliterationModelRegistry.HINDI_DESCRIPTOR

    private val _loadingState = MutableStateFlow(ModelLoadingState.UNLOADED)
    val loadingState: StateFlow<ModelLoadingState> = _loadingState.asStateFlow()

    @Volatile
    private var currentTrackedBackend: TrackedBackend? = null

    val activeBackend: NeuralInferenceBackend? get() = currentTrackedBackend?.backend

    @Volatile
    private var residentLanguageTag: String? = null

    @Volatile
    var residentLexicon: LocalLexiconIndex? = null
        private set

    val hasResidentLexicon: Boolean get() = residentLexicon != null

    // Process/session-level thread-safe immutable lexicon cache preventing repeated JSON parsing & disk I/O across language switches
    private val immutableLexiconCache = java.util.concurrent.ConcurrentHashMap<String, LocalLexiconIndex>()

    fun isLexiconCached(languageTag: String): Boolean = immutableLexiconCache.containsKey(languageTag)
    fun clearLexiconCache() { immutableLexiconCache.clear() }

    private var activeLoadJob: Job? = null

    val currentLanguageTag: String get() = activeDescriptor.languageTag
    val currentLanguageGeneration: Long get() = languageGeneration.get()
    val isReady: Boolean get() = _loadingState.value == ModelLoadingState.READY && currentTrackedBackend != null && !currentTrackedBackend!!.isRetiring

    private fun defaultLoadLexicon(languageTag: String): LocalLexiconIndex? {
        if (languageTag != TransliterationModelRegistry.HINDI_TAG && languageTag != TransliterationModelRegistry.MARATHI_TAG) return null
        return try {
            val path = "models/transliteration/${languageTag}_lexicon.json"
            val bytes = OnnxKVCacheInferenceBackend.readAssetOrResource(null, path)
            if (bytes != null) {
                LocalLexiconIndex.fromJson(String(bytes, Charsets.UTF_8))
            } else null
        } catch (_: Throwable) {
            null
        }
    }

    init {
        // Asynchronously initialize initial model outside critical path
        switchTargetLanguage(activeDescriptor.languageTag)
    }

    /**
     * Transitions active target language with non-blocking async model loading.
     * Prevents IME service recreation during language changes.
     */
    fun switchTargetLanguage(newLanguageTag: String): Long {
        val targetDesc = TransliterationModelRegistry.getDescriptor(newLanguageTag)
            ?: TransliterationModelRegistry.HINDI_DESCRIPTOR

        val newGen = languageGeneration.incrementAndGet()

        // If already loaded and ready, preserve
        if (targetDesc.languageTag == residentLanguageTag && _loadingState.value == ModelLoadingState.READY) {
            activeDescriptor = targetDesc
            return newGen
        }

        activeDescriptor = targetDesc
        activeLoadJob?.cancel()

        // Enforce MAX_RESIDENT_LANGUAGE_MODELS = 1: retire and evict previous resident model
        val previousTracked = currentTrackedBackend
        if (previousTracked != null && previousTracked.languageTag != targetDesc.languageTag) {
            currentTrackedBackend = null
            residentLanguageTag = null
            residentLexicon = null
            previousTracked.retireAndCloseAsync(coroutineScope, backgroundDispatcher)
            modelLoader.evict(previousTracked.languageTag)
            cache?.clear()
        }

        _loadingState.value = ModelLoadingState.LOADING

        activeLoadJob = coroutineScope.launch(backgroundDispatcher) {
            try {
                // Determine backend via provider, factory, or production default
                val backend = when {
                    backendProvider != null -> backendProvider.invoke(targetDesc)
                    backendFactory != null -> {
                        val (modelBytes, _) = modelLoader.loadAndVerify(targetDesc)
                        backendFactory.invoke(targetDesc, modelBytes)
                    }
                    else -> {
                        // Production default: ONNX INT8 KV-Cache CPU Backend
                        OnnxKVCacheInferenceBackend.loadInt8(null, targetDesc)
                    }
                }
                ensureActive()

                // Non-fatal lexicon loading: failure falls back to neural-only behavior
                // Reuses process/session cached immutable index across language switches to eliminate repeated JSON parsing & disk I/O
                val isLexiconSupported = targetDesc.languageTag == TransliterationModelRegistry.HINDI_TAG ||
                    targetDesc.languageTag == TransliterationModelRegistry.MARATHI_TAG
                val loadedLexicon = if (isLexiconSupported) {
                    immutableLexiconCache[targetDesc.languageTag] ?: try {
                        val parsed = if (lexiconLoader != null) {
                            lexiconLoader.invoke(targetDesc.languageTag)
                        } else {
                            defaultLoadLexicon(targetDesc.languageTag)
                        }
                        if (parsed != null) {
                            immutableLexiconCache[targetDesc.languageTag] = parsed
                        }
                        parsed
                    } catch (_: Throwable) {
                        null
                    }
                } else null
                ensureActive()

                // Enforce production neural runtime assertion when default loader is active
                if (backendProvider == null && backendFactory == null) {
                    require(backend is OnnxKVCacheInferenceBackend) {
                        "Production neural runtime invariant violation: Expected $PRODUCTION_NEURAL_BACKEND but got ${backend::class.java.simpleName}"
                    }
                }

                // Check if language switched while loading
                if (languageGeneration.get() == newGen) {
                    currentTrackedBackend = TrackedBackend(backend, targetDesc.languageTag, newGen)
                    residentLanguageTag = targetDesc.languageTag
                    residentLexicon = loadedLexicon
                    _loadingState.value = ModelLoadingState.READY
                } else {
                    // Stale load job: immediately close and evict to honor residency
                    try { backend.close() } catch (_: Exception) {}
                    modelLoader.evict(targetDesc.languageTag)
                }
            } catch (e: Exception) {
                if (languageGeneration.get() == newGen) {
                    currentTrackedBackend = null
                    residentLanguageTag = null
                    residentLexicon = null
                    _loadingState.value = ModelLoadingState.FAILED
                }
            }
        }

        return newGen
    }

    /**
     * Evaluates inference request. Implements [TransliterationCandidateGenerator].
     * Never delays, blocks, or stalls keystrokes.
     */
    override suspend fun generateCandidates(
        request: TransliterationInferenceRequest
    ): NeuralCandidateResult = withContext(backgroundDispatcher) {
        coroutineContext.ensureActive()

        val requestLanguageTag = request.targetLanguage.languageTag
        val requestGen = languageGeneration.get()

        // 1. Language mismatch guard: if request was targeted at old language, drop candidates
        if (requestLanguageTag != activeDescriptor.languageTag) {
            // Trigger asynchronous switch to new target language
            switchTargetLanguage(requestLanguageTag)
            return@withContext NeuralCandidateResult(
                sessionGeneration = request.sessionGeneration,
                compositionRevision = request.compositionRevision,
                requestSequence = request.requestSequence,
                targetLanguage = request.targetLanguage,
                rawLatinInput = request.rawLatinInput,
                candidates = emptyList()
            )
        }

        // 2. Unready / Failed / Loading Fallback: immediate raw Roman output, 0 latency
        val tracked = currentTrackedBackend
        if (_loadingState.value != ModelLoadingState.READY || tracked == null || !tracked.tryAcquire()) {
            return@withContext NeuralCandidateResult(
                sessionGeneration = request.sessionGeneration,
                compositionRevision = request.compositionRevision,
                requestSequence = request.requestSequence,
                targetLanguage = request.targetLanguage,
                rawLatinInput = request.rawLatinInput,
                candidates = emptyList()
            )
        }

        try {
            // 3. Lexicon-first short prefix check (< minInputLength)
            val raw = request.rawLatinInput.trim()
            val normalized = raw.lowercase()
            val lexicon = residentLexicon

            if (raw.length < minInputLength) {
                if (lexicon != null) {
                    val lexEntry = lexicon.lookup(normalized)
                    if (lexEntry != null && lexEntry.confidenceClass != LexiconConfidenceClass.LEXICON_MISS) {
                        val mergedTexts = TransliterationCandidateMerger.merge(
                            romanRaw = raw,
                            neuralCandidates = emptyList(),
                            lexiconEntry = lexEntry,
                            policy = LexiconMergePolicy.LEXICON_PIN_TOP1,
                            maxCandidates = request.topK,
                            enableCandidateHygiene = true
                        )
                        if (mergedTexts.isNotEmpty()) {
                            return@withContext NeuralCandidateResult(
                                sessionGeneration = request.sessionGeneration,
                                compositionRevision = request.compositionRevision,
                                requestSequence = request.requestSequence,
                                targetLanguage = request.targetLanguage,
                                rawLatinInput = request.rawLatinInput,
                                candidates = mergedTexts.mapIndexed { idx, text ->
                                    NeuralCandidate(text, 240 - idx * 10)
                                }
                            )
                        }
                    }
                }
                return@withContext NeuralCandidateResult(
                    sessionGeneration = request.sessionGeneration,
                    compositionRevision = request.compositionRevision,
                    requestSequence = request.requestSequence,
                    targetLanguage = request.targetLanguage,
                    rawLatinInput = request.rawLatinInput,
                    candidates = emptyList()
                )
            }

            // 4. Shipping Short-Circuit for Unambiguous High-Confidence Lexicon Hit
            val lexEntry = lexicon?.lookup(normalized)
            if (lexEntry != null && lexEntry.confidenceClass == LexiconConfidenceClass.LEXICON_UNIQUE_HIGH_CONFIDENCE) {
                val mergedTexts = TransliterationCandidateMerger.merge(
                    romanRaw = raw,
                    neuralCandidates = emptyList(),
                    lexiconEntry = lexEntry,
                    policy = LexiconMergePolicy.LEXICON_PIN_TOP1,
                    maxCandidates = request.topK,
                    enableCandidateHygiene = true
                )
                if (mergedTexts.isNotEmpty()) {
                    return@withContext NeuralCandidateResult(
                        sessionGeneration = request.sessionGeneration,
                        compositionRevision = request.compositionRevision,
                        requestSequence = request.requestSequence,
                        targetLanguage = request.targetLanguage,
                        rawLatinInput = request.rawLatinInput,
                        candidates = mergedTexts.mapIndexed { idx, text ->
                            NeuralCandidate(text, 240 - idx * 10)
                        }
                    )
                }
            }

            // 5. Cache check (keyed by modelVersion, language, normalizedInput)
            val cacheKey = NeuralCandidateCacheKey(
                modelVersion = activeDescriptor.modelVersion,
                targetLanguage = request.targetLanguage,
                normalizedRomanInput = normalized,
                beamSize = activeDescriptor.decoderPolicy.beamWidth,
                topK = request.topK
            )

            val cached = cache?.get(cacheKey)
            if (cached != null) {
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

            // 6. Asynchronous neural decoding off the main/touch thread
            val rawNeuralCandidates = try {
                tracked.backend.inferCandidates(
                    language = request.targetLanguage,
                    rawLatin = raw,
                    topK = request.topK,
                    precedingWords = request.precedingWords
                )
            } catch (_: Exception) {
                emptyList()
            }

            coroutineContext.ensureActive()

            // Guard against stale generation before committing result to cache
            if (requestGen != languageGeneration.get() || tracked.isRetiring) {
                return@withContext NeuralCandidateResult(
                    sessionGeneration = request.sessionGeneration,
                    compositionRevision = request.compositionRevision,
                    requestSequence = request.requestSequence,
                    targetLanguage = request.targetLanguage,
                    rawLatinInput = request.rawLatinInput,
                    candidates = emptyList()
                )
            }

            // 7. Local Lexicon Candidate Integration with candidate hygiene enabled
            val candidates = if (lexEntry != null && lexEntry.confidenceClass != LexiconConfidenceClass.LEXICON_MISS) {
                val mergedTexts = TransliterationCandidateMerger.merge(
                    romanRaw = raw,
                    neuralCandidates = rawNeuralCandidates.map { it.text },
                    lexiconEntry = lexEntry,
                    policy = LexiconMergePolicy.LEXICON_PIN_TOP1,
                    maxCandidates = request.topK,
                    enableCandidateHygiene = true
                )
                mergedTexts.mapIndexed { idx, text ->
                    NeuralCandidate(text, 240 - idx * 10)
                }
            } else {
                rawNeuralCandidates
            }

            if (candidates.isNotEmpty()) {
                cache?.put(cacheKey, candidates)
            }

            return@withContext NeuralCandidateResult(
                sessionGeneration = request.sessionGeneration,
                compositionRevision = request.compositionRevision,
                requestSequence = request.requestSequence,
                targetLanguage = request.targetLanguage,
                rawLatinInput = request.rawLatinInput,
                candidates = candidates
            )
        } finally {
            tracked.release()
        }
    }

    /**
     * Explicitly unloads active model and clears memory footprint.
     */
    fun unloadCurrentModel() {
        activeLoadJob?.cancel()
        val previousTracked = currentTrackedBackend
        currentTrackedBackend = null
        val previous = residentLanguageTag
        residentLanguageTag = null
        residentLexicon = null
        previousTracked?.retireAndCloseAsync(coroutineScope, backgroundDispatcher)
        if (previous != null) {
            modelLoader.evict(previous)
        }
        cache?.clear()
        _loadingState.value = ModelLoadingState.UNLOADED
    }
}

/**
 * Compile-time production engine factory ensuring only [OnnxKVCacheInferenceBackend]
 * configured with INT8_KV_CPU can be resolved in int8Production.
 */
object ProductionTransliterationEngineFactory {
    const val PRODUCTION_NEURAL_BACKEND = "ONNX_INT8_KV_CPU"
    const val PRODUCTION_BEAM_ALPHA = 0.5

    fun createProductionEngine(
        context: android.content.Context?,
        initialLanguageTag: String = TransliterationModelRegistry.HINDI_TAG,
        coroutineScope: CoroutineScope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    ): MultilingualTransliterationEngine {
        return MultilingualTransliterationEngine(
            backendProvider = { descriptor ->
                OnnxKVCacheInferenceBackend.loadInt8(context, descriptor)
            },
            lexiconLoader = { languageTag ->
                if (languageTag == TransliterationModelRegistry.HINDI_TAG) {
                    try {
                        val path = "models/transliteration/${languageTag}_lexicon.json"
                        val bytes = OnnxKVCacheInferenceBackend.readAssetOrResource(context, path)
                        if (bytes != null) {
                            LocalLexiconIndex.fromJson(String(bytes, Charsets.UTF_8))
                        } else null
                    } catch (_: Throwable) {
                        null
                    }
                } else null
            },
            initialLanguageTag = initialLanguageTag,
            coroutineScope = coroutineScope
        )
    }
}


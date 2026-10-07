package com.aeris.runtime.transliteration

/**
 * Runtime lifecycle states for on-device neural transliteration models.
 */
enum class ModelLoadingState {
    /**
     * Model weights are not present in process memory.
     */
    UNLOADED,

    /**
     * Model weights are currently being read/deserialized in background.
     */
    LOADING,

    /**
     * Model is resident in memory and ready for active inference.
     */
    READY,

    /**
     * Model failed to load (corrupt bytes, missing asset, or OOM); fallback is active.
     */
    FAILED
}

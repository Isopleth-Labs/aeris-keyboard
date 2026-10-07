package com.aeris.runtime.transliteration

/**
 * Sealed runtime-safe abstraction for model weight locations.
 * Prevents desktop filesystem paths from leaking into the Android runtime contract.
 */
sealed class RuntimeModelSource {
    /**
     * Model packaged inside Android assets/resources.
     * @param relativePath Relative asset path (e.g. "models/transliteration/hi-IN.params").
     */
    data class Asset(val relativePath: String) : RuntimeModelSource()

    /**
     * Future-compatible local file path (e.g. app internal storage directory).
     * @param absolutePath Absolute filesystem path.
     */
    data class File(val absolutePath: String) : RuntimeModelSource()
}

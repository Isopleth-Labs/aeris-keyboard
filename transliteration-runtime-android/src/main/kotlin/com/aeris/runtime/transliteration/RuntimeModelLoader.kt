package com.aeris.runtime.transliteration

import android.content.Context
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/**
 * Result of loading and verifying a runtime model artifact.
 */
data class ModelLoadResult(
    val languageTag: String,
    val bytesLoaded: Int,
    val verifiedSha256: String,
    val loadDurationMs: Double,
    val isColdLoad: Boolean,
    val success: Boolean,
    val errorMessage: String? = null
)

/**
 * Responsible for loading, reading, and verifying model parameter bytes from
 * [RuntimeModelSource] assets or filesystem storage off the main thread.
 */
open class RuntimeModelLoader(
    private val context: Context? = null
) {
    private val loadedModelCache = mutableMapOf<String, ByteArray>()

    /**
     * Loads raw model bytes from the given [descriptor], verifying the physical SHA-256 hash.
     * Throws [IllegalStateException] if byte verification fails or file is not found.
     */
    open fun loadAndVerify(
        descriptor: TransliterationModelDescriptor,
        forceCold: Boolean = false
    ): Pair<ByteArray, ModelLoadResult> {
        val t0 = System.nanoTime()
        val isCold = forceCold || !loadedModelCache.containsKey(descriptor.languageTag)

        if (!forceCold && loadedModelCache.containsKey(descriptor.languageTag)) {
            val cachedBytes = loadedModelCache[descriptor.languageTag]!!
            val dtMs = (System.nanoTime() - t0) / 1_000_000.0
            return cachedBytes to ModelLoadResult(
                languageTag = descriptor.languageTag,
                bytesLoaded = cachedBytes.size,
                verifiedSha256 = descriptor.modelSha256,
                loadDurationMs = dtMs,
                isColdLoad = false,
                success = true
            )
        }

        val inputStream = openStream(descriptor.modelSource)
            ?: throw IllegalStateException("Cannot locate model artifact for source: ${descriptor.modelSource}")

        val bytes = inputStream.use { it.readBytes() }
        val digest = MessageDigest.getInstance("SHA-256")
        val actualSha256 = digest.digest(bytes).joinToString("") { "%02x".format(it) }

        if (!actualSha256.equals(descriptor.modelSha256, ignoreCase = true)) {
            throw IllegalStateException(
                "Model integrity verification failed for ${descriptor.languageTag}: " +
                    "expected ${descriptor.modelSha256} but got $actualSha256"
            )
        }

        loadedModelCache[descriptor.languageTag] = bytes
        val dtMs = (System.nanoTime() - t0) / 1_000_000.0

        return bytes to ModelLoadResult(
            languageTag = descriptor.languageTag,
            bytesLoaded = bytes.size,
            verifiedSha256 = actualSha256,
            loadDurationMs = dtMs,
            isColdLoad = isCold,
            success = true
        )
    }

    /**
     * Evicts a model from cache to enforce residency bounds.
     */
    fun evict(languageTag: String) {
        loadedModelCache.remove(languageTag)
    }

    /**
     * Clears all cached model bytes.
     */
    fun clearCache() {
        loadedModelCache.clear()
    }

    private fun openStream(source: RuntimeModelSource): InputStream? {
        return when (source) {
            is RuntimeModelSource.Asset -> {
                // Try Android AssetManager first if context is available
                if (context != null) {
                    try {
                        return context.assets.open(source.relativePath)
                    } catch (_: Exception) {}
                }
                // Try classpath (e.g. "assets/models/transliteration/hi-IN.params")
                val classLoader = javaClass.classLoader
                val cpStream = classLoader?.getResourceAsStream("assets/" + source.relativePath)
                    ?: classLoader?.getResourceAsStream(source.relativePath)
                if (cpStream != null) return cpStream

                // Try local filesystem paths for JVM unit tests / dev environments
                val candidateFiles = listOf(
                    File("transliteration-runtime-android/src/main/assets", source.relativePath),
                    File("src/main/assets", source.relativePath),
                    File("../transliteration-runtime-android/src/main/assets", source.relativePath)
                )
                for (f in candidateFiles) {
                    if (f.exists() && f.isFile) {
                        return f.inputStream()
                    }
                }
                null
            }
            is RuntimeModelSource.File -> {
                val f = File(source.absolutePath)
                if (f.exists() && f.isFile) f.inputStream() else null
            }
        }
    }
}

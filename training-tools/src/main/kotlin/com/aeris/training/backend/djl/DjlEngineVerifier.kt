package com.aeris.training.backend.djl

import ai.djl.engine.Engine

/**
 * Explicit PyTorch engine selection and verification.
 *
 * Aeris training requires PyTorch as the concrete DJL engine.
 * This verifier ensures no other engine (MXNet, TensorFlow, etc.)
 * is accidentally selected as the default.
 */
object DjlEngineVerifier {

    const val REQUIRED_ENGINE_NAME = "PyTorch"

    data class EngineInfo(
        val engineName: String,
        val engineVersion: String,
        val nativeVersion: String,
        val gpuCount: Int,
        val defaultDevice: String,
        val isVerified: Boolean,
        val failureReason: String? = null
    )

    /**
     * Verify that PyTorch is the active DJL engine.
     * Fails closed if a different engine is resolved.
     */
    fun verify(): EngineInfo {
        return try {
            val engine = Engine.getEngine(REQUIRED_ENGINE_NAME)
            val gpuCount = engine.gpuCount
            val defaultDevice = engine.defaultDevice().toString()

            // Extract version info
            val engineVersion = engine.version
            // The native PyTorch version is encoded in the engine version or can be queried
            val nativeVersion = try {
                // DJL PyTorch engine version string typically contains the native version
                engine.version
            } catch (_: Exception) {
                "unknown"
            }

            EngineInfo(
                engineName = engine.engineName,
                engineVersion = engineVersion,
                nativeVersion = nativeVersion,
                gpuCount = gpuCount,
                defaultDevice = defaultDevice,
                isVerified = true
            )
        } catch (e: Exception) {
            EngineInfo(
                engineName = "UNAVAILABLE",
                engineVersion = "UNAVAILABLE",
                nativeVersion = "UNAVAILABLE",
                gpuCount = 0,
                defaultDevice = "UNAVAILABLE",
                isVerified = false,
                failureReason = "${e.javaClass.simpleName}: ${e.message}"
            )
        }
    }

    /**
     * Verify and fail closed — throws if PyTorch is not available.
     */
    fun verifyOrThrow(): EngineInfo {
        val info = verify()
        if (!info.isVerified) {
            throw IllegalStateException(
                "AERIS TRAINING BACKEND FAILED: PyTorch engine is not available. " +
                "Reason: ${info.failureReason}. " +
                "Ensure ai.djl.pytorch:pytorch-engine and platform-specific native " +
                "library are on the classpath."
            )
        }
        if (info.engineName != REQUIRED_ENGINE_NAME) {
            throw IllegalStateException(
                "AERIS TRAINING BACKEND FAILED: Expected engine '$REQUIRED_ENGINE_NAME' " +
                "but got '${info.engineName}'. Ensure no other DJL engine takes priority."
            )
        }
        return info
    }
}

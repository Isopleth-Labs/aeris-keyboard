package com.aeris.training.backend.djl

import java.io.File

/**
 * Manages the native AMD Windows (PyTorch 2.11.0 / TheRock / gfx1031) runtime environment.
 *
 * Ensures proper library search path and preloads critical ROCm / PyTorch HIP libraries
 * so that both CPU execution and AMD GPU execution (Device.gpu(0)) function deterministically
 * without requiring Python or manual environment manipulation.
 */
object AmdNativeRuntime {

    private var preloaded = false
    private var isAmdRuntime = false

    @Synchronized
    fun ensureLoaded() {
        if (preloaded) return

        // Only activate AMD native runtime if running under amd_windows profile or explicit system property
        val flavor = System.getProperty("PYTORCH_FLAVOR")
        val nativeLibDir = System.getProperty("ai.djl.pytorch.native_lib_dir")
        val isAmdExplicit = flavor == "rocm" || !nativeLibDir.isNullOrBlank() || System.getenv("AERIS_AMD_RUNTIME") == "1"

        if (!isAmdExplicit) {
            System.setProperty("ai.djl.offline", "true")
            preloaded = true
            return
        }

        // Resolve runtime bin directory
        val runtimeBin = resolveRuntimeBin()
        if (runtimeBin != null && runtimeBin.exists() && runtimeBin.isDirectory) {
            // Fail closed if source wheel archives, extracted runtime, or JNI identities are tampered/corrupt
            AmdArtifactProvenanceVerifier.verifyOrThrow()

            if (System.getProperty("PYTORCH_LIBRARY_PATH").isNullOrBlank()) {
                System.setProperty("PYTORCH_LIBRARY_PATH", runtimeBin.absolutePath)
            }

            val preloadLibs = listOf(
                "amdhip64_7.dll",
                "rocm_kpack.dll",
                "c10.dll",
                "c10_hip.dll",
                "torch_cpu.dll",
                "torch_hip.dll"
            )

            for (lib in preloadLibs) {
                val f = File(runtimeBin, lib)
                if (f.exists()) {
                    try {
                        System.load(f.absolutePath)
                    } catch (t: Throwable) {
                        System.err.println("AmdNativeRuntime warning: could not preload ${f.name}: ${t.message}")
                    }
                }
            }
            isAmdRuntime = true
        }

        System.setProperty("ai.djl.offline", "true")
        preloaded = true
    }

    fun isAmdRuntimeActive(): Boolean {
        ensureLoaded()
        return isAmdRuntime
    }

    fun resolveRuntimeBin(): File? {
        val sysProp = System.getProperty("PYTORCH_LIBRARY_PATH")
        if (!sysProp.isNullOrBlank()) {
            val f = File(sysProp)
            if (f.exists()) return f
        }

        val envProp = System.getenv("PYTORCH_LIBRARY_PATH")
        if (!envProp.isNullOrBlank()) {
            val f = File(envProp)
            if (f.exists()) return f
        }

        val candidates = listOf(
            File("training/spike/runtime/bin"),
            File("../training/spike/runtime/bin"),
            File("../../training/spike/runtime/bin")
        )

        for (cand in candidates) {
            if (File(cand, "torch_hip.dll").exists()) {
                return cand.canonicalFile
            }
        }

        return null
    }
}

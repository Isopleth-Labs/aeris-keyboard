package com.aeris.training.backend

import com.aeris.training.model.TransformerConfig
import kotlinx.serialization.Serializable
import java.io.File

enum class TeacherCompatibilityState {
    PASS,
    BLOCKED_UNSUPPORTED_ARTIFACT,
    BLOCKED_BACKEND_INCOMPATIBLE
}

data class BackendCapabilities(
    val backendName: String,
    val isConcrete: Boolean,
    val supportsCuda: Boolean,
    val supportsMixedPrecision: Boolean,
    val supportsBackward: Boolean,
    val supportsOptimizerStep: Boolean,
    val supportsCheckpointing: Boolean,
    val supportsResumeCheckpoint: Boolean,
    val engineName: String = "",
    val engineVersion: String = "",
    val nativeVersion: String = ""
)

/**
 * JVM-owned training step result — no live native tensor references escape.
 * All NDArrays are created, used, and closed within the backend's child NDManager scope.
 */
data class TrainingStepResult(
    val loss: Float,
    val validTokenCount: Long,
    val gradientNorm: Float,
    val learningRate: Double,
    // Timing breakdown (ms)
    val batchPreparationMs: Long,
    val forwardMs: Long,
    val lossComputationMs: Long,
    val backwardMs: Long,
    val optimizerStepMs: Long,
    val totalStepMs: Long,
    // Step metadata
    val globalStep: Long,
    val isFinite: Boolean
)

/**
 * JVM-owned evaluation result — no live native tensor references.
 */
data class EvaluationResult(
    val loss: Float,
    val validTokenCount: Long,
    val isFinite: Boolean,
    val evaluationMs: Long
)

/**
 * Backend abstraction contract for concrete JVM/native ML engines.
 *
 * Contract invariants:
 * - [trainBatch] owns a child NDManager scope: all native tensors are created, used, and
 *   closed within that scope. No live NDArray references escape.
 * - Concrete implementations must verify engine identity and fail closed if the active
 *   engine is not the expected one.
 * - Fake/mock backends are prohibited from marking GPU preflight as PASS.
 */
interface TrainingBackend : AutoCloseable {
    val capabilities: BackendCapabilities

    /**
     * Initialize the backend: create engine, NDManager, model block, optimizer.
     * @param config Model architecture configuration
     * @param device "cpu" or "gpu" / "gpu:0"
     * @param seed Deterministic seed for reproducibility
     * @param learningRate Initial optimizer learning rate
     * @param studentPadTokenId PAD token ID from governed vocabulary (NOT hardcoded)
     */
    fun initialize(
        config: TransformerConfig,
        device: String,
        seed: Long,
        learningRate: Double,
        studentPadTokenId: Int
    )

    /**
     * Execute one complete training step:
     *   child NDManager → batch tensors → forward → loss → backward → optimizer step
     *   → copy scalars → close child scope
     *
     * Returns JVM-owned scalar/statistical data only.
     */
    fun trainBatch(batch: TrainingBatch): TrainingStepResult

    /**
     * Evaluate a batch without gradient tracking.
     * Returns loss and valid token count.
     */
    fun evaluateBatch(batch: TrainingBatch): EvaluationResult

    /**
     * Save model weights only (no optimizer/scheduler state).
     * Suitable for inference deployment.
     */
    fun saveModelCheckpoint(file: File)

    /**
     * Load model weights only.
     */
    fun loadModelCheckpoint(file: File)

    /**
     * Save full training resume checkpoint:
     * model state, optimizer state, scheduler state, global step, epoch,
     * random seed/state, mixture sampler state, training config hash,
     * dataset hashes, tokenizer hashes.
     */
    fun saveResumeCheckpoint(file: File, metadata: ResumeCheckpointMetadata)

    /**
     * Load full training resume checkpoint.
     * @return Restored metadata for caller to resume training loop state.
     */
    fun loadResumeCheckpoint(file: File): ResumeCheckpointMetadata

    /** Current global step counter. */
    val globalStep: Long
}

/**
 * Metadata stored alongside a resume checkpoint for exact training continuation.
 */
@Serializable
data class ResumeCheckpointMetadata(
    val checkpointType: String = "TRAINING_RESUME_CHECKPOINT",
    val resumeStatus: String = "FULL", // "FULL" or "PARTIAL"
    val globalStep: Long,
    val epoch: Int,
    val randomSeed: Long,
    val rngState: String = "",
    val datasetShuffleState: String = "",
    val mixtureSamplerState: String, // Serialized sampler state
    val learningRate: Double,
    val optimizerType: String = "AerisCheckpointableAdam",
    val optimizerManifestFile: String = "optimizer_manifest.json",
    val optimizerTensorsFile: String = "optimizer_tensors.ndlist",
    val trainingConfigHash: String,
    val datasetHashes: Map<String, String>,
    val arrowCacheHashes: Map<String, String> = emptyMap(),
    val tokenizerHash: String,
    val modelArchitectureHash: String = ""
)

object TeacherJvmCompatibilityGate {

    fun evaluateTeacherArtifact(artifactFile: File): TeacherCompatibilityState {
        if (!artifactFile.exists()) {
            return TeacherCompatibilityState.BLOCKED_UNSUPPORTED_ARTIFACT
        }
        // PyTorch .pt files require native LibTorch / DJL JNI bindings
        // Check if PyTorch C++ / LibTorch native runtime is available on the JVM classpath
        return try {
            Class.forName("ai.djl.pytorch.engine.PtEngine")
            // If class exists, check if native library loads
            TeacherCompatibilityState.PASS
        } catch (e: ClassNotFoundException) {
            // Native backend is not yet attached to JVM classpath
            TeacherCompatibilityState.BLOCKED_BACKEND_INCOMPATIBLE
        } catch (t: Throwable) {
            TeacherCompatibilityState.BLOCKED_UNSUPPORTED_ARTIFACT
        }
    }
}

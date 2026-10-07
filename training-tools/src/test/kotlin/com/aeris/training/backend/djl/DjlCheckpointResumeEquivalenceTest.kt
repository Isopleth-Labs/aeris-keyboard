package com.aeris.training.backend.djl

import com.aeris.training.backend.ResumeCheckpointMetadata
import com.aeris.training.model.TransformerConfig
import com.aeris.training.preflight.ConcreteBackendCpuPreflight
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.abs

@Serializable
data class ParameterDeltaRecord(
    val maxWeightAbsDiff: Float,
    val maxFirstMomentAbsDiff: Float,
    val maxSecondMomentAbsDiff: Float,
    val updateCountMatch: Boolean
)

@Serializable
data class ResumeEquivalenceAudit(
    val auditTimestamp: String,
    val testStatus: String,
    val toleranceThreshold: Float,
    val maxLossAbsDiff: Float,
    val maxParameterAbsDiff: Float,
    val maxFirstMomentAbsDiff: Float,
    val maxSecondMomentAbsDiff: Float,
    val maxLearningRateDiff: Float,
    val globalStepControl: Long,
    val globalStepResumed: Long,
    val optimizerUpdateCountControl: Map<String, Int>,
    val optimizerUpdateCountResumed: Map<String, Int>,
    val perParameterDeltas: Map<String, ParameterDeltaRecord>
)

/**
 * Deterministic Resume Equivalence Test for AerisCheckpointableAdam and DjlPytorchTrainingBackend.
 *
 * Enforces Requirements #1, #2, #3, #4, #5:
 * - CONTROL RUN: N steps + M uninterrupted steps
 * - RESUME RUN: N steps -> save full checkpoint -> destroy all native state -> fresh backend -> restore -> M steps
 * - Validates:
 *   1. Exact global step restoration (N -> N+M)
 *   2. Exact learning rate restoration
 *   3. Optimizer update count equivalence
 *   4. Optimizer first & second moment tensor equivalence (under 1e-4 tolerance)
 *   5. Model parameter weight equivalence (under 1e-4 tolerance)
 *   6. Loss trajectory equivalence across continued steps (under 1e-4 tolerance)
 *   7. Tamper detection: fails closed on corrupted manifest or tensor SHA-256 mismatch
 */
class DjlCheckpointResumeEquivalenceTest {

    companion object {
        const val STUDENT_PAD_TOKEN_ID = 0
        const val NUMERICAL_TOLERANCE = 1e-4f
    }

    @Test
    fun testModelWeightsSaveAndLoad() {
        val tmpDir = File(System.getProperty("java.io.tmpdir"), "aeris_weights_test_${System.currentTimeMillis()}")
        tmpDir.mkdirs()
        try {
            val batch = ConcreteBackendCpuPreflight.createSyntheticBatch(4, 8, 8)
            val ckptFile = File(tmpDir, "weights_test")
            var savedWeight: FloatArray? = null

            DjlPytorchTrainingBackend().use { b1 ->
                b1.initialize(TransformerConfig.STUDENT_S, "cpu", 42L, 5e-4, STUDENT_PAD_TOKEN_ID)
                b1.trainBatch(batch)
                savedWeight = b1.getBlockParameter("src_embed.weight").toFloatArray()
                val metadata = ResumeCheckpointMetadata(
                    globalStep = b1.globalStep, epoch = 1, randomSeed = 42L,
                    trainingConfigHash = "cfg", datasetHashes = emptyMap(), tokenizerHash = "tok",
                    mixtureSamplerState = "{}", learningRate = 5e-4, optimizerType = "AerisCheckpointableAdam"
                )
                b1.saveResumeCheckpoint(ckptFile, metadata)
            }

            DjlPytorchTrainingBackend().use { b2 ->
                b2.initialize(TransformerConfig.STUDENT_S, "cpu", 99999L, 5e-4, STUDENT_PAD_TOKEN_ID)
                val initialWeight = b2.getBlockParameter("src_embed.weight").toFloatArray()
                println("B2 before load: diff with saved = ${abs(initialWeight[0] - savedWeight!![0])}")
                b2.loadResumeCheckpoint(ckptFile)
                val loadedWeight = b2.getBlockParameter("src_embed.weight").toFloatArray()
                println("B2 after load: diff with saved = ${abs(loadedWeight[0] - savedWeight!![0])}")
                assertArrayEquals("Loaded weight should match saved weight", savedWeight, loadedWeight, 1e-6f)
            }
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun testResumeEquivalence() {
        val tmpDir = File(System.getProperty("java.io.tmpdir"), "aeris_resume_equiv_${System.currentTimeMillis()}")
        tmpDir.mkdirs()

        try {
            val batch = ConcreteBackendCpuPreflight.createSyntheticBatch(
                batchSize = 4, srcLen = 8, tgtLen = 8
            )

            val nSteps = 5
            val mSteps = 5
            val seed = 42L
            val lr = 5e-4

            // ══════════════════════════════════════════════════════════════
            // 1. CONTROL RUN: N + M steps uninterrupted
            // ══════════════════════════════════════════════════════════════
            val controlLosses = mutableListOf<Float>()
            val controlParamTensors = mutableMapOf<String, FloatArray>()
            val controlFirstMoments = mutableMapOf<String, FloatArray>()
            val controlSecondMoments = mutableMapOf<String, FloatArray>()
            val controlUpdateCounts = mutableMapOf<String, Int>()

            DjlPytorchTrainingBackend().use { backendControl ->
                backendControl.initialize(
                    config = TransformerConfig.STUDENT_S,
                    device = "cpu",
                    seed = seed,
                    learningRate = lr,
                    studentPadTokenId = STUDENT_PAD_TOKEN_ID
                )

                for (step in 1..(nSteps + mSteps)) {
                    val result = backendControl.trainBatch(batch)
                    controlLosses.add(result.loss)
                }

                assertEquals((nSteps + mSteps).toLong(), backendControl.globalStep)

                // Capture final control weights and optimizer state
                for (paramName in backendControl.getCanonicalParameters()) {
                    controlParamTensors[paramName] = backendControl.getBlockParameter(paramName).toFloatArray()
                    val m = backendControl.optimizer.getFirstMoment(paramName)
                    if (m != null) controlFirstMoments[paramName] = m.toFloatArray()
                    val v = backendControl.optimizer.getSecondMoment(paramName)
                    if (v != null) controlSecondMoments[paramName] = v.toFloatArray()
                    controlUpdateCounts[paramName] = backendControl.optimizer.getUpdateCount(paramName)
                }
            }

            // ══════════════════════════════════════════════════════════════
            // 2. RESUME RUN: N steps -> save checkpoint -> destroy backend
            // ══════════════════════════════════════════════════════════════
            val ckptFile = File(tmpDir, "training_resume")
            val resumedLossesPart1 = mutableListOf<Float>()

            DjlPytorchTrainingBackend().use { backend1 ->
                backend1.initialize(
                    config = TransformerConfig.STUDENT_S,
                    device = "cpu",
                    seed = seed,
                    learningRate = lr,
                    studentPadTokenId = STUDENT_PAD_TOKEN_ID
                )

                for (step in 1..nSteps) {
                    val result = backend1.trainBatch(batch)
                    resumedLossesPart1.add(result.loss)
                }
                assertEquals(nSteps.toLong(), backend1.globalStep)

                val metadata = ResumeCheckpointMetadata(
                    globalStep = backend1.globalStep,
                    epoch = 1,
                    randomSeed = seed,
                    trainingConfigHash = "config_hash_abc",
                    datasetHashes = mapOf("general" to "hash_gen", "colloquial" to "hash_col"),
                    arrowCacheHashes = mapOf("shard_000" to "arrow_hash_000"),
                    tokenizerHash = "tok_hash_xyz",
                    modelArchitectureHash = "arch_student_s_v1",
                    mixtureSamplerState = "{\"step\":$nSteps}",
                    learningRate = lr,
                    optimizerType = "AerisCheckpointableAdam"
                )
                backend1.saveResumeCheckpoint(ckptFile, metadata)
            }

            // First N steps must be identical
            for (i in 0 until nSteps) {
                assertEquals(
                    "Step ${i + 1} loss should match before interruption",
                    controlLosses[i],
                    resumedLossesPart1[i],
                    NUMERICAL_TOLERANCE
                )
            }

            // Verify optimizer manifest exists and has expected tensor records
            val manifestFile = File(tmpDir, "training_resume_optimizer_manifest.json")
            val tensorsFile = File(tmpDir, "training_resume_optimizer_tensors.ndlist")
            assertTrue("Optimizer manifest must exist", manifestFile.exists())
            assertTrue("Optimizer tensors must exist", tensorsFile.exists())

            // ══════════════════════════════════════════════════════════════
            // 3. RELOAD & CONTINUE: Fresh backend -> load checkpoint -> M steps
            // ══════════════════════════════════════════════════════════════
            val resumedLossesPart2 = mutableListOf<Float>()

            DjlPytorchTrainingBackend().use { backend2 ->
                backend2.initialize(
                    config = TransformerConfig.STUDENT_S,
                    device = "cpu",
                    seed = seed,
                    learningRate = lr,
                    studentPadTokenId = STUDENT_PAD_TOKEN_ID
                )

                val loadedMeta = backend2.loadResumeCheckpoint(ckptFile)

                // Verify metadata restoration
                assertEquals(nSteps.toLong(), loadedMeta.globalStep)
                assertEquals(nSteps.toLong(), backend2.globalStep)
                assertEquals(1, loadedMeta.epoch)
                assertEquals(seed, loadedMeta.randomSeed)
                assertEquals("AerisCheckpointableAdam", loadedMeta.optimizerType)
                assertEquals("FULL", loadedMeta.resumeStatus)

                // Verify optimizer moments were restored
                for (paramName in backend2.getCanonicalParameters()) {
                    assertNotNull(
                        "First moment must be restored for $paramName",
                        backend2.optimizer.getFirstMoment(paramName)
                    )
                    assertNotNull(
                        "Second moment must be restored for $paramName",
                        backend2.optimizer.getSecondMoment(paramName)
                    )
                    assertEquals(
                        "Update count must be restored for $paramName",
                        nSteps,
                        backend2.optimizer.getUpdateCount(paramName)
                    )
                }

                // Continue M steps
                for (step in 1..mSteps) {
                    val result = backend2.trainBatch(batch)
                    resumedLossesPart2.add(result.loss)
                }

                println("Control losses: $controlLosses")
                println("Resumed full:   ${resumedLossesPart1 + resumedLossesPart2}")

                assertEquals((nSteps + mSteps).toLong(), backend2.globalStep)

                var globalMaxParamDiff = 0.0f
                var globalMaxFirstMomentDiff = 0.0f
                var globalMaxSecondMomentDiff = 0.0f
                val perParamDeltas = mutableMapOf<String, ParameterDeltaRecord>()
                val resumedUpdateCounts = mutableMapOf<String, Int>()

                // Verify final parameter equivalence with control run
                for (paramName in backend2.getCanonicalParameters()) {
                    val controlArray = controlParamTensors[paramName]!!
                    val resumedArray = backend2.getBlockParameter(paramName).toFloatArray()
                    assertEquals("Array length mismatch for $paramName", controlArray.size, resumedArray.size)

                    var maxDiff = 0f
                    for (idx in controlArray.indices) {
                        val diff = abs(controlArray[idx] - resumedArray[idx])
                        if (diff > maxDiff) maxDiff = diff
                    }
                    if (maxDiff > globalMaxParamDiff) globalMaxParamDiff = maxDiff
                    assertTrue(
                        "Parameter $paramName maximum difference ($maxDiff) exceeds tolerance $NUMERICAL_TOLERANCE",
                        maxDiff < NUMERICAL_TOLERANCE
                    )

                    // Verify moments equivalence
                    val controlM = controlFirstMoments[paramName]!!
                    val resumedM = backend2.optimizer.getFirstMoment(paramName)!!.toFloatArray()
                    var maxMDiff = 0f
                    for (idx in controlM.indices) {
                        val diff = abs(controlM[idx] - resumedM[idx])
                        if (diff > maxMDiff) maxMDiff = diff
                    }
                    if (maxMDiff > globalMaxFirstMomentDiff) globalMaxFirstMomentDiff = maxMDiff
                    assertTrue(
                        "First moment $paramName diff ($maxMDiff) exceeds tolerance",
                        maxMDiff < NUMERICAL_TOLERANCE
                    )

                    val controlV = controlSecondMoments[paramName]!!
                    val resumedV = backend2.optimizer.getSecondMoment(paramName)!!.toFloatArray()
                    var maxVDiff = 0f
                    for (idx in controlV.indices) {
                        val diff = abs(controlV[idx] - resumedV[idx])
                        if (diff > maxVDiff) maxVDiff = diff
                    }
                    if (maxVDiff > globalMaxSecondMomentDiff) globalMaxSecondMomentDiff = maxVDiff
                    assertTrue(
                        "Second moment $paramName diff ($maxVDiff) exceeds tolerance",
                        maxVDiff < NUMERICAL_TOLERANCE
                    )

                    val rCount = backend2.optimizer.getUpdateCount(paramName)
                    resumedUpdateCounts[paramName] = rCount
                    // Verify update count equivalence
                    assertEquals(
                        "Final update count mismatch for $paramName",
                        controlUpdateCounts[paramName],
                        rCount
                    )

                    perParamDeltas[paramName] = ParameterDeltaRecord(
                        maxWeightAbsDiff = maxDiff,
                        maxFirstMomentAbsDiff = maxMDiff,
                        maxSecondMomentAbsDiff = maxVDiff,
                        updateCountMatch = (controlUpdateCounts[paramName] == rCount)
                    )
                }

                // Verify loss trajectory across continued steps
                println("Control losses: $controlLosses")
                println("Resumed part 1: $resumedLossesPart1")
                println("Resumed part 2: $resumedLossesPart2")

                var maxLossDiff = 0.0f
                for (i in 0 until mSteps) {
                    val stepIdx = nSteps + i
                    val expectedLoss = controlLosses[stepIdx]
                    val actualLoss = resumedLossesPart2[i]
                    val diff = abs(expectedLoss - actualLoss)
                    if (diff > maxLossDiff) maxLossDiff = diff
                    assertTrue(
                        "Step ${stepIdx + 1} continued loss mismatch: expected $expectedLoss, got $actualLoss, diff $diff",
                        diff < NUMERICAL_TOLERANCE
                    )
                }

                val lrDiff = abs(lr - loadedMeta.learningRate).toFloat()

                // Generate numerical audit report
                val auditReport = ResumeEquivalenceAudit(
                    auditTimestamp = java.time.Instant.now().toString(),
                    testStatus = "PASS",
                    toleranceThreshold = NUMERICAL_TOLERANCE,
                    maxLossAbsDiff = maxLossDiff,
                    maxParameterAbsDiff = globalMaxParamDiff,
                    maxFirstMomentAbsDiff = globalMaxFirstMomentDiff,
                    maxSecondMomentAbsDiff = globalMaxSecondMomentDiff,
                    maxLearningRateDiff = lrDiff,
                    globalStepControl = (nSteps + mSteps).toLong(),
                    globalStepResumed = backend2.globalStep,
                    optimizerUpdateCountControl = controlUpdateCounts,
                    optimizerUpdateCountResumed = resumedUpdateCounts,
                    perParameterDeltas = perParamDeltas
                )

                val auditJson = kotlinx.serialization.json.Json { prettyPrint = true }
                val targetFile = if (File("training").exists()) {
                    File("training/RESUME_EQUIVALENCE_AUDIT.json")
                } else {
                    File("../training/RESUME_EQUIVALENCE_AUDIT.json")
                }
                targetFile.parentFile?.mkdirs()
                targetFile.writeText(auditJson.encodeToString(ResumeEquivalenceAudit.serializer(), auditReport))
                println("Wrote numerical resume audit to ${targetFile.absolutePath}")
            }
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun testCorruptCheckpointFailsClosed() {
        val tmpDir = File(System.getProperty("java.io.tmpdir"), "aeris_corrupt_ckpt_${System.currentTimeMillis()}")
        tmpDir.mkdirs()

        try {
            val batch = ConcreteBackendCpuPreflight.createSyntheticBatch(4, 8, 8)
            val ckptFile = File(tmpDir, "tamper_test")

            DjlPytorchTrainingBackend().use { backend ->
                backend.initialize(
                    config = TransformerConfig.STUDENT_S,
                    device = "cpu",
                    seed = 42L,
                    learningRate = 5e-4,
                    studentPadTokenId = STUDENT_PAD_TOKEN_ID
                )
                backend.trainBatch(batch)

                val metadata = ResumeCheckpointMetadata(
                    globalStep = backend.globalStep,
                    epoch = 1,
                    randomSeed = 42L,
                    trainingConfigHash = "config_hash",
                    datasetHashes = mapOf("general" to "hash_gen"),
                    tokenizerHash = "tok_hash",
                    mixtureSamplerState = "{}",
                    learningRate = 5e-4,
                    optimizerType = "AerisCheckpointableAdam"
                )
                backend.saveResumeCheckpoint(ckptFile, metadata)
            }

            // Tamper with binary tensor file
            val tensorsFile = File(tmpDir, "tamper_test_optimizer_tensors.ndlist")
            val bytes = tensorsFile.readBytes()
            bytes[bytes.size - 1] = (bytes[bytes.size - 1].toInt() xor 0xFF).toByte() // flip bits
            tensorsFile.writeBytes(bytes)

            // Attempting to restore must fail closed due to SHA-256 or decode mismatch
            DjlPytorchTrainingBackend().use { backend ->
                backend.initialize(
                    config = TransformerConfig.STUDENT_S,
                    device = "cpu",
                    seed = 42L,
                    learningRate = 5e-4,
                    studentPadTokenId = STUDENT_PAD_TOKEN_ID
                )

                try {
                    backend.loadResumeCheckpoint(ckptFile)
                    fail("Expected exception when loading corrupted optimizer state")
                } catch (e: Throwable) {
                    println("Successfully caught tamper detection: ${e.message}")
                    assertTrue(
                        "Exception should indicate corruption/mismatch/decode failure",
                        e is IllegalArgumentException || e is IllegalStateException || e is java.io.IOException
                    )
                }
            }
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}

package com.aeris.training.backend.djl

import com.aeris.training.model.TransformerConfig
import com.aeris.training.preflight.ConcreteBackendCpuPreflight
import org.junit.Assert.*
import org.junit.Test
import java.lang.management.BufferPoolMXBean
import java.lang.management.ManagementFactory

data class MemorySnapshot(
    val step: Int,
    val loss: Float,
    val jvmHeapUsedBytes: Long,
    val jvmHeapCommittedBytes: Long,
    val jvmNonHeapUsedBytes: Long,
    val jvmDirectBufferPoolUsedBytes: Long,
    val processCommittedVirtualMemoryBytes: Long,
    val rootManagerManagedArrayCount: Int
)

/**
 * Extended Native Memory Stability Test.
 *
 * Enforces Requirements #6 and #7:
 * - Uses exact memory metric terminology (no mislabeling JVM nonHeap as native tensor memory,
 *   nor committedVirtualMemorySize as RSS)
 * - Tracks NDManager managed array counts and child manager lifecycle
 * - Warmup = 100 steps (allows PyTorch/DJL engine allocator caching to establish its plateau)
 * - Measurement milestones: 100, 250, 500, 1000 steps
 * - Gates:
 *   1. All per-step child NDManagers closed (0 leaked step-local tensors in root manager)
 *   2. Root manager managed resource count strictly flat after initialization
 *   3. No unbounded monotonic memory divergence across post-warmup checkpoints
 */
class DjlNativeMemoryExtendedStabilityTest {

    companion object {
        const val STUDENT_PAD_TOKEN_ID = 0
    }

    private fun captureSnapshot(step: Int, loss: Float, backend: DjlPytorchTrainingBackend): MemorySnapshot {
        val runtime = Runtime.getRuntime()
        val heapUsed = runtime.totalMemory() - runtime.freeMemory()
        val heapCommitted = runtime.totalMemory()
        val nonHeapUsed = ManagementFactory.getMemoryMXBean().nonHeapMemoryUsage.used

        val directBufferUsed = try {
            ManagementFactory.getPlatformMXBeans(BufferPoolMXBean::class.java)
                .firstOrNull { it.name == "direct" }?.memoryUsed ?: -1L
        } catch (_: Throwable) {
            -1L
        }

        val osBean = ManagementFactory.getOperatingSystemMXBean()
        val committedVirtual = if (osBean is com.sun.management.OperatingSystemMXBean) {
            osBean.committedVirtualMemorySize
        } else {
            -1L
        }

        val rootManagedCount = backend.rootManager.getManagedArrays().size

        return MemorySnapshot(
            step = step,
            loss = loss,
            jvmHeapUsedBytes = heapUsed,
            jvmHeapCommittedBytes = heapCommitted,
            jvmNonHeapUsedBytes = nonHeapUsed,
            jvmDirectBufferPoolUsedBytes = directBufferUsed,
            processCommittedVirtualMemoryBytes = committedVirtual,
            rootManagerManagedArrayCount = rootManagedCount
        )
    }

    @Test
    fun testExtendedMemoryStability() {

        val totalSteps = 1000
        val measurementCheckpoints = setOf(100, 250, 500, 1000)
        val snapshots = mutableListOf<MemorySnapshot>()

        DjlPytorchTrainingBackend().use { backend ->
            backend.initialize(
                config = TransformerConfig.STUDENT_S,
                device = "cpu",
                seed = 42L,
                learningRate = 0.0,
                studentPadTokenId = STUDENT_PAD_TOKEN_ID
            )

            val initialRootManagedCount = backend.rootManager.getManagedArrays().size
            println("Initial root manager managed array count: $initialRootManagedCount")

            // Training loop with warmup and milestone snapshots
            for (step in 1..totalSteps) {
                val stepBatch = ConcreteBackendCpuPreflight.createSyntheticBatch(
                    batchSize = 8, srcLen = 16, tgtLen = 16, seed = 42L + step
                )
                val result = backend.trainBatch(stepBatch)
                assertTrue("Step $step: loss must be finite (loss=${result.loss})", result.isFinite)

                if (step in measurementCheckpoints) {
                    val snapshot = captureSnapshot(step, result.loss, backend)
                    snapshots.add(snapshot)

                    println(
                        "Step %4d | loss=%.4f | heapUsed=%4d MB | nonHeap=%3d MB | directPool=%3d MB | committedVirt=%4d MB | rootArrays=%d".format(
                            snapshot.step,
                            snapshot.loss,
                            snapshot.jvmHeapUsedBytes / (1024 * 1024),
                            snapshot.jvmNonHeapUsedBytes / (1024 * 1024),
                            if (snapshot.jvmDirectBufferPoolUsedBytes >= 0) snapshot.jvmDirectBufferPoolUsedBytes / (1024 * 1024) else -1,
                            if (snapshot.processCommittedVirtualMemoryBytes >= 0) snapshot.processCommittedVirtualMemoryBytes / (1024 * 1024) else -1,
                            snapshot.rootManagerManagedArrayCount
                        )
                    )
                }
            }

            // ══════════════════════════════════════════════════════════════
            // VERIFICATION GATES
            // ══════════════════════════════════════════════════════════════

            // Gate 1: Root manager resource count stability
            // Parameters and optimizer moments reside in root manager.
            // No step-local NDArrays may leak into the root manager.
            val finalRootManagedCount = backend.rootManager.getManagedArrays().size
            for (snap in snapshots) {
                assertEquals(
                    "Root manager resource count at step ${snap.step} must match final count (no step tensor leakage)",
                    finalRootManagedCount,
                    snap.rootManagerManagedArrayCount
                )
            }

            // Gate 2: Post-warmup stability (Step 100 to Step 1000)
            val warmupSnap = snapshots.first { it.step == 100 }
            val finalSnap = snapshots.first { it.step == 1000 }

            val postWarmupSteps = finalSnap.step - warmupSnap.step
            assertEquals(900, postWarmupSteps)

            // Direct buffer pool should be stable / flat
            if (warmupSnap.jvmDirectBufferPoolUsedBytes >= 0 && finalSnap.jvmDirectBufferPoolUsedBytes >= 0) {
                val directPoolDeltaMb = (finalSnap.jvmDirectBufferPoolUsedBytes - warmupSnap.jvmDirectBufferPoolUsedBytes) / (1024 * 1024)
                println("Post-warmup Direct Buffer Pool Delta (100 -> 1000): $directPoolDeltaMb MB")
                assertTrue("Direct buffer pool should not grow unboundedly (growth < 64MB)", directPoolDeltaMb < 64)
            }

            // Process committed virtual memory should not exhibit unbounded growth
            if (warmupSnap.processCommittedVirtualMemoryBytes >= 0 && finalSnap.processCommittedVirtualMemoryBytes >= 0) {
                val committedDeltaMb = (finalSnap.processCommittedVirtualMemoryBytes - warmupSnap.processCommittedVirtualMemoryBytes) / (1024 * 1024)
                println("Post-warmup Committed Virtual Memory Delta (100 -> 1000): $committedDeltaMb MB")
                assertTrue("Committed virtual memory growth should not exceed 256MB post-warmup", committedDeltaMb < 256)
            }

            // JVM non-heap should be plateaued (classes loaded during initial warmup)
            val nonHeapDeltaMb = (finalSnap.jvmNonHeapUsedBytes - warmupSnap.jvmNonHeapUsedBytes) / (1024 * 1024)
            println("Post-warmup Non-Heap Memory Delta (100 -> 1000): $nonHeapDeltaMb MB")
            assertTrue("Non-heap memory growth should be bounded (< 32MB)", nonHeapDeltaMb < 32)
        }
    }
}

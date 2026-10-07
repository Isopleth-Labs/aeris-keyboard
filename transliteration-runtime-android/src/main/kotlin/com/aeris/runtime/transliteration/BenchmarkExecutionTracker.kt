package com.aeris.runtime.transliteration

import java.util.concurrent.atomic.AtomicLong
import java.util.zip.CRC32

data class BenchmarkExecutionCounters(
    val modelSessionCreateCount: Long,
    val realForwardPassCount: Long,
    val autoregressiveDecoderStepCount: Long,
    val beamExpansionCount: Long,
    val cacheHitCount: Long,
    val modelOutputChecksum: Long
)

/**
 * Benchmark execution path instrumentation tracker.
 * Audits whether benchmark samples execute real neural tensor forward passes
 * and beam expansions, or measure dispatch / cache / tokenizer / fixture routing.
 */
class BenchmarkExecutionTracker {
    val modelSessionCreateCount = AtomicLong(0L)
    val realForwardPassCount = AtomicLong(0L)
    val autoregressiveDecoderStepCount = AtomicLong(0L)
    val beamExpansionCount = AtomicLong(0L)
    val cacheHitCount = AtomicLong(0L)
    private val crc = CRC32()

    fun recordSessionCreate() {
        modelSessionCreateCount.incrementAndGet()
    }

    fun recordRealForwardPass(count: Long = 1L) {
        realForwardPassCount.addAndGet(count)
    }

    fun recordDecoderStep(count: Long = 1L) {
        autoregressiveDecoderStepCount.addAndGet(count)
    }

    fun recordBeamExpansion(count: Long = 1L) {
        beamExpansionCount.addAndGet(count)
    }

    fun recordCacheHit() {
        cacheHitCount.incrementAndGet()
    }

    @Synchronized
    fun recordOutputCandidate(text: String, score: Int) {
        crc.update(text.toByteArray(Charsets.UTF_8))
        crc.update(score)
    }

    @Synchronized
    fun getChecksum(): Long = crc.value

    fun snapshot(): BenchmarkExecutionCounters = BenchmarkExecutionCounters(
        modelSessionCreateCount = modelSessionCreateCount.get(),
        realForwardPassCount = realForwardPassCount.get(),
        autoregressiveDecoderStepCount = autoregressiveDecoderStepCount.get(),
        beamExpansionCount = beamExpansionCount.get(),
        cacheHitCount = cacheHitCount.get(),
        modelOutputChecksum = getChecksum()
    )
}

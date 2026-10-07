package com.aeris.training.backend.djl

import com.aeris.training.backend.ArrowTrainingDataset
import com.aeris.training.backend.TrainingRecord
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.util.Random

@Serializable
data class Mt1q4256kScalingSamplePlan(
    val planSchemaVersion: String = "2.0.0",
    val planId: String = "MT-1Q4_256K_SCALING_SAMPLE_PLAN",
    val generatedAt: String,
    val seed: Long,
    val totalExamples: Int = 256000,
    val batchSize: Int = 256,
    val totalBatches: Int = 1000,
    val originalPilotPlanSha256: String,
    val canonicalPrefixSha256: String,
    val requestedMixture: PilotMixtureWeights,
    val effectiveMixture: PilotMixtureWeights,
    val poolCounts: PilotPoolCounts,
    val hardcaseUniqueCount: Int = 320,
    val hardcaseExposuresPerRow: Int = 5,
    val hardcaseTotalExposures: Int = 1600,
    val totalUniqueGeneralCount: Int,
    val continuationGeneralCount: Int,
    val continuationColloquialCount: Int,
    val samples: List<PilotSampleEntry>
)

object Amd256kScalingPlanGenerator {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    const val TOTAL_EXAMPLES = 256000
    const val BATCH_SIZE = 256
    const val TOTAL_BATCHES = 1000
    const val PREFIX_BATCHES = 250
    const val PREFIX_EXAMPLES = 64000
    const val CONTINUATION_BATCHES = 750
    const val CONTINUATION_EXAMPLES = 192000

    const val HARDCASE_TOTAL_EXPOSURES = 1600
    const val CONTINUATION_GENERAL = 128000
    const val CONTINUATION_COLLOQUIAL = 64000

    fun generatePlan(
        projectRoot: File = AmdArtifactProvenanceVerifier.findProjectRoot(),
        seed: Long = 42L
    ): File {
        val arrowBaseDir = File(projectRoot, "language-packs/hindi/transliteration/arrow")
        val originalPlanFile = File(projectRoot, "training/MT1Q4_PILOT_SAMPLE_PLAN.json")
        require(originalPlanFile.exists()) { "Missing original 64k plan: ${originalPlanFile.absolutePath}" }
        val originalPlanSha = computeFileSha256(originalPlanFile)

        val originalPlan = json.decodeFromString<Mt1q4PilotSamplePlan>(originalPlanFile.readText())
        require(originalPlan.samples.size == PREFIX_EXAMPLES) {
            "Expected $PREFIX_EXAMPLES samples in original plan, got ${originalPlan.samples.size}"
        }
        require(originalPlan.totalBatches == PREFIX_BATCHES) {
            "Expected $PREFIX_BATCHES batches in original plan, got ${originalPlan.totalBatches}"
        }

        // 1. Programmatically extract prefix counts and General IDs
        val prefixGeneralIds = mutableSetOf<String>()
        val prefixColloquialIds = mutableSetOf<String>()
        val prefixHardcaseIds = mutableSetOf<String>()
        var prefixGenCount = 0
        var prefixColCount = 0
        var prefixHctCount = 0

        for (s in originalPlan.samples) {
            when (s.pool) {
                "GENERAL" -> {
                    prefixGeneralIds.add(s.pairId)
                    prefixGenCount++
                }
                "COLLOQUIAL" -> {
                    prefixColloquialIds.add(s.pairId)
                    prefixColCount++
                }
                "HARDCASE" -> {
                    prefixHardcaseIds.add(s.pairId)
                    prefixHctCount++
                }
                else -> error("Unknown pool: ${s.pool}")
            }
        }

        println("==================================================")
        println("AERIS 256K SCALING SAMPLE PLAN GENERATION")
        println("==================================================")
        println("Parsed 64k Prefix:")
        println("  Total samples: ${originalPlan.samples.size}")
        println("  General: $prefixGenCount (${prefixGeneralIds.size} unique)")
        println("  Colloquial: $prefixColCount (${prefixColloquialIds.size} unique)")
        println("  Hardcase: $prefixHctCount (${prefixHardcaseIds.size} unique)")
        require(prefixHctCount == HARDCASE_TOTAL_EXPOSURES) {
            "Hardcase cap expected $HARDCASE_TOTAL_EXPOSURES, got $prefixHctCount"
        }

        // Canonical digest of prefix batches 0..249
        val canonicalPrefixString = originalPlan.samples.joinToString("\n") {
            "${it.pilotPosition}|${it.batchIndex}|${it.positionWithinBatch}|${it.pairId}|${it.pool}"
        }
        val canonicalPrefixSha = computeSha256(canonicalPrefixString.toByteArray(Charsets.UTF_8))
        println("  Canonical Prefix SHA-256: $canonicalPrefixSha")

        // 2. Load General records from shard_000 and shard_001, strictly excluding prefixGeneralIds
        val generalShards = File(arrowBaseDir, "general").walkTopDown()
            .filter { it.extension == "arrow" }
            .sortedBy { it.name }
            .toList()
        require(generalShards.size >= 2) { "Need at least 2 general shards" }

        println("Loading General continuation records (excluding ${prefixGeneralIds.size} prefix General IDs)...")
        val continuationGeneralRecords = mutableListOf<TrainingRecord>()
        for (shard in generalShards) {
            if (continuationGeneralRecords.size >= CONTINUATION_GENERAL) break
            println("  Scanning ${shard.name}...")
            ArrowTrainingDataset(listOf(shard)).use { ds ->
                for (i in 0 until ds.recordCount) {
                    val rec = ds.record(i)
                    if (!prefixGeneralIds.contains(rec.pairId)) {
                        continuationGeneralRecords.add(rec)
                        if (continuationGeneralRecords.size == CONTINUATION_GENERAL) break
                    }
                }
            }
        }

        require(continuationGeneralRecords.size == CONTINUATION_GENERAL) {
            "Failed to collect $CONTINUATION_GENERAL disjoint General records! Collected: ${continuationGeneralRecords.size}"
        }

        // Assert Disjointness Gate: prefixGeneralIds INTERSECT continuationGeneralIds = EMPTY
        val continuationGeneralIds = continuationGeneralRecords.map { it.pairId }.toSet()
        require(continuationGeneralIds.size == CONTINUATION_GENERAL) {
            "Continuation General records are not 100% unique!"
        }
        val intersection = prefixGeneralIds.intersect(continuationGeneralIds)
        require(intersection.isEmpty()) {
            "GENERAL DISJOINTNESS VIOLATION: ${intersection.size} overlapping IDs between prefix and continuation!"
        }
        val totalUniqueGeneral = prefixGeneralIds.size + continuationGeneralIds.size
        println("  General Uniqueness HARD GATE PASSED:")
        println("    Prefix unique: ${prefixGeneralIds.size}")
        println("    Continuation unique: ${continuationGeneralIds.size}")
        println("    Intersection: 0 (EMPTY)")
        println("    Total unique General IDs: $totalUniqueGeneral")

        // Shuffle continuation General records deterministically
        val shuffledContinuationGeneral = continuationGeneralRecords.toMutableList()
        shuffledContinuationGeneral.shuffle(Random(seed + 1000))

        // 3. Load Colloquial continuation records (need 64,000)
        val colloquialFile = File(arrowBaseDir, "colloquial/colloquial.arrow")
        require(colloquialFile.exists()) { "Missing colloquial Arrow file: ${colloquialFile.absolutePath}" }
        println("Loading Colloquial continuation records (multi-epoch shuffled sampling)...")
        val colloquialRecords = ArrowTrainingDataset(listOf(colloquialFile)).use { ds ->
            (0 until ds.recordCount).map { ds.record(it) }
        }
        println("  Available unique Colloquial records: ${colloquialRecords.size}")

        val continuationColloquialRecords = mutableListOf<TrainingRecord>()
        var round = 0
        while (continuationColloquialRecords.size < CONTINUATION_COLLOQUIAL) {
            val shuffledRound = colloquialRecords.toMutableList()
            shuffledRound.shuffle(Random(seed + 2000 + round))
            val needed = CONTINUATION_COLLOQUIAL - continuationColloquialRecords.size
            if (shuffledRound.size <= needed) {
                continuationColloquialRecords.addAll(shuffledRound)
            } else {
                continuationColloquialRecords.addAll(shuffledRound.take(needed))
            }
            round++
        }
        require(continuationColloquialRecords.size == CONTINUATION_COLLOQUIAL) {
            "Expected $CONTINUATION_COLLOQUIAL continuation colloquial records, got ${continuationColloquialRecords.size}"
        }
        println("  Collected $CONTINUATION_COLLOQUIAL Colloquial continuation records across $round shuffled rounds.")

        // 4. Build Continuation Batches 250..999 (750 batches, 0 Hardcase)
        println("Distributing 192,000 continuation records into 750 batches (Batches 250..999)...")
        var genCursor = 0
        var colCursor = 0

        val allSamples = mutableListOf<PilotSampleEntry>()
        // First, add exact prefix samples
        allSamples.addAll(originalPlan.samples)

        var currentPosition = PREFIX_EXAMPLES

        for (batchOffset in 0 until CONTINUATION_BATCHES) {
            val batchIdx = PREFIX_BATCHES + batchOffset
            val batchItems = mutableListOf<Pair<TrainingRecord, String>>()

            // 250 batches have 86 Col, 500 batches have 85 Col (250*86 + 500*85 = 64,000)
            val numCol = if (batchOffset < 250) 86 else 85
            val numGen = BATCH_SIZE - numCol // 170 or 171 (250*170 + 500*171 = 128,000)

            for (i in 0 until numCol) {
                batchItems.add(continuationColloquialRecords[colCursor++] to "COLLOQUIAL")
            }
            for (i in 0 until numGen) {
                batchItems.add(shuffledContinuationGeneral[genCursor++] to "GENERAL")
            }

            require(batchItems.size == BATCH_SIZE) { "Batch size mismatch at $batchIdx: ${batchItems.size}" }

            // Shuffle items within batch deterministically
            batchItems.shuffle(Random(seed + batchIdx))

            for (posInBatch in 0 until BATCH_SIZE) {
                val (rec, pool) = batchItems[posInBatch]
                allSamples.add(
                    PilotSampleEntry(
                        pilotPosition = currentPosition++,
                        batchIndex = batchIdx,
                        positionWithinBatch = posInBatch,
                        pairId = rec.pairId,
                        provenanceId = rec.provenanceId,
                        pool = pool
                    )
                )
            }
        }

        require(genCursor == CONTINUATION_GENERAL) { "General cursor mismatch: $genCursor" }
        require(colCursor == CONTINUATION_COLLOQUIAL) { "Colloquial cursor mismatch: $colCursor" }
        require(allSamples.size == TOTAL_EXAMPLES) { "Total samples mismatch: ${allSamples.size}" }

        // 5. Verify Prefix Integrity HARD GATE
        println("Verifying Prefix Integrity HARD GATE on Batches 0..249...")
        val prefixSlice = allSamples.subList(0, PREFIX_EXAMPLES)
        val prefixSliceString = prefixSlice.joinToString("\n") {
            "${it.pilotPosition}|${it.batchIndex}|${it.positionWithinBatch}|${it.pairId}|${it.pool}"
        }
        val prefixSliceSha = computeSha256(prefixSliceString.toByteArray(Charsets.UTF_8))
        require(prefixSliceSha == canonicalPrefixSha) {
            "PREFIX INTEGRITY VIOLATION: $prefixSliceSha != $canonicalPrefixSha"
        }
        println("  PREFIX INTEGRITY HARD GATE PASSED: SHA-256 match ($prefixSliceSha)")

        // 6. Compute effective counts and ratios
        val actualGen = allSamples.count { it.pool == "GENERAL" }
        val actualCol = allSamples.count { it.pool == "COLLOQUIAL" }
        val actualHct = allSamples.count { it.pool == "HARDCASE" }

        require(actualGen == prefixGenCount + CONTINUATION_GENERAL) { "Actual general count mismatch: $actualGen" }
        require(actualCol == prefixColCount + CONTINUATION_COLLOQUIAL) { "Actual colloquial count mismatch: $actualCol" }
        require(actualHct == HARDCASE_TOTAL_EXPOSURES) { "Actual hardcase count mismatch: $actualHct" }

        val requestedWeights = PilotMixtureWeights(general = 0.67, colloquial = 0.32, hardcase = 0.01)
        val effectiveWeights = PilotMixtureWeights(
            general = actualGen.toDouble() / TOTAL_EXAMPLES,
            colloquial = actualCol.toDouble() / TOTAL_EXAMPLES,
            hardcase = actualHct.toDouble() / TOTAL_EXAMPLES
        )
        val poolCounts = PilotPoolCounts(
            general = actualGen,
            colloquial = actualCol,
            hardcase = actualHct,
            total = TOTAL_EXAMPLES
        )

        val plan256k = Mt1q4256kScalingSamplePlan(
            generatedAt = Instant.now().toString(),
            seed = seed,
            totalExamples = TOTAL_EXAMPLES,
            batchSize = BATCH_SIZE,
            totalBatches = TOTAL_BATCHES,
            originalPilotPlanSha256 = originalPlanSha,
            canonicalPrefixSha256 = canonicalPrefixSha,
            requestedMixture = requestedWeights,
            effectiveMixture = effectiveWeights,
            poolCounts = poolCounts,
            hardcaseUniqueCount = 320,
            hardcaseExposuresPerRow = 5,
            hardcaseTotalExposures = 1600,
            totalUniqueGeneralCount = totalUniqueGeneral,
            continuationGeneralCount = CONTINUATION_GENERAL,
            continuationColloquialCount = CONTINUATION_COLLOQUIAL,
            samples = allSamples
        )

        val outputFile = File(projectRoot, "training/MT1Q4_256K_SCALING_SAMPLE_PLAN.json")
        outputFile.parentFile?.mkdirs()
        outputFile.writeText(json.encodeToString(plan256k))

        val planSha256 = computeFileSha256(outputFile)
        println("Generated 256k scaling sample plan:")
        println("  Path: ${outputFile.absolutePath}")
        println("  Size: ${outputFile.length()} bytes")
        println("  SHA-256: $planSha256")
        println("  Counts: General=$actualGen, Colloquial=$actualCol, Hardcase=$actualHct (Total=${actualGen + actualCol + actualHct})")
        println("  Ratios: General=${"%.2f".format(effectiveWeights.general * 100)}%, Colloquial=${"%.2f".format(effectiveWeights.colloquial * 100)}%, Hardcase=${"%.2f".format(effectiveWeights.hardcase * 100)}%")
        println("==================================================")
        return outputFile
    }

    private fun computeSha256(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(bytes).joinToString("") { "%02x".format(it) }
    }

    fun computeFileSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { fis ->
            val buffer = ByteArray(65536)
            var bytesRead: Int
            while (fis.read(buffer).also { bytesRead = it } != -1) {
                md.update(buffer, 0, bytesRead)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}

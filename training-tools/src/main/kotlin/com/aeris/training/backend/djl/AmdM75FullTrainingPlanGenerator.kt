package com.aeris.training.backend.djl

import com.aeris.training.backend.ArrowTrainingDataset
import com.aeris.training.backend.TrainingRecord
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.security.MessageDigest
import java.time.Instant
import java.util.Random

@Serializable
data class HindiM75FullTrainingPlan(
    val planSchemaVersion: String = "2.0.0",
    val planId: String = "HINDI_M75_FULL_TRAINING_PLAN",
    val generatedAt: String,
    val seed: Long,
    val totalExamples: Int = 1280000,
    val batchSize: Int = 256,
    val totalBatches: Int = 5000,
    val scalingPlan256kSha256: String,
    val canonicalPrefixSha256: String,
    val requestedMixture: PilotMixtureWeights,
    val effectiveMixture: PilotMixtureWeights,
    val poolCounts: PilotPoolCounts,
    val hardcaseUniqueCount: Int = 320,
    val hardcaseExposuresPerRow: Int = 5,
    val hardcaseTotalExposures: Int = 1600,
    val hardcaseCapScope: String = "FULL_GOVERNED_RUN",
    val totalUniqueGeneralCount: Int = 854400,
    val continuationGeneralCount: Int = 682667,
    val continuationColloquialCount: Int = 341333,
    val samples: List<PilotSampleEntry>
)

object AmdM75FullTrainingPlanGenerator {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    const val TOTAL_EXAMPLES = 1280000
    const val BATCH_SIZE = 256
    const val TOTAL_BATCHES = 5000

    const val PREFIX_BATCHES = 1000
    const val PREFIX_EXAMPLES = 256000

    const val CONTINUATION_BATCHES = 4000
    const val CONTINUATION_EXAMPLES = 1024000

    const val HARDCASE_TOTAL_EXPOSURES = 1600
    const val CONTINUATION_GENERAL = 682667
    const val CONTINUATION_COLLOQUIAL = 341333
    const val TOTAL_UNIQUE_GENERAL = 854400
    const val TOTAL_COLLOQUIAL_EXPOSURES = 424000

    fun generatePlan(
        projectRoot: File = AmdArtifactProvenanceVerifier.findProjectRoot(),
        seed: Long = 42L
    ): File {
        val arrowBaseDir = File(projectRoot, "language-packs/hindi/transliteration/arrow")
        val scaling256kPlanFile = File(projectRoot, "training/MT1Q4_256K_SCALING_SAMPLE_PLAN.json")
        require(scaling256kPlanFile.exists()) { "Missing 256k scaling plan: ${scaling256kPlanFile.absolutePath}" }
        val scalingPlanSha = computeFileSha256(scaling256kPlanFile)

        println("==================================================")
        println("AERIS HINDI M7.5 FULL GOVERNED TRAINING SAMPLE PLAN")
        println("Budget: 1,280,000 examples | 5,000 batches | BS: 256")
        println("==================================================")
        println("Loading 256k Scaling Sample Plan (Prefix Batches 0..999)...")
        val scalingPlan = json.decodeFromString<Mt1q4256kScalingSamplePlan>(scaling256kPlanFile.readText())
        require(scalingPlan.samples.size == PREFIX_EXAMPLES) {
            "Expected $PREFIX_EXAMPLES samples in 256k plan, got ${scalingPlan.samples.size}"
        }
        require(scalingPlan.totalBatches == PREFIX_BATCHES) {
            "Expected $PREFIX_BATCHES batches in 256k plan, got ${scalingPlan.totalBatches}"
        }

        // 1. Programmatically extract prefix counts and General IDs
        val prefixGeneralIds = mutableSetOf<String>()
        val prefixColloquialIds = mutableSetOf<String>()
        val prefixHardcaseIds = mutableSetOf<String>()
        var prefixGenCount = 0
        var prefixColCount = 0
        var prefixHctCount = 0

        for (s in scalingPlan.samples) {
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

        println("Parsed 256k Prefix (Batches 0..999):")
        println("  Total samples: ${scalingPlan.samples.size}")
        println("  General: $prefixGenCount (${prefixGeneralIds.size} unique)")
        println("  Colloquial: $prefixColCount (${prefixColloquialIds.size} unique)")
        println("  Hardcase: $prefixHctCount (${prefixHardcaseIds.size} unique)")
        require(prefixGenCount == 171733 && prefixGeneralIds.size == 171733) {
            "Expected 171,733 unique General in prefix, got $prefixGenCount / ${prefixGeneralIds.size}"
        }
        require(prefixColCount == 82667) {
            "Expected 82,667 Colloquial in prefix, got $prefixColCount"
        }
        require(prefixHctCount == HARDCASE_TOTAL_EXPOSURES) {
            "Hardcase cap expected $HARDCASE_TOTAL_EXPOSURES, got $prefixHctCount"
        }

        // Canonical digest of prefix batches 0..999
        val canonicalPrefixString = scalingPlan.samples.joinToString("\n") {
            "${it.pilotPosition}|${it.batchIndex}|${it.positionWithinBatch}|${it.pairId}|${it.pool}"
        }
        val canonicalPrefixSha = computeSha256(canonicalPrefixString.toByteArray(Charsets.UTF_8))
        println("  Canonical Prefix SHA-256 (Batches 0..999): $canonicalPrefixSha")

        // 2. Load General records strictly excluding prefixGeneralIds
        val generalShards = File(arrowBaseDir, "general").walkTopDown()
            .filter { it.extension == "arrow" }
            .sortedBy { it.name }
            .toList()
        require(generalShards.isNotEmpty()) { "No general Arrow shards found!" }

        println("Loading $CONTINUATION_GENERAL General continuation records (excluding ${prefixGeneralIds.size} prefix General IDs)...")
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
        require(totalUniqueGeneral == TOTAL_UNIQUE_GENERAL) {
            "Total unique General expected $TOTAL_UNIQUE_GENERAL, got $totalUniqueGeneral"
        }
        println("  General Uniqueness & Disjointness HARD GATE PASSED:")
        println("    Prefix unique: ${prefixGeneralIds.size}")
        println("    Continuation unique: ${continuationGeneralIds.size}")
        println("    Intersection: 0 (EMPTY)")
        println("    Total unique General IDs: $totalUniqueGeneral")

        // Shuffle continuation General records deterministically
        val shuffledContinuationGeneral = continuationGeneralRecords.toMutableList()
        shuffledContinuationGeneral.shuffle(Random(seed + 10000L))

        // 3. Load Colloquial continuation records (need 341,333)
        val colloquialFile = File(arrowBaseDir, "colloquial/colloquial.arrow")
        require(colloquialFile.exists()) { "Missing colloquial Arrow file: ${colloquialFile.absolutePath}" }
        println("Loading Colloquial continuation records ($CONTINUATION_COLLOQUIAL exposures)...")
        val colloquialRecords = ArrowTrainingDataset(listOf(colloquialFile)).use { ds ->
            (0 until ds.recordCount).map { ds.record(it) }
        }
        println("  Available unique Colloquial records: ${colloquialRecords.size}")

        val continuationColloquialRecords = mutableListOf<TrainingRecord>()
        var round = 0
        while (continuationColloquialRecords.size < CONTINUATION_COLLOQUIAL) {
            val shuffledRound = colloquialRecords.toMutableList()
            shuffledRound.shuffle(Random(seed + 20000L + round))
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

        // 4. Build Continuation Batches 1000..4999 (4,000 batches, 0 Hardcase)
        println("Distributing 1,024,000 continuation records into 4,000 batches (Batches 1000..4999)...")
        var genCursor = 0
        var colCursor = 0

        val allSamples = ArrayList<PilotSampleEntry>(TOTAL_EXAMPLES)
        // First, add exact prefix samples
        allSamples.addAll(scalingPlan.samples)

        var currentPosition = PREFIX_EXAMPLES

        for (batchOffset in 0 until CONTINUATION_BATCHES) {
            val batchIdx = PREFIX_BATCHES + batchOffset
            val batchItems = mutableListOf<Pair<TrainingRecord, String>>()

            // 1,333 batches have 86 Col (1,333 * 86 = 114,638)
            // 2,667 batches have 85 Col (2,667 * 85 = 226,695)
            // Total Col = 114,638 + 226,695 = 341,333
            val numCol = if (batchOffset < 1333) 86 else 85
            val numGen = BATCH_SIZE - numCol // 170 or 171 (1333*170 + 2667*171 = 682,667)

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
        println("Verifying Prefix Integrity HARD GATE on Batches 0..999...")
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

        require(actualGen == TOTAL_UNIQUE_GENERAL) { "Actual general count mismatch: $actualGen" }
        require(actualCol == TOTAL_COLLOQUIAL_EXPOSURES) { "Actual colloquial count mismatch: $actualCol" }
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

        val fullPlan = HindiM75FullTrainingPlan(
            generatedAt = Instant.now().toString(),
            seed = seed,
            totalExamples = TOTAL_EXAMPLES,
            batchSize = BATCH_SIZE,
            totalBatches = TOTAL_BATCHES,
            scalingPlan256kSha256 = scalingPlanSha,
            canonicalPrefixSha256 = canonicalPrefixSha,
            requestedMixture = requestedWeights,
            effectiveMixture = effectiveWeights,
            poolCounts = poolCounts,
            hardcaseUniqueCount = 320,
            hardcaseExposuresPerRow = 5,
            hardcaseTotalExposures = 1600,
            hardcaseCapScope = "FULL_GOVERNED_RUN",
            totalUniqueGeneralCount = TOTAL_UNIQUE_GENERAL,
            continuationGeneralCount = CONTINUATION_GENERAL,
            continuationColloquialCount = CONTINUATION_COLLOQUIAL,
            samples = allSamples
        )

        val outputFile = File(projectRoot, "training/HINDI_M75_FULL_TRAINING_PLAN.json")
        outputFile.parentFile?.mkdirs()

        println("Writing full training plan to ${outputFile.absolutePath} (streaming JSON)...")
        BufferedWriter(FileWriter(outputFile), 1024 * 1024).use { writer ->
            writer.write("{\n")
            writer.write("  \"planSchemaVersion\": \"2.0.0\",\n")
            writer.write("  \"planId\": \"HINDI_M75_FULL_TRAINING_PLAN\",\n")
            writer.write("  \"generatedAt\": \"${Instant.now()}\",\n")
            writer.write("  \"seed\": $seed,\n")
            writer.write("  \"totalExamples\": $TOTAL_EXAMPLES,\n")
            writer.write("  \"batchSize\": $BATCH_SIZE,\n")
            writer.write("  \"totalBatches\": $TOTAL_BATCHES,\n")
            writer.write("  \"scalingPlan256kSha256\": \"$scalingPlanSha\",\n")
            writer.write("  \"canonicalPrefixSha256\": \"$canonicalPrefixSha\",\n")
            writer.write("  \"requestedMixture\": ${json.encodeToString(requestedWeights)},\n")
            writer.write("  \"effectiveMixture\": ${json.encodeToString(effectiveWeights)},\n")
            writer.write("  \"poolCounts\": ${json.encodeToString(poolCounts)},\n")
            writer.write("  \"hardcaseUniqueCount\": 320,\n")
            writer.write("  \"hardcaseExposuresPerRow\": 5,\n")
            writer.write("  \"hardcaseTotalExposures\": 1600,\n")
            writer.write("  \"hardcaseCapScope\": \"FULL_GOVERNED_RUN\",\n")
            writer.write("  \"totalUniqueGeneralCount\": $TOTAL_UNIQUE_GENERAL,\n")
            writer.write("  \"continuationGeneralCount\": $CONTINUATION_GENERAL,\n")
            writer.write("  \"continuationColloquialCount\": $CONTINUATION_COLLOQUIAL,\n")
            writer.write("  \"samples\": [\n")
            for (i in fullPlan.samples.indices) {
                val s = fullPlan.samples[i]
                writer.write("    {\"pilotPosition\": ${s.pilotPosition}, \"batchIndex\": ${s.batchIndex}, \"positionWithinBatch\": ${s.positionWithinBatch}, \"pairId\": \"${s.pairId}\", \"provenanceId\": \"${s.provenanceId}\", \"pool\": \"${s.pool}\"}")
                if (i < fullPlan.samples.size - 1) writer.write(",")
                writer.write("\n")
            }
            writer.write("  ]\n}\n")
        }

        val planSha256 = computeFileSha256(outputFile)
        println("Generated full training sample plan:")
        println("  Path: ${outputFile.absolutePath}")
        println("  Size: ${outputFile.length()} bytes")
        println("  SHA-256: $planSha256")

        return outputFile
    }

    private fun computeFileSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(65536).use { fis ->
            val buffer = ByteArray(65536)
            var read: Int
            while (fis.read(buffer).also { read = it } != -1) {
                md.update(buffer, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun computeSha256(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(bytes).joinToString("") { "%02x".format(it) }
    }
}

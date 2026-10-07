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
data class PilotSampleEntry(
    val pilotPosition: Int,
    val batchIndex: Int,
    val positionWithinBatch: Int,
    val pairId: String,
    val provenanceId: String,
    val pool: String // GENERAL, COLLOQUIAL, HARDCASE
)

@Serializable
data class PilotMixtureWeights(
    val general: Double,
    val colloquial: Double,
    val hardcase: Double
)

@Serializable
data class PilotPoolCounts(
    val general: Int,
    val colloquial: Int,
    val hardcase: Int,
    val total: Int
)

@Serializable
data class Mt1q4PilotSamplePlan(
    val planSchemaVersion: String = "1.0.0",
    val planId: String = "MT-1Q4_GOVERNED_PILOT_SAMPLE_PLAN",
    val generatedAt: String,
    val seed: Long,
    val totalExamples: Int = 64000,
    val batchSize: Int = 256,
    val totalBatches: Int = 250,
    val requestedMixture: PilotMixtureWeights,
    val effectiveMixture: PilotMixtureWeights,
    val poolCounts: PilotPoolCounts,
    val hardcaseUniqueCount: Int = 320,
    val hardcaseExposuresPerRow: Int = 5,
    val hardcaseTotalExposures: Int = 1600,
    val samples: List<PilotSampleEntry>
)

object AmdPilotSamplePlanGenerator {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    const val TOTAL_EXAMPLES = 64000
    const val BATCH_SIZE = 256
    const val TOTAL_BATCHES = 250
    const val HARDCASE_TOTAL_EXPOSURES = 1600
    const val HARDCASE_UNIQUE_COUNT = 320
    const val HARDCASE_EXPOSURES_PER_ROW = 5

    const val EXPECTED_GENERAL = 43733
    const val EXPECTED_COLLOQUIAL = 18667
    const val EXPECTED_HARDCASE = 1600

    fun generatePlan(
        arrowBaseDir: File = File("language-packs/hindi/transliteration/arrow"),
        outputFile: File = File("training/MT1Q4_PILOT_SAMPLE_PLAN.json"),
        seed: Long = 42L
    ): String {
        println("==================================================")
        println("Generating Governed MT-1Q4 Pilot Sample Plan")
        println("==================================================")

        val hardcaseFile = File(arrowBaseDir, "hardcase_train/hardcase_train.arrow")
        val colloquialFile = File(arrowBaseDir, "colloquial/colloquial.arrow")
        val generalShards = File(arrowBaseDir, "general").walkTopDown().filter { it.extension == "arrow" }.sortedBy { it.name }.toList()

        require(hardcaseFile.exists()) { "Missing hardcase Arrow file: ${hardcaseFile.absolutePath}" }
        require(colloquialFile.exists()) { "Missing colloquial Arrow file: ${colloquialFile.absolutePath}" }
        require(generalShards.isNotEmpty()) { "Missing general Arrow shards in: ${arrowBaseDir.absolutePath}/general" }

        // 1. Load Hardcase records (exactly 320 unique records)
        println("Loading Hardcase records from ${hardcaseFile.name}...")
        val hardcaseRecords = ArrowTrainingDataset(listOf(hardcaseFile)).use { ds ->
            (0 until ds.recordCount).map { ds.record(it) }
        }
        require(hardcaseRecords.size == HARDCASE_UNIQUE_COUNT) {
            "Expected $HARDCASE_UNIQUE_COUNT hardcase records, got ${hardcaseRecords.size}"
        }

        // Build 1,600 Hardcase exposures: exactly 5 exposures per unique row
        println("Building 1,600 Hardcase exposures ($HARDCASE_EXPOSURES_PER_ROW exposures/row across 5 rounds)...")
        val hardcaseExposures = mutableListOf<TrainingRecord>()
        for (round in 0 until HARDCASE_EXPOSURES_PER_ROW) {
            val shuffledRound = hardcaseRecords.toMutableList()
            shuffledRound.shuffle(Random(seed + 100 + round))
            hardcaseExposures.addAll(shuffledRound)
        }
        require(hardcaseExposures.size == HARDCASE_TOTAL_EXPOSURES) {
            "Expected $HARDCASE_TOTAL_EXPOSURES hardcase exposures, got ${hardcaseExposures.size}"
        }

        // Verify Hardcase frequency invariant
        val hardcaseFrequencies = hardcaseExposures.groupingBy { it.pairId }.eachCount()
        require(hardcaseFrequencies.size == HARDCASE_UNIQUE_COUNT) { "Missing hardcase rows in exposures" }
        require(hardcaseFrequencies.values.all { it == HARDCASE_EXPOSURES_PER_ROW }) {
            "Hardcase exposure violation: not all rows have exactly $HARDCASE_EXPOSURES_PER_ROW exposures!"
        }

        // 2. Load Colloquial records (need 18,667 unique)
        println("Loading Colloquial records from ${colloquialFile.name}...")
        val colloquialRecords = ArrowTrainingDataset(listOf(colloquialFile)).use { ds ->
            (0 until ds.recordCount).map { ds.record(it) }
        }
        require(colloquialRecords.size >= EXPECTED_COLLOQUIAL) {
            "Not enough colloquial records: available ${colloquialRecords.size}, required $EXPECTED_COLLOQUIAL"
        }
        val shuffledColloquial = colloquialRecords.toMutableList()
        shuffledColloquial.shuffle(Random(seed + 200))
        val selectedColloquial = shuffledColloquial.take(EXPECTED_COLLOQUIAL)
        require(selectedColloquial.map { it.pairId }.toSet().size == EXPECTED_COLLOQUIAL) {
            "Colloquial uniqueness invariant failed!"
        }

        // 3. Load General records (need 43,733 unique)
        println("Loading General records from ${generalShards.first().name}...")
        // Shard 0 has 159,275 records, plenty for 43,733
        val generalRecords = ArrowTrainingDataset(listOf(generalShards.first()), maxRecords = 60000).use { ds ->
            (0 until ds.recordCount).map { ds.record(it) }
        }
        require(generalRecords.size >= EXPECTED_GENERAL) {
            "Not enough general records: available ${generalRecords.size}, required $EXPECTED_GENERAL"
        }
        val shuffledGeneral = generalRecords.toMutableList()
        shuffledGeneral.shuffle(Random(seed + 300))
        val selectedGeneral = shuffledGeneral.take(EXPECTED_GENERAL)
        require(selectedGeneral.map { it.pairId }.toSet().size == EXPECTED_GENERAL) {
            "General uniqueness invariant failed!"
        }

        // 4. Distribute across 250 batches (batch size 256)
        println("Distributing records into 250 batches (Phase 1: batches 0..124 with Hardcase; Phase 2: batches 125..249 without Hardcase)...")
        var hardcaseCursor = 0
        var colloquialCursor = 0
        var generalCursor = 0

        val samples = mutableListOf<PilotSampleEntry>()
        var pilotPos = 0

        for (batchIdx in 0 until TOTAL_BATCHES) {
            val batchItems = mutableListOf<Pair<TrainingRecord, String>>() // record to pool

            if (batchIdx < 125) {
                // Phase 1 (batches 0..124):
                // Hardcase: 100 batches with 13, 25 batches with 12 -> 1,600 total
                val numHct = if (batchIdx < 100) 13 else 12
                val numCol = 64 // 125 * 64 = 8,000 total
                val numGen = BATCH_SIZE - numHct - numCol // 179 or 180 -> 22,400 total

                for (i in 0 until numHct) {
                    batchItems.add(hardcaseExposures[hardcaseCursor++] to "HARDCASE")
                }
                for (i in 0 until numCol) {
                    batchItems.add(selectedColloquial[colloquialCursor++] to "COLLOQUIAL")
                }
                for (i in 0 until numGen) {
                    batchItems.add(selectedGeneral[generalCursor++] to "GENERAL")
                }
            } else {
                // Phase 2 (batches 125..249):
                // Hardcase capped at 1,600 exposures: 0 Hardcase
                // Colloquial: 42 batches with 86, 83 batches with 85 -> 10,667 total
                val offset = batchIdx - 125
                val numCol = if (offset < 42) 86 else 85
                val numGen = BATCH_SIZE - numCol // 170 or 171 -> 21,333 total

                for (i in 0 until numCol) {
                    batchItems.add(selectedColloquial[colloquialCursor++] to "COLLOQUIAL")
                }
                for (i in 0 until numGen) {
                    batchItems.add(selectedGeneral[generalCursor++] to "GENERAL")
                }
            }

            require(batchItems.size == BATCH_SIZE) {
                "Batch $batchIdx size mismatch: expected $BATCH_SIZE, got ${batchItems.size}"
            }

            // Shuffle within the batch to interleave pools naturally
            batchItems.shuffle(Random(seed + batchIdx))

            for (posInBatch in 0 until BATCH_SIZE) {
                val (record, pool) = batchItems[posInBatch]
                samples.add(
                    PilotSampleEntry(
                        pilotPosition = pilotPos++,
                        batchIndex = batchIdx,
                        positionWithinBatch = posInBatch,
                        pairId = record.pairId,
                        provenanceId = record.provenanceId,
                        pool = pool
                    )
                )
            }
        }

        require(samples.size == TOTAL_EXAMPLES) { "Total samples mismatch: ${samples.size} != $TOTAL_EXAMPLES" }
        require(hardcaseCursor == HARDCASE_TOTAL_EXPOSURES) { "Hardcase exposures mismatch: $hardcaseCursor != $HARDCASE_TOTAL_EXPOSURES" }
        require(colloquialCursor == EXPECTED_COLLOQUIAL) { "Colloquial count mismatch: $colloquialCursor != $EXPECTED_COLLOQUIAL" }
        require(generalCursor == EXPECTED_GENERAL) { "General count mismatch: $generalCursor != $EXPECTED_GENERAL" }

        val actualGen = samples.count { it.pool == "GENERAL" }
        val actualCol = samples.count { it.pool == "COLLOQUIAL" }
        val actualHct = samples.count { it.pool == "HARDCASE" }

        require(actualGen == EXPECTED_GENERAL) { "Actual general count mismatch: $actualGen" }
        require(actualCol == EXPECTED_COLLOQUIAL) { "Actual colloquial count mismatch: $actualCol" }
        require(actualHct == EXPECTED_HARDCASE) { "Actual hardcase count mismatch: $actualHct" }

        val requested = PilotMixtureWeights(
            general = 0.70,
            colloquial = 0.25,
            hardcase = 0.05
        )
        val effective = PilotMixtureWeights(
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

        val plan = Mt1q4PilotSamplePlan(
            generatedAt = Instant.now().toString(),
            seed = seed,
            totalExamples = TOTAL_EXAMPLES,
            batchSize = BATCH_SIZE,
            totalBatches = TOTAL_BATCHES,
            requestedMixture = requested,
            effectiveMixture = effective,
            poolCounts = poolCounts,
            hardcaseUniqueCount = HARDCASE_UNIQUE_COUNT,
            hardcaseExposuresPerRow = HARDCASE_EXPOSURES_PER_ROW,
            hardcaseTotalExposures = HARDCASE_TOTAL_EXPOSURES,
            samples = samples
        )

        outputFile.parentFile?.mkdirs()
        outputFile.writeText(json.encodeToString(plan))

        val sha256 = computeFileSha256(outputFile)
        println("Generated pilot sample plan: ${outputFile.absolutePath}")
        println("  Size: ${outputFile.length()} bytes")
        println("  SHA-256: $sha256")
        println("  Requested Mixture: 70.0% / 25.0% / 5.0%")
        println("  Effective Mixture: ${(effective.general * 10000).toLong() / 100.0}% / ${(effective.colloquial * 10000).toLong() / 100.0}% / ${(effective.hardcase * 10000).toLong() / 100.0}%")
        println("  Counts: General=$actualGen, Colloquial=$actualCol, Hardcase=$actualHct (Total=${actualGen + actualCol + actualHct})")
        println("==================================================")
        return sha256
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

    @JvmStatic
    fun main(args: Array<String>) {
        val arrowDir = if (args.isNotEmpty()) File(args[0]) else File("language-packs/hindi/transliteration/arrow")
        val outputFile = if (args.size > 1) File(args[1]) else File("training/MT1Q4_PILOT_SAMPLE_PLAN.json")
        val seed = if (args.size > 2) args[2].toLong() else 42L
        generatePlan(arrowDir, outputFile, seed)
    }
}

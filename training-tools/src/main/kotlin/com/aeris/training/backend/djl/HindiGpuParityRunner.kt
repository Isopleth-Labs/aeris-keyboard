package com.aeris.training.backend.djl

import ai.djl.Device
import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.DataType
import ai.djl.ndarray.types.Shape
import ai.djl.training.ParameterStore
import com.aeris.tools.storage.CanonicalStudentTokenizer
import com.aeris.training.model.TransformerConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.DataInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.text.Normalizer
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

@Serializable
data class ParityWordResult(
    val word: String,
    val top1: String,
    val top3: List<String>,
    val scores: List<Double>,
    val latencyMs: Double
)

@Serializable
data class ParityRunReport(
    val device: String,
    val totalWords: Int,
    val totalTimeMs: Double,
    val wordsPerSecond: Double,
    val p50LatencyMs: Double,
    val p95LatencyMs: Double,
    val startupTimeMs: Double = 0.0,
    val batchSize: Int = 1,
    val results: List<ParityWordResult>
)

object HindiGpuParityRunner {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }
    private const val PAD_TOKEN = 0
    private const val BOS_TOKEN = 1
    private const val EOS_TOKEN = 2
    private val VIRAMA_TOKEN: Int by lazy { CanonicalStudentTokenizer.targetVocab.indexOf("्") }
    private const val BEAM_WIDTH = 3
    private const val MAX_STEPS = 16
    private const val VOCAB_SIZE = 128

    data class BeamHypo(
        val tokens: List<Int>,
        val logProb: Double,
        val isFinished: Boolean,
        val alpha: Double = 0.5
    ) {
        val lengthPenalty: Double
            get() {
                val len = tokens.size - 1
                if (len <= 0 || alpha == 0.0) return 1.0
                return ((5.0 + len) / 6.0).pow(alpha)
            }

        val normalizedScore: Double
            get() = logProb / lengthPenalty
    }

    fun computeLogSoftmax(logits: FloatArray, maskVirama: Boolean): DoubleArray {
        var maxVal = Float.NEGATIVE_INFINITY
        for (v in 0 until VOCAB_SIZE) {
            if (v == PAD_TOKEN || v == BOS_TOKEN) continue
            if (maskVirama && v == VIRAMA_TOKEN) continue
            if (logits[v] > maxVal) maxVal = logits[v]
        }

        var sumExp = 0.0
        for (v in 0 until VOCAB_SIZE) {
            if (v == PAD_TOKEN || v == BOS_TOKEN) continue
            if (maskVirama && v == VIRAMA_TOKEN) continue
            sumExp += exp((logits[v] - maxVal).toDouble())
        }
        val logSumExp = ln(sumExp)

        val logProbs = DoubleArray(VOCAB_SIZE) { Double.NEGATIVE_INFINITY }
        for (v in 0 until VOCAB_SIZE) {
            if (v == PAD_TOKEN || v == BOS_TOKEN) continue
            if (maskVirama && v == VIRAMA_TOKEN) continue
            logProbs[v] = (logits[v] - maxVal).toDouble() - logSumExp
        }
        return logProbs
    }

    fun decodeTokens(tokens: List<Int>): String {
        val vocab = CanonicalStudentTokenizer.targetVocab
        val sb = StringBuilder()
        for (i in 1 until tokens.size) {
            val t = tokens[i]
            if (t == EOS_TOKEN) break
            if (t in 4 until vocab.size) {
                val tokStr = vocab[t]
                if (!tokStr.startsWith("<reserved_")) {
                    sb.append(tokStr)
                }
            }
        }
        return Normalizer.normalize(sb.toString().trim(), Normalizer.Form.NFC)
    }

    fun decodeWord(
        word: String,
        block: DjlAerisTransformerBlock,
        ps: ParameterStore,
        baseManager: NDManager,
        alpha: Double = 0.5
    ): ParityWordResult {
        val t0 = System.nanoTime()
        val srcEncoded = CanonicalStudentTokenizer.encodeSource(word, maxLen = 64)
        val srcIdsArr = srcEncoded.tokenIds.toIntArray()
        val srcMaskArr = srcEncoded.paddingMask.map { it.toInt() != 0 }.toBooleanArray()

        var beams = listOf(BeamHypo(listOf(BOS_TOKEN), 0.0, false, alpha))

        baseManager.newSubManager().use { stepManager ->
            for (step in 0 until MAX_STEPS) {
                val active = beams.filter { !it.isFinished }
                val finished = beams.filter { it.isFinished }
                if (active.isEmpty()) break

                val bsz = active.size
                val curLen = active[0].tokens.size

                val logitsBatch = stepManager.newSubManager().use { batchManager ->
                    val srcBatch = IntArray(bsz * 64)
                    val srcMaskBatch = BooleanArray(bsz * 64)
                    for (b in 0 until bsz) {
                        System.arraycopy(srcIdsArr, 0, srcBatch, b * 64, 64)
                        System.arraycopy(srcMaskArr, 0, srcMaskBatch, b * 64, 64)
                    }
                    val srcND = batchManager.create(srcBatch, Shape(bsz.toLong(), 64L))
                    val srcMaskND = batchManager.create(srcMaskBatch, Shape(bsz.toLong(), 64L))

                    val tgtBatch = IntArray(bsz * curLen)
                    for (b in 0 until bsz) {
                        val tokList = active[b].tokens
                        for (j in 0 until curLen) {
                            tgtBatch[b * curLen + j] = tokList[j]
                        }
                    }
                    val tgtND = batchManager.create(tgtBatch, Shape(bsz.toLong(), curLen.toLong()))
                    val tgtMaskND = batchManager.create(BooleanArray(bsz * curLen) { false }, Shape(bsz.toLong(), curLen.toLong()))

                    val out = block.forward(ps, NDList(srcND, tgtND, srcMaskND, tgtMaskND), false)
                    val logitsND = out[0]
                    val allLogits = logitsND.toFloatArray()
                    val stride0 = curLen * VOCAB_SIZE
                    val stride1 = VOCAB_SIZE
                    List(bsz) { b ->
                        val offset = b * stride0 + (curLen - 1) * stride1
                        FloatArray(VOCAB_SIZE) { j -> allLogits[offset + j] }
                    }
                }

                val allCandidates = mutableListOf<BeamHypo>()
                allCandidates.addAll(finished)

                for (b in active.indices) {
                    val beam = active[b]
                    val shouldMaskVirama = (beam.tokens.size == 1)
                    val logProbs = computeLogSoftmax(logitsBatch[b], shouldMaskVirama)

                    // Top-K extensions
                    val candidates = (0 until VOCAB_SIZE).asSequence()
                        .filter { v -> v != PAD_TOKEN && v != BOS_TOKEN && !(shouldMaskVirama && v == VIRAMA_TOKEN) }
                        .map { v -> Pair(v, logProbs[v]) }
                        .sortedByDescending { it.second }
                        .take(BEAM_WIDTH)
                        .toList()

                    for ((tok, lp) in candidates) {
                        val newScore = beam.logProb + lp
                        val isFin = (tok == EOS_TOKEN)
                        allCandidates.add(BeamHypo(beam.tokens + listOf(tok), newScore, isFin, alpha))
                    }
                }

                beams = allCandidates.sortedByDescending { it.normalizedScore }.take(BEAM_WIDTH)
            }
        }

        val elapsedMs = (System.nanoTime() - t0) / 1e6
        val validPairs = beams
            .map { Pair(decodeTokens(it.tokens), it.normalizedScore) }
            .filter { it.first.isNotEmpty() }
        val top3Strings = validPairs.map { it.first }.take(3)
        val top3Scores = validPairs.map { it.second }.take(3)
        val top1String = if (top3Strings.isNotEmpty()) top3Strings[0] else ""

        return ParityWordResult(
            word = word,
            top1 = top1String,
            top3 = top3Strings,
            scores = top3Scores,
            latencyMs = elapsedMs
        )
    }

    /**
     * Batched word decoding: decodes multiple words concurrently on GPU.
     */
    fun decodeBatchedWords(
        words: List<String>,
        block: DjlAerisTransformerBlock,
        ps: ParameterStore,
        baseManager: NDManager,
        alpha: Double = 0.5
    ): List<ParityWordResult> {
        val t0 = System.nanoTime()
        val numWords = words.size
        if (numWords == 0) return emptyList()

        // Prepare source tensors for all words: [numWords, 64]
        val srcBatch = IntArray(numWords * 64)
        val srcMaskBatch = BooleanArray(numWords * 64)
        for (wIdx in 0 until numWords) {
            val enc = CanonicalStudentTokenizer.encodeSource(words[wIdx], maxLen = 64)
            val ids = enc.tokenIds.toIntArray()
            val mask = enc.paddingMask.map { it.toInt() != 0 }.toBooleanArray()
            System.arraycopy(ids, 0, srcBatch, wIdx * 64, 64)
            System.arraycopy(mask, 0, srcMaskBatch, wIdx * 64, 64)
        }

        // Each word tracks its own active beams
        val wordBeams = Array(numWords) {
            mutableListOf(BeamHypo(listOf(BOS_TOKEN), 0.0, false, alpha))
        }

        baseManager.newSubManager().use { stepManager ->
            for (step in 0 until MAX_STEPS) {
                // Collect all active beams across all words
                val flatActiveBeams = mutableListOf<Triple<Int, Int, BeamHypo>>() // (wordIdx, beamIdx, hypo)
                for (wIdx in 0 until numWords) {
                    val active = wordBeams[wIdx].filter { !it.isFinished }
                    for (bIdx in active.indices) {
                        flatActiveBeams.add(Triple(wIdx, bIdx, active[bIdx]))
                    }
                }
                if (flatActiveBeams.isEmpty()) break

                val totalActive = flatActiveBeams.size
                val maxTgtLen = flatActiveBeams.maxOf { it.third.tokens.size }

                val logitsBatch = stepManager.newSubManager().use { batchManager ->
                    val curSrc = IntArray(totalActive * 64)
                    val curSrcMask = BooleanArray(totalActive * 64)
                    val curTgt = IntArray(totalActive * maxTgtLen)
                    val curTgtMask = BooleanArray(totalActive * maxTgtLen)

                    for (i in 0 until totalActive) {
                        val (wIdx, _, hypo) = flatActiveBeams[i]
                        System.arraycopy(srcBatch, wIdx * 64, curSrc, i * 64, 64)
                        System.arraycopy(srcMaskBatch, wIdx * 64, curSrcMask, i * 64, 64)
                        val toks = hypo.tokens
                        for (j in 0 until maxTgtLen) {
                            if (j < toks.size) {
                                curTgt[i * maxTgtLen + j] = toks[j]
                                curTgtMask[i * maxTgtLen + j] = false
                            } else {
                                curTgt[i * maxTgtLen + j] = PAD_TOKEN
                                curTgtMask[i * maxTgtLen + j] = true
                            }
                        }
                    }

                    val srcND = batchManager.create(curSrc, Shape(totalActive.toLong(), 64L))
                    val srcMaskND = batchManager.create(curSrcMask, Shape(totalActive.toLong(), 64L))
                    val tgtND = batchManager.create(curTgt, Shape(totalActive.toLong(), maxTgtLen.toLong()))
                    val tgtMaskND = batchManager.create(curTgtMask, Shape(totalActive.toLong(), maxTgtLen.toLong()))

                    val out = block.forward(ps, NDList(srcND, tgtND, srcMaskND, tgtMaskND), false)
                    val logitsND = out[0]
                    val allLogits = logitsND.toFloatArray()
                    val stride0 = maxTgtLen * VOCAB_SIZE
                    val stride1 = VOCAB_SIZE
                    List(totalActive) { i ->
                        val toks = flatActiveBeams[i].third.tokens
                        val lastIdx = toks.size - 1
                        val offset = i * stride0 + lastIdx * stride1
                        FloatArray(VOCAB_SIZE) { j -> allLogits[offset + j] }
                    }
                }

                // Group expansions back by word
                val wordCandidates = Array(numWords) { mutableListOf<BeamHypo>() }
                for (wIdx in 0 until numWords) {
                    wordCandidates[wIdx].addAll(wordBeams[wIdx].filter { it.isFinished })
                }

                for (i in 0 until totalActive) {
                    val (wIdx, _, hypo) = flatActiveBeams[i]
                    val shouldMaskVirama = (hypo.tokens.size == 1)
                    val logProbs = computeLogSoftmax(logitsBatch[i], shouldMaskVirama)

                    val candidates = (0 until VOCAB_SIZE).asSequence()
                        .filter { v -> v != PAD_TOKEN && v != BOS_TOKEN && !(shouldMaskVirama && v == VIRAMA_TOKEN) }
                        .map { v -> Pair(v, logProbs[v]) }
                        .sortedByDescending { it.second }
                        .take(BEAM_WIDTH)
                        .toList()

                    for ((tok, lp) in candidates) {
                        val newScore = hypo.logProb + lp
                        val isFin = (tok == EOS_TOKEN)
                        wordCandidates[wIdx].add(BeamHypo(hypo.tokens + listOf(tok), newScore, isFin, alpha))
                    }
                }

                for (wIdx in 0 until numWords) {
                    wordBeams[wIdx] = wordCandidates[wIdx].sortedByDescending { it.normalizedScore }
                        .take(BEAM_WIDTH).toMutableList()
                }
            }
        }

        val totalMs = (System.nanoTime() - t0) / 1e6
        val perWordMs = totalMs / numWords

        return words.mapIndexed { idx, w ->
            val validPairs = wordBeams[idx]
                .map { Pair(decodeTokens(it.tokens), it.normalizedScore) }
                .filter { it.first.isNotEmpty() }
            val top3Strings = validPairs.map { it.first }.take(3)
            val top3Scores = validPairs.map { it.second }.take(3)
            ParityWordResult(
                word = w,
                top1 = if (top3Strings.isNotEmpty()) top3Strings[0] else "",
                top3 = top3Strings,
                scores = top3Scores,
                latencyMs = perWordMs
            )
        }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        if (args.isEmpty()) {
            println("Usage: HindiGpuParityRunner <inputs_json> <output_json> [batch_size]")
            return
        }

        fun resolveFile(p: String): File {
            val f = File(p)
            if (f.exists()) return f.canonicalFile
            val cand1 = File("..", p)
            if (cand1.exists()) return cand1.canonicalFile
            return f.canonicalFile
        }

        val inputsFile = resolveFile(args[0])
        val outputFile = if (File(args[1]).isAbsolute) File(args[1]) else File("..", args[1]).let { if (it.parentFile?.exists() == true) it else File(args[1]) }
        val batchSize = if (args.size >= 3) args[2].toInt() else 1

        require(inputsFile.exists()) { "Inputs file not found: ${inputsFile.absolutePath}" }

        AmdNativeRuntime.ensureLoaded()

        println("==================================================")
        println("AERIS HINDI GPU PARITY & BENCHMARK RUNNER")
        println("Device:      AMD Radeon RX 6700 XT via ROCm / DJL")
        println("Inputs:      ${inputsFile.name}")
        println("Batch Size:  $batchSize")
        println("==================================================")

        val words: List<String> = json.decodeFromString(inputsFile.readText())
        println("Loaded ${words.size} input tokens.")

        val paramsPath = "transliteration-runtime-android/src/main/assets/models/transliteration/hi-IN.params"
        val paramsFile = resolveFile(paramsPath)
        require(paramsFile.exists()) { "Model params not found: ${paramsFile.absolutePath}" }

        val baseManager = NDManager.newBaseManager(Device.gpu())
        println("Created base NDManager on ${baseManager.device}")

        val tLoad0 = System.currentTimeMillis()
        val (block, ps) = DesktopCanonicalReferenceGenerator.loadBlock(paramsFile, baseManager)
        val startupTimeMs = (System.currentTimeMillis() - tLoad0).toDouble()
        println("Loaded model parameters in ${startupTimeMs.toLong()} ms.")

        // Warmup (1 word)
        println("Running warmup on GPU...")
        decodeWord("namaste", block, ps, baseManager)
        println("Warmup complete.")

        // Run full evaluation
        val results = mutableListOf<ParityWordResult>()
        val tRun0 = System.nanoTime()

        if (batchSize <= 1) {
            for ((idx, w) in words.withIndex()) {
                val r = decodeWord(w, block, ps, baseManager)
                results.add(r)
                if ((idx + 1) % 100 == 0 || idx == words.size - 1) {
                    println("  Processed ${idx + 1}/${words.size} words...")
                }
            }
        } else {
            val chunks = words.chunked(batchSize)
            var count = 0
            for (chunk in chunks) {
                val batchRes = decodeBatchedWords(chunk, block, ps, baseManager)
                results.addAll(batchRes)
                count += chunk.size
                if (count % 100 == 0 || count == words.size) {
                    println("  Processed $count/${words.size} words (batched)...")
                }
            }
        }

        val totalRunMs = (System.nanoTime() - tRun0) / 1e6
        val wordsPerSec = (words.size * 1000.0) / totalRunMs

        val latencies = results.map { it.latencyMs }.sorted()
        val p50 = latencies[latencies.size / 2]
        val p95 = latencies[(latencies.size * 95) / 100]

        println("\nCompleted ${words.size} words in ${totalRunMs / 1000.0} s.")
        println("Throughput: ${"%.2f".format(wordsPerSec)} words/sec")
        println("P50 Latency: ${"%.2f".format(p50)} ms")
        println("P95 Latency: ${"%.2f".format(p95)} ms")
        println("Startup Time: ${startupTimeMs} ms")

        val report = ParityRunReport(
            device = "AMD Radeon RX 6700 XT (0x73DF, gfx1031)",
            totalWords = words.size,
            totalTimeMs = totalRunMs,
            wordsPerSecond = wordsPerSec,
            p50LatencyMs = p50,
            p95LatencyMs = p95,
            startupTimeMs = startupTimeMs,
            batchSize = batchSize,
            results = results
        )

        outputFile.parentFile?.mkdirs()
        outputFile.writeText(json.encodeToString(report))
        println("Saved parity run report to ${outputFile.absolutePath}")

        baseManager.close()
    }
}

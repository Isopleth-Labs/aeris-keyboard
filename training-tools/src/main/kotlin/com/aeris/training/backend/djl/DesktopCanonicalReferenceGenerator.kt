package com.aeris.training.backend.djl

import ai.djl.Device
import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.DataType
import ai.djl.ndarray.types.Shape
import ai.djl.training.ParameterStore
import com.aeris.tools.storage.CanonicalStudentTokenizer
import com.aeris.tools.tokenizer.CanonicalGujaratiTokenizer
import com.aeris.tools.tokenizer.CanonicalPunjabiTokenizer
import com.aeris.transliteration.model.DjlAerisTransformerBlock
import com.aeris.transliteration.model.TransformerConfig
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

@Serializable
data class CanonicalStepTrace(
    val language: String,
    val word: String,
    val srcTokens: List<Int>,
    val encoderOutputChecksum: Long,
    val step1Logits: List<Float>,
    val step2LogitsPrefix14: List<Float>,
    val greedyTokens: List<Int>,
    val greedyString: String,
    val beam3Top1Tokens: List<Int>,
    val beam3Top1String: String,
    val beam3Top3Tokens: List<List<Int>>,
    val beam3Top3Strings: List<String>
)

@Serializable
data class CanonicalReferenceSuite(
    val generatedTimestamp: String,
    val generatorAuthority: String = "DesktopDjlAerisTransformerBlock",
    val traces: List<CanonicalStepTrace>
)

object DesktopCanonicalReferenceGenerator {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    fun computeChecksum(floats: FloatArray): Long {
        val md = MessageDigest.getInstance("SHA-256")
        val bb = ByteBuffer.allocate(floats.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (f in floats) bb.putFloat(f)
        val hash = md.digest(bb.array())
        return ByteBuffer.wrap(hash).order(ByteOrder.LITTLE_ENDIAN).long
    }

    fun loadBlock(paramsFile: File, manager: NDManager): Pair<DjlAerisTransformerBlock, ParameterStore> {
        val block = DjlAerisTransformerBlock(TransformerConfig.STUDENT_M75_BASELINE)
        val maxLen = TransformerConfig.DEFAULT_MAX_LEN.toLong()
        block.initialize(
            manager,
            DataType.FLOAT32,
            Shape(1, maxLen),
            Shape(1, maxLen),
            Shape(1, maxLen),
            Shape(1, maxLen)
        )
        val bytes = paramsFile.readBytes()
        ByteArrayInputStream(bytes).use { bais ->
            DataInputStream(bais).use { dis ->
                val magic = ByteArray(4)
                dis.readFully(magic)
                check(String(magic, Charsets.US_ASCII) == "DJL@") { "Invalid DJL magic header" }
                dis.readInt()   // modelVersion
                dis.readUTF()   // modelName
                dis.readUTF()   // dataType
                val inputDataSize = dis.readInt()
                for (i in 0 until inputDataSize) {
                    dis.readUTF()
                    val shapeLen = dis.readInt()
                    dis.skipBytes(shapeLen * 8)
                    val layoutLen = dis.readInt()
                    dis.skipBytes(layoutLen * 2)
                }
                val propSize = dis.readInt()
                for (i in 0 until propSize) {
                    dis.readUTF()
                    dis.readUTF()
                }
                block.loadParameters(manager, dis)
            }
        }
        val ps = ParameterStore(manager, false)
        return Pair(block, ps)
    }

    fun computeMaskedLogSoftmax(logits: FloatArray, maskVirama: Boolean, viramaTokenId: Int): DoubleArray {
        val vocabSize = 128
        var maxLogit = Float.NEGATIVE_INFINITY
        for (v in 0 until vocabSize) {
            if (v == 0 || v == 1) continue
            if (maskVirama && v == viramaTokenId) continue
            if (logits[v] > maxLogit) maxLogit = logits[v]
        }

        var sumExp = 0.0
        for (v in 0 until vocabSize) {
            if (v == 0 || v == 1) continue
            if (maskVirama && v == viramaTokenId) continue
            sumExp += exp((logits[v] - maxLogit).toDouble())
        }
        val logSumExp = ln(sumExp)

        val logProbs = DoubleArray(vocabSize) { Double.NEGATIVE_INFINITY }
        for (v in 0 until vocabSize) {
            if (v == 0 || v == 1) continue
            if (maskVirama && v == viramaTokenId) continue
            logProbs[v] = (logits[v] - maxLogit).toDouble() - logSumExp
        }
        return logProbs
    }

    data class Beam(
        val tokens: List<Int>,
        val logProb: Double,
        val isFinished: Boolean
    ) {
        val score: Double get() = logProb // lengthPenaltyAlpha == 0.0
    }

    fun decodeTokensToString(language: String, tokens: List<Int>): String {
        val vocab = when (language) {
            "hi-IN", "mr-IN" -> CanonicalStudentTokenizer.targetVocab
            "gu-IN" -> CanonicalGujaratiTokenizer.targetVocab
            "pa-IN" -> CanonicalPunjabiTokenizer.targetVocab
            else -> CanonicalStudentTokenizer.targetVocab
        }
        val sb = StringBuilder()
        for (i in 1 until tokens.size) {
            val id = tokens[i]
            if (id == 2) break // EOS
            if (id in 4 until vocab.size) {
                val tokStr = vocab[id]
                if (!tokStr.startsWith("<reserved_")) {
                    sb.append(tokStr)
                }
            }
        }
        return Normalizer.normalize(sb.toString().trim(), Normalizer.Form.NFC)
    }

    fun generateTrace(
        language: String,
        word: String,
        viramaTokenId: Int,
        block: DjlAerisTransformerBlock,
        ps: ParameterStore,
        baseManager: NDManager
    ): CanonicalStepTrace {
        val srcEncoded = CanonicalStudentTokenizer.encodeSource(word, maxLen = 64)
        val srcIdsArr = srcEncoded.tokenIds.toIntArray()
        val srcMaskArr = srcEncoded.paddingMask.map { it.toInt() != 0 }.toBooleanArray()

        // 1. Encoder output & checksum
        val encoderChecksum = baseManager.newSubManager().use { encManager ->
            val src = encManager.create(srcIdsArr, Shape(1L, 64L))
            val srcMask = encManager.create(srcMaskArr, Shape(1L, 64L))
            val encOut = block.encode(ps, src, srcMask, false)
            val floats = encOut.toFloatArray()
            computeChecksum(floats)
        }

        // 2. Step 1 logits (target = [BOS=1])
        val step1Logits = baseManager.newSubManager().use { stepManager ->
            val srcND = stepManager.create(srcIdsArr, Shape(1L, 64L))
            val srcMaskND = stepManager.create(srcMaskArr, Shape(1L, 64L))
            val tgtND = stepManager.create(intArrayOf(1), Shape(1L, 1L))
            val tgtMaskND = stepManager.create(booleanArrayOf(false), Shape(1L, 1L))
            val out = block.forward(ps, NDList(srcND, tgtND, srcMaskND, tgtMaskND), false)
            out[0].get("0, 0").toFloatArray().toList()
        }

        // 3. Step 2 logits for prefix [1, 4] (BOS, 4)
        val step2Logits = baseManager.newSubManager().use { stepManager ->
            val srcND = stepManager.create(srcIdsArr, Shape(1L, 64L))
            val srcMaskND = stepManager.create(srcMaskArr, Shape(1L, 64L))
            val tgtND = stepManager.create(intArrayOf(1, 4), Shape(1L, 2L))
            val tgtMaskND = stepManager.create(booleanArrayOf(false, false), Shape(1L, 2L))
            val out = block.forward(ps, NDList(srcND, tgtND, srcMaskND, tgtMaskND), false)
            out[0].get("0, 1").toFloatArray().toList()
        }

        // 4. Greedy sequence
        val maxDecodeLen = minOf(32, word.length + 6)
        val greedyTokens = mutableListOf(1) // BOS
        baseManager.newSubManager().use { grManager ->
            val srcND = grManager.create(srcIdsArr, Shape(1L, 64L))
            val srcMaskND = grManager.create(srcMaskArr, Shape(1L, 64L))
            for (step in 0 until maxDecodeLen) {
                if (greedyTokens.last() == 2) break
                val curLen = greedyTokens.size
                val logitsArr = grManager.newSubManager().use { sManager ->
                    val tgtND = sManager.create(greedyTokens.toIntArray(), Shape(1L, curLen.toLong()))
                    val tgtMaskND = sManager.create(BooleanArray(curLen) { false }, Shape(1L, curLen.toLong()))
                    val out = block.forward(ps, NDList(srcND, tgtND, srcMaskND, tgtMaskND), false)
                    out[0].get("0, ${curLen - 1}").toFloatArray()
                }
                var bestTok = 2
                var bestLogit = Float.NEGATIVE_INFINITY
                for (v in 0 until 128) {
                    if (v == 0 || v == 1) continue
                    if (curLen == 1 && v == viramaTokenId) continue
                    if (logitsArr[v] > bestLogit) {
                        bestLogit = logitsArr[v]
                        bestTok = v
                    }
                }
                greedyTokens.add(bestTok)
                if (bestTok == 2) break
            }
        }
        val greedyString = decodeTokensToString(language, greedyTokens)

        // 5. Canonical Beam-3 Search
        var beams = listOf(Beam(tokens = listOf(1), logProb = 0.0, isFinished = false))
        baseManager.newSubManager().use { bmManager ->
            for (step in 0 until maxDecodeLen) {
                if (beams.all { it.isFinished }) break
                val activeBeams = beams.filter { !it.isFinished }
                val k = activeBeams.size
                val curLen = activeBeams[0].tokens.size

                val activeLogits = bmManager.newSubManager().use { sManager ->
                    val srcBatch = IntArray(k * 64)
                    val srcMaskBatch = BooleanArray(k * 64)
                    for (b in 0 until k) {
                        System.arraycopy(srcIdsArr, 0, srcBatch, b * 64, 64)
                        System.arraycopy(srcMaskArr, 0, srcMaskBatch, b * 64, 64)
                    }
                    val srcBatchND = sManager.create(srcBatch, Shape(k.toLong(), 64L))
                    val srcMaskBatchND = sManager.create(srcMaskBatch, Shape(k.toLong(), 64L))

                    val tgtBatch = IntArray(k * curLen)
                    for (b in 0 until k) {
                        val tokList = activeBeams[b].tokens
                        for (j in 0 until curLen) {
                            tgtBatch[b * curLen + j] = tokList[j]
                        }
                    }
                    val tgtBatchND = sManager.create(tgtBatch, Shape(k.toLong(), curLen.toLong()))
                    val tgtMaskBatchND = sManager.create(BooleanArray(k * curLen) { false }, Shape(k.toLong(), curLen.toLong()))

                    val out = block.forward(ps, NDList(srcBatchND, tgtBatchND, srcMaskBatchND, tgtMaskBatchND), false)
                    val logitsND = out[0]
                    List(k) { b ->
                        logitsND.get(b.toLong(), (curLen - 1).toLong()).toFloatArray()
                    }
                }

                val nextCandidates = mutableListOf<Beam>()
                for (b in beams) {
                    if (b.isFinished) nextCandidates.add(b)
                }

                for (b in activeBeams.indices) {
                    val beam = activeBeams[b]
                    val curTokens = beam.tokens
                    val shouldMaskVirama = (curTokens.size == 1)
                    val logProbs = computeMaskedLogSoftmax(activeLogits[b], shouldMaskVirama, viramaTokenId)

                    for (v in 0 until 128) {
                        if (v == 0 || v == 1) continue
                        if (shouldMaskVirama && v == viramaTokenId) continue
                        val newLogProb = beam.logProb + logProbs[v]
                        val isFin = (v == 2)
                        nextCandidates.add(
                            Beam(
                                tokens = curTokens + listOf(v),
                                logProb = newLogProb,
                                isFinished = isFin
                            )
                        )
                    }
                }

                beams = nextCandidates.sortedWith(
                    compareByDescending<Beam> { it.score }
                        .thenByDescending { it.tokens.size }
                        .thenBy { it.tokens.joinToString(",") }
                ).take(3)
            }
        }

        val beam3Top1Tokens = beams.first().tokens
        val beam3Top1String = decodeTokensToString(language, beam3Top1Tokens)
        val beam3Top3Tokens = beams.map { it.tokens }
        val beam3Top3Strings = beams.map { decodeTokensToString(language, it.tokens) }

        return CanonicalStepTrace(
            language = language,
            word = word,
            srcTokens = srcIdsArr.take(srcEncoded.length),
            encoderOutputChecksum = encoderChecksum,
            step1Logits = step1Logits,
            step2LogitsPrefix14 = step2Logits,
            greedyTokens = greedyTokens,
            greedyString = greedyString,
            beam3Top1Tokens = beam3Top1Tokens,
            beam3Top1String = beam3Top1String,
            beam3Top3Tokens = beam3Top3Tokens,
            beam3Top3Strings = beam3Top3Strings
        )
    }

    fun generateAllTraces(
        modelsDir: File,
        words: List<String> = listOf("kya", "bharat", "dhanyawad", "ghar", "aaj", "kaam", "namaste", "online", "station", "hospital", "prashasan", "zindagi")
    ): CanonicalReferenceSuite {
        val languages = listOf(
            Triple("hi-IN", 77, File(modelsDir, "hi-IN.params")),
            Triple("mr-IN", 77, File(modelsDir, "mr-IN.params")),
            Triple("gu-IN", 72, File(modelsDir, "gu-IN.params")),
            Triple("pa-IN", 59, File(modelsDir, "pa-IN.params"))
        )

        val traces = mutableListOf<CanonicalStepTrace>()
        val device = Device.cpu()
        NDManager.newBaseManager(device, "PyTorch").use { baseManager ->
            for ((lang, virama, paramsFile) in languages) {
                check(paramsFile.exists()) { "Checkpoint file not found: ${paramsFile.absolutePath}" }
                baseManager.newSubManager().use { langManager ->
                    val (block, ps) = loadBlock(paramsFile, langManager)
                    for (word in words) {
                        println("Generating canonical desktop trace: [$lang] word='$word'")
                        val trace = generateTrace(lang, word, virama, block, ps, langManager)
                        traces.add(trace)
                    }
                }
            }
        }

        return CanonicalReferenceSuite(
            generatedTimestamp = java.time.Instant.now().toString(),
            traces = traces
        )
    }
}

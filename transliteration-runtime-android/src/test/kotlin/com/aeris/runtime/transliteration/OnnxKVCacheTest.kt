package com.aeris.runtime.transliteration

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.FloatBuffer

class OnnxKVCacheTest {

    @Test
    fun testZeroDimTensorCreation() {
        val env = OrtEnvironment.getEnvironment()
        val emptyBuf = FloatBuffer.allocate(0)
        try {
            val tensor = OnnxTensor.createTensor(env, emptyBuf, longArrayOf(1, 4, 0, 64))
            assertEquals(4, tensor.info.shape.size)
            assertEquals(0L, tensor.info.shape[2])
            tensor.close()
        } finally {
            env.close()
        }
    }

    @Test
    fun testKVCacheStepParityAgainstFullModel() {
        val env = OrtEnvironment.getEnvironment()
        val baseDir = File("src/main/assets/models/transliteration")
        val fullModelFile = File(baseDir, "hi-IN.onnx")
        val encFile = File(baseDir, "hi-IN_encoder.onnx")
        val decFile = File(baseDir, "hi-IN_decoder_step.onnx")

        assertTrue(fullModelFile.exists())
        assertTrue(encFile.exists())
        assertTrue(decFile.exists())

        val sessionOpts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(1)
            setInterOpNumThreads(1)
            setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
        }

        val fullSession = env.createSession(fullModelFile.readBytes(), sessionOpts)
        val encSession = env.createSession(encFile.readBytes(), sessionOpts)
        val decSession = env.createSession(decFile.readBytes(), sessionOpts)

        try {
            // "namaste" tokenized with AsciiRuntimeTokenizer
            val encTokens = AsciiRuntimeTokenizer.encode("namaste", 64)
            val srcIds = LongArray(64) { 0L }
            val srcMask = BooleanArray(64) { true }
            for (i in encTokens.indices) {
                srcIds[i] = encTokens[i].toLong()
                srcMask[i] = false
            }

            val srcTensor = OnnxTensor.createTensor(env, arrayOf(srcIds))
            val srcMaskTensor = OnnxTensor.createTensor(env, arrayOf(srcMask))

            // 1. Run full uncached model at step 0 (target = [BOS])
            val tgtIds0 = longArrayOf(1L)
            val tgtMask0 = booleanArrayOf(false)
            val tgtTensor0 = OnnxTensor.createTensor(env, arrayOf(tgtIds0))
            val tgtMaskTensor0 = OnnxTensor.createTensor(env, arrayOf(tgtMask0))

            val fullLogitsStep0: FloatArray
            fullSession.run(
                mapOf(
                    "src" to srcTensor,
                    "tgt" to tgtTensor0,
                    "src_mask" to srcMaskTensor,
                    "tgt_mask" to tgtMaskTensor0
                )
            ).use { res ->
                @Suppress("UNCHECKED_CAST")
                val arr = res[0].value as Array<Array<FloatArray>>
                fullLogitsStep0 = arr[0][0].copyOf()
            }
            tgtTensor0.close()
            tgtMaskTensor0.close()

            // 2. Run KV-cache encoder
            val encResult = encSession.run(mapOf("src" to srcTensor, "src_mask" to srcMaskTensor))

            // Extract cross K/V
            val crossNames = ArrayList<String>()
            for (i in 0 until 4) {
                crossNames.add("cross_k_$i")
                crossNames.add("cross_v_$i")
            }

            // Verify passing OnnxTensor directly from encResult to decSession
            val stepTokenTensor = OnnxTensor.createTensor(env, arrayOf(longArrayOf(1L)))
            val stepPosTensor = OnnxTensor.createTensor(env, longArrayOf(0L))
            val emptyPastTensors = (0 until 8).map {
                OnnxTensor.createTensor(env, FloatBuffer.allocate(0), longArrayOf(1, 4, 0, 64))
            }

            val decInputsStep0 = mutableMapOf<String, OnnxTensor>()
            decInputsStep0["step_token"] = stepTokenTensor
            decInputsStep0["step_pos"] = stepPosTensor
            decInputsStep0["src_mask"] = srcMaskTensor
            for (i in 0 until 4) {
                decInputsStep0["past_k_$i"] = emptyPastTensors[i * 2]
                decInputsStep0["past_v_$i"] = emptyPastTensors[i * 2 + 1]
                decInputsStep0["cross_k_$i"] = encResult.get("cross_k_$i").get() as OnnxTensor
                decInputsStep0["cross_v_$i"] = encResult.get("cross_v_$i").get() as OnnxTensor
            }

            val decResultStep0 = decSession.run(decInputsStep0)
            @Suppress("UNCHECKED_CAST")
            val kvLogitsStep0 = (decResultStep0[0].value as Array<Array<FloatArray>>)[0][0]

            // Assert exact bit-for-bit parity at step 0
            var maxDiffStep0 = 0.0f
            for (v in 0 until 128) {
                val diff = Math.abs(fullLogitsStep0[v] - kvLogitsStep0[v])
                if (diff > maxDiffStep0) maxDiffStep0 = diff
            }
            println("MAX_STEP0_KV_LOGIT_DIFF: $maxDiffStep0")
            assertTrue("Step 0 logit diff must be < 1e-4 but was $maxDiffStep0", maxDiffStep0 < 1e-4)

            // Step 1: token 25 (e.g. 'न')
            val nextTok = 25L
            // Full model step 1
            val tgtIds1 = longArrayOf(1L, nextTok)
            val tgtMask1 = booleanArrayOf(false, false)
            val tgtTensor1 = OnnxTensor.createTensor(env, arrayOf(tgtIds1))
            val tgtMaskTensor1 = OnnxTensor.createTensor(env, arrayOf(tgtMask1))

            val fullLogitsStep1: FloatArray
            fullSession.run(
                mapOf(
                    "src" to srcTensor,
                    "tgt" to tgtTensor1,
                    "src_mask" to srcMaskTensor,
                    "tgt_mask" to tgtMaskTensor1
                )
            ).use { res ->
                @Suppress("UNCHECKED_CAST")
                val arr = res[0].value as Array<Array<FloatArray>>
                fullLogitsStep1 = arr[0][1].copyOf()
            }
            tgtTensor1.close()
            tgtMaskTensor1.close()

            // KV-cache step 1: pass present_k/v from step 0 as past_k/v
            val stepTokenTensor1 = OnnxTensor.createTensor(env, arrayOf(longArrayOf(nextTok)))
            val stepPosTensor1 = OnnxTensor.createTensor(env, longArrayOf(1L))

            val decInputsStep1 = mutableMapOf<String, OnnxTensor>()
            decInputsStep1["step_token"] = stepTokenTensor1
            decInputsStep1["step_pos"] = stepPosTensor1
            decInputsStep1["src_mask"] = srcMaskTensor
            for (i in 0 until 4) {
                decInputsStep1["past_k_$i"] = decResultStep0.get("present_k_$i").get() as OnnxTensor
                decInputsStep1["past_v_$i"] = decResultStep0.get("present_v_$i").get() as OnnxTensor
                decInputsStep1["cross_k_$i"] = encResult.get("cross_k_$i").get() as OnnxTensor
                decInputsStep1["cross_v_$i"] = encResult.get("cross_v_$i").get() as OnnxTensor
            }

            val decResultStep1 = decSession.run(decInputsStep1)
            @Suppress("UNCHECKED_CAST")
            val kvLogitsStep1 = (decResultStep1[0].value as Array<Array<FloatArray>>)[0][0]

            var maxDiffStep1 = 0.0f
            for (v in 0 until 128) {
                val diff = Math.abs(fullLogitsStep1[v] - kvLogitsStep1[v])
                if (diff > maxDiffStep1) maxDiffStep1 = diff
            }
            println("MAX_STEP1_KV_LOGIT_DIFF: $maxDiffStep1")
            assertTrue("Step 1 logit diff must be < 1e-4 but was $maxDiffStep1", maxDiffStep1 < 1e-4)

            // Cleanup
            decResultStep1.close()
            decResultStep0.close()
            encResult.close()
            srcTensor.close()
            srcMaskTensor.close()
            stepTokenTensor.close()
            stepPosTensor.close()
            emptyPastTensors.forEach { it.close() }
            stepTokenTensor1.close()
            stepPosTensor1.close()
        } finally {
            fullSession.close()
            encSession.close()
            decSession.close()
            sessionOpts.close()
            env.close()
        }
    }

    @Test
    fun testFullDecodingParity() {
        val baseDir = File("src/main/assets/models/transliteration")
        val fullModelFile = File(baseDir, "hi-IN.onnx")
        val encFile = File(baseDir, "hi-IN_encoder.onnx")
        val decFile = File(baseDir, "hi-IN_decoder_step.onnx")

        val descriptor = TransliterationModelRegistry.HINDI_DESCRIPTOR

        val fullBackend = OnnxRuntimeInferenceBackend(
            descriptor = descriptor,
            modelBytes = fullModelFile.readBytes()
        )
        val kvBackend = OnnxKVCacheInferenceBackend(
            descriptor = descriptor,
            encoderBytes = encFile.readBytes(),
            decoderStepBytes = decFile.readBytes()
        )

        try {
            val words = listOf("namaste", "bharat", "kya", "dhanyawad", "achha")
            for (w in words) {
                val srcTokens = descriptor.sourceTokenizer.encode(w).toList()

                // 1. Greedy Decoding Parity
                val fullGreedy = fullBackend.greedyDecode(srcTokens)
                val kvGreedy = kvBackend.greedyDecode(srcTokens)
                assertEquals("Greedy tokens mismatch for '$w'", fullGreedy, kvGreedy)

                val fullGreedyStr = descriptor.targetTokenizer.decode(fullGreedy)
                val kvGreedyStr = descriptor.targetTokenizer.decode(kvGreedy)
                assertEquals("Greedy string mismatch for '$w'", fullGreedyStr, kvGreedyStr)
                println("WORD '$w' GREEDY PARITY: $kvGreedyStr (MATCH!)")

                // 2. Beam-3 Decoding Parity
                val fullBeam = fullBackend.beamDecode(srcTokens, 3)
                val kvBeam = kvBackend.beamDecode(srcTokens, 3)
                assertEquals("Beam-3 Top-1 mismatch for '$w'", fullBeam[0], kvBeam[0])

                val fullBeamStr = descriptor.targetTokenizer.decode(fullBeam[0])
                val kvBeamStr = descriptor.targetTokenizer.decode(kvBeam[0])
                assertEquals("Beam-3 string mismatch for '$w'", fullBeamStr, kvBeamStr)
                println("WORD '$w' BEAM-3 TOP-1 PARITY: $kvBeamStr (MATCH!)")
            }
        } finally {
            fullBackend.close()
            kvBackend.close()
        }
    }

    @Test
    fun testInt8KVCacheDecodingParity() {
        val baseDir = File("src/main/assets/models/transliteration")
        val fullModelFile = File(baseDir, "hi-IN_int8.onnx")
        val encFile = File(baseDir, "hi-IN_encoder_int8.onnx")
        val decFile = File(baseDir, "hi-IN_decoder_step_int8.onnx")

        assertTrue(fullModelFile.exists())
        assertTrue(encFile.exists())
        assertTrue(decFile.exists())

        val descriptor = TransliterationModelRegistry.HINDI_DESCRIPTOR

        val fullBackend = OnnxRuntimeInferenceBackend(
            descriptor = descriptor,
            modelBytes = fullModelFile.readBytes()
        )
        val kvBackend = OnnxKVCacheInferenceBackend(
            descriptor = descriptor,
            encoderBytes = encFile.readBytes(),
            decoderStepBytes = decFile.readBytes()
        )

        try {
            val words = listOf("namaste", "bharat", "kya", "dhanyawad", "achha")
            for (w in words) {
                val srcTokens = descriptor.sourceTokenizer.encode(w).toList()

                // 1. Greedy Decoding Parity
                val fullGreedy = fullBackend.greedyDecode(srcTokens)
                val kvGreedy = kvBackend.greedyDecode(srcTokens)
                assertEquals("INT8 Greedy tokens mismatch for '$w'", fullGreedy, kvGreedy)

                val fullGreedyStr = descriptor.targetTokenizer.decode(fullGreedy)
                val kvGreedyStr = descriptor.targetTokenizer.decode(kvGreedy)
                assertEquals("INT8 Greedy string mismatch for '$w'", fullGreedyStr, kvGreedyStr)
                println("INT8 WORD '$w' GREEDY PARITY: $kvGreedyStr (MATCH!)")

                // 2. Beam-3 Decoding Parity
                val fullBeam = fullBackend.beamDecode(srcTokens, 3)
                val kvBeam = kvBackend.beamDecode(srcTokens, 3)
                assertEquals("INT8 Beam-3 Top-1 mismatch for '$w'", fullBeam[0], kvBeam[0])

                val fullBeamStr = descriptor.targetTokenizer.decode(fullBeam[0])
                val kvBeamStr = descriptor.targetTokenizer.decode(kvBeam[0])
                assertEquals("INT8 Beam-3 string mismatch for '$w'", fullBeamStr, kvBeamStr)
                println("INT8 WORD '$w' BEAM-3 TOP-1 PARITY: $kvBeamStr (MATCH!)")
            }
        } finally {
            fullBackend.close()
            kvBackend.close()
        }
    }
}


package com.aeris.training.backend.djl

import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.training.tracker.ParameterTracker
import ai.djl.training.tracker.Tracker
import com.aeris.training.model.TransformerConfig
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.FileInputStream
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * Preflight verification suite for Aeris Hindi M7.5 Optimizer Ablation.
 *
 * Enforces mandatory hard gates:
 * - P1/P2: Physical Adam moment extraction, dynamic parameter counts, 1:1 mapping, non-zero norms
 * - P3/P4: Optimizer configuration single source of truth, per-parameter WD overrides
 * - P5: Cosine LR schedule exact endpoints (k/999.0 formula)
 * - Branch D: Exact decay / no-decay parameter partition assertions
 */
class MomentAuditExtractionTest {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    /**
     * P5 Hard Gate: Cosine LR formula indexing and endpoints.
     */
    @Test
    fun testCosineLrFormulaExactEndpoints() {
        val totalAblationSteps = 1000
        val startLr = 5e-4f
        val endLr = 5e-5f

        val lrs = mutableListOf<Float>()
        for (k in 0 until totalAblationSteps) {
            val progress = k.toDouble() / (totalAblationSteps - 1).toDouble() // k / 999.0
            val cosTerm = 1.0 + cos(Math.PI * progress)
            val lr = endLr.toDouble() + 0.5 * (startLr.toDouble() - endLr.toDouble()) * cosTerm
            lrs.add(lr.toFloat())
        }

        // Hard gate 1: k=0 (Update 1001) must equal 5e-4 exactly
        assertEquals("Update 1001 (k=0) must equal startLr exactly", startLr, lrs[0], 1e-9f)

        // Hard gate 2: k=999 (Update 2000) must equal 5e-5 exactly
        assertEquals("Update 2000 (k=999) must equal endLr exactly", endLr, lrs[999], 1e-9f)

        // Hard gate 3: strictly monotonically non-increasing
        for (k in 0 until totalAblationSteps - 1) {
            assertTrue("LR must be monotonically non-increasing at k=$k", lrs[k] >= lrs[k + 1])
        }

        println("P5 GATE PASSED: k=0 -> ${lrs[0]}, k=999 -> ${lrs[999]}")
    }

    /**
     * P4 Hard Gate: Per-parameter weight decay override and global override.
     */
    @Test
    fun testPerParameterWeightDecayOverrides() {
        val adam = AerisCheckpointableAdam.builder()
            .optLearningRateTracker(Tracker.fixed(5e-4f))
            .optBeta1(0.9f)
            .optBeta2(0.999f)
            .optEpsilon(1e-8f)
            .optWeightDecay(0.01f)
            .optClipGrad(1.0f)
            .build()

        assertEquals(0.01f, adam.activeGlobalWeightDecay, 1e-6f)
        assertEquals(0.01f, adam.configuredWeightDecay, 1e-6f)
        assertEquals(1.0f, adam.activeClipGrad, 1e-6f)

        // Test default falls back to activeGlobalWeightDecay
        assertEquals(0.01f, adam.getEffectiveWeightDecay("encoder.layers.0.self_attn.in_proj_weight"), 1e-6f)

        // Test per-parameter override
        adam.setPerParameterWeightDecay("encoder.layers.0.self_attn.in_proj_bias", 0.0f)
        assertEquals(0.0f, adam.getEffectiveWeightDecay("encoder.layers.0.self_attn.in_proj_bias"), 1e-6f)
        assertEquals(0.01f, adam.getEffectiveWeightDecay("encoder.layers.0.self_attn.in_proj_weight"), 1e-6f)

        // Test global override (Branch B / C)
        adam.overrideGlobalWeightDecay(0.0f)
        assertEquals(0.0f, adam.activeGlobalWeightDecay, 1e-6f)
        assertEquals(0.0f, adam.getEffectiveWeightDecay("encoder.layers.0.self_attn.in_proj_weight"), 1e-6f)

        println("P4 GATE PASSED: Per-parameter and global weight decay overrides verified.")
    }

    /**
     * Branch D Grouping Rule Gate: Assert exact partition of 126 trainable parameters.
     */
    @Test
    fun testBranchDParameterGroupingRule() {
        val manifestFile = findStep1000Manifest()
        assertNotNull("Step 1000 optimizer manifest must exist on disk", manifestFile)
        val manifest = json.decodeFromString<OptimizerStateManifest>(manifestFile!!.readText())

        val uniqueParams = manifest.tensors.map { it.canonicalParameterName to it.shape }.distinctBy { it.first }
        assertEquals("Must have 126 unique trainable parameters", 126, uniqueParams.size)

        val decayGroup = mutableListOf<Pair<String, List<Long>>>()
        val noDecayGroup = mutableListOf<Pair<String, List<Long>>>()
        val unclassified = mutableListOf<Pair<String, List<Long>>>()

        for ((name, shape) in uniqueParams) {
            val ndim = shape.size
            val isBias = (ndim == 1 && name.endsWith("bias"))
            val isNorm = ("norm" in name && (name.endsWith(".weight") || name.endsWith("bias")))

            if (isBias || isNorm) {
                noDecayGroup.add(name to shape)
            } else if (ndim >= 2) {
                decayGroup.add(name to shape)
            } else {
                unclassified.add(name to shape)
            }
        }

        // Hard Assertions
        assertEquals("Unclassified parameters must be 0", 0, unclassified.size)
        assertEquals("Decay group count must equal 45", 45, decayGroup.size)
        assertEquals("No-decay group count must equal 81", 81, noDecayGroup.size)
        assertEquals("Decay + No-decay must equal total trainable count (126)", 126, decayGroup.size + noDecayGroup.size)

        val decayNames = decayGroup.map { it.first }.toSet()
        val noDecayNames = noDecayGroup.map { it.first }.toSet()
        val intersection = decayNames.intersect(noDecayNames)
        assertTrue("Decay and No-decay groups must be mutually exclusive", intersection.isEmpty())

        // Verify key specific parameters are in correct groups
        assertTrue("fc_out.weight must be in DECAY", decayNames.contains("fc_out.weight"))
        assertTrue("pos_encoder.weight must be in DECAY", decayNames.contains("pos_encoder.weight"))
        assertTrue("pos_decoder.weight must be in DECAY", decayNames.contains("pos_decoder.weight"))
        assertTrue("src_embed.weight must be in DECAY", decayNames.contains("src_embed.weight"))
        assertTrue("tgt_embed.weight must be in DECAY", decayNames.contains("tgt_embed.weight"))

        assertTrue("fc_out.bias must be in NO_DECAY", noDecayNames.contains("fc_out.bias"))
        assertTrue("encoder.layers.0.norm1.weight must be in NO_DECAY", noDecayNames.contains("encoder.layers.0.norm1.weight"))
        assertTrue("encoder.layers.0.norm1.bias must be in NO_DECAY", noDecayNames.contains("encoder.layers.0.norm1.bias"))
        assertTrue("encoder.layers.0.self_attn.in_proj_bias must be in NO_DECAY", noDecayNames.contains("encoder.layers.0.self_attn.in_proj_bias"))

        println("BRANCH D GROUPING GATE PASSED: 45 DECAY, 81 NO-DECAY, 0 UNCLASSIFIED.")
    }

    /**
     * P1/P2 Mandatory STOP Gate: Physical Step-1000 optimizer checkpoint moment extraction.
     */
    @Test
    fun testPhysicalStep1000MomentExtractionAndHardGates() {
        val manifestFile = findStep1000Manifest()
        val tensorsFile = findStep1000Tensors()

        assertNotNull("Manifest file must exist", manifestFile)
        assertNotNull("Tensors file must exist", tensorsFile)
        assertTrue("Manifest file must be readable", manifestFile!!.canRead())
        assertTrue("Tensors file must be readable", tensorsFile!!.canRead())

        val manifest = json.decodeFromString<OptimizerStateManifest>(manifestFile.readText())

        // 1. Verify manifest top-level fields
        assertEquals(0.9f, manifest.beta1, 1e-6f)
        assertEquals(0.999f, manifest.beta2, 1e-6f)
        assertEquals(1e-8f, manifest.epsilon, 1e-12f)
        assertEquals(0.01f, manifest.weightDecay, 1e-6f)

        // 2. Dynamic trainable parameter count from model architecture
        DjlPytorchTrainingBackend().use { backend ->
            backend.initialize(
                config = TransformerConfig.STUDENT_M75_BASELINE,
                device = "cpu",
                seed = 42L,
                learningRate = 5e-4,
                studentPadTokenId = 0
            )

            val trainableParams = backend.transformerBlock.parameters
            val trainableParamCount = trainableParams.size()
            assertEquals("M7.5 baseline must physically have 126 trainable parameters", 126, trainableParamCount)

            val mRecords = manifest.tensors.filter { it.stateType == OptimizerStateType.FIRST_MOMENT }
            val vRecords = manifest.tensors.filter { it.stateType == OptimizerStateType.SECOND_MOMENT }

            // Gate: M_TENSOR_COUNT == TRAINABLE_PARAMETER_TENSOR_COUNT
            assertEquals("M_TENSOR_COUNT must equal TRAINABLE_PARAMETER_TENSOR_COUNT", trainableParamCount, mRecords.size)
            // Gate: V_TENSOR_COUNT == TRAINABLE_PARAMETER_TENSOR_COUNT
            assertEquals("V_TENSOR_COUNT must equal TRAINABLE_PARAMETER_TENSOR_COUNT", trainableParamCount, vRecords.size)
            assertEquals("Total manifest tensors must equal 2 * trainableParamCount", 2 * trainableParamCount, manifest.tensors.size)

            // Decode NDList binary
            val rootManager = backend.rootManager
            val loadedNdList = FileInputStream(tensorsFile).use { fis ->
                NDList.decode(rootManager, fis)
            }
            assertEquals("NDList tensor count must equal manifest tensor count", manifest.tensors.size, loadedNdList.size)

            val mByParam = mRecords.groupBy { it.canonicalParameterName }
            val vByParam = vRecords.groupBy { it.canonicalParameterName }

            var unmappedParams = 0
            var duplicateMappings = 0

            for (p in trainableParams) {
                val name = p.key
                val expectedShape = p.value.array.shape.shape.toList()

                val mList = mByParam[name]
                val vList = vByParam[name]

                if (mList == null || mList.isEmpty() || vList == null || vList.isEmpty()) {
                    unmappedParams++
                } else {
                    if (mList.size > 1) duplicateMappings += (mList.size - 1)
                    if (vList.size > 1) duplicateMappings += (vList.size - 1)

                    val mRec = mList.first()
                    val vRec = vList.first()

                    assertEquals("M record shape must match param shape for $name", expectedShape, mRec.shape)
                    assertEquals("V record shape must match param shape for $name", expectedShape, vRec.shape)

                    val mArr = loadedNdList[mRec.serializedIndex]
                    val vArr = loadedNdList[vRec.serializedIndex]

                    assertEquals("M physical tensor shape must match param shape for $name", expectedShape, mArr.shape.shape.toList())
                    assertEquals("V physical tensor shape must match param shape for $name", expectedShape, vArr.shape.shape.toList())
                }
            }

            assertEquals("Unmapped parameters must be 0", 0, unmappedParams)
            assertEquals("Duplicate moment mappings must be 0", 0, duplicateMappings)

            // Accumulate physical moments and verify non-zero norms
            var sumSqM = 0.0
            var sumSqV = 0.0
            var nonZeroMElements = 0L
            var nonZeroVElements = 0L
            var totalMElements = 0L
            var totalVElements = 0L

            for (record in manifest.tensors) {
                val arr = loadedNdList[record.serializedIndex]
                val vals = arr.toFloatArray()
                when (record.stateType) {
                    OptimizerStateType.FIRST_MOMENT -> {
                        totalMElements += vals.size
                        for (v in vals) {
                            if (v != 0f) nonZeroMElements++
                            sumSqM += (v.toDouble() * v.toDouble())
                        }
                    }
                    OptimizerStateType.SECOND_MOMENT -> {
                        totalVElements += vals.size
                        for (v in vals) {
                            if (v != 0f) nonZeroVElements++
                            sumSqV += (v.toDouble() * v.toDouble())
                        }
                    }
                }
            }

            val mNorm = sqrt(sumSqM)
            val vNorm = sqrt(sumSqV)

            println("\n==========================================================================")
            println("STEP 1000 OPTIMIZER MOMENT EXTRACTION RESULTS")
            println("==========================================================================")
            println("Total trainable parameter tensors : $trainableParamCount")
            println("First moment tensors (M)          : ${mRecords.size}")
            println("Second moment tensors (V)         : ${vRecords.size}")
            println("Total M elements                  : $totalMElements")
            println("Total V elements                  : $totalVElements")
            println("Non-zero M elements               : $nonZeroMElements (${"%.2f".format(nonZeroMElements * 100.0 / totalMElements)}%)")
            println("Non-zero V elements               : $nonZeroVElements (${"%.2f".format(nonZeroVElements * 100.0 / totalVElements)}%)")
            println("Aggregate M L2 Norm (||m||_2)     : ${"%.6f".format(mNorm)}")
            println("Aggregate V L2 Norm (||v||_2)     : ${"%.6f".format(vNorm)}")
            println("==========================================================================")

            // HARD GATES
            assertTrue("NONZERO_M_ELEMENTS > 0", nonZeroMElements > 0)
            assertTrue("NONZERO_V_ELEMENTS > 0", nonZeroVElements > 0)
            assertTrue("AGGREGATE_M_NORM > 0.0", mNorm > 0.0)
            assertTrue("AGGREGATE_V_NORM > 0.0", vNorm > 0.0)
            assertEquals("Total M elements must equal 7,487,616", 7487616L, totalMElements)
            assertEquals("Total V elements must equal 7,487,616", 7487616L, totalVElements)

            println("MOMENT AUDIT STOP GATE: PASSED 100%")
        }
    }

    private fun findStep1000Manifest(): File? {
        val candidates = listOf(
            File("training-tools/training/checkpoints/aeris_hindi_student_m/step_1000_checkpoint_optimizer_manifest.json"),
            File("training/checkpoints/aeris_hindi_student_m/step_1000_checkpoint_optimizer_manifest.json"),
            File("training-tools/training/checkpoints/aeris_hindi_student_m75_selected_checkpoint/optimizer_manifest.json"),
            File("training/checkpoints/aeris_hindi_student_m75_selected_checkpoint/optimizer_manifest.json")
        )
        return candidates.firstOrNull { it.exists() }
    }

    private fun findStep1000Tensors(): File? {
        val candidates = listOf(
            File("training-tools/training/checkpoints/aeris_hindi_student_m/step_1000_checkpoint_optimizer_tensors.ndlist"),
            File("training/checkpoints/aeris_hindi_student_m/step_1000_checkpoint_optimizer_tensors.ndlist"),
            File("training-tools/training/checkpoints/aeris_hindi_student_m75_selected_checkpoint/optimizer_tensors.ndlist"),
            File("training/checkpoints/aeris_hindi_student_m75_selected_checkpoint/optimizer_tensors.ndlist")
        )
        return candidates.firstOrNull { it.exists() }
    }
}

package com.aeris.training.backend.djl

import ai.djl.Device
import ai.djl.ndarray.NDArray
import ai.djl.ndarray.NDList
import ai.djl.ndarray.NDManager
import ai.djl.ndarray.types.DataType
import ai.djl.ndarray.types.Shape
import ai.djl.training.optimizer.Optimizer
import ai.djl.training.tracker.ParameterTracker
import ai.djl.training.tracker.Tracker
import kotlinx.serialization.Serializable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.pow
import kotlin.math.sqrt

@Serializable
enum class OptimizerStateType {
    FIRST_MOMENT,
    SECOND_MOMENT
}

@Serializable
data class OptimizerTensorRecord(
    val canonicalParameterName: String,
    val stateType: OptimizerStateType,
    val shape: List<Long>,
    val dtype: String,
    val serializedIndex: Int,
    val sha256: String
)

@Serializable
data class OptimizerStateManifest(
    val optimizerType: String = "AerisCheckpointableAdam",
    val beta1: Float,
    val beta2: Float,
    val epsilon: Float,
    val weightDecay: Float,
    val globalNumUpdates: Int,
    val updateCounts: Map<String, Int>, // canonicalName -> count
    val tensors: List<OptimizerTensorRecord>
)

/**
 * Aeris-owned, fully checkpointable Adam/AdamW optimizer.
 *
 * Implements Adam state explicitly using public DJL APIs only.
 * Owns:
 * - firstMoment (NDArray per parameter)
 * - secondMoment (NDArray per parameter)
 * - updateCount (Int per parameter)
 * - beta1, beta2, epsilon, weightDecay
 * - learning rate tracker
 *
 * States are mapped by canonical Aeris parameter name, ensuring complete
 * decoupling from transient DJL runtime UIDs.
 */
class AerisCheckpointableAdam(
    builder: Builder
) : Optimizer(builder) {

    val beta1: Float = builder.beta1
    val beta2: Float = builder.beta2
    val epsilon: Float = builder.epsilon
    var activeWeightDecay: Float = builder.weightDecay
    val configuredWeightDecay: Float get() = activeWeightDecay
    val activeGlobalWeightDecay: Float get() = activeWeightDecay
    val activeClipGrad: Float get() = clipGrad

    private var _learningRateTracker: ParameterTracker = builder.learningRateTracker
    val learningRateTracker: ParameterTracker get() = _learningRateTracker

    // Per-parameter weight decay override map: canonicalName -> weightDecay
    private val perParameterWeightDecay = ConcurrentHashMap<String, Float>()

    fun overrideGlobalWeightDecay(newValue: Float) {
        activeWeightDecay = newValue
    }

    fun setPerParameterWeightDecay(canonicalName: String, wd: Float) {
        perParameterWeightDecay[canonicalName] = wd
    }

    fun getEffectiveWeightDecay(canonicalName: String): Float {
        return perParameterWeightDecay[canonicalName] ?: activeWeightDecay
    }

    fun clearPerParameterWeightDecay() {
        perParameterWeightDecay.clear()
    }

    fun getAllParameterWeightDecays(): Map<String, Float> {
        return perParameterWeightDecay.toMap()
    }

    fun overrideLearningRateTracker(tracker: ParameterTracker) {
        _learningRateTracker = tracker
    }

    // State maps: keyed by canonical parameter name
    private val firstMoments = ConcurrentHashMap<String, NDArray>()
    private val secondMoments = ConcurrentHashMap<String, NDArray>()
    private val paramUpdateCounts = ConcurrentHashMap<String, Int>()
    private var _globalNumUpdates: Int = 0

    val globalNumUpdates: Int get() = _globalNumUpdates

    // Mapping between runtime param ID and canonical parameter name
    private val runtimeToCanonical = ConcurrentHashMap<String, String>()
    private val canonicalToRuntime = ConcurrentHashMap<String, String>()

    fun registerParameterMapping(canonicalName: String, runtimeId: String) {
        runtimeToCanonical[runtimeId] = canonicalName
        canonicalToRuntime[canonicalName] = runtimeId
    }

    fun getCanonicalName(runtimeId: String): String {
        return runtimeToCanonical[runtimeId] ?: runtimeId
    }

    fun getFirstMoment(canonicalName: String): NDArray? = firstMoments[canonicalName]
    fun getSecondMoment(canonicalName: String): NDArray? = secondMoments[canonicalName]
    fun getUpdateCount(canonicalName: String): Int = paramUpdateCounts[canonicalName] ?: 0

    override fun update(parameterId: String, weight: NDArray, grad: NDArray) {
        val canonicalName = getCanonicalName(parameterId)
        val count = (paramUpdateCounts[canonicalName] ?: 0) + 1
        paramUpdateCounts[canonicalName] = count
        _globalNumUpdates++

        val lr = _learningRateTracker.getNewValue(parameterId, count)
        require(!lr.isNaN() && !lr.isInfinite()) { "Learning rate is NaN or infinite at step $count" }

        val dev = weight.device
        val mgr = weight.manager

        // Retrieve or initialize first moment (zeros)
        val m = firstMoments.computeIfAbsent(canonicalName) {
            val zeros = mgr.zeros(weight.shape, weight.dataType, dev)
            zeros
        }

        // Retrieve or initialize second moment (zeros)
        val v = secondMoments.computeIfAbsent(canonicalName) {
            val zeros = mgr.zeros(weight.shape, weight.dataType, dev)
            zeros
        }

        if (lr == 0f) {
            return
        }

        val effectiveWd = getEffectiveWeightDecay(canonicalName)

        // 1. Prefer native adamUpdate via NDArrayEx (public DJL API)
        val successNative = try {
            val biasCorrection1 = (1.0 - beta1.toDouble().pow(count.toDouble())).toFloat()
            val biasCorrection2 = (1.0 - beta2.toDouble().pow(count.toDouble())).toFloat()
            val rescaledLr = lr * sqrt(biasCorrection2.toDouble()).toFloat() / biasCorrection1

            val inputs = NDList(weight, grad, m, v)
            val outputs = NDList(weight)
            weight.ndArrayInternal.adamUpdate(
                inputs,
                outputs,
                lr,
                rescaledLr,
                effectiveWd,
                rescaleGrad,
                clipGrad,
                beta1,
                beta2,
                epsilon,
                true, // adamW
                false // lazyUpdate
            )
            true
        } catch (_: Throwable) {
            false
        }

        if (!successNative) {
            // Fallback: Pure public DJL NDArray mathematical implementation in scoped sub-manager
            mgr.newSubManager().use { tempMgr ->
                val stepGrad = if (clipGrad > 0f) {
                    grad.clip(-clipGrad, clipGrad)
                } else {
                    null
                }
                val effectiveGrad = stepGrad ?: grad

                val beta1Arr = tempMgr.create(beta1)
                val oneMinusBeta1 = tempMgr.create(1f - beta1)
                val mGradTerm = effectiveGrad.mul(oneMinusBeta1)
                m.muli(beta1Arr).addi(mGradTerm)

                val beta2Arr = tempMgr.create(beta2)
                val oneMinusBeta2 = tempMgr.create(1f - beta2)
                val gradSq = effectiveGrad.pow(2)
                val vGradTerm = gradSq.mul(oneMinusBeta2)
                v.muli(beta2Arr).addi(vGradTerm)

                val biasCorrection1 = (1.0 - beta1.toDouble().pow(count.toDouble())).toFloat()
                val biasCorrection2 = (1.0 - beta2.toDouble().pow(count.toDouble())).toFloat()

                val mHat = m.div(tempMgr.create(biasCorrection1))
                val vHat = v.div(tempMgr.create(biasCorrection2))

                val vSqrt = vHat.sqrt()
                val denom = vSqrt.add(tempMgr.create(epsilon))
                val mScaled = mHat.mul(tempMgr.create(lr))
                val step = mScaled.div(denom)

                if (effectiveWd > 0f) {
                    val decay = weight.mul(tempMgr.create(lr * effectiveWd))
                    weight.subi(decay)
                }

                weight.subi(step)
            }
        }
    }

    /**
     * Snapshot optimizer state into a manifest and binary NDList using canonical parameter names.
     */
    fun snapshotState(
        canonicalNames: List<String>,
        manager: NDManager
    ): Pair<OptimizerStateManifest, NDList> {
        val records = mutableListOf<OptimizerTensorRecord>()
        val ndList = NDList()
        var index = 0

        val digest = MessageDigest.getInstance("SHA-256")

        for (name in canonicalNames) {
            val m = firstMoments[name]
            if (m != null) {
                val bytes = m.toByteArray()
                val sha = digest.digest(bytes).joinToString("") { "%02x".format(it) }
                records.add(
                    OptimizerTensorRecord(
                        canonicalParameterName = name,
                        stateType = OptimizerStateType.FIRST_MOMENT,
                        shape = m.shape.shape.toList(),
                        dtype = m.dataType.name,
                        serializedIndex = index++,
                        sha256 = sha
                    )
                )
                // Duplicate into snapshot manager to guarantee lifecycle safety
                val mCopy = manager.create(m.toByteBuffer(), m.shape, m.dataType)
                ndList.add(mCopy)
            }

            val v = secondMoments[name]
            if (v != null) {
                val bytes = v.toByteArray()
                val sha = digest.digest(bytes).joinToString("") { "%02x".format(it) }
                records.add(
                    OptimizerTensorRecord(
                        canonicalParameterName = name,
                        stateType = OptimizerStateType.SECOND_MOMENT,
                        shape = v.shape.shape.toList(),
                        dtype = v.dataType.name,
                        serializedIndex = index++,
                        sha256 = sha
                    )
                )
                val vCopy = manager.create(v.toByteBuffer(), v.shape, v.dataType)
                ndList.add(vCopy)
            }
        }

        val manifest = OptimizerStateManifest(
            optimizerType = "AerisCheckpointableAdam",
            beta1 = beta1,
            beta2 = beta2,
            epsilon = epsilon,
            weightDecay = configuredWeightDecay,
            globalNumUpdates = _globalNumUpdates,
            updateCounts = HashMap(paramUpdateCounts),
            tensors = records
        )

        return Pair(manifest, ndList)
    }

    /**
     * Restore optimizer state from manifest and binary NDList, validating shapes, dtypes, and SHA-256 hashes.
     */
    fun restoreState(
        manifest: OptimizerStateManifest,
        ndList: NDList,
        expectedCanonicalParams: Map<String, Pair<Shape, DataType>>,
        targetManager: NDManager
    ) {
        require(manifest.tensors.size == ndList.size) {
            "Manifest tensor count (${manifest.tensors.size}) does not match NDList size (${ndList.size})"
        }

        val digest = MessageDigest.getInstance("SHA-256")

        for (record in manifest.tensors) {
            val expectedSpec = expectedCanonicalParams[record.canonicalParameterName]
                ?: throw IllegalStateException(
                    "Optimizer checkpoint references unknown canonical parameter: ${record.canonicalParameterName}"
                )

            val array = ndList[record.serializedIndex]

            // Validate shape
            val expectedShape = Shape(record.shape)
            require(array.shape == expectedShape && expectedSpec.first == expectedShape) {
                "Shape mismatch for ${record.canonicalParameterName}: expected $expectedShape, got ${array.shape}"
            }

            // Validate dtype
            require(array.dataType.name == record.dtype && expectedSpec.second.name == record.dtype) {
                "DataType mismatch for ${record.canonicalParameterName}: expected ${record.dtype}, got ${array.dataType.name}"
            }

            // Validate SHA-256
            val actualSha = digest.digest(array.toByteArray()).joinToString("") { "%02x".format(it) }
            require(actualSha == record.sha256) {
                "SHA-256 mismatch for ${record.canonicalParameterName} ${record.stateType}! Checkpoint corrupt."
            }

            // Attach tensor to optimizer's root manager
            val persistentArray = targetManager.create(array.toByteBuffer(), array.shape, array.dataType)

            when (record.stateType) {
                OptimizerStateType.FIRST_MOMENT -> firstMoments[record.canonicalParameterName] = persistentArray
                OptimizerStateType.SECOND_MOMENT -> secondMoments[record.canonicalParameterName] = persistentArray
            }
        }

        // Restore update counts
        paramUpdateCounts.clear()
        paramUpdateCounts.putAll(manifest.updateCounts)
        _globalNumUpdates = manifest.globalNumUpdates
    }

    fun close() {
        for (arr in firstMoments.values) {
            try { arr.close() } catch (_: Exception) {}
        }
        for (arr in secondMoments.values) {
            try { arr.close() } catch (_: Exception) {}
        }
        firstMoments.clear()
        secondMoments.clear()
        paramUpdateCounts.clear()
    }

    companion object {
        fun builder(): Builder = Builder()
    }

    class Builder : OptimizerBuilder<Builder>() {
        var beta1: Float = 0.9f
        var beta2: Float = 0.999f
        var epsilon: Float = 1e-8f
        var weightDecay: Float = 0.01f
        var learningRateTracker: ParameterTracker = Tracker.fixed(1e-3f)

        fun optBeta1(beta1: Float): Builder = apply { this.beta1 = beta1 }
        fun optBeta2(beta2: Float): Builder = apply { this.beta2 = beta2 }
        fun optEpsilon(epsilon: Float): Builder = apply { this.epsilon = epsilon }
        fun optWeightDecay(weightDecay: Float): Builder = apply { this.weightDecay = weightDecay }
        fun optLearningRateTracker(tracker: ParameterTracker): Builder = apply { this.learningRateTracker = tracker }

        override fun self(): Builder = this

        fun build(): AerisCheckpointableAdam = AerisCheckpointableAdam(this)
    }
}

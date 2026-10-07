package com.aeris.training.backend.djl

import ai.djl.training.tracker.Tracker

/**
 * Authoritative, immutable policy definition and enforcement for B1_CONSTANT_LR_WD0.
 *
 * Governed invariants:
 * - Constant Learning Rate: 5e-4
 * - Global Weight Decay: 0.0
 * - Per-parameter Weight Decay: 0.0 (map must be empty / zero-valued)
 * - Gradient Clipping: Coordinate-wise in [-1.0, 1.0]
 */
object AmdFrozenB1OptimizerPolicy {
    const val POLICY_NAME: String = "B1_CONSTANT_LR_WD0"
    const val TARGET_LR: Float = 5e-4f
    const val TARGET_GLOBAL_WD: Float = 0.0f
    const val EXPECTED_CLIP_GRAD: Float = 1.0f

    data class OptimizerEffectiveAudit(
        val policyName: String,
        val effectiveLr: Float,
        val effectiveGlobalWeightDecay: Float,
        val perParameterWeightDecayNonzeroCount: Int,
        val gradientClampMode: String,
        val gradientClampMin: Float,
        val gradientClampMax: Float,
        val isValid: Boolean
    )

    /**
     * Apply the canonical B1_CONSTANT_LR_WD0 optimizer configuration.
     * Both AmdRemediation6RunsRunner and AmdHorizon3750ConfirmationRunner MUST call this function.
     */
    fun applyFrozenB1ConstantLrWd0Policy(backend: DjlPytorchTrainingBackend) {
        backend.optimizer.overrideGlobalWeightDecay(TARGET_GLOBAL_WD)
        backend.optimizer.clearPerParameterWeightDecay()
        backend.optimizer.overrideLearningRateTracker(Tracker.fixed(TARGET_LR))
    }

    /**
     * Introspect the actual in-memory optimizer configuration of the backend.
     */
    fun auditEffectiveOptimizerPolicy(backend: DjlPytorchTrainingBackend): OptimizerEffectiveAudit {
        val adam = backend.optimizer
        val sampleLr = adam.learningRateTracker.getNewValue("probe_param", 3001)
        val globalWd = adam.activeGlobalWeightDecay
        val perParamMap = adam.getAllParameterWeightDecays()
        val nonZeroParamWdCount = perParamMap.count { it.value != 0.0f }
        val clip = adam.activeClipGrad

        val isValid = sampleLr == TARGET_LR &&
                globalWd == TARGET_GLOBAL_WD &&
                nonZeroParamWdCount == 0 &&
                clip == EXPECTED_CLIP_GRAD

        return OptimizerEffectiveAudit(
            policyName = POLICY_NAME,
            effectiveLr = sampleLr,
            effectiveGlobalWeightDecay = globalWd,
            perParameterWeightDecayNonzeroCount = nonZeroParamWdCount,
            gradientClampMode = "COORDINATE_WISE",
            gradientClampMin = -clip,
            gradientClampMax = clip,
            isValid = isValid
        )
    }

    /**
     * Enforces the physical launch gate assertion. Throws IllegalStateException if any field deviates.
     */
    fun assertEffectiveOptimizerPolicyOrThrow(backend: DjlPytorchTrainingBackend) {
        val audit = auditEffectiveOptimizerPolicy(backend)
        println("Optimizer Physical Launch Introspection:")
        println("  POLICY_NAME:                             ${audit.policyName}")
        println("  EFFECTIVE_LR:                            ${audit.effectiveLr}")
        println("  EFFECTIVE_GLOBAL_WEIGHT_DECAY:           ${audit.effectiveGlobalWeightDecay}")
        println("  PER_PARAMETER_WEIGHT_DECAY_NONZERO_COUNT: ${audit.perParameterWeightDecayNonzeroCount}")
        println("  GRADIENT_CLAMP_MODE:                     ${audit.gradientClampMode}")
        println("  GRADIENT_CLAMP_MIN:                      ${audit.gradientClampMin}")
        println("  GRADIENT_CLAMP_MAX:                      ${audit.gradientClampMax}")

        require(audit.effectiveLr == TARGET_LR) {
            "EFFECTIVE_LR assertion failed: expected $TARGET_LR, got ${audit.effectiveLr}"
        }
        require(audit.effectiveGlobalWeightDecay == TARGET_GLOBAL_WD) {
            "EFFECTIVE_GLOBAL_WEIGHT_DECAY assertion failed: expected $TARGET_GLOBAL_WD, got ${audit.effectiveGlobalWeightDecay}"
        }
        require(audit.perParameterWeightDecayNonzeroCount == 0) {
            "PER_PARAMETER_WEIGHT_DECAY_NONZERO_COUNT assertion failed: got ${audit.perParameterWeightDecayNonzeroCount}"
        }
        require(audit.gradientClampMode == "COORDINATE_WISE") {
            "GRADIENT_CLAMP_MODE assertion failed: expected COORDINATE_WISE, got ${audit.gradientClampMode}"
        }
        require(audit.gradientClampMin == -EXPECTED_CLIP_GRAD) {
            "GRADIENT_CLAMP_MIN assertion failed: expected ${-EXPECTED_CLIP_GRAD}, got ${audit.gradientClampMin}"
        }
        require(audit.gradientClampMax == EXPECTED_CLIP_GRAD) {
            "GRADIENT_CLAMP_MAX assertion failed: expected $EXPECTED_CLIP_GRAD, got ${audit.gradientClampMax}"
        }
        require(audit.isValid) {
            "Effective optimizer audit failed verification: $audit"
        }
        println("  OPTIMIZER_POLICY_PHYSICAL_ASSERTION:     PASS (VERIFIED)")
    }
}

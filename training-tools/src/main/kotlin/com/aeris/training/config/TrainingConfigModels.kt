package com.aeris.training.config

import kotlinx.serialization.Serializable

enum class DatasetSplitRole {
    TRAIN,
    DEV,
    REFERENCE_TEST,
    FINAL_TEST,
    REALWORLD_TEST
}

enum class PipelineStatus {
    FROZEN,
    IMPLEMENTING,
    PENDING,
    BLOCKED,
    READY
}

@Serializable
data class SystemStatusReport(
    val zeroPythonPolicy: String = "FROZEN",
    val jvmGovernanceTooling: String = "IMPLEMENTING",
    val parquetArrowPipeline: String = "IMPLEMENTING",
    val jvmTrainingApi: String = "IMPLEMENTING",
    val concreteTrainingBackend: String = "PENDING",
    val teacherJvmCompatibility: String = "PENDING",
    val supervisedStudentSTraining: String = "BLOCKED",
    val supervisedStudentMTraining: String = "BLOCKED",
    val distillation: String = "BLOCKED",
    val production: String = "BLOCKED",
    val mt2Marathi: String = "BLOCKED"
)

@Serializable
data class DatasetAccessRule(
    val splitName: String,
    val role: String,
    val isPermittedForTraining: Boolean,
    val isPermittedForModelSelection: Boolean
) {
    companion object {
        val PERMITTED_TRAIN_ROLES = setOf(DatasetSplitRole.TRAIN, DatasetSplitRole.DEV)
        val FROZEN_EVALUATION_ROLES = setOf(
            DatasetSplitRole.REFERENCE_TEST,
            DatasetSplitRole.FINAL_TEST,
            DatasetSplitRole.REALWORLD_TEST
        )

        fun assertPermittedForTrainingOrSelection(role: DatasetSplitRole, datasetName: String) {
            if (role in FROZEN_EVALUATION_ROLES) {
                throw SecurityException(
                    "AUTHORITY VIOLATION: Dataset '$datasetName' has role $role and CANNOT be accessed during training or model selection! Frozen test benchmarks may only be accessed in post-freeze final evaluation."
                )
            }
        }
    }
}

@Serializable
data class SupervisedTrainingConfig(
    val modelName: String,
    val architectureCandidate: String, // "STUDENT_S" or "STUDENT_M"
    val batchSize: Int = 256,
    val maxEpochs: Int = 30,
    val learningRate: Double = 5.0e-4,
    val warmupSteps: Int = 2000,
    val optimizer: String = "AdamW",
    val randomSeed: Long = 42L,
    val generalWeight: Double = 0.85,
    val colloquialWeight: Double = 0.10,
    val hardcaseWeight: Double = 0.05,
    val hardcaseExposureCap: Int = 1600,
    val checkpointIntervalSteps: Int = 1000
)

@Serializable
data class DistillationExperimentConfig(
    val teacherArtifactPath: String,
    val teacherVocabDim: Int = 806,
    val studentVocabDim: Int = 128,
    val temperature: Double = 2.0,
    val alphaDistill: Double = 0.5,
    val alphaCe: Double = 0.5
)

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    `java-library`
}

kotlin {
    jvmToolchain(21)
}

// DJL training runtime profile: CPU_TRAINING_RUNTIME (default) or CUDA_TRAINING_RUNTIME
// Set via: -PtrainingRuntime=cuda
val trainingRuntime: String = project.findProperty("trainingRuntime")?.toString()?.lowercase() ?: "cpu"

// DJL falls back to a download if the bundled CPU/CUDA bridge has the wrong ABI.
// Check the catalog during configuration so ordinary CI catches standalone JNI bumps.
val expectedJni = "${libs.versions.pytorch.native.get()}-${libs.versions.djl.get()}"
check(libs.versions.pytorch.jni.get() == expectedJni) {
    "Offline PyTorch requires pytorch-jni $expectedJni, got ${libs.versions.pytorch.jni.get()}. " +
        "Update PyTorch native, DJL and JNI together."
}

// Detect host platform classifier for native artifacts
val osName = System.getProperty("os.name").lowercase()
val osArch = System.getProperty("os.arch").lowercase()
val platformClassifier: String = when {
    osName.contains("win") && (osArch == "amd64" || osArch == "x86_64") -> "win-x86_64"
    osName.contains("linux") && (osArch == "amd64" || osArch == "x86_64") -> "linux-x86_64"
    osName.contains("linux") && osArch == "aarch64" -> "linux-aarch64"
    osName.contains("mac") && osArch == "aarch64" -> "osx-aarch64"
    osName.contains("mac") && (osArch == "amd64" || osArch == "x86_64") -> "osx-x86_64"
    else -> throw GradleException("Unsupported platform: $osName/$osArch")
}

val cudaArtifactCoord = "ai.djl.pytorch:pytorch-native-cu128:2.7.1:$platformClassifier"
var cudaDependencyResolved = false

dependencies {
    api(project(":transliteration-model-core"))
    implementation(project(":core-model"))
    implementation(project(":language-pack-tools"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(platform(libs.nettysecurity))
    implementation(platform(libs.jacksonsecurity))
    implementation(platform(libs.kerbysecurity))
    implementation(platform(libs.jettysecurity))
    // Hadoop, Arrow and Parquet are host tools. Do not add their dependencies to Android.
    constraints {
        implementation(libs.snappysecurity)
        implementation(libs.aircompressorsecurity)
        implementation("org.bouncycastle:bcprov-jdk18on:1.87")
        implementation(libs.beanutilssecurity)
        implementation(libs.zookeepersecurity)
        implementation(libs.guavasecurity)
        implementation(libs.configurationsecurity)
        implementation(libs.nimbussecurity)
    }
    implementation(libs.arrow.vector)
    implementation(libs.arrow.memory.netty)
    implementation(libs.parquet.avro) {
        exclude(group = "org.slf4j")
    }
    // Local Parquet files need Hadoop's file APIs, never cluster web or YARN socket clients.
    fun ExternalModuleDependency.localFilesOnly() {
        exclude(group = "org.slf4j")
        exclude(group = "log4j")
        exclude(group = "ch.qos.reload4j")
        exclude(group = "org.eclipse.jetty", module = "jetty-server")
        exclude(group = "org.eclipse.jetty", module = "jetty-servlet")
        exclude(group = "org.eclipse.jetty", module = "jetty-webapp")
        exclude(group = "org.eclipse.jetty.websocket", module = "websocket-client")
    }
    implementation(libs.hadoop.common) { localFilesOnly() }
    implementation(libs.hadoop.mapreduce.client.core) { localFilesOnly() }

    // DJL Core API
    implementation(libs.djl.api)

    // DJL PyTorch Engine API
    runtimeOnly(libs.djl.pytorch.engine)

    // Select profile-specific JNI bridge and native runtime:
    if (trainingRuntime == "amd_windows") {
        // AMD_WINDOWS_EXPERIMENTAL: DJL 0.36.0 / PyTorch 2.11.0 / Custom Aeris JNI / TheRock rocm10.0.0 / gfx1031
        runtimeOnly(files(rootProject.file("training/spike/aeris-pytorch-jni-2.11-experimental.jar")))
    } else if (trainingRuntime == "cuda") {
        runtimeOnly(libs.djl.pytorch.jni)
        // Enforce pinned exact target stack: DJL 0.36.0 / PyTorch 2.7.1 / JNI 2.7.1-0.36.0 / cu128
        // No automatic version downgrade. No silent CPU fallback inside a CUDA run.
        try {
            val detached = configurations.detachedConfiguration(dependencies.create(cudaArtifactCoord))
            detached.isCanBeResolved = true
            cudaDependencyResolved = !detached.resolvedConfiguration.hasError() && detached.resolve().isNotEmpty()
        } catch (e: Exception) {
            cudaDependencyResolved = false
        }

        if (cudaDependencyResolved) {
            runtimeOnly(libs.djl.pytorch.native.cu128) {
                artifact {
                    classifier = platformClassifier
                    extension = "jar"
                }
            }
        }
    } else {
        // LEGACY_CPU_BASELINE: DJL 0.36.0 / PyTorch 2.7.1 / official JNI 2.7.1-0.36.0
        runtimeOnly(libs.djl.pytorch.jni)
        runtimeOnly(libs.djl.pytorch.native.cpu) {
            artifact {
                classifier = platformClassifier
                extension = "jar"
            }
        }
    }

    testImplementation(libs.junit)
}

tasks.withType<Test> {
    maxHeapSize = "8g"
    jvmArgs(
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    // Disable DJL auto-download in tests — require explicit pinned dependencies
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")

    if (trainingRuntime == "amd_windows") {
        val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
        systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
        systemProperty("PYTORCH_VERSION", "2.11.0")
        systemProperty("PYTORCH_FLAVOR", "rocm")
        val currentPath = System.getenv("PATH") ?: ""
        environment("PATH", "$runtimeBin;$currentPath")
    }
}

tasks.withType<JavaExec> {
    maxHeapSize = "8g"
    jvmArgs(
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    systemProperty("ai.djl.offline", "true")

    if (trainingRuntime == "amd_windows") {
        val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
        systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
        systemProperty("PYTORCH_VERSION", "2.11.0")
        systemProperty("PYTORCH_FLAVOR", "rocm")
        val currentPath = System.getenv("PATH") ?: ""
        environment("PATH", "$runtimeBin;$currentPath")
    }
}

tasks.register<JavaExec>("verifyHindiTrainingStorage") {
    group = "verification"
    description = "Verify round-trip integrity between canonical TSV, Parquet, and Arrow datasets"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.tools.storage.TrainingStorageIntegrityVerifier")
    jvmArgs(
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    args = listOf(
        rootProject.file("language-packs/hindi/transliteration").absolutePath,
        rootProject.file("language-packs/hindi/transliteration/parquet").absolutePath,
        rootProject.file("language-packs/hindi/transliteration/arrow").absolutePath,
        "false" // Quick scan by default
    )
}

tasks.register<JavaExec>("verifyTrainingData") {
    group = "verification"
    description = "Audit full training union target character vocabulary coverage"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.vocab.VocabularyCompatibilityGate")
    args = listOf(rootProject.file("language-packs/hindi/transliteration").absolutePath)
}

tasks.register<JavaExec>("cpuTrainingPreflight") {
    group = "verification"
    description = "Run concrete DJL backend CPU preflight (synthetic + real Arrow batches)"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.preflight.ConcreteBackendCpuPreflight")
    jvmArgs(
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    args = listOf(
        rootProject.file("training/CPU_PREFLIGHT_REPORT.json").absolutePath,
        rootProject.file("language-packs/hindi/transliteration").absolutePath
    )
    systemProperty("ai.djl.offline", "true")
}

tasks.register<JavaExec>("gpuPreflight") {
    group = "verification"
    description = "Audit GPU/JVM training environment and model parameter integrity"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.preflight.GpuTrainingEnvironmentVerifier")
    args = listOf(rootProject.file("training/GPU_PREFLIGHT_REPORT.json").absolutePath)
    systemProperty("ai.djl.offline", "true")
    systemProperty("com.aeris.training.cuda.runtimeRequested", (trainingRuntime == "cuda").toString())
    systemProperty("com.aeris.training.cuda.dependencyResolved", cudaDependencyResolved.toString())
    systemProperty("com.aeris.training.cuda.dependencyArtifact", cudaArtifactCoord)
}

tasks.register<JavaExec>("physicalHostAudit") {
    group = "verification"
    description = "Audit physical host hardware, GPU, driver, and compare against target CUDA profile"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.preflight.PhysicalHostAuditor")
    args = listOf(rootProject.file("training/PHYSICAL_HOST_REPORT.json").absolutePath)
    systemProperty("ai.djl.offline", "true")
}

tasks.register<JavaExec>("generateJvmBackendReport") {
    group = "verification"
    description = "Generate JVM_TRAINING_BACKEND_REPORT.json"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.JvmTrainingBackendReportGenerator")
    args = listOf(rootProject.file("training/JVM_TRAINING_BACKEND_REPORT.json").absolutePath)
    systemProperty("ai.djl.offline", "true")
}

tasks.register<JavaExec>("cudaGateHarness") {
    group = "verification"
    description = "Run complete CUDA training gate harness (Student S/M, resume, masks, probes)"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.CudaTrainingGateHarness")
    args = listOf(
        rootProject.file("training/CUDA_GATE_HARNESS_REPORT.json").absolutePath,
        rootProject.file("language-packs/hindi/transliteration/arrow").absolutePath
    )
    systemProperty("ai.djl.offline", "true")
}

tasks.register<JavaExec>("amdPreflight") {
    group = "verification"
    description = "Audit AMD RDNA2 GPU hardware, drivers, TheRock runtime, and DJL AMD native compatibility"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.preflight.AmdTrainingEnvironmentVerifier")
    args = listOf(rootProject.file("training/AMD_PREFLIGHT_REPORT.json").absolutePath)
    systemProperty("ai.djl.offline", "true")
}

tasks.register<JavaExec>("amdGateHarness") {
    group = "verification"
    description = "Run complete AMD training gate harness (Student S/M, resume, masks, probes)"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdTrainingGateHarness")
    args = listOf(
        rootProject.file("training/AMD_GATE_HARNESS_REPORT.json").absolutePath,
        rootProject.file("language-packs/hindi/transliteration/arrow").absolutePath
    )
    systemProperty("ai.djl.offline", "true")
}

tasks.register<JavaExec>("profileBExecute") {
    group = "verification"
    description = "Execute Profile B physical Linux audit, artifact verification, code-object audit, and dependency closure"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.preflight.ProfileBPhysicalLinuxExecutor")
    args = listOf(rootProject.file("training").absolutePath)
    systemProperty("ai.djl.offline", "true")
}

// =========================================================================
// Governed AMD Windows PyTorch 2.11 Migration Tasks (DAG)
// =========================================================================

tasks.register<JavaExec>("amdWindowsVerifyProvenance") {
    group = "verification"
    description = "Verify source wheel archives, extracted runtime directory manifest, and custom JNI JAR/DLL identity"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdArtifactProvenanceVerifier")
    args = listOf(rootProject.file("training/AMD_WINDOWS_PROVENANCE_REPORT.json").absolutePath)
}

tasks.register<JavaExec>("amdWindowsCpuRegression") {
    group = "verification"
    description = "Run 10-gate CPU regression under PyTorch 2.11 profile"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdWindowsCpuRegressionRunner")
    args = listOf(rootProject.file("training/AMD_WINDOWS_CPU_REGRESSION_REPORT.json").absolutePath)
}

tasks.register<Test>("amdWindowsRegressionTest") {
    group = "verification"
    description = "Run complete regression test suite under AMD Windows (PyTorch 2.11 / ROCm / gfx1031) profile in isolated forked JVM"
    testClassesDirs = sourceSets["test"].output.classesDirs
    forkEvery = 1
    maxHeapSize = "2g"
    jvmArgs(
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
}

tasks.register<JavaExec>("amdWindowsGpuEntry") {
    group = "verification"
    description = "Run Student S and Student M FP32 GPU entry with gradient authority"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdWindowsGpuEntryRunner")
    args = listOf(
        rootProject.file("language-packs/hindi/transliteration/arrow").absolutePath,
        rootProject.file("training/AMD_WINDOWS_GPU_ENTRY_REPORT.json").absolutePath
    )
}

tasks.register<JavaExec>("amdWindowsGpuResume") {
    group = "verification"
    description = "Run three-JVM cross-process GPU resume with exact batchSequenceMatch"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdWindowsGpuResumeRunner")
}

tasks.register<JavaExec>("amdWindowsGpuStability") {
    group = "verification"
    description = "Run independent stage-gated (100 -> 500 -> 1000) stability for Student S and Student M"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdWindowsGpuStabilityRunner")
    args = listOf(
        rootProject.file("language-packs/hindi/transliteration/arrow").absolutePath,
        rootProject.file("training/AMD_WINDOWS_GPU_STABILITY_REPORT.json").absolutePath
    )
}

tasks.register<JavaExec>("amdWindowsBatchProbe") {
    group = "verification"
    description = "Run token-aware batch size sweep and select operating point"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdWindowsBatchProbeRunner")
    args = listOf(
        rootProject.file("language-packs/hindi/transliteration/arrow").absolutePath,
        rootProject.file("training/AMD_WINDOWS_BATCH_PROBE_REPORT.json").absolutePath
    )
}

tasks.register<JavaExec>("amdWindowsMixedPrecision") {
    group = "verification"
    description = "Probe physical GPU support for FP32, FP16, and BF16 dtypes (optional branch)"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdWindowsMixedPrecisionRunner")
    args = listOf(rootProject.file("training/AMD_WINDOWS_MIXED_PRECISION_REPORT.json").absolutePath)
}

tasks.register<JavaExec>("amdWindowsMigrationFinalReport") {
    group = "verification"
    description = "Derive final migration authority status from gate reports"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdWindowsMigrationReportGenerator")
    args = listOf(
        rootProject.file("training").absolutePath,
        rootProject.file("training/PYTORCH_2_11_AMD_MIGRATION_REPORT.json").absolutePath
    )
}

// =========================================================================
// MT-1Q4 Governed Student S/M Training Pilot Tasks
// =========================================================================

tasks.register<JavaExec>("amdWindowsPilotSamplePlan") {
    group = "training"
    description = "Generate deterministic 64,000-example MT-1Q4 pilot sample plan with governed Hardcase exposure"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdPilotSamplePlanGenerator")
    args = listOf(
        rootProject.file("language-packs/hindi/transliteration/arrow").absolutePath,
        rootProject.file("training/MT1Q4_PILOT_SAMPLE_PLAN.json").absolutePath,
        "42"
    )
}

tasks.register<JavaExec>("amdWindowsStudentSPilot") {
    group = "training"
    description = "Run complete 250-step governed training pilot for Student S on physical AMD GPU"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdGovernedTrainingPilotRunner")
    args = listOf(
        "student_s",
        rootProject.file("training/MT1Q4_PILOT_SAMPLE_PLAN.json").absolutePath,
        rootProject.file("language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv").absolutePath,
        rootProject.file("language-packs/hindi/transliteration/arrow").absolutePath,
        rootProject.file("training/STUDENT_S_TRAINING_PILOT_REPORT.json").absolutePath
    )
}

tasks.register<JavaExec>("amdWindowsStudentMPilot") {
    group = "training"
    description = "Run complete 250-step governed training pilot for Student M on physical AMD GPU"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdGovernedTrainingPilotRunner")
    args = listOf(
        "student_m",
        rootProject.file("training/MT1Q4_PILOT_SAMPLE_PLAN.json").absolutePath,
        rootProject.file("language-packs/hindi/transliteration/AERIS_DEV_ROMAN_HINDI.tsv").absolutePath,
        rootProject.file("language-packs/hindi/transliteration/arrow").absolutePath,
        rootProject.file("training/STUDENT_M_TRAINING_PILOT_REPORT.json").absolutePath
    )
}

tasks.register<JavaExec>("amdWindowsPilotCompare") {
    group = "training"
    description = "Generate Student S vs Student M pilot comparison report with evidence-derived recommendation"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdStudentComparisonReportGenerator")
    args = listOf(
        rootProject.file("training/STUDENT_S_TRAINING_PILOT_REPORT.json").absolutePath,
        rootProject.file("training/STUDENT_M_TRAINING_PILOT_REPORT.json").absolutePath,
        rootProject.file("training/STUDENT_SM_COMPARISON_REPORT.json").absolutePath
    )
}

tasks.register<JavaExec>("amdWindowsDevMetricAudit") {
    group = "verification"
    description = "Execute comprehensive MT-1Q4 DEV metric authority audit with integer breakdowns and V2 reports"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdDevEvaluatorAuditRunner")
}

tasks.register<JavaExec>("amdWindowsM10Pilot") {
    group = "training"
    description = "Run complete 250-step governed training pilot for Student M10 on physical AMD GPU"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdM10PilotRunner")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsDualPairedAudit") {
    group = "verification"
    description = "Audit and update fixed Step 200 and selected Step 250 paired analysis with 10k bootstrap rounds on GPU"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdDualPairedAnalysisAudit")
}

tasks.register<JavaExec>("amdWindows256kScalingProbe") {
    group = "training"
    description = "Execute 256k capacity scaling probe (Steps 250..1000) on AMD GPU for M7.5 and M10"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.Amd256kScalingProbeRunner")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsM75FullTraining") {
    group = "training"
    description = "Execute full governed training for Student M7.5 (5000 updates / 1.28M examples) on physical AMD GPU"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdM75FullTrainingRunner")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsGeneralizationFailureAudit") {
    group = "verification"
    description = "Execute full M7.5 generalization failure audit (decoding, holdout taxonomy, optimizer schedule) on AMD GPU"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdGeneralizationFailureAuditor")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsOptimizerAblation") {
    group = "training"
    description = "Execute 5-branch optimizer ablation on physical AMD GPU (CONTROL_REPLAY + A + B + C + D)"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdOptimizerAblationRunner")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsB1B2Preflight") {
    group = "verification"
    description = "Execute preflight governance verification for Aeris Hindi M7.5 B1 vs B2 continuation"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdB1B2ContinuationRunner")
    args = listOf(rootProject.rootDir.absolutePath, "--preflight-only")
}

tasks.register<JavaExec>("amdWindowsB1B2ContinuationPreflight") {
    group = "verification"
    description = "Execute preflight governance verification for Aeris Hindi M7.5 B1 vs B2 continuation"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdB1B2ContinuationRunner")
    args = listOf(rootProject.rootDir.absolutePath, "--preflight-only")
}

tasks.register<JavaExec>("amdWindowsB1B2Continuation") {
    group = "training"
    description = "Execute Aeris Hindi M7.5 B1 vs B2 continuation training (Updates 2001..3000) on AMD GPU"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdB1B2ContinuationRunner")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsB1B2ContinuationRun") {
    group = "training"
    description = "Execute Aeris Hindi M7.5 B1 vs B2 continuation training (Updates 2001..3000) on AMD GPU"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdB1B2ContinuationRunner")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsBranchBAuditPreflight") {
    group = "verification"
    description = "Execute preflight verification for Branch-B Reproducibility Root-Cause Audit"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdBranchBReproducibilityAuditor")
    args = listOf(rootProject.rootDir.absolutePath, "--preflight-only")
}

tasks.register<JavaExec>("amdWindowsBranchBReproducibilityAudit") {
    group = "verification"
    description = "Execute orchestrated Aeris Hindi M7.5 Branch-B Reproducibility Root-Cause Audit (R1..R5)"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdBranchBReproducibilityAuditor")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsEvaluationStatePurityPreflight") {
    group = "verification"
    description = "Execute preflight verification for Aeris Hindi M7.5 Evaluation State-Purity Root-Cause Audit"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdEvaluationStatePurityAuditor")
    args = listOf(rootProject.rootDir.absolutePath, "--preflight-only")
}

tasks.register<JavaExec>("amdWindowsEvaluationStatePurityAudit") {
    group = "verification"
    description = "Execute orchestrated Aeris Hindi M7.5 Evaluation State-Purity Root-Cause Audit (E0..E3 x 2)"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdEvaluationStatePurityAuditor")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsSingleStepDeterminismPreflight") {
    group = "verification"
    description = "Execute preflight governance and authority verification for Aeris Hindi M7.5 Single-Step Determinism Micro-Audit"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdSingleStepDeterminismAuditor")
    args = listOf(rootProject.rootDir.absolutePath, "--preflight-only")
}

tasks.register<JavaExec>("amdWindowsSingleStepDeterminismAudit") {
    group = "verification"
    description = "Execute orchestrated Aeris Hindi M7.5 Single-Step Training Determinism Micro-Audit on AMD GPU"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdSingleStepDeterminismAuditor")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsTransliterationQualityDiagnosis") {
    group = "verification"
    description = "Execute comprehensive transliteration quality diagnosis on candidate checkpoint R3_B1_REP_B @ UPDATE_3000"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdTransliterationQualityDiagnostician")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsEvaluatorComparison") {
    group = "verification"
    description = "Execute exact comparison between Section-15 and Section-16 evaluators"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdEvaluatorComparisonRunner")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsEvaluatorEquivalence") {
    group = "verification"
    description = "Execute end-to-end evaluator equivalence gate between Section 15 and Section 16"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdEvaluatorEquivalenceGateRunner")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsMatraDiagnostic") {
    group = "verification"
    description = "Execute focused Aeris Hindi Matra Failure Diagnostic on candidate checkpoint R3_B1_REP_B @ UPDATE_3000"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdMatraFailureDiagnostician")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsMatraCausalReconciliation") {
    group = "verification"
    description = "Execute Aeris Hindi Matra Causal Authority Reconciliation & Rescue Audit on R3_B1_REP_B @ UPDATE_3000"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdMatraCausalReconciliationDiagnostician")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsRemediationPreflight") {
    group = "verification"
    description = "Execute preflight governance verification for Aeris Hindi M7.5 Remediation 6-Run Experiment"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdRemediation6RunsRunner")
    jvmArgs(
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath, "--preflight-only")
}

tasks.register<JavaExec>("amdWindowsRemediationDryRun") {
    group = "verification"
    description = "Execute bounded dry-run verification (R0, R1, R2 under OPTIMIZED_V1) on AMD GPU"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdRemediation6RunsRunner")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath, "--dry-run-verification", "10")
}

tasks.register<JavaExec>("amdWindowsRemediation6Runs") {
    group = "training"
    description = "Execute Aeris Hindi M7.5 Remediation 6-Run Experiment (Updates 3001..4000) on AMD GPU"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdRemediation6RunsRunner")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsThroughputBenchmark") {
    group = "verification"
    description = "Execute bounded 200-update baseline and optimized throughput benchmark on AMD GPU"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdTrainingThroughputProfiler")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsHorizon3750Preflight") {
    group = "verification"
    description = "Run preflight integrity assertions for Horizon 3750 confirmation on base checkpoint and sample plan"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdHorizon3750ConfirmationRunner")
    jvmArgs(
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath, "--preflight-only")
}

tasks.register<JavaExec>("amdWindowsHorizon3750Confirmation") {
    group = "training"
    description = "Execute Aeris Hindi M7.5 Horizon 3750 Confirmation (2 R0 Runs: REP_C and REP_D) on AMD GPU"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdHorizon3750ConfirmationRunner")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsNewAnchorQualityAudit") {
    group = "verification"
    description = "Execute DEV519-only New Anchor Quality Audit on R0_H3750_REP_E @ 3750 vs Step-3000 Authority on AMD GPU"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdNewAnchorQualityAuditRunner")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsBosViramaAblation") {
    group = "verification"
    description = "Execute decoder-only BOS Virama ablation on R0_H3750_REP_E @ 3750 across CANONICAL_DEV_519_ONLY on AMD GPU"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdBosViramaAblationRunner")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsBeamRankingAblation") {
    group = "verification"
    description = "Execute bounded beam ranking length penalty alpha ablation on R0_H3750_REP_E @ 3750 across CANONICAL_DEV_519_ONLY on AMD GPU"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdBeamRankingAblationRunner")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsPostAnchorRefinementPreflight") {
    group = "verification"
    description = "Run preflight integrity assertions for Post-Anchor Refinement experiment (Updates 3751..4250)"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdPostAnchorRefinementRunner")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath, "--preflight-only")
}

tasks.register<JavaExec>("amdWindowsPostAnchorRefinement") {
    group = "training"
    description = "Execute Aeris Hindi M7.5 Two-Arm Post-Anchor Refinement Screening Experiment (R0_LR2E4_CONTROL & R3_PREFIX10_SHORT) on AMD GPU"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdPostAnchorRefinementRunner")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsPrefix30Experiment") {
    group = "training"
    description = "Execute Aeris Hindi M7.5 Controlled Prefix-30 Short Screening Experiment (R0_LR2E4_CONTROL_REP2 & R3_PREFIX30_SHORT) on AMD GPU"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdPrefix30ExperimentRunner")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("hindiRomanTargetAmbiguityAudit") {
    group = "verification"
    description = "Run Kotlin/JVM lexical ambiguity and target inconsistency audit across full governed Hindi training corpus"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.audit.HindiRomanTargetAmbiguityAuditor")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("hindiDatasetV2Curation") {
    group = "verification"
    description = "Execute Kotlin/JVM Dataset V2 Curation Pipeline across full governed Hindi training corpus"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.curation.HindiDatasetV2Curator")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("m75V2ScratchBaseline") {
    group = "training"
    description = "Execute Aeris Hindi M7.5 fresh baseline training from scratch on Dataset V2 with DEV V2 evaluation"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdV2ScratchBaselineRunner")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("m75V2Continuation") {
    group = "training"
    description = "Execute Aeris Hindi M7.5 Dataset V2 continuation training for updates 501..2000 on DEV V2"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdV2ContinuationRunner")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("m75V2Continuation3000") {
    group = "training"
    description = "Execute Aeris Hindi M7.5 Dataset V2 continuation training for updates 2001..3000 on DEV V2"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdV2Continuation3000Runner")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("m75V2CoverageCompletion") {
    group = "training"
    description = "Execute Aeris Hindi M7.5 Dataset V2 100% full row coverage completion training (Updates 3001..4970)"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdV2CoverageCompletionRunner")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsMarathiTransferPilot") {
    group = "training"
    description = "Execute Aeris Marathi M7.5 Transfer-vs-Scratch 500-update pilot on AMD GPU"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdMarathiTransferPilotRunner")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsGujaratiTransferPilot") {
    group = "training"
    description = "Execute Aeris Gujarati M7.5 Cross-Script Transfer-vs-Scratch 500-update pilot on AMD GPU"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdGujaratiTransferPilotRunner")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsPunjabiTransferPilot") {
    group = "training"
    description = "Execute Aeris Punjabi M7.5 Cross-Script Transfer 500-update pilot on AMD GPU"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdPunjabiTransferPilotRunner")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsV2RepairControlledExperiment") {
    group = "training"
    description = "Execute Aeris Hindi Phase 3D Authoritative Kotlin Matched Controlled Experiment (Updates 1..150 from Step 4250)"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdV2RepairControlledExperimentRunner")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsV2Phase3eControlledExperiment") {
    group = "training"
    description = "Execute Aeris Hindi Phase 3E Authoritative Kotlin Matched Controlled Experiment (Updates 1..327 from Step 4250)"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdV2Phase3eControlledExperimentRunner")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("amdWindowsPhase3dProbeEvaluator") {
    group = "verification"
    description = "Evaluate probe words on saved Phase 3D control and treatment models"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.AmdPhase3dProbeEvaluator")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
    args = listOf(rootProject.rootDir.absolutePath)
}

tasks.register<JavaExec>("hindiGpuParity") {
    group = "verification"
    description = "Run Hindi GPU Parity Runner on physical AMD GPU (gfx1031)"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.training.backend.djl.HindiGpuParityRunner")
    jvmArgs(
        "-Xmx8g",
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    val runtimeBin = rootProject.file("training/spike/runtime/bin").absolutePath
    val currentPath = System.getenv("PATH") ?: ""
    environment("PATH", "$runtimeBin;$currentPath")
    environment("PYTORCH_PRECXX11", "true")
    systemProperty("ai.djl.offline", "true")
    systemProperty("PYTORCH_LIBRARY_PATH", runtimeBin)
    systemProperty("PYTORCH_VERSION", "2.11.0")
    systemProperty("PYTORCH_FLAVOR", "rocm")
}













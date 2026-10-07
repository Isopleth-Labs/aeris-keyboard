package com.aeris.training.backend.djl

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.time.Instant

@Serializable
data class SourceWheelRecord(
    val name: String,
    val filename: String,
    val sourceUrl: String,
    val byteCount: Long,
    val sha256: String,
    val retrievedTimestamp: String
)

@Serializable
data class ExtractedRuntimeFileRecord(
    val relativePath: String,
    val filename: String,
    val size: Long,
    val sha256: String,
    val sourcePackage: String,
    val sourcePackageSha256: String
)

@Serializable
data class CustomJniProvenanceRecord(
    val expectedExperimentalJniJarSha256: String,
    val actualExperimentalJniJarSha256: String,
    val experimentalJniJarShaMatch: Boolean,
    val expectedDjlTorchSha256: String,
    val actualDjlTorchSha256: String,
    val djlTorchShaMatch: Boolean
)

@Serializable
data class ExtractedRuntimeManifest(
    val manifestSchemaVersion: String = "1.0.0",
    val generatedAt: String,
    val sourceArchiveProvenanceStatus: String,
    val extractedRuntimeProvenanceStatus: String,
    val totalRuntimeFiles: Int,
    val customJniProvenance: CustomJniProvenanceRecord,
    val runtimeFiles: List<ExtractedRuntimeFileRecord>
)

@Serializable
data class AmdProvenanceReport(
    val reportSchemaVersion: String = "1.0.0",
    val generatedAt: String,
    val sourceArchiveProvenance: String, // PASS / FAIL
    val extractedRuntimeProvenance: String, // PASS / FAIL
    val experimentalJniJarIdentity: String, // PASS / FAIL
    val customDjlTorchIdentity: String, // PASS / FAIL
    val expectedExperimentalJniJarSha256: String,
    val actualExperimentalJniJarSha256: String,
    val expectedDjlTorchSha256: String,
    val actualDjlTorchSha256: String,
    val verifiedWheelCount: Int,
    val verifiedRuntimeFileCount: Int,
    val runtimeWorkDir: String,
    val status: String, // PASS / BLOCKED_PROVENANCE
    val failureReasons: List<String> = emptyList()
)

object AmdArtifactProvenanceVerifier {

    const val EXPECTED_JNI_JAR_SHA256 = "57d79bfd13aebc1ea77d4e42f012b710416c7cb59d80944fc2f2b61b2fe177b3"
    const val EXPECTED_DJL_TORCH_SHA256 = "7ae5151b3f685ba829cedae0b7a9d349ab30e02d190426890b0f1a7df5260e7d"

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    fun computeSha256(file: File): String {
        require(file.exists()) { "Cannot hash non-existent file: ${file.absolutePath}" }
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(65536)
        FileInputStream(file).use { fis ->
            var bytesRead: Int
            while (fis.read(buffer).also { bytesRead = it } != -1) {
                digest.update(buffer, 0, bytesRead)
            }
        }
        val hashBytes = digest.digest()
        val sb = StringBuilder(hashBytes.size * 2)
        for (b in hashBytes) {
            sb.append(String.format("%02x", b.toInt() and 0xFF))
        }
        return sb.toString()
    }

    fun findProjectRoot(): File {
        var current: File? = File(".").canonicalFile
        while (current != null) {
            if (File(current, "training").exists() && File(current, "settings.gradle.kts").exists()) {
                return current
            }
            current = current.parentFile
        }
        return File(".").canonicalFile
    }

    fun verifyProvenance(outputReportFile: File? = null): AmdProvenanceReport {
        val root = findProjectRoot()
        val failures = mutableListOf<String>()

        // 1. Separate writable work dir from immutable runtime
        val runtimeWorkDir = File(root, "training/spike/runtime-work")
        if (!runtimeWorkDir.exists()) {
            runtimeWorkDir.mkdirs()
        }

        // 2. Verify SOURCE_ARCHIVE_PROVENANCE
        val wheelProvenanceFile = File(root, "training/spike/NATIVE_STACK_PROVENANCE.json")
        var verifiedWheelCount = 0
        var sourceArchivePass = false

        if (!wheelProvenanceFile.exists()) {
            failures.add("MISSING_FILE: ${wheelProvenanceFile.path}")
        } else {
            try {
                // Strip UTF-8 BOM if present
                val rawText = wheelProvenanceFile.readText().trimStart('\uFEFF')
                val wheels = json.decodeFromString<List<SourceWheelRecord>>(rawText)
                val cacheDir = File(root, "training/spike/cache")
                var allWheelsMatch = true

                for (whl in wheels) {
                    val target = File(cacheDir, whl.filename)
                    if (!target.exists()) {
                        failures.add("SOURCE_WHEEL_MISSING: ${target.name}")
                        allWheelsMatch = false
                        continue
                    }
                    if (target.length() != whl.byteCount) {
                        failures.add("SOURCE_WHEEL_SIZE_MISMATCH: ${target.name} (expected ${whl.byteCount}, actual ${target.length()})")
                        allWheelsMatch = false
                        continue
                    }
                    val actualSha = computeSha256(target)
                    if (!actualSha.equals(whl.sha256, ignoreCase = true)) {
                        failures.add("SOURCE_WHEEL_SHA_MISMATCH: ${target.name} (expected ${whl.sha256}, actual $actualSha)")
                        allWheelsMatch = false
                        continue
                    }
                    verifiedWheelCount++
                }
                sourceArchivePass = allWheelsMatch && verifiedWheelCount == wheels.size
            } catch (e: Exception) {
                failures.add("SOURCE_ARCHIVE_PARSE_ERROR: ${e.message}")
            }
        }

        // 3. Verify EXTRACTED_RUNTIME_PROVENANCE
        val runtimeManifestFile = File(root, "training/AMD_WINDOWS_RUNTIME_FILE_MANIFEST.json")
        var verifiedRuntimeCount = 0
        var extractedRuntimePass = false

        if (!runtimeManifestFile.exists()) {
            failures.add("MISSING_FILE: ${runtimeManifestFile.path}")
        } else {
            try {
                val rawText = runtimeManifestFile.readText().trimStart('\uFEFF')
                val manifest = json.decodeFromString<ExtractedRuntimeManifest>(rawText)
                val trainingDir = File(root, "training")
                var allFilesMatch = true

                for (rec in manifest.runtimeFiles) {
                    val file = File(trainingDir, rec.relativePath)
                    if (!file.exists()) {
                        failures.add("RUNTIME_FILE_MISSING: ${rec.relativePath}")
                        allFilesMatch = false
                        continue
                    }
                    if (file.length() != rec.size) {
                        failures.add("RUNTIME_FILE_SIZE_MISMATCH: ${rec.relativePath} (expected ${rec.size}, actual ${file.length()})")
                        allFilesMatch = false
                        continue
                    }
                    val actualSha = computeSha256(file)
                    if (!actualSha.equals(rec.sha256, ignoreCase = true)) {
                        failures.add("RUNTIME_FILE_SHA_MISMATCH: ${rec.relativePath} (expected ${rec.sha256}, actual $actualSha)")
                        allFilesMatch = false
                        continue
                    }
                    verifiedRuntimeCount++
                }
                extractedRuntimePass = allFilesMatch && verifiedRuntimeCount == manifest.runtimeFiles.size
            } catch (e: Exception) {
                failures.add("EXTRACTED_RUNTIME_PARSE_ERROR: ${e.message}")
            }
        }

        // 4. Verify EXPERIMENTAL_JNI_JAR_IDENTITY
        val jniJarFile = File(root, "training/spike/aeris-pytorch-jni-2.11-experimental.jar")
        var actualJniJarSha = "MISSING"
        var jniJarPass = false
        if (!jniJarFile.exists()) {
            failures.add("MISSING_JNI_JAR: ${jniJarFile.path}")
        } else {
            actualJniJarSha = computeSha256(jniJarFile)
            jniJarPass = actualJniJarSha.equals(EXPECTED_JNI_JAR_SHA256, ignoreCase = true)
            if (!jniJarPass) {
                failures.add("JNI_JAR_SHA_MISMATCH: expected $EXPECTED_JNI_JAR_SHA256, actual $actualJniJarSha")
            }
        }

        // 5. Verify CUSTOM_DJL_TORCH_IDENTITY
        val djlTorchFile = File(root, "training/spike/runtime/bin/djl_torch.dll")
        var actualDjlTorchSha = "MISSING"
        var djlTorchPass = false
        if (!djlTorchFile.exists()) {
            failures.add("MISSING_DJL_TORCH_DLL: ${djlTorchFile.path}")
        } else {
            actualDjlTorchSha = computeSha256(djlTorchFile)
            djlTorchPass = actualDjlTorchSha.equals(EXPECTED_DJL_TORCH_SHA256, ignoreCase = true)
            if (!djlTorchPass) {
                failures.add("DJL_TORCH_DLL_SHA_MISMATCH: expected $EXPECTED_DJL_TORCH_SHA256, actual $actualDjlTorchSha")
            }
        }

        val allPass = sourceArchivePass && extractedRuntimePass && jniJarPass && djlTorchPass && failures.isEmpty()
        val status = if (allPass) "PASS" else "BLOCKED_PROVENANCE"

        val report = AmdProvenanceReport(
            generatedAt = Instant.now().toString(),
            sourceArchiveProvenance = if (sourceArchivePass) "PASS" else "FAIL",
            extractedRuntimeProvenance = if (extractedRuntimePass) "PASS" else "FAIL",
            experimentalJniJarIdentity = if (jniJarPass) "PASS" else "FAIL",
            customDjlTorchIdentity = if (djlTorchPass) "PASS" else "FAIL",
            expectedExperimentalJniJarSha256 = EXPECTED_JNI_JAR_SHA256,
            actualExperimentalJniJarSha256 = actualJniJarSha,
            expectedDjlTorchSha256 = EXPECTED_DJL_TORCH_SHA256,
            actualDjlTorchSha256 = actualDjlTorchSha,
            verifiedWheelCount = verifiedWheelCount,
            verifiedRuntimeFileCount = verifiedRuntimeCount,
            runtimeWorkDir = runtimeWorkDir.absolutePath,
            status = status,
            failureReasons = failures
        )

        val targetReport = outputReportFile ?: File(root, "training/AMD_WINDOWS_PROVENANCE_REPORT.json")
        targetReport.parentFile?.mkdirs()
        targetReport.writeText(json.encodeToString(report))

        return report
    }

    fun verifyOrThrow() {
        val report = verifyProvenance()
        if (report.status != "PASS") {
            throw IllegalStateException(
                "AmdArtifactProvenanceVerifier FAIL_CLOSED: ${report.failureReasons.joinToString("; ")}"
            )
        }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val root = findProjectRoot()
        val reportFile = if (args.isNotEmpty()) File(args[0]) else File(root, "training/AMD_WINDOWS_PROVENANCE_REPORT.json")
        println("==================================================")
        println("Executing Aeris AMD Windows Artifact Provenance Verifier (pure JVM)")
        println("Target Report: ${reportFile.absolutePath}")
        println("==================================================")

        val report = verifyProvenance(reportFile)

        println("SOURCE_ARCHIVE_PROVENANCE:      ${report.sourceArchiveProvenance} (${report.verifiedWheelCount} wheels)")
        println("EXTRACTED_RUNTIME_PROVENANCE:   ${report.extractedRuntimeProvenance} (${report.verifiedRuntimeFileCount} files)")
        println("EXPERIMENTAL_JNI_JAR_IDENTITY: ${report.experimentalJniJarIdentity} (${report.actualExperimentalJniJarSha256})")
        println("CUSTOM_DJL_TORCH_IDENTITY:     ${report.customDjlTorchIdentity} (${report.actualDjlTorchSha256})")
        println("STATUS:                        ${report.status}")

        if (report.status != "PASS") {
            System.err.println("PROVENANCE VERIFICATION FAILED:")
            for (f in report.failureReasons) {
                System.err.println(" - $f")
            }
            System.exit(1)
        } else {
            println("==================================================")
            println("PROVENANCE VERIFICATION: ALL GATES PASS")
            println("==================================================")
        }
    }
}

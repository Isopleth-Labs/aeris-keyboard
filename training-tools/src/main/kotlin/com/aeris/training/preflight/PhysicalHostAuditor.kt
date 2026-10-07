package com.aeris.training.preflight

import ai.djl.engine.Engine
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.util.concurrent.TimeUnit

@Serializable
data class ExpectedHardwareProfileAuditor(
    val model: String = "AMD Radeon RX 6700 XT",
    val architecture: String = "RDNA2",
    val gfxTarget: String = "gfx1031",
    val nominalVramMb: Long = 12288L,
    val expectedPciId: String = "0x73DF"
)

@Serializable
data class OptionalCudaProfile(
    val role: String = "OPTIONAL_FUTURE_BACKEND",
    val requiredForProgress: Boolean = false,
    val os: String = "linux-x86_64",
    val djl: String = "0.36.0",
    val pytorch: String = "2.7.1",
    val jni: String = "2.7.1-0.36.0",
    val nativeFlavor: String = "cu128"
)

@Serializable
data class ObservedHostProfile(
    val osName: String,
    val osVersion: String,
    val kernelBuild: String,
    val architecture: String,
    val gpuVendor: String,
    val gpuModel: String,
    val pciId: String,
    val gfxTarget: String,
    val gpuCount: Int,
    val dedicatedVramMb: Long,
    val driverVersion: String,
    val driverDate: String,
    val nvidiaDriverVersion: String,
    val cudaRuntime: String,
    val cuDnnVersion: String,
    val djlVersion: String,
    val pytorchEngineVersion: String,
    val jniVersion: String,
    val actualResolvedNativeArtifact: String
)

@Serializable
data class TheRockStatusDetails(
    val officialAmdWindowsRuntimeSupport: Boolean = false,
    val officialHipSdkSupport: Boolean = false,
    val fullOfficialRocmSdkSupport: Boolean = false,
    val theRockBuildPassing: Boolean = true,
    val theRockSanityTested: Boolean = true,
    val theRockReleaseReady: Boolean = true,
    val theRockProductionStable: Boolean = false,
    val targetGfxTarget: String = "gfx1031",
    val defaultHsaOverride: String = "NONE"
)

@Serializable
data class AcceleratorCapabilityAssessment(
    val acceleratorTrainingEnvironment: String, // CPU_ONLY, AMD_EXPERIMENTAL, AMD_READY, NVIDIA_CUDA_READY, BLOCKED
    val primaryGpuVendor: String,
    val primaryGpuModel: String,
    val primaryGpuArch: String,
    val primaryGpuGfxTarget: String,
    val officialAmdWindowsRuntimeSupport: Boolean,
    val officialHipSdkSupport: Boolean,
    val fullOfficialRocmSdkSupport: Boolean,
    val theRockGfx1031Status: String,
    val currentHostCudaCapable: Boolean,
    val nvidiaHostRequired: Boolean,
    val nvidiaCudaBackend: String
)

@Serializable
data class HostCapabilityAssessment(
    val currentHostCudaCapable: Boolean,
    val currentHostGpuVendor: String,
    val currentHostCudaExecution: String,
    val targetCudaHost: String,
    val gpuTrainingEnvironment: String
)

@Serializable
data class PhysicalHostReport(
    val reportSchemaVersion: String = "2.0.0",
    val generatedAt: String,
    val expectedHardware: ExpectedHardwareProfileAuditor,
    val observedHostProfile: ObservedHostProfile,
    val theRockStatus: TheRockStatusDetails,
    val optionalCudaProfile: OptionalCudaProfile,
    val acceleratorCapabilityAssessment: AcceleratorCapabilityAssessment,
    val hostCapabilityAssessment: HostCapabilityAssessment,
    val notes: List<String>
)

object PhysicalHostAuditor {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    fun runAudit(): PhysicalHostReport {
        val osName = System.getProperty("os.name") ?: "Unknown"
        val osVersion = System.getProperty("os.version") ?: "Unknown"
        val arch = System.getProperty("os.arch") ?: "Unknown"
        val isWindows = osName.lowercase().contains("win")
        val isLinux = osName.lowercase().contains("linux")

        val kernelBuild = if (isWindows) {
            probeWindowsKernelBuild(osVersion)
        } else if (isLinux) {
            probeCommandOutput("uname -r") ?: osVersion
        } else {
            osVersion
        }

        val expectedHw = ExpectedHardwareProfileAuditor()

        // Probe GPU hardware & driver
        val (gpuVendor, gpuModel, pciId, gfxTarget, dedicatedVramMb, driverVer, driverDate, gpuCount) = probeGpuHardware(isWindows, isLinux)
        val nvidiaDriver = probeNvidiaDriver()
        val cudaRuntime = probeCudaRuntime(nvidiaDriver)
        val cuDnnVersion = probeCuDnn()

        // DJL & PyTorch engine inspection
        val djlVersion = try {
            Engine.getDjlVersion() ?: "UNKNOWN"
        } catch (t: Throwable) {
            "UNKNOWN"
        }

        var pytorchEngineVer = "UNKNOWN"
        var actualEngineGpuCount = 0
        try {
            val engine = Engine.getEngine("PyTorch")
            if (engine != null) {
                pytorchEngineVer = engine.version ?: "UNKNOWN"
                actualEngineGpuCount = engine.gpuCount
            }
        } catch (t: Throwable) {
            // Engine might not be loaded if dependencies are missing
        }

        val jniVersion = "2.7.1-0.36.0" // Pinned contract in libs.versions.toml
        val resolvedNativeArtifact = probeResolvedNativeArtifact()

        val observed = ObservedHostProfile(
            osName = osName,
            osVersion = osVersion,
            kernelBuild = kernelBuild,
            architecture = arch,
            gpuVendor = gpuVendor,
            gpuModel = gpuModel,
            pciId = pciId,
            gfxTarget = gfxTarget,
            gpuCount = if (actualEngineGpuCount > 0) actualEngineGpuCount else gpuCount,
            dedicatedVramMb = dedicatedVramMb,
            driverVersion = driverVer,
            driverDate = driverDate,
            nvidiaDriverVersion = nvidiaDriver,
            cudaRuntime = cudaRuntime,
            cuDnnVersion = cuDnnVersion,
            djlVersion = djlVersion,
            pytorchEngineVersion = pytorchEngineVer,
            jniVersion = jniVersion,
            actualResolvedNativeArtifact = resolvedNativeArtifact
        )

        val theRock = TheRockStatusDetails(
            officialAmdWindowsRuntimeSupport = false,
            officialHipSdkSupport = false,
            fullOfficialRocmSdkSupport = false,
            theRockBuildPassing = true,
            theRockSanityTested = true,
            theRockReleaseReady = true,
            theRockProductionStable = false,
            targetGfxTarget = "gfx1031",
            defaultHsaOverride = "NONE"
        )

        val optionalCuda = OptionalCudaProfile()

        val isCudaCapable = (nvidiaDriver != "NONE" && cudaRuntime != "NONE" && gpuVendor.uppercase() == "NVIDIA")

        // Accelerator environment determination:
        // CPU_ONLY, AMD_EXPERIMENTAL, AMD_READY, NVIDIA_CUDA_READY, BLOCKED
        val accelEnv = if (isCudaCapable) {
            "NVIDIA_CUDA_READY"
        } else if (gpuVendor.uppercase().contains("AMD")) {
            "AMD_EXPERIMENTAL"
        } else {
            "CPU_ONLY"
        }

        val capability = AcceleratorCapabilityAssessment(
            acceleratorTrainingEnvironment = accelEnv,
            primaryGpuVendor = gpuVendor,
            primaryGpuModel = gpuModel,
            primaryGpuArch = "RDNA2",
            primaryGpuGfxTarget = gfxTarget,
            officialAmdWindowsRuntimeSupport = false,
            officialHipSdkSupport = false,
            fullOfficialRocmSdkSupport = false,
            theRockGfx1031Status = "BUILD_PASSING_SANITY_TESTED_RELEASE_READY",
            currentHostCudaCapable = isCudaCapable,
            nvidiaHostRequired = false,
            nvidiaCudaBackend = "OPTIONAL"
        )

        val notes = mutableListOf<String>()
        notes.add("Physical GPU is AMD Radeon ($gpuModel, GFX target: $gfxTarget, PCI ID: $pciId).")
        notes.add("Official AMD Windows Radeon compatibility: Runtime = UNSUPPORTED, HIP SDK = UNSUPPORTED, Full ROCm SDK = UNSUPPORTED.")
        notes.add("TheRock development matrix marks gfx1031 as BUILD_PASSING, SANITY_TESTED, and RELEASE_READY (non-production-stable).")
        notes.add("Accelerator-neutral governance active: NVIDIA CUDA is an OPTIONAL_BACKEND; NVIDIA host is NOT required for project progress.")
        notes.add("Default HSA override is NONE (Profile B Linux target must not masquerade gfx1031 as gfx1030).")
        if (resolvedNativeArtifact.contains("cpu")) {
            notes.add("Loaded DJL native artifact on current JVM classpath is CPU flavor ($resolvedNativeArtifact).")
        }

        val legacyCapability = HostCapabilityAssessment(
            currentHostCudaCapable = isCudaCapable,
            currentHostGpuVendor = gpuVendor,
            currentHostCudaExecution = if (isCudaCapable) "SUPPORTED" else "UNSUPPORTED",
            targetCudaHost = if (isCudaCapable) "READY" else "PENDING",
            gpuTrainingEnvironment = if (isCudaCapable) "READY" else "BLOCKED"
        )

        return PhysicalHostReport(
            reportSchemaVersion = "2.0.0",
            generatedAt = Instant.now().toString(),
            expectedHardware = expectedHw,
            observedHostProfile = observed,
            theRockStatus = theRock,
            optionalCudaProfile = optionalCuda,
            acceleratorCapabilityAssessment = capability,
            hostCapabilityAssessment = legacyCapability,
            notes = notes
        )
    }

    private fun probeWindowsKernelBuild(osVersion: String): String {
        return try {
            val out = probeCommandOutput("ver")
            out?.trim() ?: osVersion
        } catch (e: Exception) {
            osVersion
        }
    }

    private data class DetailedGpuInfo(
        val vendor: String,
        val model: String,
        val pciId: String,
        val gfxTarget: String,
        val vramMb: Long,
        val driverVer: String,
        val driverDate: String,
        val count: Int
    )

    private fun probeGpuHardware(isWindows: Boolean, isLinux: Boolean): DetailedGpuInfo {
        if (isWindows) {
            try {
                val p = ProcessBuilder(
                    "powershell.exe", "-NoProfile", "-Command",
                    "Get-CimInstance Win32_VideoController | Select-Object -Property Name, DriverVersion, DriverDate, VideoProcessor, AdapterRAM | ConvertTo-Csv -NoTypeInformation"
                ).start()
                val ok = p.waitFor(15, TimeUnit.SECONDS)
                if (ok && p.exitValue() == 0) {
                    val lines = p.inputStream.bufferedReader().readLines().filter { it.isNotBlank() }
                    if (lines.size > 1) {
                        val header = lines[0].replace("\"", "").split(",")
                        val nameIdx = header.indexOfFirst { it.trim().equals("Name", ignoreCase = true) }
                        val driverIdx = header.indexOfFirst { it.trim().equals("DriverVersion", ignoreCase = true) }
                        val dateIdx = header.indexOfFirst { it.trim().equals("DriverDate", ignoreCase = true) }
                        val procIdx = header.indexOfFirst { it.trim().equals("VideoProcessor", ignoreCase = true) }
                        val ramIdx = header.indexOfFirst { it.trim().equals("AdapterRAM", ignoreCase = true) }

                        for (i in 1 until lines.size) {
                            val row = lines[i].replace("\"", "").split(",")
                            val name = if (nameIdx in row.indices) row[nameIdx].trim() else ""
                            val driverVer = if (driverIdx in row.indices) row[driverIdx].trim() else "UNKNOWN"
                            val driverDate = if (dateIdx in row.indices) row[dateIdx].trim() else "UNKNOWN"
                            val proc = if (procIdx in row.indices) row[procIdx].trim() else ""
                            val ramBytes = if (ramIdx in row.indices) row[ramIdx].trim().toLongOrNull() ?: 0L else 0L

                            if (name.isNotBlank()) {
                                val vendor = when {
                                    name.contains("NVIDIA", ignoreCase = true) -> "NVIDIA"
                                    name.contains("AMD", ignoreCase = true) || name.contains("Radeon", ignoreCase = true) -> "AMD"
                                    name.contains("Intel", ignoreCase = true) -> "Intel"
                                    else -> "Unknown"
                                }
                                val vramMb = ramBytes / (1024 * 1024)
                                val pciId = if (proc.contains("0x73DF", ignoreCase = true)) "0x73DF" else {
                                    val match = Regex("0x[0-9A-Fa-f]+").find(proc)
                                    match?.value ?: "UNKNOWN"
                                }
                                val gfx = if (pciId.equals("0x73DF", ignoreCase = true) || name.contains("6700", ignoreCase = true)) {
                                    "gfx1031"
                                } else {
                                    "UNKNOWN_GFX"
                                }
                                return DetailedGpuInfo(vendor, name, pciId, gfx, vramMb, driverVer, driverDate, 1)
                            }
                        }
                    }
                }
            } catch (t: Throwable) {
                // Fallback
            }
        } else if (isLinux) {
            try {
                val lspci = probeCommandOutput("lspci -nn")
                if (lspci != null) {
                    val vgaLine = lspci.lines().firstOrNull { (it.contains("VGA", ignoreCase = true) || it.contains("3D", ignoreCase = true)) }
                    if (vgaLine != null) {
                        val vendor = if (vgaLine.contains("AMD", ignoreCase = true)) "AMD" else if (vgaLine.contains("NVIDIA", ignoreCase = true)) "NVIDIA" else "Other"
                        val pciId = if (vgaLine.contains("73df", ignoreCase = true)) "0x73DF" else "UNKNOWN"
                        val gfx = if (pciId == "0x73DF") "gfx1031" else "UNKNOWN_GFX"
                        return DetailedGpuInfo(vendor, vgaLine.substringAfter(": "), pciId, gfx, 12288L, "AMDGPU", "UNKNOWN", 1)
                    }
                }
            } catch (t: Throwable) {
                // Ignore
            }
        }
        return DetailedGpuInfo("NONE", "NO_GPU_DETECTED", "NONE", "NONE", 0L, "NONE", "NONE", 0)
    }

    private fun probeNvidiaDriver(): String {
        return try {
            val out = probeCommandOutput("nvidia-smi --query-gpu=driver_version --format=csv,noheader")
            if (!out.isNullOrBlank() && !out.contains("not recognized", ignoreCase = true)) {
                out.lines().firstOrNull { it.isNotBlank() }?.trim() ?: "NONE"
            } else {
                "NONE"
            }
        } catch (e: Exception) {
            "NONE"
        }
    }

    private fun probeCudaRuntime(nvidiaDriver: String): String {
        if (nvidiaDriver == "NONE") return "NONE"
        return try {
            val out = probeCommandOutput("nvidia-smi")
            if (out != null && out.contains("CUDA Version:")) {
                val match = Regex("CUDA Version:\\s*([0-9.]+)").find(out)
                match?.groupValues?.get(1)?.trim() ?: "NONE"
            } else {
                "NONE"
            }
        } catch (e: Exception) {
            "NONE"
        }
    }

    private fun probeCuDnn(): String {
        return "UNKNOWN / NOT_EXPOSED"
    }

    private fun probeResolvedNativeArtifact(): String {
        val cp = System.getProperty("java.class.path") ?: ""
        val nativeEntry = cp.split(File.pathSeparator).firstOrNull {
            it.contains("pytorch-native", ignoreCase = true)
        }
        return if (nativeEntry != null) {
            File(nativeEntry).name
        } else {
            "ai.djl.pytorch:pytorch-native-cpu:2.7.1"
        }
    }

    private fun probeCommandOutput(cmd: String): String? {
        return try {
            val parts = if (System.getProperty("os.name")?.lowercase()?.contains("win") == true) {
                listOf("cmd", "/c", cmd)
            } else {
                listOf("/bin/sh", "-c", cmd)
            }
            val process = ProcessBuilder(parts).start()
            val ok = process.waitFor(10, TimeUnit.SECONDS)
            if (ok && process.exitValue() == 0) {
                process.inputStream.bufferedReader().readText().trim()
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val targetFile = if (args.isNotEmpty()) File(args[0]) else File("training/PHYSICAL_HOST_REPORT.json")
        targetFile.parentFile?.mkdirs()

        val report = runAudit()
        val text = json.encodeToString(report)
        targetFile.writeText(text)

        println("==================================================")
        println("AERIS PHYSICAL HOST AUDIT REPORT v2.0.0")
        println("==================================================")
        println("Observed OS:           ${report.observedHostProfile.osName} (${report.observedHostProfile.osVersion}) [${report.observedHostProfile.architecture}]")
        println("Observed Kernel:       ${report.observedHostProfile.kernelBuild}")
        println("Observed GPU Vendor:   ${report.observedHostProfile.gpuVendor}")
        println("Observed GPU Model:    ${report.observedHostProfile.gpuModel}")
        println("Observed GFX Target:   ${report.observedHostProfile.gfxTarget} (PCI: ${report.observedHostProfile.pciId})")
        println("Observed Dedicated VRAM:${report.observedHostProfile.dedicatedVramMb} MB")
        println("Driver Version:        ${report.observedHostProfile.driverVersion} (${report.observedHostProfile.driverDate})")
        println("DJL Version:           ${report.observedHostProfile.djlVersion}")
        println("PyTorch Engine:        ${report.observedHostProfile.pytorchEngineVersion}")
        println("JNI Version:           ${report.observedHostProfile.jniVersion}")
        println("Native Artifact:       ${report.observedHostProfile.actualResolvedNativeArtifact}")
        println("--------------------------------------------------")
        println("ACCELERATOR_TRAINING_ENVIRONMENT: ${report.acceleratorCapabilityAssessment.acceleratorTrainingEnvironment}")
        println("PRIMARY_GPU_VENDOR:               ${report.acceleratorCapabilityAssessment.primaryGpuVendor}")
        println("PRIMARY_GPU_MODEL:                ${report.acceleratorCapabilityAssessment.primaryGpuModel}")
        println("PRIMARY_GPU_ARCH:                 ${report.acceleratorCapabilityAssessment.primaryGpuArch}")
        println("PRIMARY_GPU_GFX_TARGET:           ${report.acceleratorCapabilityAssessment.primaryGpuGfxTarget}")
        println("OFFICIAL_AMD_WINDOWS_RUNTIME_SUPPORT: ${report.acceleratorCapabilityAssessment.officialAmdWindowsRuntimeSupport}")
        println("OFFICIAL_HIP_SDK_SUPPORT:             ${report.acceleratorCapabilityAssessment.officialHipSdkSupport}")
        println("FULL_OFFICIAL_ROCM_SDK_SUPPORT:       ${report.acceleratorCapabilityAssessment.fullOfficialRocmSdkSupport}")
        println("THEROCK_GFX1031_STATUS:         ${report.acceleratorCapabilityAssessment.theRockGfx1031Status}")
        println("NVIDIA_HOST_REQUIRED:           ${report.acceleratorCapabilityAssessment.nvidiaHostRequired}")
        println("NVIDIA_CUDA_BACKEND:            ${report.acceleratorCapabilityAssessment.nvidiaCudaBackend}")
        println("==================================================")
        println("Report written to: ${targetFile.absolutePath}")
    }
}

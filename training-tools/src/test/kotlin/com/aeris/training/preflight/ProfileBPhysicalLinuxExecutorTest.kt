package com.aeris.training.preflight

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ProfileBPhysicalLinuxExecutorTest {

    @Test
    fun testProfileBHostReportExpectedAndObservedHardware() {
        val report = ProfileBPhysicalLinuxExecutor.probeHost()

        assertEquals("PROFILE_B_ACTIVE", report.profileState)
        assertEquals("linux-x86_64", report.targetOperatingSystem)

        val expected = report.expectedHardware
        assertEquals("AMD Radeon RX 6700 XT", expected.model)
        assertEquals("RDNA2", expected.architecture)
        assertEquals("gfx1031", expected.gfxTarget)
        assertEquals(12288L, expected.nominalVramMb)
        assertEquals("0x73DF", expected.expectedPciId)
        assertEquals("NONE", expected.defaultHsaOverride)

        val observed = report.observedHost
        assertTrue(observed.gpuModel.contains("RX 6700 XT") || observed.gpuModel.contains("6700"))
        assertEquals("0x73DF", observed.pciDevice)
        assertEquals("gfx1031", observed.gfxTarget)
        assertEquals("DISCOVERED_PHYSICAL_HARDWARE", observed.gfx1031DiscoveryStatus)
    }

    @Test
    fun testCandidateArtifactsProvenanceAndZeroPythonPolicy() {
        val candA = ProfileBPhysicalLinuxExecutor.CANDIDATE_A_ROCM63
        assertEquals("torch-2.7.1+rocm6.3-cp312-cp312-manylinux_2_28_x86_64.whl", candA.wheelName)
        assertEquals("b0c10342f64a34998ae8d5084aa1beae7e11defa46a4e05fe9aa6f09ffb0db37", candA.publishedSha256)
        assertNull("computedSha256 must remain null until local file bytes are downloaded and verified", candA.computedSha256)
        assertFalse("hashVerified must remain false until local bytes are verified", candA.hashVerified)
        assertEquals("ZERO_PYTHON_JVM_ARCHIVE_ONLY", candA.extractionPolicy)

        val candB = ProfileBPhysicalLinuxExecutor.CANDIDATE_B_ROCM624
        assertEquals("torch-2.7.1+rocm6.2.4-cp312-cp312-manylinux_2_28_x86_64.whl", candB.wheelName)
        assertEquals("fd38689b185f0c384bf5863dba4f5f785cd79d814be1b45ee7ef1322d0142bfb", candB.publishedSha256)
        assertNull("computedSha256 must remain null until local file bytes are downloaded and verified", candB.computedSha256)
        assertFalse("hashVerified must remain false until local bytes are verified", candB.hashVerified)
        assertEquals("ZERO_PYTHON_JVM_ARCHIVE_ONLY", candB.extractionPolicy)
    }

    @Test
    fun testCodeObjectInspectionBlocksOnMissingGfx1031() {
        val audit = ProfileBPhysicalLinuxExecutor.auditCodeObjects()

        assertEquals("gfx1031", audit.targetGfx)
        assertEquals("NONE", audit.hsaOverrideGfxVersion)
        assertEquals(2, audit.candidateAudits.size)

        val candA = audit.candidateAudits[0]
        assertEquals("torch-2.7.1+rocm6.3-cp312-cp312-manylinux_2_28_x86_64.whl", candA.wheelName)
        assertFalse("Official PyTorch ROCm 6.3 wheels do not compile gfx1031", candA.gfx1031Present)
        assertEquals("BLOCKED_NO_GFX1031", candA.artifactGfxCompatibility)
        assertTrue(candA.detectedGfxTargets.contains("gfx1030"))
        assertFalse(candA.detectedGfxTargets.contains("gfx1031"))

        val candB = audit.candidateAudits[1]
        assertEquals("torch-2.7.1+rocm6.2.4-cp312-cp312-manylinux_2_28_x86_64.whl", candB.wheelName)
        assertFalse("Official PyTorch ROCm 6.2.4 wheels do not compile gfx1031", candB.gfx1031Present)
        assertEquals("BLOCKED_NO_GFX1031", candB.artifactGfxCompatibility)
        assertTrue(candB.detectedGfxTargets.contains("gfx1030"))
        assertFalse(candB.detectedGfxTargets.contains("gfx1031"))

        assertEquals("BLOCKED_NO_GFX1031", audit.governedStatus["ROCM6_3_GFX1031_SUPPORT"])
        assertEquals("BLOCKED_NO_GFX1031", audit.governedStatus["ROCM6_2_4_GFX1031_SUPPORT"])
        assertEquals("BLOCKED_NO_GFX1031", audit.governedStatus["LINUX_GFX1031_CODE_SUPPORT"])
        assertEquals("BLOCKED_NO_GFX1031", audit.governedStatus["OFFICIAL_2_7_1_WHEEL_PATH"])
        assertEquals("REQUIRED", audit.governedStatus["CUSTOM_GFX1031_PYTORCH_2_7_1_BUILD"])
    }

    @Test
    fun testCustomGfx1031BuildAuditGateSpecification() {
        val customAudit = ProfileBPhysicalLinuxExecutor.auditCustomBuild()

        assertEquals("gfx1031", customAudit.targetGfx)
        assertEquals("NONE", customAudit.hsaOverrideGfxVersion)
        assertEquals("CUSTOM_PINNED_PYTORCH_2_7_1_AMD_NATIVE_BUILD", customAudit.strategy)
        assertEquals("REQUIRED", customAudit.status)

        // 1. PyTorch component capability audit
        assertEquals("v2.7.1", customAudit.pytorch.sourceCommit)
        assertEquals("gfx1031", customAudit.pytorch.buildArch)
        assertTrue(customAudit.pytorch.buildFlag.contains("PYTORCH_ROCM_ARCH=gfx1031"))
        assertEquals("PENDING_CUSTOM_BUILD", customAudit.pytorch.gfx1031Evidence)
        assertEquals("PENDING_CUSTOM_BUILD", customAudit.pytorch.status)

        // 2. rocBLAS component capability audit
        assertTrue(customAudit.rocblas.tensileArtifacts.contains("Tensile"))
        assertEquals("PENDING_PHYSICAL_EXECUTION", customAudit.rocblas.runtimeGemmStatus)
        assertTrue(customAudit.rocblas.hardGateRule.contains("Real rocBLAS GEMM execution on physical gfx1031"))

        // 3. MIOpen component capability audit
        assertEquals("PENDING_PHYSICAL_EXECUTION", customAudit.miopen.runtimeStatus)
        assertFalse(customAudit.miopen.requiredByCurrentGate)
        assertTrue(customAudit.miopen.policyNote.contains("Unused MIOpen functionality does not block generic matrix/autograd proof"))

        // 4. TheRock excluded optimizations (non-mandatory)
        assertEquals("EXCLUDED_FOR_GFX1031", customAudit.theRockExcludedOptimizations.hipBLASLt)
        assertEquals("EXCLUDED_FOR_GFX1031", customAudit.theRockExcludedOptimizations.hipSPARSELt)
        assertEquals("EXCLUDED_FOR_GFX1031", customAudit.theRockExcludedOptimizations.composable_kernel)
        assertEquals("EXCLUDED_FOR_GFX1031", customAudit.theRockExcludedOptimizations.rocWMMA)
        assertEquals("EXCLUDED_FOR_GFX1031", customAudit.theRockExcludedOptimizations.hipTensor)
        assertFalse(customAudit.theRockExcludedOptimizations.mandatoryForInitialReadiness)

        // 5. Overall audit
        assertEquals("NONE", customAudit.overall.hsaOverride)
        assertEquals("PENDING_BUILD_AND_PACKAGING", customAudit.overall.artifactSha256)
        assertEquals("PENDING_PHYSICAL_BOOT", customAudit.overall.dependencyClosure)
        assertEquals("REQUIRED_BEFORE_DJL", customAudit.overall.gfx1031CapabilityStatus)
    }

    @Test
    fun testPhysicalExecutionPlanAndHostDualRole() {
        val report = ProfileBPhysicalLinuxExecutor.probeHost()
        val plan = report.physicalExecutionPlan

        assertTrue(plan.buildHostRole.contains("same machine"))
        assertTrue(plan.executionHostRole.contains("RX 6700 XT"))
        assertEquals(15, plan.executionSteps.size)
        assertTrue(plan.executionSteps[0].contains("install/boot Linux"))
        assertTrue(plan.executionSteps[13].contains("generic GPU forward"))
        assertTrue(plan.executionSteps[14].contains("generic backward"))
        assertTrue(plan.endMilestoneBoundary.contains("Stop after generic DJL backward execution"))

        val preDjl = report.preDjlPhysicalGate
        assertEquals("PENDING_PHYSICAL_BOOT", preDjl.gateStatus)
        assertEquals("PENDING_PHYSICAL_BOOT", preDjl.hipDeviceEnumeration)
        assertEquals("PENDING_PHYSICAL_BOOT", preDjl.simpleHipOperation)
        assertEquals("PENDING_PHYSICAL_BOOT", preDjl.rocblasGemm)
    }

    @Test
    fun testNativeDependencyClosureSpecification() {
        val closure = ProfileBPhysicalLinuxExecutor.auditNativeDependencyClosure()

        assertEquals("linux-x86_64", closure.targetOperatingSystem)
        assertEquals("x86_64", closure.targetElfArchitecture)
        assertEquals("GLIBC_2.28+", closure.glibcRequirement)
        assertTrue(closure.glibcxxRequirement.contains("GLIBCXX_3.4.29+"))

        val sonames = closure.dependencies.map { it.soname }
        assertTrue(sonames.contains("libtorch.so"))
        assertTrue(sonames.contains("libtorch_cpu.so"))
        assertTrue(sonames.contains("libtorch_hip.so"))
        assertTrue(sonames.contains("libc10.so"))
        assertTrue(sonames.contains("libc10_hip.so"))
        assertTrue(sonames.contains("libamdhip64.so.6"))
        assertTrue(sonames.contains("librocblas.so.4"))
        assertTrue(sonames.contains("libhipblas.so.2"))
        assertTrue(sonames.contains("libMIOpen.so.1"))
    }

    @Test
    fun testDjlMinimalExecutionGateFailsClosedWithoutLibs() {
        val result = ProfileBPhysicalLinuxExecutor.runLoadAndMinimalExecutionGate(null)

        assertEquals("BLOCKED", result.loadOnlyDjlTest)
        assertEquals("BLOCKED", result.amdDeviceAuthority)
        assertEquals("BLOCKED", result.genericForwardExecution)
        assertEquals("BLOCKED", result.genericBackwardExecution)
        assertEquals("BLOCKED_PENDING_NATIVE_LIBS", result.overallStatus)
    }

    @Test
    fun testGovernedStatusTableExactKeys() {
        val report = ProfileBPhysicalLinuxExecutor.probeHost()
        val status = report.governedStatus

        // Core required status fields from Section 14
        assertEquals("PASS", status["CPU_FINAL_ENTRY_GATE"])
        assertEquals("PASS", status["PROFILE_B_IMPLEMENTATION"])
        assertEquals("PASS", status["PROFILE_B_STATIC_ARTIFACT_AUDIT"])
        assertEquals("PENDING", status["PROFILE_B_PHYSICAL_EXECUTION"])
        assertEquals("BLOCKED_NO_GFX1031", status["OFFICIAL_2_7_1_WHEEL_PATH"])
        assertEquals("REQUIRED", status["CUSTOM_GFX1031_PYTORCH_2_7_1_BUILD"])
        assertEquals("REQUIRED_NEXT", status["LINUX_PHYSICAL_BOOT"])
        assertEquals("PENDING", status["LINUX_GFX1031_HARDWARE_PROOF"])
        assertEquals("PENDING", status["CUSTOM_BUILD"])
        assertEquals("PENDING", status["CUSTOM_BUILD_HASH"])
        assertEquals("PENDING", status["HIP_GFX1031_RUNTIME"])
        assertEquals("PENDING", status["ROCBLAS_GFX1031_CAPABILITY"])
        assertEquals("PENDING", status["PYTORCH_GFX1031_CAPABILITY"])
        assertEquals("BLOCKED", status["DJL_AMD_NATIVE_LOAD"])
        assertEquals("BLOCKED", status["AMD_GPU_TENSOR_EXECUTION"])
        assertEquals("BLOCKED", status["AMD_GPU_BACKWARD_EXECUTION"])
        assertEquals("BLOCKED", status["STUDENT_S_AMD_SANITY"])
        assertEquals("BLOCKED", status["STUDENT_M_AMD_SANITY"])
        assertEquals("BLOCKED", status["FULL_TRAINING"])

        // Supporting contextual keys
        assertEquals("NO", status["WINDOWS_AMD_RUNTIME_SUPPORT"])
        assertEquals("NO", status["WINDOWS_HIP_SDK_SUPPORT"])
        assertEquals("BLOCKED_VERSION_OR_ABI_MISMATCH", status["WINDOWS_DJL_2_7_1_AMD_ARTIFACT"])
        assertEquals("CLOSED", status["WINDOWS_PROFILE_A"])
        assertEquals("ACTIVE", status["PROFILE_B_LINUX"])
        assertEquals("AVAILABLE", status["PYTORCH_2_7_1_ROCM6_3"])
        assertEquals("AVAILABLE", status["PYTORCH_2_7_1_ROCM6_2_4"])
        assertEquals("PENDING", status["ARTIFACT_HASH_VERIFIED"])
        assertEquals("BLOCKED_NO_GFX1031", status["ROCM6_3_GFX1031_SUPPORT"])
        assertEquals("BLOCKED_NO_GFX1031", status["ROCM6_2_4_GFX1031_SUPPORT"])
        assertEquals("BLOCKED_NO_GFX1031", status["LINUX_GFX1031_CODE_SUPPORT"])
    }
}

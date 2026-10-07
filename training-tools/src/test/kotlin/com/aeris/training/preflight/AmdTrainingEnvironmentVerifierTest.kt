package com.aeris.training.preflight

import org.junit.Assert.*
import org.junit.Test

class AmdTrainingEnvironmentVerifierTest {

    companion object {
        init {
            com.aeris.training.backend.djl.AmdNativeRuntime.ensureLoaded()
        }
    }

    @Test
    fun testExpectedHardwareDistinctFromObserved() {
        val report = AmdTrainingEnvironmentVerifier.runPreflight()

        val expected = report.expectedHardware
        assertEquals("AMD Radeon RX 6700 XT", expected.model)
        assertEquals("RDNA2", expected.architecture)
        assertEquals("gfx1031", expected.gfxTarget)
        assertEquals(12288L, expected.nominalVramMb)
        assertEquals("0x73DF", expected.expectedPciId)

        val observed = report.observedHardware
        assertNotNull(observed.gpuModel)
        assertNotNull(observed.driverVersion)
        assertNotNull(observed.gfxTarget)

        // Ensure we do not fake observed from expected
        assertNotSame(expected.model, observed.gpuModel)
    }

    @Test
    fun testTheRockReadinessPreciseSpecification() {
        val report = AmdTrainingEnvironmentVerifier.runPreflight()
        val theRock = report.theRockReadiness

        assertFalse("Official AMD Windows Runtime support must be reported as false", theRock.officialAmdWindowsRuntimeSupport)
        assertFalse("Official HIP SDK support must be reported as false", theRock.officialHipSdkSupport)
        assertFalse("Full official ROCm SDK support must be reported as false", theRock.fullOfficialRocmSdkSupport)
        assertTrue("TheRock build passing must be true", theRock.theRockBuildPassing)
        assertTrue("TheRock sanity tested must be true", theRock.theRockSanityTested)
        assertTrue("TheRock release ready must be true", theRock.theRockReleaseReady)
        assertFalse("TheRock production stable must be false", theRock.theRockProductionStable)
        assertEquals("gfx1031", theRock.targetGfxTarget)
        assertEquals("NONE", theRock.hsaOverrideGfxVersion)
    }

    @Test
    fun testPinnedNativeArtifactProvenanceSchema() {
        val report = AmdTrainingEnvironmentVerifier.runPreflight()
        val pinned = report.pinnedNativeArtifact

        assertNotNull(pinned.sourceRelease)
        assertNotNull(pinned.theRockCommitOrVersion)
        assertEquals("2.7.1", pinned.pytorchVersion)
        assertTrue(pinned.rocmTheRockVersion.contains("ROCm") || pinned.rocmTheRockVersion.contains("TheRock"))
        assertEquals("gfx1031", pinned.gfxTarget)
        assertNotNull(pinned.osArchitecture)
        assertNotNull(pinned.artifactSha256)
    }

    @Test
    fun testSevenPreflightLayersExposed() {
        val report = AmdTrainingEnvironmentVerifier.runPreflight()
        val layers = report.preflightLayers

        assertEquals("HARDWARE_DISCOVERY", layers.hardwareDiscovery.layerName)
        assertEquals("HIP_RUNTIME", layers.hipRuntime.layerName)
        assertEquals("THEROCK_RUNTIME", layers.theRockRuntime.layerName)
        assertEquals("PYTORCH_AMD_RUNTIME", layers.pytorchAmdRuntime.layerName)
        assertEquals("DJL_AMD_NATIVE_COMPATIBILITY", layers.djlAmdNativeCompatibility.layerName)
        assertEquals("GPU_TENSOR_EXECUTION", layers.gpuTensorExecution.layerName)
        assertEquals("GPU_BACKWARD_EXECUTION", layers.gpuBackwardExecution.layerName)

        // Verify layer execution status
        if (layers.pytorchAmdRuntime.status != "PASS" || layers.djlAmdNativeCompatibility.status != "PASS") {
            assertEquals("BLOCKED", layers.gpuTensorExecution.status)
            assertEquals("BLOCKED", layers.gpuBackwardExecution.status)
        } else {
            assertEquals("PASS", layers.gpuTensorExecution.status)
            assertEquals("PASS", layers.gpuBackwardExecution.status)
        }
    }

    @Test
    fun testGovernedStatusModelExactMatch() {
        val report = AmdTrainingEnvironmentVerifier.runPreflight()
        val status = report.governedStatus

        assertEquals("PASS", status.zeroPythonPolicy)
        assertEquals("PASS", status.cpuFinalEntryGate)
        assertEquals("PASS", status.parquetArrow)
        assertEquals("PASS", status.djlCpuBackend)
        assertEquals("AMD RX 6700 XT", status.physicalGpu)
        assertEquals("gfx1031", status.gpuGfxTarget)
        assertEquals("PASS", status.profileBImplementation)
        assertEquals("PASS", status.profileBStaticArtifactAudit)
        assertEquals("PENDING", status.profileBPhysicalExecution)
        assertEquals("NO", status.windowsAmdRuntimeSupport)
        assertEquals("NO", status.windowsHipSdkSupport)
        assertEquals("BLOCKED_VERSION_OR_ABI_MISMATCH", status.windowsDjl271AmdArtifact)
        assertEquals("CLOSED", status.windowsProfileA)
        assertEquals("ACTIVE", status.profileBLinux)
        assertEquals("AVAILABLE", status.pytorch271Rocm63)
        assertEquals("AVAILABLE", status.pytorch271Rocm624)
        assertEquals("AVAILABLE", status.linuxPyTorch271Rocm63)
        assertEquals("AVAILABLE", status.linuxPyTorch271Rocm624)
        assertEquals("PENDING", status.artifactHashVerified)
        assertEquals("PENDING", status.linuxArtifactHashVerified)
        assertEquals("BLOCKED_NO_GFX1031", status.rocm63Gfx1031Support)
        assertEquals("BLOCKED_NO_GFX1031", status.rocm624Gfx1031Support)
        assertEquals("BLOCKED_NO_GFX1031", status.linuxGfx1031CodeSupport)
        assertEquals("BLOCKED_NO_GFX1031", status.official271WheelPath)
        assertEquals("REQUIRED", status.customGfx1031PyTorch271Build)
        assertEquals("REQUIRED_NEXT", status.linuxPhysicalBoot)
        assertEquals("PENDING", status.linuxGfx1031HardwareProof)
        assertEquals("PENDING", status.customBuild)
        assertEquals("PENDING", status.customBuildHash)
        assertEquals("PENDING", status.hipGfx1031Runtime)
        assertEquals("PENDING", status.rocblasGfx1031Capability)
        assertEquals("PENDING", status.pytorchGfx1031Capability)
        assertEquals("PENDING", status.linuxNativeDependencyClosure)
        assertEquals("BLOCKED", status.djlAmdNativeLoad)
        assertEquals("NO", status.officialAmdWindowsRuntimeSupport)
        assertEquals("NO", status.officialHipSdkSupport)
        assertEquals("NO", status.fullOfficialRocmSdkSupport)
        assertEquals("YES", status.theRockGfx1031BuildPassing)
        assertEquals("YES", status.theRockGfx1031SanityTested)
        assertEquals("YES", status.theRockGfx1031ReleaseReady)
        assertEquals("NO", status.theRockProductionStable)
        assertEquals("PASS", status.amdTrainingGateImplementation)
        assertEquals("PENDING", status.theRockNativeRuntime)
        assertEquals("PENDING", status.pytorchAmdRuntime)
        assertEquals("BLOCKED", status.djlAmdNativeCompatibility)
        assertEquals("BLOCKED", status.amdGpuTensorExecution)
        assertEquals("BLOCKED", status.amdGpuBackwardExecution)
        assertEquals("BLOCKED", status.studentSAmdSanity)
        assertEquals("BLOCKED", status.studentMAmdSanity)
        assertEquals("BLOCKED", status.fullTraining)
    }

    @Test
    fun testAmdGateHarnessImplementationPassAndExecution() {
        val harnessReport = com.aeris.training.backend.djl.AmdTrainingGateHarness.runHarness()

        assertEquals("PASS", harnessReport.amdTrainingGateImplementation)
        assertTrue(harnessReport.amdTrainingGateExecution in listOf("PASS", "BLOCKED_PENDING_NATIVE_RUNTIME"))
    }

    @Test
    fun testDjlCustomNativeLibraryTranslationAuthority() {
        val original = System.getProperty("PYTORCH_LIBRARY_PATH")
        try {
            System.clearProperty("PYTORCH_LIBRARY_PATH")
            System.setProperty("ai.djl.pytorch.native_lib_dir", "C:\\mock\\libtorch_amd")
            AmdTrainingEnvironmentVerifier.runPreflight()
            assertEquals("C:\\mock\\libtorch_amd", System.getProperty("PYTORCH_LIBRARY_PATH"))
        } finally {
            System.clearProperty("ai.djl.pytorch.native_lib_dir")
            if (original != null) {
                System.setProperty("PYTORCH_LIBRARY_PATH", original)
            } else {
                System.clearProperty("PYTORCH_LIBRARY_PATH")
            }
        }
    }
}

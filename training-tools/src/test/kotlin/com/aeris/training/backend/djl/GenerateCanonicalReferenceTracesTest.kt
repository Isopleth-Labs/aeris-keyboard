package com.aeris.training.backend.djl

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GenerateCanonicalReferenceTracesTest {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    @Test
    fun generateAndSaveCanonicalReferenceTraces() {
        AmdNativeRuntime.ensureLoaded()

        val workspaceRoot = File("..").canonicalFile
        val modelsDir = File(workspaceRoot, "transliteration-runtime-android/src/main/assets/models/transliteration")
        assertTrue("Models directory must exist: ${modelsDir.absolutePath}", modelsDir.exists())

        val testWords = listOf("kya", "bharat", "dhanyawad", "ghar", "aaj", "kaam", "namaste", "online", "station", "hospital", "prashasan", "zindagi")
        val suite = DesktopCanonicalReferenceGenerator.generateAllTraces(modelsDir, testWords)

        assertEquals("Expected 48 traces (4 langs x 12 words)", 48, suite.traces.size)

        val outputFile = File(modelsDir, "canonical_reference_traces.json")
        val jsonText = json.encodeToString(suite)
        outputFile.writeText(jsonText)
        println("Saved canonical reference traces to: ${outputFile.absolutePath} (${jsonText.length} chars)")
        assertTrue("Output file must exist and be non-empty", outputFile.exists() && outputFile.length() > 0)
    }
}

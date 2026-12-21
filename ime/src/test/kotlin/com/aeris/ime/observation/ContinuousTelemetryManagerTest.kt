package com.aeris.ime.observation

import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.session.EditorContext
import com.aeris.engine.touch.HitTestResult
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

class ContinuousTelemetryManagerTest {

    private val testDir = File("build/tmp/telemetry_test").apply { mkdirs() }

    @Before
    fun setUp() {
        RuntimeKeyboardConfigStore.resetToDefaults()
        RuntimeKeyboardConfigStore.setInternalAlphaDiagnostics(true)
    }

    @After
    fun tearDown() {
        testDir.deleteRecursively()
    }

    @Test
    fun newEditorDoesNotInheritContactSamples() {
        val metrics = ContinuousTelemetryManager
        fun callbackP95() = JSONObject(metrics.generateFullTelemetryJson())
            .getJSONObject("CURRENT_SESSION_SUMMARY")
            .getJSONObject("PRESS_LATENCY_METRICS")
            .getDouble("input_to_frame_callback_p95_ms")
        metrics.resetSessionCounters()
        val token = metrics.sessionToken
        val draws = com.aeris.ime.ui.ContactVisualHotState.contactDrawCpuSamplesNs
        metrics.recordFrameCallback(8_000_000L, 5_000_000L)
        metrics.recordVisualHapticPhase(3_000_000L, 8_000_000L, 5_000_000L)
        draws.offer(100L)
        assertTrue(metrics.sessionEventToFirstRenderCallbackNs.size > 0)
        assertTrue(metrics.countHapticEarly.get() > 0L)
        assertEquals(8.0, callbackP95(), 0.001)

        metrics.resetSessionCounters()

        assertFalse(token === metrics.sessionToken)
        assertEquals(0, metrics.sessionEventToFirstRenderCallbackNs.size)
        assertEquals(0, metrics.sessionEventToHapticRequestNs.size)
        assertEquals(0, metrics.sessionHapticToRenderCallbackSkewNs.size)
        assertEquals(0L, metrics.countHapticEarly.get())
        assertEquals(0, draws.size)
        assertEquals(0.0, callbackP95(), 0.001)
    }

    @Test
    fun testPrivacyContract_ZeroTextPersisted() {
        val testKey = CompiledKey(
            id = KeyId("key_sensitive_a"),
            primaryLabel = "A",
            commitText = "A_SECRET_STRING",
            visualBounds = AerisRect(100f, 100f, 200f, 200f),
            touchBounds = AerisRect(100f, 100f, 200f, 200f)
        )

        val hit = HitTestResult(
            key = testKey,
            distance = 0f,
            confidence = 1.0f,
            slotId = "ROW_2_COL_1",
            rowIndex = 1,
            colIndex = 0,
            isEdgeKey = true,
            offsetX = -2.5f,
            offsetY = 1.2f,
            nearestNeighborMargin = 8.5f,
            resolutionLatencyNs = 120_000L
        )

        ContinuousTelemetryManager.onTouchDownHit(hit, 150_000L, 300_000L, 500_000L)
        val jsonString = ContinuousTelemetryManager.generateFullTelemetryJson()

        // PRIVACY AUDIT: Ensure no characters, labels, or secret strings exist anywhere in output JSON
        assertFalse("JSON must not contain key labels", jsonString.contains("\"A\""))
        assertFalse("JSON must not contain commitText", jsonString.contains("A_SECRET_STRING"))
        assertFalse("JSON must not contain key_sensitive_a ID", jsonString.contains("key_sensitive_a"))

        // Must contain anonymous slot ID
        assertTrue("JSON must contain anonymous slot ID", jsonString.contains("ROW_2_COL_1"))
    }

    @Test
    fun testSafeTouchTelemetry_BucketsAndDistributions() {
        val testKey = CompiledKey(
            id = KeyId("k_space"),
            type = KeyType.SPACE,
            primaryLabel = "Space",
            commitText = " ",
            visualBounds = AerisRect(100f, 300f, 300f, 400f),
            touchBounds = AerisRect(100f, 300f, 300f, 400f)
        )

        val hit = HitTestResult(
            key = testKey,
            distance = 0f,
            confidence = 1.0f,
            slotId = "ROW_4_COL_4",
            rowIndex = 3,
            colIndex = 3,
            isEdgeKey = false,
            offsetX = -3.0f,
            offsetY = 2.0f,
            nearestNeighborMargin = 14.0f,
            resolutionLatencyNs = 95_000L
        )

        ContinuousTelemetryManager.onTouchDownHit(hit, 110_000L, 250_000L, 480_000L)
        val json = JSONObject(ContinuousTelemetryManager.generateFullTelemetryJson())
        val curr = json.getJSONObject("CURRENT_SESSION_SUMMARY")
        assertTrue(curr.getInt("BOTTOM_ROW_TOUCH_COUNT") >= 1)
        val xHist = curr.getJSONObject("TOUCH_OFFSET_X_HISTOGRAM")
        assertTrue(xHist.has("-5..0dp"))

        val marginHist = curr.getJSONObject("NEAREST_NEIGHBOR_MARGIN_HISTOGRAM")
        assertTrue(marginHist.has(">12dp"))
    }

    @Test
    fun testTypingFrictionProxies_BackspaceAndRapidRetype() {
        // Character event
        ContinuousTelemetryManager.onKeyEvent(latencyMs = 1L, isBackspace = false, isCharacter = true)
        Thread.sleep(50) // within 500ms

        // Immediate backspace
        ContinuousTelemetryManager.onKeyEvent(latencyMs = 1L, isBackspace = true, isCharacter = false)
        Thread.sleep(50) // within 500ms

        // Rapid retype
        ContinuousTelemetryManager.onKeyEvent(latencyMs = 1L, isBackspace = false, isCharacter = true)

        val json = JSONObject(ContinuousTelemetryManager.generateFullTelemetryJson())
        val curr = json.getJSONObject("CURRENT_SESSION_SUMMARY")

        assertTrue("Backspace within 500ms must be >= 1", curr.getLong("BACKSPACE_WITHIN_500MS_AFTER_CHARACTER") >= 1L)
        assertTrue("Rapid retype after delete must be >= 1", curr.getLong("RAPID_RETYPE_AFTER_DELETE") >= 1L)
    }
}

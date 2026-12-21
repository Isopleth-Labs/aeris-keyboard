package com.aeris.ime.session

import com.aeris.core.model.layout.GeometryProfile
import com.aeris.core.model.layout.LayoutOptions
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.session.LayerType
import com.aeris.engine.layout.runtime.LayoutRuntime
import com.aeris.engine.touch.TouchTargetEngine
import android.text.InputType
import android.view.inputmethod.EditorInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class BenchmarkSessionTest {
    @get:Rule val directory = TemporaryFolder()

    @Test
    fun studyMissIsRecordedOnceWithoutTakingOwnershipOrBlockingAnotherPointer() {
        val dispatcher = StandardTestDispatcher()
        val scope = CoroutineScope(dispatcher)
        val manager = HumanTargetTapBenchmarkManager(directory.root, "fixture", TouchTargetEngine())
        val controller = InputSessionController(coroutineScope = scope, mainDispatcher = dispatcher, studyManager = manager)
        try {
            controller.startSession({ null }, EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT })
            assertTrue(controller.startExteriorEdgeBenchmark())
            val layout = controller.renderState.value.layout
            val key = layout.allKeys.first { it.id.value == "key_q" }
            controller.onTouchDown(20f, -5f, layout.bounds.width, layout.bounds.height)
            assertNull(controller.getPointerTrack(0).downKey)
            controller.onTouchDown(key.visualBounds.centerX, key.visualBounds.centerY,
                layout.bounds.width, layout.bounds.height, pointerId = 1)
            controller.onTouchUp(key.visualBounds.centerX, key.visualBounds.centerY, pointerId = 1)
            controller.onTouchUp(20f, 10f)
            controller.onTouchUp(20f, 10f)
            controller.onTouchDown(20f, -5f, layout.bounds.width, layout.bounds.height)
            controller.onTouchCancel(0)
            controller.onTouchUp(20f, 10f)
            val report = JSONObject(controller.stopHumanBenchmark()!!.readText())
            assertEquals(2, report.getInt("totalTaps"))
            val records = report.getJSONArray("records")
            assertEquals(1, records.getJSONObject(1).getInt("tapIndex"))
            assertEquals(records.getJSONObject(0).getString("targetKeyId"), records.getJSONObject(1).getString("targetKeyId"))
            assertFalse(report.getBoolean("complete"))
            assertTrue(report.getJSONArray("records").getJSONObject(1).getBoolean("isNoHit"))
            controller.startSession({ null }, EditorInfo().apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            })
            assertFalse(controller.startExteriorEdgeBenchmark())
        } finally {
            controller.finishSession()
            scope.cancel()
        }
    }

    @Test
    fun studyAcceptsOnlyCompletedSingleContactBlocks() {
        val manager = HumanTargetTapBenchmarkManager(directory.root, "fixture", TouchTargetEngine())
        val layout = LayoutRuntime.getLayout(LayoutPresetId.AERIS_DEFAULT, LayerType.ALPHA_LOWER)
        val mode = BenchmarkMode.EXTERIOR_EDGE_120
        val profile = GeometryProfile.G1_BALANCED_DENSE
        assertTrue(manager.startBenchmark(mode, layout, profile))
        repeat(120) {
            manager.recordTap(20f, -5f, 100L, 20f, 20f, 160L, 1f, 1000f, 600f, layout, null)
        }
        assertFalse(manager.isBenchmarkActive.value)
        val report = JSONObject(directory.root.listFiles()!!.single().readText())
        assertTrue(report.getBoolean("complete"))
        assertEquals(120, report.getInt("totalTaps"))
    }

    @Test
    fun failedExportCanBeRetriedWithoutFurtherCapture() {
        val path = java.io.File(directory.root, "unavailable")
        val manager = HumanTargetTapBenchmarkManager(path, "fixture", TouchTargetEngine())
        val layout = LayoutRuntime.getLayout(LayoutPresetId.AERIS_DEFAULT, LayerType.ALPHA_LOWER)
        val mode = BenchmarkMode.EXTERIOR_EDGE_120
        val profile = GeometryProfile.G1_BALANCED_DENSE
        assertTrue(manager.startBenchmark(mode, layout, profile))
        manager.recordTap(20f, -5f, 100L, 20f, 20f, 160L, 1f, 1000f, 600f, layout, null)
        assertNull(manager.stopBenchmark())
        assertFalse(manager.isBenchmarkActive.value)
        assertFalse(manager.startBenchmark(mode, layout, profile))
        assertTrue(path.mkdir())
        val report = JSONObject(manager.stopBenchmark()!!.readText())
        assertEquals(1, report.getInt("totalTaps"))
        assertNull(manager.stopBenchmark())
        assertTrue(manager.startBenchmark(mode, layout, profile))
    }

    @Test
    fun resetClearsEveryReportedCounter() {
        with(com.aeris.ime.ui.tools.ToolsDormancyInstrumentation) {
            val counters = listOf(toolsPanelRecompositionCount, toolsGridRecompositionCount, measureLayoutPassCount)
            counters.forEach { it.incrementAndGet() }
            reset()
            assertTrue(counters.all { it.get() == 0 })
        }
    }

    @Test
    fun missingControlsRejectStudyAndChangedLayoutCannotRelabelMiss() {
        val manager = HumanTargetTapBenchmarkManager(directory.root, "fixture", TouchTargetEngine())
        val mode = BenchmarkMode.BLIND_BOTTOM_ROW_200
        val profile = GeometryProfile.G1_BALANCED_DENSE
        val options = LayoutOptions(showEmojiKey = false, showLanguageSwitchKey = true,
            showCommaKey = true, showPeriodKey = true, enabledLanguageTags = listOf("en-US", "hi-IN"))
        fun compile(opts: LayoutOptions) = LayoutRuntime.getLayout(
            LayoutPresetId.AERIS_DEFAULT, LayerType.ALPHA_LOWER, options = opts
        )
        for (missing in listOf(options.copy(showLanguageSwitchKey = false),
            options.copy(showCommaKey = false), options.copy(showPeriodKey = false))) {
            assertFalse(manager.startBenchmark(mode, compile(missing), profile))
            assertFalse(manager.isBenchmarkActive.value)
        }
        val original = compile(options)
        assertTrue(manager.startBenchmark(mode, original, profile))
        fun miss(layout: com.aeris.core.model.layout.CompiledLayout) {
            manager.recordTap(20f, -5f, 100L, 20f, 20f, 160L, 1f, 1000f, 600f, layout, null)
        }
        miss(original)
        miss(compile(options.copy(geometryProfile = GeometryProfile.G2_ERGO_DENSE)))
        assertFalse(manager.isBenchmarkActive.value)
        val file = directory.root.listFiles()!!.single()
        assertEquals("aeris_blind_bottom_row_PROFILE_X.json", file.name)
        val report = JSONObject(file.readText())
        assertEquals("PROFILE_X", report.getString("candidateId"))
        assertEquals(1, report.getInt("totalTaps"))
        val first = report.getJSONArray("records").getJSONObject(0)
        assertTrue(first.getBoolean("isNoHit"))
        assertEquals("PROFILE_X", first.getString("candidateId"))
    }
}

package com.aeris.ime.ui

import com.aeris.core.model.config.CoreVisualMode
import com.aeris.core.model.config.RuntimeKeyboardConfig
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.layout.GeometryProfile
import com.aeris.core.model.layout.LayoutOptions
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.session.LayerType
import com.aeris.engine.layout.presets.LayoutPresetRepository
import com.aeris.engine.layout.runtime.LayoutCompiler
import com.aeris.engine.layout.runtime.LayoutResolver
import com.aeris.engine.touch.TouchTargetEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import com.aeris.core.model.config.KeyboardHeightPreset
import com.aeris.core.model.render.KeyboardRenderState
import com.aeris.core.model.session.EditorContext
import com.aeris.core.model.session.EditorLayoutMode
import com.aeris.engine.layout.runtime.LayoutRuntime

class KeybedFeedbackTest {
    private fun compiled(options: LayoutOptions) =
        LayoutRuntime.getLayout(LayoutPresetId.AERIS_DEFAULT, LayerType.ALPHA_LOWER, options = options)

    @Test
    fun emojiAloneInvalidatesTheLayoutWithoutCacheFlush() {
        val opts = LayoutOptions(showEmojiKey = false)
        val first = compiled(opts)
        assertFalse(first.allKeys.any { it.id.value == "key_emoji" })
        assertTrue(compiled(opts.copy(showEmojiKey = true)).allKeys.any { it.id.value == "key_emoji" })
        assertTrue(first === compiled(opts))
    }

    @Test
    fun compiledHeightControlsBothNumberRowModesAndAllPresets() {
        for (digits in listOf(false, true)) {
            for (preset in KeyboardHeightPreset.values()) {
                val options = RuntimeKeyboardConfig(showNumberRow = digits, heightPreset = preset).toLayoutOptions()
                val layout = compiled(options)
                val expected = (if (digits) 264f else 216f) * preset.scaleFactor
                assertEquals(if (digits) 5 else 4, layout.rows.size)
                assertEquals(expected, layout.keybedHeightDp, 0.001f)
                assertEquals(expected, layout.bounds.height * 360f / layout.bounds.width, 0.001f)
                val touch = TouchTargetEngine()
                val w = 1260f
                val h = expected * 3f
                for (k in layout.allKeys) {
                    val x = k.touchBounds.centerX * w / layout.bounds.width
                    val y = k.touchBounds.centerY * h / layout.bounds.height
                    assertEquals(k.id, touch.hitTestKey(x, y, w, h, layout)?.id)
                }
                assertEquals(null, touch.hitTestKey(w / 2, h + 1f, w, h, layout))
            }
        }
    }

    @Test
    fun keypadRailStaysZeroEvenWithBenchmarksAndTextPreferences() {
        for (mode in listOf(EditorLayoutMode.NUMBER, EditorLayoutMode.PHONE)) {
            val layout = compiled(LayoutOptions(layoutMode = mode, heightPreset = KeyboardHeightPreset.TALL))
            assertTrue(layout.fixedKeypad)
            val state = KeyboardRenderState(layout, editorContext = EditorContext(layoutMode = mode))
            assertEquals(0f, state.railHeightDp, 0f)
            assertEquals(0f, state.copy(benchmarkActive = true).railHeightDp, 0f)
        }
        val normal = KeyboardRenderState(compiled(LayoutOptions()))
        assertEquals(44f, normal.railHeightDp, 0f)
        assertEquals(0f, normal.copy(showSuggestionStrip = false).railHeightDp, 0f)
    }

    @Test
    fun widerGapsKeepEveryTouchCellAndRowEdge() {
        val engine = TouchTargetEngine()
        for (profile in listOf(GeometryProfile.G1_BALANCED_DENSE, GeometryProfile.G2_ERGO_DENSE)) {
            for (digits in listOf(false, true)) {
                val options = LayoutOptions(showNumberRow = digits, geometryProfile = profile)
                val preset = LayoutPresetId.AERIS_DEFAULT
                val definition = LayoutPresetRepository.getPreset(preset, options)
                val layer = LayoutResolver.resolve(definition).getValue(LayerType.ALPHA_LOWER)
                val original = layer.geometry.copy(
                    horizontalGapDp = 3f, verticalGapDp = if (digits) 5f else 5.5f, cornerRadiusDp = 8f
                )
                val before = LayoutCompiler.compile(layer.copy(geometry = original), preset)
                val after = LayoutCompiler.compile(layer, preset)
                assertEquals(before.allKeys.map { it.touchBounds }, after.allKeys.map { it.touchBounds })
                for ((old, key) in before.allKeys.zip(after.allKeys)) {
                    assertTrue(key.visualBounds.width > 0f && key.visualBounds.height > 0f)
                    assertTrue(key.visualBounds.height < old.visualBounds.height)
                    assertTrue(key.visualBounds.width < old.visualBounds.width)
                }
                // Sweep every physical column across the key centers and vertical gutters.
                val width = 1260f
                val height = after.bounds.height
                for (row in after.rows) {
                    for (y in listOf(row.bounds.top, row.bounds.centerY, row.bounds.bottom)) {
                        for (px in -1..1260) {
                            val x = px + 0.5f
                            assertEquals(
                                engine.hitTestKey(x, y, width, height, before)?.id,
                                engine.hitTestKey(x, y, width, height, after)?.id
                            )
                        }
                    }
                }
                for (y in listOf(-1f, height + 1f)) {
                    assertEquals(null, engine.hitTestKey(width / 2f, y, width, height, after))
                }
            }
        }
    }

    @Test
    fun contactWorksBeyondTenTapsAndAfterFirstThumbLifts() {
        assertEquals(CoreVisualMode.CONTACT_ACK_V2, RuntimeKeyboardConfig().coreVisualMode)
        val slots = PointerSlots()
        val face = AerisRect(8f, 8f, 90f, 90f)
        ContactVisualHotState.reset()
        try {
            for (id in 0L..99L) {
                val first = slots.acquire(id)
                val second = slots.acquire(id + (1L shl 32))
                ContactVisualHotState.onPointerDown(first, 2, face, 1f, 1f)
                ContactVisualHotState.onPointerDown(second, 3, face, 1f, 1f)
                assertEquals(2, ContactVisualHotState.activePointerCount)
                ContactVisualHotState.onPointerUp(first)
                slots.release(first)
                assertFalse(ContactVisualHotState.isKeyIndexPressed(2))
                assertTrue(ContactVisualHotState.isKeyIndexPressed(3))
                assertEquals(second, slots.find(id + (1L shl 32)))
                ContactVisualHotState.onPointerUp(second)
                slots.release(second)
                assertEquals(0, ContactVisualHotState.activePointerCount)
            }
        } finally {
            ContactVisualHotState.reset()
        }
    }

    @Test
    fun excessPointersCannotStealASlotAndCancellationResetsAll() {
        val slots = PointerSlots()
        repeat(ContactVisualHotState.MAX_POINTERS) { assertEquals(it, slots.acquire(it + 100L)) }
        assertEquals(-1, slots.acquire(200L))
        assertEquals(0, slots.find(100L))
        slots.clear()
        assertEquals(-1, slots.find(100L))
        assertEquals(0, slots.acquire(200L))
    }
}

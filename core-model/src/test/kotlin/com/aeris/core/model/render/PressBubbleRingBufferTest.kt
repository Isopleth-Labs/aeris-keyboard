package com.aeris.core.model.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PressBubbleRingBufferTest {

    @Test
    fun `test initial ring buffer state`() {
        val buffer = PressBubbleRingBuffer(capacity = 6)
        assertEquals(6, buffer.slots.size)
        assertFalse(buffer.hasActiveBubbles())
        for (slot in buffer.slots) {
            assertFalse(slot.active)
            assertEquals(-1, slot.keyIndex)
        }
    }

    @Test
    fun `test acquire and activate slot`() {
        val buffer = PressBubbleRingBuffer(capacity = 6)
        val slot = buffer.acquireSlot()
        assertNotNull(slot)

        slot.activate(
            keyIdx = 10,
            x = 100f,
            y = 200f,
            timeNs = 1_000_000L,
            bubbleStyle = PressBubbleStyle.GLASS
        )

        assertTrue(slot.active)
        assertEquals(10, slot.keyIndex)
        assertEquals(100f, slot.touchX, 0.001f)
        assertEquals(200f, slot.touchY, 0.001f)
        assertEquals(1_000_000L, slot.downTimeNs)
        assertFalse(slot.released)
        assertEquals(1f, slot.currentAlpha, 0.001f)
        assertEquals(PressBubbleStyle.GLASS, slot.style)
        assertTrue(buffer.hasActiveBubbles())
    }

    @Test
    fun `test release for key`() {
        val buffer = PressBubbleRingBuffer(capacity = 6)
        val slot = buffer.acquireSlot()
        slot.activate(5, 50f, 60f, 100L, PressBubbleStyle.PRISM)

        buffer.releaseForKey(5, 200L)
        assertTrue(slot.released)
        assertEquals(200L, slot.releaseTimeNs)
    }

    @Test
    fun `test multi-bubble fast typing without overwrite`() {
        val buffer = PressBubbleRingBuffer(capacity = 6)

        // Rapid typing of 4 keys in sequence before previous fade
        val slot1 = buffer.acquireSlot()
        slot1.activate(1, 10f, 10f, 100L, PressBubbleStyle.GLASS)

        val slot2 = buffer.acquireSlot()
        slot2.activate(2, 20f, 20f, 120L, PressBubbleStyle.GLASS)

        val slot3 = buffer.acquireSlot()
        slot3.activate(3, 30f, 30f, 140L, PressBubbleStyle.GLASS)

        val slot4 = buffer.acquireSlot()
        slot4.activate(4, 40f, 40f, 160L, PressBubbleStyle.GLASS)

        // All 4 slots should be distinct and active concurrently
        assertTrue(slot1.active && slot1.keyIndex == 1)
        assertTrue(slot2.active && slot2.keyIndex == 2)
        assertTrue(slot3.active && slot3.keyIndex == 3)
        assertTrue(slot4.active && slot4.keyIndex == 4)

        // Release key 2
        buffer.releaseForKey(2, 170L)
        assertTrue(slot2.released)
        assertFalse(slot1.released)
        assertFalse(slot3.released)
        assertFalse(slot4.released)
    }

    @Test
    fun `test circular eviction when exceeding capacity`() {
        val buffer = PressBubbleRingBuffer(capacity = 4)
        for (i in 0 until 4) {
            val s = buffer.acquireSlot()
            s.activate(i, i * 10f, i * 10f, i * 100L, PressBubbleStyle.GLASS)
        }

        // 5th acquisition should reuse the 0th slot
        val s5 = buffer.acquireSlot()
        s5.activate(99, 990f, 990f, 9900L, PressBubbleStyle.PRISM)

        assertEquals(99, s5.keyIndex)
        assertEquals(PressBubbleStyle.PRISM, s5.style)
    }

    @Test
    fun `test garbage collection of fully faded bubbles`() {
        val buffer = PressBubbleRingBuffer(capacity = 6)
        val slot = buffer.acquireSlot()
        slot.activate(7, 70f, 70f, 100L, PressBubbleStyle.GLASS)
        slot.currentAlpha = 0.001f // Fully faded

        buffer.garbageCollect()
        assertFalse(slot.active)
        assertEquals(-1, slot.keyIndex)
        assertFalse(buffer.hasActiveBubbles())
    }
}

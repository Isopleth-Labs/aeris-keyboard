package com.aeris.ime.ui
 
import com.aeris.core.model.config.CoreVisualMode
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.ime.theme.AerisThemeTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
 
/**
 * F2.15R4 Contact Visual Hot-State Unit Test Suite:
 * Verifies non-Compose zero-allocation primitive slot tracking, dirty-rect math,
 * and dark tonal contact lift invariants.
 */
class ContactVisualHotStateTest {
 
    @Before
    fun setUp() {
        ContactVisualHotState.reset()
        ContactVisualHotState.fullSurfaceInvalidationCount.set(0L)
        ContactVisualHotState.dirtyRectInvalidationCount.set(0L)
        ContactVisualHotState.contactDrawCpuSamplesNs.clear()
    }
 
    @Test
    fun testSlotLifecycleAndDirtyRectCalculation() {
        assertEquals("Initially 0 active pointers", 0, ContactVisualHotState.activePointerCount)
        assertFalse("Key 5 should not be pressed initially", ContactVisualHotState.isKeyIndexPressed(5))
 
        val visualBounds = AerisRect(left = 100f, top = 200f, right = 150f, bottom = 260f)
        val dirtyRect = ContactVisualHotState.onPointerDown(
            pointerId = 0,
            keyIndex = 5,
            visualBounds = visualBounds,
            scaleX = 2.0f,
            scaleY = 2.0f
        )
 
        assertNotNull("Dirty rect must not be null on valid pointer down", dirtyRect)
        assertEquals("Active pointer count should be 1", 1, ContactVisualHotState.activePointerCount)
        assertTrue("Key 5 must be marked pressed", ContactVisualHotState.isKeyIndexPressed(5))
        assertEquals(5, ContactVisualHotState.pressedPointerSlots[0])
 
        // Verify dirty rect coordinates match scaled bounds (with 1px padding for anti-aliasing)
        // Center X = 125 * 2 = 250, halfW = 25 * 2 = 50 -> left = 200 - 1 = 199, right = 300 + 2 = 302
        assertEquals(199, dirtyRect!!.left)
        assertEquals(302, dirtyRect.right)
        // Center Y = 230 * 2 = 460, halfH = 30 * 2 = 60 -> top = 400 - 1 = 399, bottom = 520 + 2 = 522
        assertEquals(399, dirtyRect.top)
        assertEquals(522, dirtyRect.bottom)
 
        // Release pointer 0
        val clearRect = ContactVisualHotState.onPointerUp(pointerId = 0)
        assertNotNull("Clear rect must not be null on release", clearRect)
        assertEquals("Active pointer count should return to 0", 0, ContactVisualHotState.activePointerCount)
        assertFalse("Key 5 must not be pressed after release", ContactVisualHotState.isKeyIndexPressed(5))
        assertEquals(-1, ContactVisualHotState.pressedPointerSlots[0])
    }
 
    @Test
    fun testMultiPointerOverlapSlotIsolation() {
        val boundsA = AerisRect(left = 10f, top = 20f, right = 40f, bottom = 60f)
        val boundsB = AerisRect(left = 50f, top = 20f, right = 80f, bottom = 60f)
 
        // P0 lands on Key 2
        ContactVisualHotState.onPointerDown(pointerId = 0, keyIndex = 2, visualBounds = boundsA, scaleX = 1f, scaleY = 1f)
        assertEquals(1, ContactVisualHotState.activePointerCount)
        assertTrue(ContactVisualHotState.isKeyIndexPressed(2))
        assertFalse(ContactVisualHotState.isKeyIndexPressed(7))
 
        // P1 lands on Key 7 (overlap)
        ContactVisualHotState.onPointerDown(pointerId = 1, keyIndex = 7, visualBounds = boundsB, scaleX = 1f, scaleY = 1f)
        assertEquals(2, ContactVisualHotState.activePointerCount)
        assertTrue(ContactVisualHotState.isKeyIndexPressed(2))
        assertTrue(ContactVisualHotState.isKeyIndexPressed(7))
 
        // P0 releases (Key 7 remains active)
        ContactVisualHotState.onPointerUp(pointerId = 0)
        assertEquals(1, ContactVisualHotState.activePointerCount)
        assertFalse(ContactVisualHotState.isKeyIndexPressed(2))
        assertTrue(ContactVisualHotState.isKeyIndexPressed(7))
 
        // P1 releases
        ContactVisualHotState.onPointerUp(pointerId = 1)
        assertEquals(0, ContactVisualHotState.activePointerCount)
        assertFalse(ContactVisualHotState.isKeyIndexPressed(7))
    }
 
    @Test
    fun testContactAckV1TonalLiftRemainsDarkAndNeverWhiteFlash() {
        val darkColors = AerisThemeTokens.DARK
        val restingNormalKey = darkColors.keySurface.toInt() // 0xFF323532
        val restingActionKey = darkColors.actionKeySurface.toInt() // 0xFF52684E
        val restingModifierKey = darkColors.specialKeySurface.toInt() // 0xFF272A27
 
        val keyChar = CompiledKey(
            id = KeyId("key_t"),
            type = KeyType.CHARACTER,
            primaryLabel = "t",
            commitText = "t",
            visualBounds = AerisRect(0f, 0f, 10f, 10f),
            touchBounds = AerisRect(0f, 0f, 10f, 10f)
        )
        val keyAction = CompiledKey(
            id = KeyId("key_enter"),
            type = KeyType.ENTER,
            primaryLabel = "Enter",
            visualBounds = AerisRect(0f, 0f, 10f, 10f),
            touchBounds = AerisRect(0f, 0f, 10f, 10f)
        )
 
        val ackNormal = darkColors.resolveContactAckSurface(keyChar, isDark = true).toInt()
        val ackAction = darkColors.resolveContactAckSurface(keyAction, isDark = true).toInt()
 
        // 1. Verify that contact acknowledgement is NOT equal to resting color (there IS visual confirmation)
        assertNotEquals("Contact Ack must provide visual feedback", restingNormalKey, ackNormal)
        assertNotEquals("Action Key Contact Ack must provide visual feedback", restingActionKey, ackAction)
 
        // 2. Strict Invariant: Ack color must NEVER be light cream/white (#E1E0D9)
        val creamFlashColor = 0xFFE1E0D9.toInt()
        assertNotEquals("Contact Ack must strictly forbid white/cream flash #E1E0D9", creamFlashColor, ackNormal)
        assertNotEquals("Contact Ack must strictly forbid white/cream flash #E1E0D9", creamFlashColor, ackAction)
 
        // 3. Verify exact velvety dark tonal lift values:
        // Normal key: #323532 -> #3B3E3B
        assertEquals(0xFF3B3E3B.toInt(), ackNormal)
        // Action key: #52684E -> #5C7258
        assertEquals(0xFF5C7258.toInt(), ackAction)
    }

    @Test
    fun testContactAckV2AndV3TonalLiftsRemainRestrained() {
        val darkColors = AerisThemeTokens.DARK
        val restingNormalKey = darkColors.keySurface.toInt() // 0xFF323532
        val creamFlashColor = 0xFFE1E0D9.toInt()

        val keyChar = CompiledKey(
            id = KeyId("key_t"),
            type = KeyType.CHARACTER,
            primaryLabel = "t",
            commitText = "t",
            visualBounds = AerisRect(0f, 0f, 10f, 10f),
            touchBounds = AerisRect(0f, 0f, 10f, 10f)
        )

        // C2: Restrained dark tonal acknowledgement (~2.0% lift)
        val ackC2 = darkColors.resolveContactAckSurface(keyChar, isDark = true, mode = CoreVisualMode.CONTACT_ACK_V2).toInt()
        assertNotEquals("C2 must differ from resting", restingNormalKey, ackC2)
        assertNotEquals("C2 must not flash white", creamFlashColor, ackC2)
        assertEquals(0xFF383B38.toInt(), ackC2)

        // C3: Slightly stronger restrained dark tonal acknowledgement (~4.0% lift)
        val ackC3 = darkColors.resolveContactAckSurface(keyChar, isDark = true, mode = CoreVisualMode.CONTACT_ACK_V3).toInt()
        assertNotEquals("C3 must differ from resting", restingNormalKey, ackC3)
        assertNotEquals("C3 must not flash white", creamFlashColor, ackC3)
        assertEquals(0xFF404340.toInt(), ackC3)

        // Monotonic lift ordering: resting < C2 < C3
        assertTrue("C2 must be lighter than resting", (ackC2 and 0xFF) > (restingNormalKey and 0xFF))
        assertTrue("C3 must be lighter than C2", (ackC3 and 0xFF) > (ackC2 and 0xFF))
    }

    @Test
    fun testNormalContactProducesZeroFullSurfaceInvalidations() {
        ContactVisualHotState.reset()
        ContactVisualHotState.fullSurfaceInvalidationCount.set(0L)
        ContactVisualHotState.dirtyRectInvalidationCount.set(0L)

        val bounds = AerisRect(10f, 10f, 50f, 50f)
        val downRect = ContactVisualHotState.onPointerDown(0, 3, bounds, 1f, 1f)
        assertNotNull(downRect)
        ContactVisualHotState.dirtyRectInvalidationCount.incrementAndGet()

        val upRect = ContactVisualHotState.onPointerUp(0)
        assertNotNull(upRect)
        ContactVisualHotState.dirtyRectInvalidationCount.incrementAndGet()

        // Core invariant: Normal key contact produces ZERO full-surface invalidations
        assertEquals(0L, ContactVisualHotState.fullSurfaceInvalidationCount.get())
        assertEquals(2L, ContactVisualHotState.dirtyRectInvalidationCount.get())

        // Structural transitions explicitly record source
        ContactVisualHotState.recordFullSurfaceInvalidation(ContactVisualHotState.FullSurfaceInvalidationSource.LAYOUT_SWITCH)
        assertEquals(1L, ContactVisualHotState.fullSurfaceInvalidationCount.get())
        assertEquals(1L, ContactVisualHotState.fullSurfaceInvalidationSources[ContactVisualHotState.FullSurfaceInvalidationSource.LAYOUT_SWITCH]?.get())
    }
}

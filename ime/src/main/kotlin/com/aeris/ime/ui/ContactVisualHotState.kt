package com.aeris.ime.ui

import android.graphics.Rect
import com.aeris.core.model.geometry.AerisRect
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicLong

/**
 * F2.15R4 Contact Visual Hot-State:
 * Non-Compose, zero-allocation primitive slot array for instantaneous per-key contact acknowledgement.
 *
 * Invariants:
 * 1. ZERO Compose state, ZERO StateFlow emission, ZERO Compose recomposition.
 * 2. Preallocated primitive slots (zero garbage collection pressure).
 * 3. Exact dirty-rect calculation for targeted local View invalidation.
 * 4. Microsecond/nanosecond CPU measurement for contact draw passes.
 */
object ContactVisualHotState {

    const val MAX_POINTERS = 10
    const val MAX_KEYS = 128

    // Pointer slot -> keyIndex in compiledLayout.allKeys (-1 if slot is idle)
    val pressedPointerSlots = IntArray(MAX_POINTERS) { -1 }

    // Preallocated Rect instances per pointer slot to avoid heap allocation on DOWN/UP
    private val dirtyRects = Array(MAX_POINTERS) { Rect() }

    // Active pointer count for fast O(1) bypass when no keys are touched
    @Volatile
    var activePointerCount: Int = 0
        private set

    // Diagnostic & Invalidation Counters
    val fullSurfaceInvalidationCount = AtomicLong(0L)
    val dirtyRectInvalidationCount = AtomicLong(0L)

    enum class FullSurfaceInvalidationSource {
        LAYOUT_SWITCH,
        SHIFT_STATE_TRANSITION,
        SURFACE_RESIZE,
        THEME_CHANGE,
        GESTURE_CANCEL_GLOBAL,
        UNKNOWN
    }
    val fullSurfaceInvalidationSources = java.util.concurrent.ConcurrentHashMap<FullSurfaceInvalidationSource, AtomicLong>()

    fun recordFullSurfaceInvalidation(source: FullSurfaceInvalidationSource) {
        fullSurfaceInvalidationCount.incrementAndGet()
        fullSurfaceInvalidationSources.computeIfAbsent(source) { AtomicLong(0L) }.incrementAndGet()
    }

    fun isContactAckMode(mode: com.aeris.core.model.config.CoreVisualMode): Boolean {
        return mode == com.aeris.core.model.config.CoreVisualMode.CONTACT_ACK_V1 ||
               mode == com.aeris.core.model.config.CoreVisualMode.CONTACT_ACK_V2 ||
               mode == com.aeris.core.model.config.CoreVisualMode.CONTACT_ACK_V3
    }

    // Contact draw CPU execution latency queue (nanoseconds)
    val contactDrawCpuSamplesNs = ConcurrentLinkedQueue<Long>()

    /**
     * Called synchronously on ACTION_DOWN / ACTION_POINTER_DOWN.
     * Writes pointer slot and calculates target dirty key rectangle in pixel coordinates.
     * Zero heap allocation.
     */
    fun onPointerDown(
        pointerId: Int,
        keyIndex: Int,
        visualBounds: AerisRect,
        scaleX: Float,
        scaleY: Float
    ): Rect? {
        if (pointerId !in 0 until MAX_POINTERS || keyIndex < 0) return null

        pressedPointerSlots[pointerId] = keyIndex
        val rect = dirtyRects[pointerId]

        val cx = visualBounds.centerX * scaleX
        val cy = visualBounds.centerY * scaleY
        val halfW = (visualBounds.width * scaleX) / 2f
        val halfH = (visualBounds.height * scaleY) / 2f

        // Add 1px margin to ensure anti-aliased edge boundaries are fully invalidated
        rect.left = (cx - halfW).toInt() - 1
        rect.top = (cy - halfH).toInt() - 1
        rect.right = (cx + halfW).toInt() + 2
        rect.bottom = (cy + halfH).toInt() + 2

        activePointerCount++
        return rect
    }

    /**
     * Called synchronously on ACTION_UP / ACTION_POINTER_UP / ACTION_CANCEL.
     * Clears pointer slot and returns the dirty key rectangle to clear the visual ack.
     * Zero heap allocation.
     */
    fun onPointerUp(pointerId: Int): Rect? {
        if (pointerId !in 0 until MAX_POINTERS) return null
        val prevIndex = pressedPointerSlots[pointerId]
        if (prevIndex == -1) return null

        pressedPointerSlots[pointerId] = -1
        activePointerCount = (activePointerCount - 1).coerceAtLeast(0)
        return dirtyRects[pointerId]
    }

    /**
     * Fast check during Canvas drawing pass to determine whether keyIndex is currently contacted.
     * Unrolled / primitive loop with zero allocation.
     */
    fun isKeyIndexPressed(keyIndex: Int): Boolean {
        if (activePointerCount == 0 || keyIndex < 0) return false
        for (i in 0 until MAX_POINTERS) {
            if (pressedPointerSlots[i] == keyIndex) return true
        }
        return false
    }

    /**
     * Records draw pass CPU duration in nanoseconds.
     */
    fun recordDrawCpu(cpuNs: Long) {
        if (contactDrawCpuSamplesNs.size < 2000) {
            contactDrawCpuSamplesNs.offer(cpuNs)
        }
    }

    fun reset() {
        for (i in 0 until MAX_POINTERS) {
            pressedPointerSlots[i] = -1
            dirtyRects[i].left = 0
            dirtyRects[i].top = 0
            dirtyRects[i].right = 0
            dirtyRects[i].bottom = 0
        }
        activePointerCount = 0
    }
}

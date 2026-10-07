package com.aeris.core.model.render

import kotlinx.serialization.Serializable

/**
 * F2.10 Glass Bubble Press Engine — Visual press style selection.
 *
 * GLASS: Calm neutral/sage-tinted radial bloom from touch center.
 * PRISM: Low-saturation prismatic radial blend (subtle cyan→sage→violet).
 * MINIMAL: Legacy whole-key tonal tint (F2.9 behavior).
 * OFF: No visual press feedback.
 */
@Serializable
enum class PressBubbleStyle(val displayName: String) {
    GLASS("Glass"),
    PRISM("Prism"),
    MINIMAL("Minimal"),
    OFF("Off")
}

/**
 * Press intensity controlling bubble radius and center alpha.
 */
@Serializable
enum class PressIntensity(val displayName: String) {
    SOFT("Soft"),
    BALANCED("Balanced"),
    VISIBLE("Visible")
}

/**
 * Pre-allocated bubble slot for the ring buffer.
 * Zero allocation on ACTION_DOWN: all fields are primitive.
 * Mutable to enable reuse without object creation.
 */
class PressBubble {
    var active: Boolean = false
    var keyIndex: Int = -1
    var touchX: Float = 0f       // Raw surface pixel X
    var touchY: Float = 0f       // Raw surface pixel Y
    var downTimeNs: Long = 0L
    var releaseTimeNs: Long = 0L
    var released: Boolean = false
    var currentAlpha: Float = 0f
    var currentRadius: Float = 0f
    var style: PressBubbleStyle = PressBubbleStyle.GLASS

    fun activate(
        keyIdx: Int,
        x: Float,
        y: Float,
        timeNs: Long,
        bubbleStyle: PressBubbleStyle
    ) {
        active = true
        keyIndex = keyIdx
        touchX = x
        touchY = y
        downTimeNs = timeNs
        releaseTimeNs = 0L
        released = false
        currentAlpha = 1f
        currentRadius = 0f
        style = bubbleStyle
    }

    fun markReleased(timeNs: Long) {
        released = true
        releaseTimeNs = timeNs
    }

    fun deactivate() {
        active = false
        keyIndex = -1
        currentAlpha = 0f
    }
}

/**
 * Pre-allocated ring buffer of PressBubble slots.
 * Supports concurrent active bubbles for fast typing without heap allocation.
 */
class PressBubbleRingBuffer(val capacity: Int = 6) {
    val slots: Array<PressBubble> = Array(capacity) { PressBubble() }
    private var writeIndex = 0

    /**
     * Acquire the next available slot, evicting the oldest if full.
     * Zero allocation.
     */
    fun acquireSlot(): PressBubble {
        val slot = slots[writeIndex]
        slot.deactivate() // Clean before reuse
        writeIndex = (writeIndex + 1) % capacity
        return slot
    }

    /**
     * Release the bubble for a specific key index.
     */
    fun releaseForKey(keyIndex: Int, timeNs: Long) {
        for (slot in slots) {
            if (slot.active && !slot.released && slot.keyIndex == keyIndex) {
                slot.markReleased(timeNs)
            }
        }
    }

    /** Returns true if any bubble is still visually active (needs continued invalidation). */
    fun hasActiveBubbles(): Boolean {
        for (slot in slots) {
            if (slot.active && slot.currentAlpha > 0.005f) return true
        }
        return false
    }

    /** Deactivate all fully-faded bubbles. */
    fun garbageCollect() {
        for (slot in slots) {
            if (slot.active && slot.currentAlpha <= 0.005f) {
                slot.deactivate()
            }
        }
    }
}

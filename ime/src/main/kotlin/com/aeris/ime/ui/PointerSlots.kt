package com.aeris.ime.ui

/**
 * Compose IDs identify contacts across gestures. Only concurrent pointers
 * occupy the bounded slots shared by touch, gestures and the contact overlay.
 */
internal class PointerSlots {
    private val ids = LongArray(ContactVisualHotState.MAX_POINTERS) { -1L }

    fun acquire(id: Long): Int {
        if (id < 0) return -1
        val slot = ids.indexOf(-1L)
        if (slot >= 0) ids[slot] = id
        return slot
    }

    fun find(id: Long): Int = if (id < 0) -1 else ids.indexOf(id)

    fun release(slot: Int) {
        ids[slot] = -1L
    }

    fun clear() = ids.fill(-1L)
}

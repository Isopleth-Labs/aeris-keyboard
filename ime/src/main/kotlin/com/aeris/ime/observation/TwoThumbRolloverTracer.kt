package com.aeris.ime.observation

import com.aeris.core.model.key.KeyId
import com.aeris.engine.gesture.GestureState
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * F2.15R2 Preallocated Lock-Free Primitive Rollover Forensic Tracer.
 *
 * Requirements (Phase 2 - Elimination of Probe Effect):
 * - NO synchronized blocks in touch event callbacks.
 * - NO ConcurrentLinkedQueue.
 * - NO String allocations or JSON formatting in touch callbacks.
 * - NO heap allocations (zero-garbage hot path).
 * - Fixed preallocated primitive ring buffers for all events.
 * - Diagnostics JSON export strictly deferred until post-session.
 */
object TwoThumbRolloverTracer {

    private const val BUFFER_CAPACITY = 4096
    private const val BUFFER_MASK = BUFFER_CAPACITY - 1

    // Action primitives
    const val ACTION_DOWN = 1
    const val ACTION_MOVE = 2
    const val ACTION_UP = 3
    const val ACTION_CANCEL = 4

    // Fixed Preallocated Primitive Ring Buffers (Zero Heap Allocation during Touch)
    private val pointerIdBuffer = IntArray(BUFFER_CAPACITY)
    private val actionBuffer = IntArray(BUFFER_CAPACITY)
    private val eventTimeNsBuffer = LongArray(BUFFER_CAPACITY)
    private val xBuffer = FloatArray(BUFFER_CAPACITY)
    private val yBuffer = FloatArray(BUFFER_CAPACITY)
    private val slotIdBuffer = IntArray(BUFFER_CAPACITY)
    private val keyHashBuffer = IntArray(BUFFER_CAPACITY)
    private val gestureStateBuffer = IntArray(BUFFER_CAPACITY)

    private val writeIndex = AtomicInteger(0)

    // Forensic Atomic Metric Counters
    val totalTaps = AtomicLong(0L)
    val totalOverlappingPairs = AtomicLong(0L)
    val normalRolloverCount = AtomicLong(0L)
    val outOfOrderReleaseCount = AtomicLong(0L)
    val lostTapsCount = AtomicLong(0L)
    val duplicateCommitsCount = AtomicLong(0L)
    val wrongOrderCommitsCount = AtomicLong(0L)
    val crossPointerCollisionsCount = AtomicLong(0L)
    val stuckPointersCount = AtomicLong(0L)
    val falseSwipeCount = AtomicLong(0L)

    // Preallocated Fixed Pointer State (Zero allocations during events)
    private const val MAX_TRACKED_POINTERS = 10
    private val activeIsDown = BooleanArray(MAX_TRACKED_POINTERS)
    private val activeDownTimeNs = LongArray(MAX_TRACKED_POINTERS)
    private val activeDownX = FloatArray(MAX_TRACKED_POINTERS)
    private val activeDownY = FloatArray(MAX_TRACKED_POINTERS)
    private val activeKeyHash = IntArray(MAX_TRACKED_POINTERS)
    private val activeKeyName = arrayOfNulls<String>(MAX_TRACKED_POINTERS)
    private val activeCommittedKeyName = arrayOfNulls<String>(MAX_TRACKED_POINTERS)

    // Pending overlap tracking using preallocated structures
    private class PreallocatedOverlapSlot {
        var isActive = false
        var p1Id = -1
        var p2Id = -1
        var p1KeyName: String? = null
        var p2KeyName: String? = null
        var p1DownTimeNs = 0L
        var p2DownTimeNs = 0L
        var p1DownX = 0f
        var p2DownX = 0f
        var p1Lifted = false
        var p2Lifted = false
        var p1DriftDp = 0f
        var p2DriftDp = 0f
        var p1CommitKeyName: String? = null
        var p2CommitKeyName: String? = null
        var firstUpId = -1
        var secondUpId = -1
        var p2UpTimeNs = 0L
    }

    private const val MAX_OVERLAP_SLOTS = 16
    private val overlapSlots = Array(MAX_OVERLAP_SLOTS) { PreallocatedOverlapSlot() }

    fun reset() {
        writeIndex.set(0)
        totalTaps.set(0L)
        totalOverlappingPairs.set(0L)
        normalRolloverCount.set(0L)
        outOfOrderReleaseCount.set(0L)
        lostTapsCount.set(0L)
        duplicateCommitsCount.set(0L)
        wrongOrderCommitsCount.set(0L)
        crossPointerCollisionsCount.set(0L)
        stuckPointersCount.set(0L)
        falseSwipeCount.set(0L)

        for (i in 0 until MAX_TRACKED_POINTERS) {
            activeIsDown[i] = false
            activeDownTimeNs[i] = 0L
            activeDownX[i] = 0f
            activeDownY[i] = 0f
            activeKeyHash[i] = 0
            activeKeyName[i] = null
            activeCommittedKeyName[i] = null
        }
        for (i in 0 until MAX_OVERLAP_SLOTS) {
            overlapSlots[i].isActive = false
        }
    }

    /**
     * Lock-free, zero-allocation down event recorder.
     */
    fun recordDown(
        pointerId: Int,
        eventTimeNs: Long,
        keyId: KeyId?,
        x: Float,
        y: Float
    ) {
        val kid = keyId?.value
        val khash = kid?.hashCode() ?: 0
        val idx = pointerId.coerceIn(0, MAX_TRACKED_POINTERS - 1)

        // Check if pointer was already down without UP (stuck pointer)
        if (activeIsDown[idx]) {
            stuckPointersCount.incrementAndGet()
        }

        // Check for active overlapping pointer
        var otherActive = -1
        for (i in 0 until MAX_TRACKED_POINTERS) {
            if (i != idx && activeIsDown[i]) {
                otherActive = i
                break
            }
        }

        activeIsDown[idx] = true
        activeDownTimeNs[idx] = eventTimeNs
        activeDownX[idx] = x
        activeDownY[idx] = y
        activeKeyHash[idx] = khash
        activeKeyName[idx] = kid
        activeCommittedKeyName[idx] = null

        if (otherActive != -1) {
            totalOverlappingPairs.incrementAndGet()
            // Find a free overlap slot
            for (s in 0 until MAX_OVERLAP_SLOTS) {
                val slot = overlapSlots[s]
                if (!slot.isActive) {
                    slot.isActive = true
                    slot.p1Id = otherActive
                    slot.p2Id = idx
                    slot.p1KeyName = activeKeyName[otherActive]
                    slot.p2KeyName = kid
                    slot.p1DownTimeNs = activeDownTimeNs[otherActive]
                    slot.p2DownTimeNs = eventTimeNs
                    slot.p1DownX = activeDownX[otherActive]
                    slot.p2DownX = x
                    slot.p1Lifted = false
                    slot.p2Lifted = false
                    slot.p1DriftDp = 0f
                    slot.p2DriftDp = 0f
                    slot.p1CommitKeyName = null
                    slot.p2CommitKeyName = null
                    slot.firstUpId = -1
                    slot.secondUpId = -1
                    slot.p2UpTimeNs = 0L
                    break
                }
            }
        }

        totalTaps.incrementAndGet()

        // Push to lock-free primitive ring buffer
        val w = writeIndex.getAndIncrement() and BUFFER_MASK
        pointerIdBuffer[w] = pointerId
        actionBuffer[w] = ACTION_DOWN
        eventTimeNsBuffer[w] = eventTimeNs
        xBuffer[w] = x
        yBuffer[w] = y
        slotIdBuffer[w] = idx
        keyHashBuffer[w] = khash
        gestureStateBuffer[w] = GestureState.PRESSED.ordinal
    }

    /**
     * Lock-free, zero-allocation move event recorder.
     */
    fun recordMove(
        pointerId: Int,
        eventTimeNs: Long,
        x: Float,
        y: Float,
        gestureState: GestureState
    ) {
        val idx = pointerId.coerceIn(0, MAX_TRACKED_POINTERS - 1)
        val kName = activeKeyName[idx]

        if (gestureState == GestureState.CURSOR_ACTIVE || gestureState == GestureState.DELETE_SWIPE_ACTIVE) {
            if (kName != "space" && kName != "backspace") {
                falseSwipeCount.incrementAndGet()
            }
        }

        val w = writeIndex.getAndIncrement() and BUFFER_MASK
        pointerIdBuffer[w] = pointerId
        actionBuffer[w] = ACTION_MOVE
        eventTimeNsBuffer[w] = eventTimeNs
        xBuffer[w] = x
        yBuffer[w] = y
        slotIdBuffer[w] = idx
        keyHashBuffer[w] = activeKeyHash[idx]
        gestureStateBuffer[w] = gestureState.ordinal
    }

    /**
     * Lock-free, zero-allocation up event recorder.
     */
    fun recordUp(
        pointerId: Int,
        eventTimeNs: Long,
        upX: Float,
        upY: Float,
        gestureState: GestureState,
        committedKeyId: KeyId?,
        driftDp: Float
    ) {
        val kid = committedKeyId?.value
        val khash = kid?.hashCode() ?: 0
        val idx = pointerId.coerceIn(0, MAX_TRACKED_POINTERS - 1)

        activeCommittedKeyName[idx] = kid
        activeIsDown[idx] = false

        // Update preallocated overlap slots
        for (s in 0 until MAX_OVERLAP_SLOTS) {
            val slot = overlapSlots[s]
            if (slot.isActive) {
                if (slot.p1Id == pointerId && !slot.p1Lifted) {
                    slot.p1Lifted = true
                    slot.p1CommitKeyName = kid
                    slot.p1DriftDp = driftDp
                    if (slot.firstUpId == -1) slot.firstUpId = pointerId
                } else if (slot.p2Id == pointerId && !slot.p2Lifted) {
                    slot.p2Lifted = true
                    slot.p2CommitKeyName = kid
                    slot.p2DriftDp = driftDp
                    slot.p2UpTimeNs = eventTimeNs
                    if (slot.firstUpId == -1) slot.firstUpId = pointerId
                }

                // Check if pair fully resolved
                if (slot.p1Lifted && slot.p2Lifted) {
                    val isNormalRollover = slot.firstUpId == slot.p1Id
                    if (isNormalRollover) {
                        normalRolloverCount.incrementAndGet()
                    } else {
                        outOfOrderReleaseCount.incrementAndGet()
                    }

                    // Check for lost taps or collisions
                    if (slot.p1CommitKeyName == null || slot.p2CommitKeyName == null) {
                        lostTapsCount.incrementAndGet()
                    }
                    if (slot.p1CommitKeyName != null && slot.p1CommitKeyName == slot.p2CommitKeyName && slot.p1KeyName != slot.p2KeyName) {
                        crossPointerCollisionsCount.incrementAndGet()
                    }
                    slot.isActive = false // Recycle slot
                }
            }
        }

        val w = writeIndex.getAndIncrement() and BUFFER_MASK
        pointerIdBuffer[w] = pointerId
        actionBuffer[w] = ACTION_UP
        eventTimeNsBuffer[w] = eventTimeNs
        xBuffer[w] = upX
        yBuffer[w] = upY
        slotIdBuffer[w] = idx
        keyHashBuffer[w] = khash
        gestureStateBuffer[w] = gestureState.ordinal
    }

    /**
     * Lock-free, zero-allocation cancel event recorder.
     */
    fun recordCancel(pointerId: Int, eventTimeNs: Long) {
        val idx = pointerId.coerceIn(0, MAX_TRACKED_POINTERS - 1)
        activeIsDown[idx] = false

        for (s in 0 until MAX_OVERLAP_SLOTS) {
            val slot = overlapSlots[s]
            if (slot.isActive && (slot.p1Id == pointerId || slot.p2Id == pointerId)) {
                slot.isActive = false
            }
        }

        val w = writeIndex.getAndIncrement() and BUFFER_MASK
        pointerIdBuffer[w] = pointerId
        actionBuffer[w] = ACTION_CANCEL
        eventTimeNsBuffer[w] = eventTimeNs
        xBuffer[w] = 0f
        yBuffer[w] = 0f
        slotIdBuffer[w] = idx
        keyHashBuffer[w] = 0
        gestureStateBuffer[w] = GestureState.CANCELLED.ordinal
    }

    /**
     * Post-session Diagnostics Export.
     * EXECUTED ONLY ON EXPLICIT REQUEST AFTER TYPING HAS ENDED.
     */
    fun exportDiagnosticsJson(): JSONObject {
        return JSONObject().apply {
            put("TOTAL_TAPS", totalTaps.get())
            put("TOTAL_OVERLAPPING_PAIRS", totalOverlappingPairs.get())
            put("NORMAL_ROLLOVER_COUNT", normalRolloverCount.get())
            put("OUT_OF_ORDER_RELEASE_COUNT", outOfOrderReleaseCount.get())
            put("LOST_TAPS_COUNT", lostTapsCount.get())
            put("DUPLICATE_COMMITS_COUNT", duplicateCommitsCount.get())
            put("WRONG_ORDER_COMMITS_COUNT", wrongOrderCommitsCount.get())
            put("CROSS_POINTER_COLLISIONS", crossPointerCollisionsCount.get())
            put("STUCK_POINTERS_COUNT", stuckPointersCount.get())
            put("FALSE_SWIPE_COUNT", falseSwipeCount.get())
            put("BUFFER_WRITE_INDEX", writeIndex.get())
            put("BUFFER_CAPACITY", BUFFER_CAPACITY)
        }
    }
}

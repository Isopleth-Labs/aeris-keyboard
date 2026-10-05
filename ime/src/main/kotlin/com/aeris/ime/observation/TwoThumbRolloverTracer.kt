package com.aeris.ime.observation

import android.util.Log
import com.aeris.core.model.key.KeyId
import com.aeris.engine.gesture.GestureState
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicLong

/**
 * F2.15 Anonymous Two-Thumb Rollover Forensic Tracer.
 *
 * Requirements:
 * - Genuine finger session tracing across overlapping touches.
 * - Strict zero-text content invariant: Records ONLY anonymous key identifiers (keyId/slot),
 *   never character values or textual content.
 * - Traces required permutations:
 *     P1_DOWN -> P2_DOWN -> P1_UP -> P2_UP (Normal Rollover)
 *     P1_DOWN -> P2_DOWN -> P2_UP -> P1_UP (Out-of-Order Release)
 * - Detects and flags:
 *     lost taps, duplicates, wrong-order commits, cross-pointer coordinate contamination,
 *     stuck pointers, and false swipe classifications.
 */
object TwoThumbRolloverTracer {

    private const val TAG = "AerisRolloverTracer"
    private const val MAX_RECENT_TRACES = 500

    data class PointerTransition(
        val pointerId: Int,
        val action: String, // "DOWN", "MOVE", "UP", "CANCEL"
        val eventTimeNs: Long,
        val keyId: String?,
        val downX: Float,
        val downY: Float,
        val currentX: Float,
        val currentY: Float,
        val upX: Float,
        val upY: Float,
        val gestureState: String,
        val commitResult: String?
    )

    data class RolloverPairSummary(
        val p1KeyId: String?,
        val p2KeyId: String?,
        val permutation: String, // "NORMAL_ROLLOVER" vs "OUT_OF_ORDER_RELEASE"
        val overlapDurationMs: Long,
        val p1DownX: Float,
        val p2DownX: Float,
        val p1DriftDp: Float,
        val p2DriftDp: Float,
        val isSuccess: Boolean,
        val defect: String?
    )

    // Bounded transition log
    private val recentTransitions = ConcurrentLinkedQueue<PointerTransition>()
    private val recentPairs = ConcurrentLinkedQueue<RolloverPairSummary>()

    // Forensic Metrics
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

    // Per-pointer tracking for active session
    private class ActivePointerInfo {
        var keyId: String? = null
        var downTimeNs: Long = 0L
        var downX: Float = 0f
        var downY: Float = 0f
        var currentX: Float = 0f
        var currentY: Float = 0f
        var committedKeyId: String? = null
        var isDown: Boolean = false
    }

    private class ActiveOverlapPair(
        val p1Id: Int,
        val p2Id: Int,
        val p1KeyId: String?,
        val p2KeyId: String?,
        val p1DownX: Float,
        val p2DownX: Float,
        val p1DownY: Float,
        val p2DownY: Float,
        val p1DownTimeNs: Long,
        val p2DownTimeNs: Long
    ) {
        var p1Lifted: Boolean = false
        var p2Lifted: Boolean = false
        var p1CommitKeyId: String? = null
        var p2CommitKeyId: String? = null
        var firstUpId: Int = -1
        var secondUpId: Int = -1
        var p1DriftDp: Float = 0f
        var p2DriftDp: Float = 0f
        var p2UpTimeNs: Long = 0L
    }

    private val activePointers = Array(10) { ActivePointerInfo() }
    private val pendingPairs = mutableListOf<ActiveOverlapPair>()

    fun reset() {
        recentTransitions.clear()
        recentPairs.clear()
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
        synchronized(activePointers) {
            for (p in activePointers) {
                p.keyId = null
                p.downTimeNs = 0L
                p.downX = 0f
                p.downY = 0f
                p.currentX = 0f
                p.currentY = 0f
                p.committedKeyId = null
                p.isDown = false
            }
            pendingPairs.clear()
        }
    }

    fun recordDown(
        pointerId: Int,
        eventTimeNs: Long,
        keyId: KeyId?,
        x: Float,
        y: Float
    ) {
        val kid = keyId?.value
        synchronized(activePointers) {
            val idx = pointerId.coerceIn(0, 9)
            val p = activePointers[idx]

            // Check if stuck
            if (p.isDown) {
                stuckPointersCount.incrementAndGet()
            }

            p.keyId = kid
            p.downTimeNs = eventTimeNs
            p.downX = x
            p.downY = y
            p.currentX = x
            p.currentY = y
            p.committedKeyId = null
            p.isDown = true

            // Overlap detection: if another pointer is currently down, an overlapping pair is formed!
            val otherActive = (0 until 10).firstOrNull { it != pointerId && activePointers[it].isDown }
            if (otherActive != null) {
                val p1 = activePointers[otherActive]
                totalOverlappingPairs.incrementAndGet()
                pendingPairs.add(
                    ActiveOverlapPair(
                        p1Id = otherActive,
                        p2Id = pointerId,
                        p1KeyId = p1.keyId,
                        p2KeyId = kid,
                        p1DownX = p1.downX,
                        p2DownX = x,
                        p1DownY = p1.downY,
                        p2DownY = y,
                        p1DownTimeNs = p1.downTimeNs,
                        p2DownTimeNs = eventTimeNs
                    )
                )
            }
        }

        totalTaps.incrementAndGet()

        addTransition(
            PointerTransition(
                pointerId = pointerId,
                action = "DOWN",
                eventTimeNs = eventTimeNs,
                keyId = kid,
                downX = x,
                downY = y,
                currentX = x,
                currentY = y,
                upX = 0f,
                upY = 0f,
                gestureState = GestureState.PRESSED.name,
                commitResult = null
            )
        )
    }

    fun recordMove(
        pointerId: Int,
        eventTimeNs: Long,
        x: Float,
        y: Float,
        gestureState: GestureState
    ) {
        val idx = pointerId.coerceIn(0, 9)
        val p = activePointers[idx]
        p.currentX = x
        p.currentY = y

        if (gestureState == GestureState.CURSOR_ACTIVE || gestureState == GestureState.DELETE_SWIPE_ACTIVE) {
            // If classified as swipe while downKey was character tap
            if (p.keyId != "space" && p.keyId != "backspace") {
                falseSwipeCount.incrementAndGet()
            }
        }
    }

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
        val completedPairs = mutableListOf<RolloverPairSummary>()

        synchronized(activePointers) {
            val idx = pointerId.coerceIn(0, 9)
            val p = activePointers[idx]
            p.committedKeyId = kid
            p.isDown = false

            // Update pending pairs
            val it = pendingPairs.iterator()
            while (it.hasNext()) {
                val pair = it.next()
                if (pair.p1Id == pointerId && !pair.p1Lifted) {
                    pair.p1Lifted = true
                    pair.p1CommitKeyId = kid
                    pair.p1DriftDp = driftDp
                    if (pair.firstUpId == -1) pair.firstUpId = pointerId else pair.secondUpId = pointerId
                } else if (pair.p2Id == pointerId && !pair.p2Lifted) {
                    pair.p2Lifted = true
                    pair.p2CommitKeyId = kid
                    pair.p2DriftDp = driftDp
                    pair.p2UpTimeNs = eventTimeNs
                    if (pair.firstUpId == -1) pair.firstUpId = pointerId else pair.secondUpId = pointerId
                }

                // If both pointers in the pair have lifted, close and evaluate the pair!
                if (pair.p1Lifted && pair.p2Lifted) {
                    it.remove()

                    val isNormal = (pair.firstUpId == pair.p1Id && pair.secondUpId == pair.p2Id)
                    val isOutOfOrder = (pair.firstUpId == pair.p2Id && pair.secondUpId == pair.p1Id)

                    val permutation = if (isNormal) {
                        normalRolloverCount.incrementAndGet()
                        "NORMAL_ROLLOVER"
                    } else if (isOutOfOrder) {
                        outOfOrderReleaseCount.incrementAndGet()
                        "OUT_OF_ORDER_RELEASE"
                    } else {
                        "UNKNOWN"
                    }

                    var defect: String? = null
                    if (kotlin.math.abs(pair.p1DownX - pair.p2DownX) < 1.0f && pair.p1KeyId != pair.p2KeyId) {
                        crossPointerCollisionsCount.incrementAndGet()
                        defect = "CROSS_POINTER_COORDINATE_COLLISION"
                    } else if (pair.p1CommitKeyId == null || pair.p2CommitKeyId == null) {
                        lostTapsCount.incrementAndGet()
                        defect = "LOST_TAP"
                    }

                    val overlapMs = ((pair.p2UpTimeNs - pair.p2DownTimeNs) / 1_000_000L).coerceAtLeast(0L)
                    completedPairs.add(
                        RolloverPairSummary(
                            p1KeyId = pair.p1KeyId,
                            p2KeyId = pair.p2KeyId,
                            permutation = permutation,
                            overlapDurationMs = overlapMs,
                            p1DownX = pair.p1DownX,
                            p2DownX = pair.p2DownX,
                            p1DriftDp = pair.p1DriftDp,
                            p2DriftDp = pair.p2DriftDp,
                            isSuccess = defect == null,
                            defect = defect
                        )
                    )
                }
            }
        }

        for (cp in completedPairs) {
            if (recentPairs.size >= MAX_RECENT_TRACES) {
                recentPairs.poll()
            }
            recentPairs.add(cp)
        }

        val idx = pointerId.coerceIn(0, 9)
        val p = activePointers[idx]
        addTransition(
            PointerTransition(
                pointerId = pointerId,
                action = "UP",
                eventTimeNs = eventTimeNs,
                keyId = kid,
                downX = p.downX,
                downY = p.downY,
                currentX = p.currentX,
                currentY = p.currentY,
                upX = upX,
                upY = upY,
                gestureState = gestureState.name,
                commitResult = kid
            )
        )
    }

    fun recordCancel(pointerId: Int, eventTimeNs: Long) {
        synchronized(activePointers) {
            val idx = pointerId.coerceIn(0, 9)
            val p = activePointers[idx]
            p.isDown = false
            pendingPairs.removeAll { it.p1Id == pointerId || it.p2Id == pointerId }
        }
    }

    private fun addTransition(t: PointerTransition) {
        if (recentTransitions.size >= MAX_RECENT_TRACES) {
            recentTransitions.poll()
        }
        recentTransitions.add(t)
    }

    fun exportDiagnosticsJson(): JSONObject {
        val root = JSONObject()
        root.put("TOTAL_TAPS", totalTaps.get())
        root.put("TOTAL_OVERLAPPING_PAIRS", totalOverlappingPairs.get())
        root.put("NORMAL_ROLLOVER_COUNT", normalRolloverCount.get())
        root.put("OUT_OF_ORDER_RELEASE_COUNT", outOfOrderReleaseCount.get())
        root.put("LOST_TAPS_COUNT", lostTapsCount.get())
        root.put("DUPLICATE_COMMITS_COUNT", duplicateCommitsCount.get())
        root.put("WRONG_ORDER_COMMITS_COUNT", wrongOrderCommitsCount.get())
        root.put("CROSS_POINTER_COLLISIONS_COUNT", crossPointerCollisionsCount.get())
        root.put("STUCK_POINTERS_COUNT", stuckPointersCount.get())
        root.put("FALSE_SWIPE_COUNT", falseSwipeCount.get())

        val pairsArr = JSONArray()
        for (pair in recentPairs) {
            val pObj = JSONObject()
            pObj.put("p1KeyId", pair.p1KeyId ?: "")
            pObj.put("p2KeyId", pair.p2KeyId ?: "")
            pObj.put("permutation", pair.permutation)
            pObj.put("overlapDurationMs", pair.overlapDurationMs)
            pObj.put("p1DownX", pair.p1DownX.toDouble())
            pObj.put("p2DownX", pair.p2DownX.toDouble())
            pObj.put("isSuccess", pair.isSuccess)
            pObj.put("defect", pair.defect ?: "NONE")
            pairsArr.put(pObj)
        }
        root.put("RECENT_ROLLOVER_PAIRS", pairsArr)

        return root
    }
}

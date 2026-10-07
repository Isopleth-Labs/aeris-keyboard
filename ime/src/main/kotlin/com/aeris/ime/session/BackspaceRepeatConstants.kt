package com.aeris.ime.session

/**
 * Production timing constants and acceleration schedule for Backspace Hold & Repeat.
 *
 * Requirements:
 * - Initial hold delay: ~400ms
 * - Progressive acceleration:
 *   - repeats 1–4 -> 100ms
 *   - repeats 5–8 -> 75ms
 *   - repeat 9+   -> 50ms (capped at MIN_REPEAT_INTERVAL)
 */
object BackspaceRepeatConstants {
    const val INITIAL_REPEAT_DELAY_MS: Long = 400L
    const val EARLY_REPEAT_INTERVAL_MS: Long = 100L
    const val MEDIUM_REPEAT_INTERVAL_MS: Long = 75L
    const val MIN_REPEAT_INTERVAL_MS: Long = 50L

    /**
     * Returns the subsequent delay in milliseconds after [repeatCount] completed repeat deletions.
     *
     * Exact Schedule:
     * - repeats 1–4 -> 100ms
     * - repeats 5–8 -> 75ms
     * - repeat 9+   -> 50ms
     */
    fun intervalAfterRepeat(repeatCount: Int): Long {
        return when {
            repeatCount <= 4 -> EARLY_REPEAT_INTERVAL_MS
            repeatCount <= 8 -> MEDIUM_REPEAT_INTERVAL_MS
            else -> MIN_REPEAT_INTERVAL_MS
        }
    }
}

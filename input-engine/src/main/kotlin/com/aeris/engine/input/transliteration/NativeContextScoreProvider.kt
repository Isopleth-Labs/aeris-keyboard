package com.aeris.engine.input.transliteration

/**
 * Functional interface providing native-language context/bigram transition scores.
 *
 * Keeps `:input-engine` decoupled from concrete prediction or LM engines.
 */
fun interface NativeContextScoreProvider {

    /**
     * Returns an integer transition score (0..255) indicating how likely [candidateNativeWord]
     * follows the previous committed token [previousNativeWord].
     */
    fun getTransitionScore(previousNativeWord: String, candidateNativeWord: String): Int
}

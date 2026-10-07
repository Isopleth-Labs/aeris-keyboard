package com.aeris.engine.input.indic

import com.aeris.core.model.session.LayerType
import com.aeris.core.model.session.ShiftState

/**
 * ItransInputToken
 *
 * Semantic input record carrying the character, source layer, user's intentional Shift state,
 * and literal-vs-phonetic intent.
 */
data class ItransInputToken(
    val character: Char,
    val sourceLayer: LayerType = LayerType.ALPHA_LOWER,
    val shiftState: ShiftState = ShiftState.OFF,
    val isLiteral: Boolean = false
)

/**
 * ResolverBoundaryAction
 *
 * Explicit actions that encounter a boundary condition in the phonetic composition engine.
 */
enum class ResolverBoundaryAction {
    SPACE,
    PUNCTUATION,
    ENTER,
    CURSOR_MOVE,
    SELECTION_CHANGE,
    LANGUAGE_SWITCH,
    EDITOR_SWITCH,
    CANDIDATE_ACCEPTANCE
}

/**
 * BoundaryResult
 *
 * Result of handling a boundary action, specifying text to commit and whether composition is cleared.
 */
data class BoundaryResult(
    val textToCommit: String,
    val separatorToCommit: String,
    val shouldClearComposing: Boolean
)

/**
 * ResolverOutput
 *
 * Result of processing an input token or backspace.
 */
data class ResolverOutput(
    val resolvedUnicodeText: String,
    val isComposing: Boolean,
    val revision: Int
)

/**
 * HindiItransResolver
 *
 * Pure Kotlin deterministic composition engine implementing the audited Keyman 1.4.0
 * Hindi Devanagari Phonetic (ITRANS) grammar.
 *
 * Invariants:
 * 1. Single source of truth is tokenHistory: List<ItransInputToken>.
 * 2. Backspace pops the last token and deterministically recomputes Unicode (100% reversible).
 * 3. Enforces decomposed NFC-stable nuktas: Base consonant + U+093C.
 * 4. Case-sensitive Shift is preserved; sentence auto-capitalization does not mutate phonetic keys.
 * 5. Distinguishes implicit pending virama (stripped on word boundaries) vs explicit virama (preserved).
 * 6. Handles dot-prefix nukta collisions without dropping literal periods.
 */
class HindiItransResolver {

    private val tokenHistory = mutableListOf<ItransInputToken>()
    private var revision: Int = 0

    val isComposing: Boolean get() = tokenHistory.isNotEmpty()
    val tokenCount: Int get() = tokenHistory.size
    val currentRevision: Int get() = revision
    val rawPhoneticBuffer: String get() = tokenHistory.map { it.character }.joinToString("")
    val currentResolvedText: String get() = resolveInternal(isBoundary = false)

    fun reset() {
        tokenHistory.clear()
        revision++
    }

    fun onTokenInput(token: ItransInputToken): ResolverOutput {
        tokenHistory.add(token)
        revision++
        val resolved = resolveInternal(isBoundary = false)
        return ResolverOutput(
            resolvedUnicodeText = resolved,
            isComposing = tokenHistory.isNotEmpty(),
            revision = revision
        )
    }

    fun onBackspace(): ResolverOutput {
        revision++
        if (tokenHistory.isNotEmpty()) {
            tokenHistory.removeAt(tokenHistory.size - 1)
        }
        val resolved = resolveInternal(isBoundary = false)
        return ResolverOutput(
            resolvedUnicodeText = resolved,
            isComposing = tokenHistory.isNotEmpty(),
            revision = revision
        )
    }

    fun onBoundaryAction(action: ResolverBoundaryAction, separator: String = ""): BoundaryResult {
        if (tokenHistory.isEmpty()) {
            return BoundaryResult(
                textToCommit = "",
                separatorToCommit = separator,
                shouldClearComposing = false
            )
        }

        when (action) {
            ResolverBoundaryAction.SPACE -> {
                // Strip implicit pending virama at word end per Hindi mode rule 276
                val finalizedWord = resolveInternal(isBoundary = true)
                reset()
                return BoundaryResult(
                    textToCommit = finalizedWord,
                    separatorToCommit = separator.ifEmpty { " " },
                    shouldClearComposing = true
                )
            }
            ResolverBoundaryAction.PUNCTUATION -> {
                val finalizedWord = resolveInternal(isBoundary = true)
                reset()
                return BoundaryResult(
                    textToCommit = finalizedWord,
                    separatorToCommit = separator,
                    shouldClearComposing = true
                )
            }
            ResolverBoundaryAction.ENTER -> {
                val finalizedWord = resolveInternal(isBoundary = true)
                reset()
                return BoundaryResult(
                    textToCommit = finalizedWord,
                    separatorToCommit = separator,
                    shouldClearComposing = true
                )
            }
            ResolverBoundaryAction.CURSOR_MOVE,
            ResolverBoundaryAction.SELECTION_CHANGE,
            ResolverBoundaryAction.LANGUAGE_SWITCH,
            ResolverBoundaryAction.EDITOR_SWITCH,
            ResolverBoundaryAction.CANDIDATE_ACCEPTANCE -> {
                val finalizedWord = resolveInternal(isBoundary = true)
                reset()
                return BoundaryResult(
                    textToCommit = finalizedWord,
                    separatorToCommit = "",
                    shouldClearComposing = true
                )
            }
        }
    }

    private fun resolveInternal(isBoundary: Boolean): String {
        if (tokenHistory.isEmpty()) return ""

        val result = StringBuilder()
        var i = 0
        val n = tokenHistory.size

        while (i < n) {
            val tok = tokenHistory[i]

            // 1. Literal token (e.g. from ?123 symbol keyboard)
            if (tok.isLiteral) {
                result.append(tok.character)
                i++
                continue
            }

            // 2. Multi-dot punctuation (.. -> ।, ... -> ॥, .... -> …)
            if (tok.character == '.' && i + 1 < n && tokenHistory[i + 1].character == '.') {
                var multiDotMatched = false
                for (length in 4 downTo 2) {
                    if (i + length <= n) {
                        val sub = tokenHistory.subList(i, i + length).map { it.character }.joinToString("")
                        val dia = ItransRuleTable.DIACRITICS[sub]
                        if (dia != null) {
                            result.append(dia)
                            i += length
                            multiDotMatched = true
                            break
                        }
                    }
                }
                if (multiDotMatched) continue
            }

            // 3. Dot-prefixed nuktas
            if (tok.character == '.') {
                var nuktaMatched = false
                for (length in 3 downTo 1) {
                    if (i + 1 + length <= n) {
                        val sub = tokenHistory.subList(i + 1, i + 1 + length).map { it.character }.joinToString("")
                        val fullNukta = ItransRuleTable.NUKTA_FULL[".$sub"]
                        val viramaNukta = ItransRuleTable.NUKTA_VIRAMA[".$sub"]
                        if (fullNukta != null || viramaNukta != null) {
                            val baseConsonant = (fullNukta ?: viramaNukta)!!.replace("\u094D", "")
                            val hasExplicitViramaInMap = viramaNukta != null && fullNukta == null
                            i += 1 + length

                            val (consumedVowel, vowelOut) = parseMatraOrVirama(i, n)
                            if (consumedVowel > 0) {
                                result.append(baseConsonant).append(vowelOut)
                                i += consumedVowel
                            } else {
                                val isAtEnd = (i == n)
                                if (hasExplicitViramaInMap) {
                                    if (isAtEnd && isBoundary) {
                                        result.append(baseConsonant)
                                    } else {
                                        result.append(baseConsonant).append("\u094D")
                                    }
                                } else {
                                    result.append(baseConsonant)
                                }
                            }
                            nuktaMatched = true
                            break
                        }
                    }
                }
                if (nuktaMatched) {
                    continue
                } else {
                    // Dot was not followed by a nukta key; emit literal '.'
                    result.append(".")
                    i++
                    continue
                }
            }

            // 3. Digits
            if (tok.character.isDigit()) {
                val devDigit = ItransRuleTable.DIGITS[tok.character] ?: tok.character
                result.append(devDigit)
                i++
                continue
            }

            // 4. Diacritics & Punctuation
            var diacriticMatched = false
            for (length in 4 downTo 1) {
                if (i + length <= n) {
                    val sub = tokenHistory.subList(i, i + length).map { it.character }.joinToString("")
                    val dia = ItransRuleTable.DIACRITICS[sub]
                    if (dia != null) {
                        result.append(dia)
                        i += length
                        diacriticMatched = true
                        break
                    }
                }
            }
            if (diacriticMatched) continue

            // 5. Dedicated Conjuncts (roots treated as base consonants)
            val conjunctRoots = mapOf(
                "kS" to "\u0915\u094D\u0937",
                "tr" to "\u0924\u094D\u0930",
                "shr" to "\u0936\u094D\u0930",
                "j~n" to "\u091C\u094D\u091E",
                "GY" to "\u091C\u094D\u091E",
                "X" to "\u091C\u094D\u091E",
                "x" to "\u0915\u094D\u0937"
            )
            var conjunctMatched = false
            for (length in 3 downTo 1) {
                if (i + length <= n) {
                    val sub = tokenHistory.subList(i, i + length).map { it.character }.joinToString("")
                    val baseConj = conjunctRoots[sub]
                    if (baseConj != null) {
                        i += length
                        val (consumedVowel, vowelOut) = parseMatraOrVirama(i, n)
                        if (consumedVowel > 0) {
                            result.append(baseConj).append(vowelOut)
                            i += consumedVowel
                        } else {
                            val isAtEnd = (i == n)
                            if (isAtEnd && isBoundary) {
                                result.append(baseConj)
                            } else {
                                result.append(baseConj).append("\u094D")
                            }
                        }
                        conjunctMatched = true
                        break
                    }
                }
            }
            if (conjunctMatched) continue

            // 6. Standard Consonants
            var consonantMatched = false
            for (length in 2 downTo 1) {
                if (i + length <= n) {
                    val sub = tokenHistory.subList(i, i + length).map { it.character }.joinToString("")
                    val viramaForm = ItransRuleTable.CONSONANT_ROOT_VIRAMA[sub]
                    if (viramaForm != null) {
                        // Extract base consonant (everything before the virama)
                        val viramaIdx = viramaForm.indexOf('\u094D')
                        val baseConsonant = if (viramaIdx >= 0) viramaForm.substring(0, viramaIdx) else viramaForm
                        // Check if virama is followed by ZWJ/ZWNJ (e.g. eyelash ra र्‍)
                        val afterVirama = if (viramaIdx >= 0 && viramaIdx + 1 < viramaForm.length) viramaForm.substring(viramaIdx + 1) else ""
                        val hasExplicitJoiner = afterVirama.contains('\u200D') || afterVirama.contains('\u200C')

                        i += length
                        val (consumedVowel, vowelOut) = parseMatraOrVirama(i, n)
                        if (consumedVowel > 0) {
                            // Vowel following: strip virama (and any ZWJ/ZWNJ), attach matra
                            result.append(baseConsonant).append(vowelOut)
                            i += consumedVowel
                        } else {
                            val isAtEnd = (i == n)
                            val isFollowedByPunctuation = (i < n && tokenHistory[i].character in listOf('.', ',', '!', '?', ';', ':', '-', '(', ')', '"'))
                            if ((isAtEnd && isBoundary) || isFollowedByPunctuation) {
                                if (hasExplicitJoiner) {
                                    // Virama+ZWJ/ZWNJ is inherent to this form (e.g. eyelash ra)
                                    // Preserve the full form at word boundary
                                    result.append(viramaForm)
                                } else {
                                    // Normal consonant: strip implicit pending virama at word end or before punctuation
                                    result.append(baseConsonant)
                                }
                            } else {
                                // Mid-word or active composing: keep virama (forms conjunct with next consonant)
                                if (hasExplicitJoiner) {
                                    result.append(viramaForm)
                                } else {
                                    result.append(baseConsonant).append("\u094D")
                                }
                            }
                        }
                        consonantMatched = true
                        break
                    }
                }
            }
            if (consonantMatched) continue

            // 7. Independent Vowels
            var vowelMatched = false
            for (length in 3 downTo 1) {
                if (i + length <= n) {
                    val sub = tokenHistory.subList(i, i + length).map { it.character }.joinToString("")
                    val v = ItransRuleTable.INDEPENDENT_VOWELS[sub]
                    if (v != null) {
                        result.append(v)
                        i += length
                        vowelMatched = true
                        break
                    }
                }
            }
            if (vowelMatched) continue

            // 8. Fallback
            result.append(tok.character)
            i++
        }

        return result.toString()
    }

    private fun parseMatraOrVirama(idx: Int, totalLen: Int): Pair<Int, String> {
        if (idx >= totalLen) return Pair(0, "")

        // Explicit virama '^': Halant explicitly requested by user!
        if (tokenHistory[idx].character == '^') {
            return Pair(1, "\u094D")
        }

        // Matras
        for (length in 2 downTo 1) {
            if (idx + length <= totalLen) {
                val sub = tokenHistory.subList(idx, idx + length).map { it.character }.joinToString("")
                if (sub == "a") {
                    // 'a' strips virama, inherent vowel
                    return Pair(1, "")
                }
                val matra = ItransRuleTable.DEPENDENT_MATRAS[sub]
                if (matra != null) {
                    return Pair(length, matra)
                }
            }
        }

        return Pair(0, "")
    }
}

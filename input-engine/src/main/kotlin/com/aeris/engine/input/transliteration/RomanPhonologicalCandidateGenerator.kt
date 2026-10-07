package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.PhonologicalCandidate
import com.aeris.core.model.transliteration.PhonologicalEvidence
import java.text.Normalizer

/**
 * Generates multiple phonological candidate hypotheses from raw Roman input.
 *
 * CRITICAL INVARIANTS:
 * 1. Never destructively rewrites rawLatinInput.
 * 2. Never globally forces nasalization — generates HYPOTHESES for the ranker.
 * 3. Akshara [segmentAndTransliterate] remains frozen and untouched.
 * 4. Bounded output: max [maxCandidates] candidates per input.
 *
 * Architecture position:
 * ```
 * raw Latin
 *    ↓
 * Neural candidate generator
 *    +
 * THIS: Phonological candidate generator  ← multi-hypothesis
 *    +
 * Aeris curated candidates
 *    ↓
 * candidate deduplication (by NFC text)
 *    ↓
 * deterministic ranker
 * ```
 *
 * Akshara remains the instant prefix renderer and emergency fallback.
 */
class RomanPhonologicalCandidateGenerator(
    private val analyzer: RomanPhonologicalAnalyzer = RomanPhonologicalAnalyzer(),
    private val maxCandidates: Int = 6
) {

    companion object {
        // Devanagari building blocks
        private const val ANUSVARA = "\u0902"      // ं
        private const val CHANDRABINDU = "\u0901"   // ँ
        private const val VIRAMA = "\u094D"         // ्
        private const val NUKTA = "\u093C"          // ़

        // Vowel matras
        private const val MATRA_AA = "\u093E"       // ा
        private const val MATRA_I = "\u093F"        // ि
        private const val MATRA_II = "\u0940"       // ी
        private const val MATRA_U = "\u0941"        // ु
        private const val MATRA_UU = "\u0942"       // ू
        private const val MATRA_E = "\u0947"        // े
        private const val MATRA_AI = "\u0948"       // ै
        private const val MATRA_O = "\u094B"        // ो
        private const val MATRA_AU = "\u094C"       // ौ

        // Independent vowels
        private const val A = "\u0905"
        private const val AA = "\u0906"
        private const val I = "\u0907"
        private const val II = "\u0908"
        private const val U = "\u0909"
        private const val UU = "\u090A"
        private const val E = "\u090F"
        private const val AI = "\u0910"
        private const val O = "\u0913"
        private const val AU = "\u0914"

        // Consonants
        private val CONSONANT_MAP = mapOf(
            'k' to "\u0915", 'g' to "\u0917",
            'c' to "\u0915", 'j' to "\u091C",
            't' to "\u0924", 'd' to "\u0926",
            'n' to "\u0928", 'p' to "\u092A",
            'f' to "\u092B", 'b' to "\u092C",
            'm' to "\u092E", 'y' to "\u092F",
            'r' to "\u0930", 'l' to "\u0932",
            'v' to "\u0935", 'w' to "\u0935",
            's' to "\u0938", 'h' to "\u0939",
            'z' to "\u091C\u093C",
            'q' to "\u0915\u093C",
            'x' to "\u0915\u094D\u0938"
        )

        // Retroflex consonant alternatives
        private val RETROFLEX_MAP = mapOf(
            'd' to "\u0921",  // ड
            't' to "\u091F",  // ट
            'n' to "\u0923"   // ण
        )

        // Aspiration digraph map
        private val ASPIRATION_MAP = mapOf(
            "kh" to "\u0916", "gh" to "\u0918",
            "ch" to "\u091A", "jh" to "\u091D",
            "th" to "\u0925", "dh" to "\u0927",
            "ph" to "\u092B", "bh" to "\u092D",
            "sh" to "\u0936"
        )

        // Geminate and conjunct map
        private val CONJUNCT_MAP = mapOf(
            "cch" to "\u091A\u094D\u091B", // च्छ
            "kkh" to "\u0915\u094D\u0916", // क्ख
            "tth" to "\u091F\u094D\u0920", // ट्ठ
            "ddh" to "\u0926\u094D\u0927", // द्ध
            "bbh" to "\u092C\u094D\u092D", // ब्भ
            "jjh" to "\u091C\u094D\u091D", // ज्झ
            "ssh" to "\u0936\u094D\u0936", // श्श
            "tt" to "\u0924\u094D\u0924",  // त्त
            "kk" to "\u0915\u094D\u0915",  // क्क
            "pp" to "\u092A\u094D\u092A",  // प्प
            "jj" to "\u091C\u094D\u091C",  // ज्ज
            "nn" to "\u0928\u094D\u0928",  // न्न
            "mm" to "\u092E\u094D\u092E",  // म्म
            "ll" to "\u0932\u094D\u0932",  // ल्ल
            "cc" to "\u091A\u094D\u091A",  // च्च
            "dd" to "\u0926\u094D\u0926",  // द्द
            "bb" to "\u092C\u094D\u092C",  // ब्ब
            "ss" to "\u0938\u094D\u0938",  // स्स
            "yy" to "\u092F\u094D\u092F",  // य्य
            "vv" to "\u0935\u094D\u0935",  // व्व
            "ww" to "\u0935\u094D\u0935"   // व्व
        )

        private val STOP_CONSONANTS = setOf('k', 'g', 'c', 'j', 't', 'd', 'p', 'b', 's', 'h')
        private val VOWELS = setOf('a', 'e', 'i', 'o', 'u')
    }

    /**
     * Generates bounded phonological candidate hypotheses for the given Roman input.
     * Returns an empty list if input is too short or no useful hypotheses can be generated.
     */
    fun generateCandidates(rawLatin: String): List<PhonologicalCandidate> {
        val input = rawLatin.lowercase().trim()
        if (input.length < 3) return emptyList()

        val profile = analyzer.analyze(input)
        val candidates = mutableListOf<PhonologicalCandidate>()
        val seenTexts = mutableSetOf<String>()

        // Strategy 1: Base transliteration (literal mapping, no nasalization heuristics)
        val baseText = transliterateBase(input)
        if (baseText.isNotEmpty()) {
            val nfcBase = Normalizer.normalize(baseText, Normalizer.Form.NFC)
            if (seenTexts.add(nfcBase)) {
                candidates.add(PhonologicalCandidate(
                    text = nfcBase,
                    evidenceFlags = setOf(PhonologicalEvidence.AKSHARA_BASE),
                    phonologicalScore = 30
                ))
            }
        }

        // Strategy 2: Short nasalized vowel hypotheses (V+n+stop → anusvara, e.g. bandar → बंदर, mandir → मंदिर)
        if (profile.nasalBeforeStopPositions.isNotEmpty()) {
            val nasalizedText = transliterateWithNasalization(input, profile)
            if (nasalizedText.isNotEmpty()) {
                val nfc = Normalizer.normalize(nasalizedText, Normalizer.Form.NFC)
                if (seenTexts.add(nfc)) {
                    candidates.add(PhonologicalCandidate(
                        text = nfc,
                        evidenceFlags = setOf(PhonologicalEvidence.NASALIZED_VOWEL_HYPOTHESIS),
                        phonologicalScore = 65
                    ))
                }
            }
        }

        // Strategy 2b: Long nasalized vowel hypotheses (V+n+stop with 'a' → ां, e.g. gandu → गांडू / गांदू, chand → चांद)
        if (profile.nasalBeforeStopPositions.isNotEmpty()) {
            // With retroflex if d or t is present (e.g. gandu → गांडू)
            if (input.contains('d') || input.contains('t')) {
                val longNasalRetroflex = transliterateWithLongNasal(input, profile, retroflex = true)
                if (longNasalRetroflex.isNotEmpty()) {
                    val nfc = Normalizer.normalize(longNasalRetroflex, Normalizer.Form.NFC)
                    if (seenTexts.add(nfc)) {
                        candidates.add(PhonologicalCandidate(
                            text = nfc,
                            evidenceFlags = setOf(
                                PhonologicalEvidence.NASALIZED_VOWEL_HYPOTHESIS,
                                PhonologicalEvidence.LONG_VOWEL_HYPOTHESIS,
                                PhonologicalEvidence.RETROFLEX_HYPOTHESIS
                            ),
                            phonologicalScore = 65
                        ))
                    }
                }
            }

            // With dental (e.g. gandu → गांदू, bandar → बांदर)
            val longNasalDental = transliterateWithLongNasal(input, profile, retroflex = false)
            if (longNasalDental.isNotEmpty()) {
                val nfc = Normalizer.normalize(longNasalDental, Normalizer.Form.NFC)
                if (seenTexts.add(nfc)) {
                    candidates.add(PhonologicalCandidate(
                        text = nfc,
                        evidenceFlags = setOf(
                            PhonologicalEvidence.NASALIZED_VOWEL_HYPOTHESIS,
                            PhonologicalEvidence.LONG_VOWEL_HYPOTHESIS
                        ),
                        phonologicalScore = 40
                    ))
                }
            }
        }

        // Strategy 2c: Explicit half-nasal cluster hypotheses (e.g. gandu → गान्दु / गन्दु, bandar → बन्दर)
        if (profile.nasalBeforeStopPositions.isNotEmpty()) {
            val halfNasalLong = transliterateWithHalfNasal(input, profile, longVowelBeforeNasal = true)
            if (halfNasalLong.isNotEmpty()) {
                val nfc = Normalizer.normalize(halfNasalLong, Normalizer.Form.NFC)
                if (seenTexts.add(nfc)) {
                    candidates.add(PhonologicalCandidate(
                        text = nfc,
                        evidenceFlags = setOf(PhonologicalEvidence.CLUSTER_MATCH, PhonologicalEvidence.AKSHARA_BASE),
                        phonologicalScore = 40
                    ))
                }
            }

            val halfNasalShort = transliterateWithHalfNasal(input, profile, longVowelBeforeNasal = false)
            if (halfNasalShort.isNotEmpty()) {
                val nfc = Normalizer.normalize(halfNasalShort, Normalizer.Form.NFC)
                if (seenTexts.add(nfc)) {
                    candidates.add(PhonologicalCandidate(
                        text = nfc,
                        evidenceFlags = setOf(PhonologicalEvidence.CLUSTER_MATCH),
                        phonologicalScore = 45
                    ))
                }
            }
        }

        // Strategy 3: Consonant nasal hypothesis (n becomes anusvara before consonant)
        if (profile.consonantNasalPositions.isNotEmpty()) {
            val consonantNasalText = transliterateWithConsonantNasal(input, profile)
            if (consonantNasalText.isNotEmpty()) {
                val nfc = Normalizer.normalize(consonantNasalText, Normalizer.Form.NFC)
                if (seenTexts.add(nfc)) {
                    candidates.add(PhonologicalCandidate(
                        text = nfc,
                        evidenceFlags = setOf(PhonologicalEvidence.CONSONANT_NASAL_HYPOTHESIS),
                        phonologicalScore = 50
                    ))
                }
            }
        }

        // Strategy 4: Long final vowel hypothesis
        // In colloquial Hindi, word-final u/i/a often mean long vowel
        if (input.isNotEmpty() && input.last() in VOWELS) {
            val longFinalText = transliterateWithLongFinalVowel(input, profile)
            if (longFinalText.isNotEmpty()) {
                val nfc = Normalizer.normalize(longFinalText, Normalizer.Form.NFC)
                if (seenTexts.add(nfc)) {
                    val flags = mutableSetOf(PhonologicalEvidence.LONG_VOWEL_HYPOTHESIS)
                    if (profile.nasalBeforeStopPositions.isNotEmpty()) {
                        flags.add(PhonologicalEvidence.NASALIZED_VOWEL_HYPOTHESIS)
                    }
                    candidates.add(PhonologicalCandidate(
                        text = nfc,
                        evidenceFlags = flags,
                        phonologicalScore = 45
                    ))
                }
            }
        }

        // Strategy 5: Combined nasalization + long final vowel (e.g. gandu → गंदू)
        if (profile.nasalBeforeStopPositions.isNotEmpty() && input.last() in VOWELS) {
            val combinedText = transliterateWithNasalAndLongFinal(input, profile)
            if (combinedText.isNotEmpty()) {
                val nfc = Normalizer.normalize(combinedText, Normalizer.Form.NFC)
                if (seenTexts.add(nfc)) {
                    candidates.add(PhonologicalCandidate(
                        text = nfc,
                        evidenceFlags = setOf(
                            PhonologicalEvidence.NASALIZED_VOWEL_HYPOTHESIS,
                            PhonologicalEvidence.LONG_VOWEL_HYPOTHESIS
                        ),
                        phonologicalScore = 60
                    ))
                }
            }
        }

        // Strategy 6: Retroflex hypothesis for colloquial d/t
        if (input.contains('d') || input.contains('t')) {
            val retroflexText = transliterateWithRetroflex(input, profile)
            if (retroflexText.isNotEmpty()) {
                val nfc = Normalizer.normalize(retroflexText, Normalizer.Form.NFC)
                if (seenTexts.add(nfc)) {
                    val flags = mutableSetOf(PhonologicalEvidence.RETROFLEX_HYPOTHESIS)
                    if (profile.nasalBeforeStopPositions.isNotEmpty()) {
                        flags.add(PhonologicalEvidence.NASALIZED_VOWEL_HYPOTHESIS)
                    }
                    candidates.add(PhonologicalCandidate(
                        text = nfc,
                        evidenceFlags = flags,
                        phonologicalScore = 40
                    ))
                }
            }
        }

        // Strategy 7: Chandrabindu hypothesis (haan → हाँ, gaon → गाँव)
        if (profile.hasChandrabinduContext) {
            val chandrabinduText = transliterateWithChandrabindu(input)
            if (chandrabinduText.isNotEmpty()) {
                val nfc = Normalizer.normalize(chandrabinduText, Normalizer.Form.NFC)
                if (seenTexts.add(nfc)) {
                    candidates.add(PhonologicalCandidate(
                        text = nfc,
                        evidenceFlags = setOf(PhonologicalEvidence.CHANDRABINDU_HYPOTHESIS),
                        phonologicalScore = 55
                    ))
                }
            }
        }

        // Strategy 8: Word-final nasalization (main → मैं, hun → हूँ)
        if (profile.hasWordFinalNasalization) {
            val finalNasalText = transliterateWithWordFinalNasal(input)
            if (finalNasalText.isNotEmpty()) {
                val nfc = Normalizer.normalize(finalNasalText, Normalizer.Form.NFC)
                if (seenTexts.add(nfc)) {
                    candidates.add(PhonologicalCandidate(
                        text = nfc,
                        evidenceFlags = setOf(PhonologicalEvidence.NASALIZED_VOWEL_HYPOTHESIS),
                        phonologicalScore = 50
                    ))
                }
            }
        }

        // Bound the output
        return candidates
            .sortedByDescending { it.phonologicalScore }
            .take(maxCandidates)
    }

    // ── Internal transliteration strategies ──────────────────────────────

    /**
     * Base transliteration: literal consonant/vowel mapping without nasalization heuristics.
     * Similar to Akshara but without any special nasalization handling.
     */
    private fun transliterateBase(input: String): String {
        val out = StringBuilder()
        var i = 0
        val len = input.length
        var isWordStart = true

        while (i < len) {
            // Independent vowels at word start
            // Independent vowel: word start or following a vowel (hiatus)
            if (isWordStart || (i > 0 && input[i - 1] in VOWELS)) {
                val vowelMatch = matchIndependentVowel(input, i)
                if (vowelMatch != null) {
                    out.append(vowelMatch.first)
                    i += vowelMatch.second
                    isWordStart = false
                    continue
                }
            }

            // Conjuncts, geminates, and trigraphs
            if (i + 2 < len) {
                val tri = input.substring(i, i + 3)
                val gem = CONJUNCT_MAP[tri]
                if (gem != null) {
                    out.append(gem)
                    i += 3
                    isWordStart = false
                    if (i < len) {
                        val matra = matchMatra(input, i)
                        if (matra != null) {
                            out.append(matra.first)
                            i += matra.second
                        }
                    }
                    continue
                }
            }
            if (i + 1 < len) {
                val di = input.substring(i, i + 2)
                val gem = CONJUNCT_MAP[di]
                if (gem != null) {
                    out.append(gem)
                    i += 2
                    isWordStart = false
                    if (i < len) {
                        val matra = matchMatra(input, i)
                        if (matra != null) {
                            out.append(matra.first)
                            i += matra.second
                        }
                    }
                    continue
                }
            }

            // Aspiration digraphs
            if (i + 1 < len) {
                val digraph = input.substring(i, i + 2)
                val aspirated = ASPIRATION_MAP[digraph]
                if (aspirated != null) {
                    out.append(aspirated)
                    i += 2
                    isWordStart = false
                    if (i < len) {
                        val matra = matchMatra(input, i)
                        if (matra != null) {
                            out.append(matra.first)
                            i += matra.second
                        }
                    }
                    continue
                }
            }

            // Single consonants
            val consonant = CONSONANT_MAP[input[i]]
            if (consonant != null) {
                out.append(consonant)
                i++
                isWordStart = false
                if (i < len) {
                    val matra = matchMatra(input, i)
                    if (matra != null) {
                        out.append(matra.first)
                        i += matra.second
                    }
                }
                continue
            }

            // Fallback
            if (input[i] !in 'a'..'z' && input[i] !in 'A'..'Z') {
                out.append(input[i])
            }
            i++
            isWordStart = false
        }
        return out.toString()
    }

    /**
     * Transliterate with V+n+stop nasalization: n before stop becomes anusvara on preceding vowel.
     */
    private fun transliterateWithNasalization(
        input: String,
        profile: RomanPhonologicalAnalyzer.PhonologicalProfile
    ): String {
        val nasalPositions = profile.nasalBeforeStopPositions.toSet()
        val out = StringBuilder()
        var i = 0
        val len = input.length
        var isWordStart = true

        while (i < len) {
            // At a nasal-before-stop position: skip the 'n', emit anusvara instead
            if (i in nasalPositions && i + 1 < len && input[i + 1] in STOP_CONSONANTS) {
                out.append(ANUSVARA)
                i++ // skip the nasal, continue to the stop consonant
                continue
            }

            // Independent vowel: word start or following a vowel (hiatus)
            if (isWordStart || (i > 0 && input[i - 1] in VOWELS)) {
                val vowelMatch = matchIndependentVowel(input, i)
                if (vowelMatch != null) {
                    out.append(vowelMatch.first)
                    i += vowelMatch.second
                    isWordStart = false
                    continue
                }
            }

            if (i + 1 < len) {
                val digraph = input.substring(i, i + 2)
                val aspirated = ASPIRATION_MAP[digraph]
                if (aspirated != null) {
                    out.append(aspirated)
                    i += 2
                    isWordStart = false
                    if (i < len) {
                        val matra = matchMatra(input, i)
                        if (matra != null) {
                            out.append(matra.first)
                            i += matra.second
                        }
                    }
                    continue
                }
            }

            val consonant = CONSONANT_MAP[input[i]]
            if (consonant != null) {
                out.append(consonant)
                i++
                isWordStart = false
                if (i < len) {
                    val matra = matchMatra(input, i)
                    if (matra != null) {
                        out.append(matra.first)
                        i += matra.second
                    }
                }
                continue
            }

            if (input[i] !in 'a'..'z' && input[i] !in 'A'..'Z') {
                out.append(input[i])
            }
            i++
            isWordStart = false
        }
        return out.toString()
    }

    /**
     * Transliterate with consonant-position nasal becoming anusvara.
     */
    private fun transliterateWithConsonantNasal(
        input: String,
        profile: RomanPhonologicalAnalyzer.PhonologicalProfile
    ): String {
        val nasalPositions = profile.consonantNasalPositions.toSet()
        val out = StringBuilder()
        var i = 0
        val len = input.length
        var isWordStart = true

        while (i < len) {
            if (i in nasalPositions) {
                out.append(ANUSVARA)
                i++
                continue
            }

            // Independent vowel: word start or following a vowel (hiatus)
            if (isWordStart || (i > 0 && input[i - 1] in VOWELS)) {
                val vowelMatch = matchIndependentVowel(input, i)
                if (vowelMatch != null) {
                    out.append(vowelMatch.first)
                    i += vowelMatch.second
                    isWordStart = false
                    continue
                }
            }

            if (i + 1 < len) {
                val digraph = input.substring(i, i + 2)
                val aspirated = ASPIRATION_MAP[digraph]
                if (aspirated != null) {
                    out.append(aspirated)
                    i += 2
                    isWordStart = false
                    if (i < len) {
                        val matra = matchMatra(input, i)
                        if (matra != null) {
                            out.append(matra.first)
                            i += matra.second
                        }
                    }
                    continue
                }
            }

            val consonant = CONSONANT_MAP[input[i]]
            if (consonant != null) {
                out.append(consonant)
                i++
                isWordStart = false
                if (i < len) {
                    val matra = matchMatra(input, i)
                    if (matra != null) {
                        out.append(matra.first)
                        i += matra.second
                    }
                }
                continue
            }

            if (input[i] !in 'a'..'z' && input[i] !in 'A'..'Z') {
                out.append(input[i])
            }
            i++
            isWordStart = false
        }
        return out.toString()
    }

    /**
     * Transliterate with final vowel extended to long form.
     * Applies nasalization if detected, plus makes the final vowel long.
     */
    private fun transliterateWithLongFinalVowel(
        input: String,
        profile: RomanPhonologicalAnalyzer.PhonologicalProfile
    ): String {
        val base = if (profile.nasalBeforeStopPositions.isNotEmpty()) {
            transliterateWithNasalization(input, profile)
        } else {
            transliterateBase(input)
        }
        if (base.isEmpty()) return ""

        // Replace final short matra with long equivalent
        val lastChar = base.last()
        val replacement = when (lastChar) {
            '\u0941' -> "\u0942"  // ु → ू
            '\u093F' -> "\u0940"  // ि → ी
            '\u0909' -> "\u090A"  // उ → ऊ (independent)
            '\u0907' -> "\u0908"  // इ → ई (independent)
            else -> null
        }
        return if (replacement != null) {
            base.substring(0, base.length - 1) + replacement
        } else if (input.endsWith("a") && lastChar !in setOf('\u093E', '\u093F', '\u0940', '\u0941', '\u0942', '\u0947', '\u0948', '\u094B', '\u094C')) {
            base + MATRA_AA
        } else {
            base
        }
    }

    /**
     * Transliterate with both nasalization AND long final vowel.
     */
    private fun transliterateWithNasalAndLongFinal(
        input: String,
        profile: RomanPhonologicalAnalyzer.PhonologicalProfile
    ): String {
        val nasalized = transliterateWithNasalization(input, profile)
        if (nasalized.isEmpty()) return ""

        val lastChar = nasalized.last()
        val replacement = when (lastChar) {
            '\u0941' -> "\u0942"
            '\u093F' -> "\u0940"
            '\u0909' -> "\u090A"
            '\u0907' -> "\u0908"
            else -> null
        }
        return if (replacement != null) {
            nasalized.substring(0, nasalized.length - 1) + replacement
        } else {
            nasalized
        }
    }

    /**
     * Transliterate with retroflex d/t instead of dental.
     * Also applies nasalization if detected.
     */
    private fun transliterateWithRetroflex(
        input: String,
        profile: RomanPhonologicalAnalyzer.PhonologicalProfile
    ): String {
        val nasalPositions = profile.nasalBeforeStopPositions.toSet()
        val out = StringBuilder()
        var i = 0
        val len = input.length
        var isWordStart = true

        while (i < len) {
            if (i in nasalPositions && i + 1 < len && input[i + 1] in STOP_CONSONANTS) {
                out.append(ANUSVARA)
                i++
                continue
            }

            // Independent vowel: word start or following a vowel (hiatus)
            if (isWordStart || (i > 0 && input[i - 1] in VOWELS)) {
                val vowelMatch = matchIndependentVowel(input, i)
                if (vowelMatch != null) {
                    out.append(vowelMatch.first)
                    i += vowelMatch.second
                    isWordStart = false
                    continue
                }
            }

            if (i + 1 < len) {
                val digraph = input.substring(i, i + 2)
                val aspirated = ASPIRATION_MAP[digraph]
                if (aspirated != null) {
                    out.append(aspirated)
                    i += 2
                    isWordStart = false
                    if (i < len) {
                        val matra = matchMatra(input, i)
                        if (matra != null) {
                            out.append(matra.first)
                            i += matra.second
                        }
                    }
                    continue
                }
            }

            // Use retroflex mapping for d and t
            val retroflex = RETROFLEX_MAP[input[i]]
            if (retroflex != null) {
                out.append(retroflex)
                i++
                isWordStart = false
                if (i < len) {
                    val matra = matchMatra(input, i)
                    if (matra != null) {
                        out.append(matra.first)
                        i += matra.second
                    }
                }
                continue
            }

            val consonant = CONSONANT_MAP[input[i]]
            if (consonant != null) {
                out.append(consonant)
                i++
                isWordStart = false
                if (i < len) {
                    val matra = matchMatra(input, i)
                    if (matra != null) {
                        out.append(matra.first)
                        i += matra.second
                    }
                }
                continue
            }

            if (input[i] !in 'a'..'z' && input[i] !in 'A'..'Z') {
                out.append(input[i])
            }
            i++
            isWordStart = false
        }

        // Also apply long final vowel for retroflex hypothesis
        val result = out.toString()
        if (result.isEmpty()) return ""
        val lastChar = result.last()
        val replacement = when (lastChar) {
            '\u0941' -> "\u0942"
            '\u093F' -> "\u0940"
            else -> null
        }
        return if (replacement != null) {
            result.substring(0, result.length - 1) + replacement
        } else {
            result
        }
    }

    /**
     * Transliterate with chandrabindu for patterns like haan → हाँ, gaon → गाँव.
     */
    private fun transliterateWithChandrabindu(input: String): String {
        val out = StringBuilder()
        var i = 0
        val len = input.length
        var isWordStart = true

        while (i < len) {
            // Detect "aan" pattern → long aa + chandrabindu
            if (i + 2 < len && input[i] == 'a' && input[i + 1] == 'a' && input[i + 2] == 'n') {
                val afterN = if (i + 3 < len) input[i + 3] else null
                if (afterN == null || afterN in STOP_CONSONANTS || afterN in VOWELS) {
                    if (isWordStart) {
                        out.append(AA)
                        out.append(CHANDRABINDU)
                    } else {
                        out.append(MATRA_AA)
                        out.append(CHANDRABINDU)
                    }
                    i += 3 // skip "aan"
                    isWordStart = false
                    continue
                }
            }

            // Detect "aon" / "aon" pattern → chandrabindu variants
            if (i + 2 < len && input[i] == 'a' && input[i + 1] == 'o' && input[i + 2] == 'n') {
                if (isWordStart) {
                    out.append(AA)
                    out.append(CHANDRABINDU)
                } else {
                    out.append(MATRA_AA)
                    out.append(CHANDRABINDU)
                }
                i += 3
                isWordStart = false
                continue
            }

            // Independent vowel: word start or following a vowel (hiatus)
            if (isWordStart || (i > 0 && input[i - 1] in VOWELS)) {
                val vowelMatch = matchIndependentVowel(input, i)
                if (vowelMatch != null) {
                    out.append(vowelMatch.first)
                    i += vowelMatch.second
                    isWordStart = false
                    continue
                }
            }

            if (i + 1 < len) {
                val digraph = input.substring(i, i + 2)
                val aspirated = ASPIRATION_MAP[digraph]
                if (aspirated != null) {
                    out.append(aspirated)
                    i += 2
                    isWordStart = false
                    if (i < len) {
                        val matra = matchMatra(input, i)
                        if (matra != null) {
                            out.append(matra.first)
                            i += matra.second
                        }
                    }
                    continue
                }
            }

            val consonant = CONSONANT_MAP[input[i]]
            if (consonant != null) {
                out.append(consonant)
                i++
                isWordStart = false
                if (i < len) {
                    val matra = matchMatra(input, i)
                    if (matra != null) {
                        out.append(matra.first)
                        i += matra.second
                    }
                }
                continue
            }

            if (input[i] !in 'a'..'z' && input[i] !in 'A'..'Z') {
                out.append(input[i])
            }
            i++
            isWordStart = false
        }
        return out.toString()
    }

    /**
     * Transliterate with word-final nasal becoming anusvara/chandrabindu.
     */
    private fun transliterateWithWordFinalNasal(input: String): String {
        if (input.length < 2) return ""
        val withoutFinalN = input.substring(0, input.length - 1)
        val base = transliterateBase(withoutFinalN)
        if (base.isEmpty()) return ""

        // Add anusvara after the last character
        return base + ANUSVARA
    }

    /**
     * Transliterate with long vowel nasalization (e.g. gandu → गांडू / गांदू, chand → चांद).
     * Preceding 'a' before 'n' + stop becomes MATRA_AA + ANUSVARA.
     */
    private fun transliterateWithLongNasal(
        input: String,
        profile: RomanPhonologicalAnalyzer.PhonologicalProfile,
        retroflex: Boolean
    ): String {
        val nasalPositions = profile.nasalBeforeStopPositions.toSet()
        val out = StringBuilder()
        var i = 0
        val len = input.length
        var isWordStart = true

        while (i < len) {
            // Case 1: Independent vowel 'a' at word start followed by nasal before stop
            if (isWordStart && i + 1 in nasalPositions && input[i] == 'a') {
                out.append(AA)
                out.append(ANUSVARA)
                i += 2 // skip 'a' and 'n'
                isWordStart = false
                continue
            }

            // Case 2: Aspiration digraph
            if (i + 1 < len) {
                val digraph = input.substring(i, i + 2)
                val aspirated = ASPIRATION_MAP[digraph]
                if (aspirated != null) {
                    out.append(aspirated)
                    isWordStart = false
                    if (i + 3 < len && input[i + 2] == 'a' && input[i + 3] == 'a' && i + 4 in nasalPositions) {
                        out.append(MATRA_AA)
                        out.append(ANUSVARA)
                        i += 5
                        continue
                    } else if (i + 2 < len && input[i + 2] == 'a' && i + 3 in nasalPositions) {
                        out.append(MATRA_AA)
                        out.append(ANUSVARA)
                        i += 4
                        continue
                    } else {
                        i += 2
                        if (i < len) {
                            val matra = matchMatra(input, i)
                            if (matra != null) {
                                out.append(matra.first)
                                i += matra.second
                            }
                        }
                        continue
                    }
                }
            }

            // Case 3: Retroflex consonant (if enabled)
            if (retroflex) {
                val rf = RETROFLEX_MAP[input[i]]
                if (rf != null) {
                    out.append(rf)
                    isWordStart = false
                    if (i + 2 < len && input[i + 1] == 'a' && input[i + 2] == 'a' && i + 3 in nasalPositions) {
                        out.append(MATRA_AA)
                        out.append(ANUSVARA)
                        i += 4
                        continue
                    } else if (i + 1 < len && input[i + 1] == 'a' && i + 2 in nasalPositions) {
                        out.append(MATRA_AA)
                        out.append(ANUSVARA)
                        i += 3
                        continue
                    } else {
                        i++
                        if (i < len) {
                            val matra = matchMatra(input, i)
                            if (matra != null) {
                                out.append(matra.first)
                                i += matra.second
                            }
                        }
                        continue
                    }
                }
            }

            // Case 4: Single consonant
            val consonant = CONSONANT_MAP[input[i]]
            if (consonant != null) {
                out.append(consonant)
                isWordStart = false
                if (i + 1 < len && input[i + 1] == 'a' && i + 2 in nasalPositions) {
                    out.append(MATRA_AA)
                    out.append(ANUSVARA)
                    i += 3 // skip consonant, 'a', and 'n'
                    continue
                } else {
                    i++
                    if (i < len) {
                        val matra = matchMatra(input, i)
                        if (matra != null) {
                            out.append(matra.first)
                            i += matra.second
                        }
                    }
                    continue
                }
            }

            // Case 5: Independent vowel: word start or following a vowel (hiatus)
            if (isWordStart || (i > 0 && input[i - 1] in VOWELS)) {
                val vowelMatch = matchIndependentVowel(input, i)
                if (vowelMatch != null) {
                    out.append(vowelMatch.first)
                    i += vowelMatch.second
                    isWordStart = false
                    continue
                }
            }

            // Fallback for non-ASCII
            if (input[i] !in 'a'..'z' && input[i] !in 'A'..'Z') {
                out.append(input[i])
            }
            i++
            isWordStart = false
        }

        val result = out.toString()
        if (result.isEmpty()) return ""
        // Also apply long final vowel if ends in u/i
        if (input.last() in VOWELS) {
            val lastChar = result.last()
            val replacement = when (lastChar) {
                '\u0941' -> "\u0942"
                '\u093F' -> "\u0940"
                else -> null
            }
            if (replacement != null) {
                return result.substring(0, result.length - 1) + replacement
            } else if (input.endsWith("a") && lastChar !in setOf('\u093E', '\u093F', '\u0940', '\u0941', '\u0942', '\u0947', '\u0948', '\u094B', '\u094C')) {
                return result + MATRA_AA
            }
        }
        return result
    }

    /**
     * Transliterate with explicit halant cluster (e.g. gandu → गान्दु, bandar → बन्दर).
     */
    private fun transliterateWithHalfNasal(
        input: String,
        profile: RomanPhonologicalAnalyzer.PhonologicalProfile,
        longVowelBeforeNasal: Boolean
    ): String {
        val nasalPositions = profile.nasalBeforeStopPositions.toSet()
        val out = StringBuilder()
        var i = 0
        val len = input.length
        var isWordStart = true

        while (i < len) {
            val consonant = CONSONANT_MAP[input[i]]
            if (consonant != null) {
                out.append(consonant)
                isWordStart = false
                if (i + 1 < len && input[i + 1] == 'a' && i + 2 in nasalPositions) {
                    if (longVowelBeforeNasal) {
                        out.append(MATRA_AA)
                    }
                    out.append("\u0928\u094D") // न्
                    i += 3
                    continue
                } else {
                    i++
                    if (i < len) {
                        val matra = matchMatra(input, i)
                        if (matra != null) {
                            out.append(matra.first)
                            i += matra.second
                        }
                    }
                    continue
                }
            }

            if (isWordStart || (i > 0 && input[i - 1] in VOWELS)) {
                val vowelMatch = matchIndependentVowel(input, i)
                if (vowelMatch != null) {
                    out.append(vowelMatch.first)
                    i += vowelMatch.second
                    isWordStart = false
                    continue
                }
            }

            if (input[i] !in 'a'..'z' && input[i] !in 'A'..'Z') {
                out.append(input[i])
            }
            i++
            isWordStart = false
        }
        return out.toString()
    }

    // ── Shared vowel/matra matching ─────────────────────────────────────

    private fun matchIndependentVowel(s: String, idx: Int): Pair<String, Int>? {
        if (s.startsWith("aa", idx)) return Pair(AA, 2)
        if (s.startsWith("ai", idx)) return Pair(AI, 2)
        if (s.startsWith("au", idx) || s.startsWith("ou", idx)) return Pair(AU, 2)
        if (s.startsWith("ee", idx) || s.startsWith("ii", idx)) return Pair(II, 2)
        if (s.startsWith("oo", idx) || s.startsWith("uu", idx)) return Pair(UU, 2)
        if (s.startsWith("a", idx)) return Pair(A, 1)
        if (s.startsWith("i", idx)) return Pair(I, 1)
        if (s.startsWith("u", idx)) return Pair(U, 1)
        if (s.startsWith("e", idx)) return Pair(E, 1)
        if (s.startsWith("o", idx)) return Pair(O, 1)
        return null
    }

    private fun matchMatra(s: String, idx: Int): Pair<String, Int>? {
        if (s.startsWith("aa", idx)) return Pair(MATRA_AA, 2)
        if (s.startsWith("ai", idx)) return Pair(MATRA_AI, 2)
        if (s.startsWith("au", idx) || s.startsWith("ou", idx)) return Pair(MATRA_AU, 2)
        if (s.startsWith("ee", idx) || s.startsWith("ii", idx)) return Pair(MATRA_II, 2)
        if (s.startsWith("oo", idx) || s.startsWith("uu", idx)) return Pair(MATRA_UU, 2)
        if (s.startsWith("a", idx)) {
            return if (idx == s.length - 1) Pair(MATRA_AA, 1) else Pair("", 1)
        }
        if (s.startsWith("i", idx)) return Pair(MATRA_I, 1)
        if (s.startsWith("u", idx)) return Pair(MATRA_U, 1)
        if (s.startsWith("e", idx)) return Pair(MATRA_E, 1)
        if (s.startsWith("o", idx)) return Pair(MATRA_O, 1)
        return null
    }
}

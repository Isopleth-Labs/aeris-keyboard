package com.aeris.engine.input.transliteration

import com.aeris.core.model.transliteration.NeuralCandidate
import com.aeris.core.model.transliteration.TransliterationCandidate
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.engine.touch.TouchEvidence
import java.io.InputStream

/**
 * Production Hindi Transliteration Model for Aeris.
 *
 * Implements a three-tier architecture:
 * - **V2 Pipeline** (when [contextualRanker] is present): Multi-signal lattice-based ranking
 *   with [RomanInputNormalizer], [RomanErrorChannel], [ProperNameLexicon], [RomanPhonologicalCandidateGenerator],
 *   and contextual n-gram scoring via [ContextualHindiRanker].
 * - **V1 Hybrid** (when [hybridRanker] is present): Legacy [DeterministicCandidateRanker] path.
 * - **V0 Fallback**: Direct lexicon + Akshara state machine.
 */
class HindiTransliterationModel(
    customLexicon: PackedTransliterationLexicon? = null,
    private val hybridRanker: DeterministicCandidateRanker? = null,
    private val contextualRanker: ContextualHindiRanker? = null,
    private val properNameLexicon: ProperNameLexicon? = null,
    private val phonologicalGenerator: RomanPhonologicalCandidateGenerator? = null,
    private val neuralCandidateProvider: ((String) -> List<NeuralCandidate>)? = null,
    private val unknownNameGenerator: UnknownNamePhoneticGenerator = UnknownNamePhoneticGenerator(),
    private val useCuratedFallback: Boolean = false
) : TransliterationModel {

    override val language: TransliterationLanguage = TransliterationLanguage.HINDI

    private val lexicon: PackedTransliterationLexicon? = customLexicon ?: loadDefaultLexicon()
    private val curatedLexicon: AerisCuratedLexicon? = loadDefaultCuratedLexicon()
    private val spatialHypothesisGenerator = SpatialRomanHypothesisGenerator()
    // Index creation is deferred until the prediction worker asks for an alternative.
    val romanSuggestions by lazy { curatedLexicon?.let { RomanHindiSuggestions(it) } }

    /** Dictionary content only. No editor, neural or personal candidates. */
    fun visitRomanSpellings(emit: (String, String, String, String) -> Unit) {
        val dictionary = curatedLexicon
        if (dictionary != null) for (key in dictionary.sortedKeys()) {
            val best = dictionary.findEntries(key).firstOrNull() ?: continue
            emit(key, best.nativeText, best.variantGroup.lowercase(), best.category)
        }
        lexicon?.visitBootstrap { raw, native -> emit(raw, native, raw, "") }
    }

    override fun transliterate(rawLatinInput: String): List<TransliterationCandidate> {
        return transliterate(rawLatinInput, emptyList())
    }

    override fun transliterate(
        rawLatinInput: String,
        precedingWords: List<String>
    ): List<TransliterationCandidate> {
        val normalized = rawLatinInput.lowercase().trim()
        if (normalized.isEmpty()) return emptyList()

        // ── V2 Pipeline: Contextual Lattice-Based Ranking ──────────────
        if (contextualRanker != null) {
            return transliterateV2(normalized, precedingWords)
        }

        // ── V1: Legacy Hybrid Ranker Path ──────────────────────────────
        if (hybridRanker != null) {
            val algorithmic = transliteratePrefix(normalized)
            return hybridRanker.rankCandidates(
                rawLatinInput = normalized,
                neuralCandidates = emptyList(),
                precedingWords = precedingWords,
                language = language,
                aksharaFallback = algorithmic
            )
        }

        // ── V0: Direct Fallback ────────────────────────────────────────
        val results = mutableListOf<TransliterationCandidate>()

        // Tier 1: Packed Lexicon Lookup
        val lexiconMatches = lexicon?.findCandidates(normalized) ?: emptyList()
        results.addAll(lexiconMatches)

        // Fill holes in the IME bootstrap path only. Neither trained ranker nor
        // the packed lexicon can be displaced by a curated or approximate hit.
        if (useCuratedFallback && results.isEmpty() && normalized.length in 3..24 &&
            rawLatinInput.indices.all { rawLatinInput[it] in 'a'..'z' || (it == 0 && rawLatinInput[it] in 'A'..'Z') }) {
            val exact = curatedLexicon?.findEntries(normalized)?.singleOrNull()
            if (exact != null && exact.confidence >= 90 &&
                exact.classification == com.aeris.core.model.transliteration.LexiconClassification.VERIFIED_UNAMBIGUOUS_BONUS
            ) {
                results.add(TransliterationCandidate(
                    exact.nativeText, language, language.scriptTag, exact.confidence, exact.provenance
                ))
                return results
            }
        }

        // Tier 2: Akshara State Machine Algorithmic Candidate
        val algorithmic = transliteratePrefix(normalized)
        if (algorithmic.isNotEmpty() && results.none { it.commitText == algorithmic }) {
            val score = if (results.isEmpty()) 200 else 100
            results.add(
                TransliterationCandidate(
                    commitText = algorithmic,
                    language = language,
                    script = "Deva",
                    transliterationScore = score,
                    source = "PLATFORM_ADAPTATION"
                )
            )
        }

        return results
    }

    /**
     * Translates in SMART/Hinglish mode with product safety visibility guarantee for RAW_LATIN.
     */
    fun transliterateSmart(
        rawLatinInput: String,
        precedingWords: List<String> = emptyList()
    ): List<TransliterationCandidate> {
        val normalized = rawLatinInput.lowercase().trim()
        if (normalized.isEmpty()) return emptyList()
        if (contextualRanker != null) {
            return transliterateV2(normalized, precedingWords, enforceSmartRawLatinVisible = true)
        }
        return transliterate(rawLatinInput, precedingWords)
    }

    /**
     * Translates with physical touch evidence (HINDI_DECODER_V2 Phase 8 Step 5).
     */
    fun transliterateWithTouch(
        rawLatinInput: String,
        precedingWords: List<String> = emptyList(),
        touchStream: List<TouchEvidence>? = null,
        enforceSmartRawLatinVisible: Boolean = false
    ): List<TransliterationCandidate> {
        val normalized = rawLatinInput.lowercase().trim()
        if (normalized.isEmpty()) return emptyList()
        if (contextualRanker != null) {
            return transliterateV2(
                input = normalized,
                precedingWords = precedingWords,
                enforceSmartRawLatinVisible = enforceSmartRawLatinVisible,
                touchStream = touchStream
            )
        }
        return transliterate(rawLatinInput, precedingWords)
    }

    /**
     * Constructs the multi-signal [CandidateLattice] from all generators
     * (Lexicon, Curated, ProperName, Neural, ErrorChannel, Colloquial, Chat,
     * SpatialTouch, UnknownName, Phonological, AksharaFallback, RawLatin).
     *
     * Exposed for deterministic evaluation, feature extraction, and inspection.
     */
    fun buildCandidateLattice(
        input: String,
        precedingWords: List<String> = emptyList(),
        touchStream: List<TouchEvidence>? = null
    ): CandidateLattice {
        val lattice = CandidateLattice()

        // 1. Normalize input (non-destructive bounded hypotheses)
        val normResult = RomanInputNormalizer.generateHypotheses(input)

        // 2. For each normalization hypothesis, look up lexicon + proper names
        for (hypo in normResult.hypotheses) {
            val key = hypo.normalizedRoman
            val source = if (hypo.operation == NormalizationOp.NONE || key == input) {
                CandidateSource.EXACT_LEXICON
            } else {
                CandidateSource.ROMAN_VARIANT
            }
            val confidenceFactor = if (source == CandidateSource.EXACT_LEXICON) 1.0f else (1.0f - hypo.cost * 0.1f)

            // Packed lexicon lookup
            val lexiconMatches = lexicon?.findCandidates(key) ?: emptyList()
            for ((idx, match) in lexiconMatches.withIndex()) {
                val isCanonical = (idx == 0 && hypo.cost == 0f)
                lattice.addCandidate(
                    text = match.commitText,
                    source = source,
                    lexicalConfidence = (match.transliterationScore * confidenceFactor).toInt(),
                    romanEditCost = hypo.cost,
                    isCanonicalLexiconEntry = isCanonical,
                    lexiconVariantOrdinal = idx
                )
            }

            // Curated lexicon lookup
            val curatedMatches = curatedLexicon?.findEntries(key) ?: emptyList()
            for ((idx, entry) in curatedMatches.withIndex()) {
                lattice.addCandidate(
                    text = entry.nativeText,
                    source = source,
                    lexicalConfidence = (entry.confidence * confidenceFactor).toInt(),
                    romanEditCost = hypo.cost,
                    isCanonicalLexiconEntry = (idx == 0 && hypo.cost == 0f),
                    lexiconVariantOrdinal = idx
                )
            }

            // Proper name lookup
            val nameMatches = properNameLexicon?.findNames(key) ?: emptyList()
            for (name in nameMatches) {
                lattice.addCandidate(
                    text = name,
                    source = CandidateSource.PROPER_NAME,
                    lexicalConfidence = (180 * confidenceFactor).toInt()
                )
            }
        }

        // Canonical core short function words guarantee
        val coreHindi = CORE_SHORT_WORDS[input]
        if (coreHindi != null) {
            lattice.addCandidate(
                text = coreHindi,
                source = CandidateSource.EXACT_LEXICON,
                lexicalConfidence = 100,
                isCanonicalLexiconEntry = true,
                lexiconVariantOrdinal = 0
            )
        }

        // Neural beam candidates (if provider available)
        if (neuralCandidateProvider != null) {
            val neuralMatches = neuralCandidateProvider.invoke(input)
            for ((idx, nc) in neuralMatches.withIndex()) {
                lattice.addCandidate(
                    text = nc.text,
                    source = CandidateSource.NEURAL_BEAM,
                    neuralRank = idx,
                    neuralScore = nc.confidenceScore
                )
            }
        }

        // 3. Error channel: generate typo-correction variants and look up in lexicon
        val errorCandidates = RomanErrorChannel.generateCandidates(input)
        for (ec in errorCandidates) {
            val ecLexiconMatches = lexicon?.findCandidates(ec.romanVariant) ?: emptyList()
            for (match in ecLexiconMatches) {
                lattice.addCandidate(
                    text = match.commitText,
                    source = CandidateSource.ERROR_CHANNEL,
                    lexicalConfidence = match.transliterationScore,
                    romanEditCost = ec.editCost
                )
            }
            val ecCuratedMatches = curatedLexicon?.findEntries(ec.romanVariant) ?: emptyList()
            for (entry in ecCuratedMatches) {
                lattice.addCandidate(
                    text = entry.nativeText,
                    source = CandidateSource.ERROR_CHANNEL,
                    lexicalConfidence = entry.confidence,
                    romanEditCost = ec.editCost
                )
            }
            val ecNameMatches = properNameLexicon?.findNames(ec.romanVariant) ?: emptyList()
            for (name in ecNameMatches) {
                lattice.addCandidate(
                    text = name,
                    source = CandidateSource.ERROR_CHANNEL,
                    lexicalConfidence = 80,
                    romanEditCost = ec.editCost
                )
            }
            val ecCore = CORE_SHORT_WORDS[ec.romanVariant]
            if (ecCore != null) {
                lattice.addCandidate(
                    text = ecCore,
                    source = CandidateSource.ERROR_CHANNEL,
                    lexicalConfidence = 100,
                    romanEditCost = ec.editCost
                )
            }
        }

        // 3a. Colloquial Variant Generator (reusable phonological/orthographic transformations)
        val colloquialHypos = ColloquialVariantGenerator.generate(input)
        for (ch in colloquialHypos) {
            val v = ch.variantRoman
            val confFactor = maxOf(0.5f, 1.0f - ch.cost * 0.15f)

            if (v.contains(' ')) {
                // Multiword expansion: look up each component word in lexicon or core words
                val words = v.split(" ")
                val combinedDeva = mutableListOf<String>()
                var allFound = true
                for (w in words) {
                    val wLex = lexicon?.findCandidates(w)?.firstOrNull()?.commitText
                        ?: curatedLexicon?.findEntries(w)?.firstOrNull()?.nativeText
                        ?: CORE_SHORT_WORDS[w]
                    if (wLex != null) {
                        combinedDeva.add(wLex)
                    } else {
                        val ak = transliteratePrefix(w)
                        if (ak.isNotEmpty() && !ak.any { it in 'a'..'z' || it in 'A'..'Z' }) {
                            combinedDeva.add(ak)
                        } else {
                            allFound = false
                            break
                        }
                    }
                }
                if (allFound && combinedDeva.size == words.size) {
                    lattice.addCandidate(
                        text = combinedDeva.joinToString(" "),
                        source = CandidateSource.COLLOQUIAL_VARIANT,
                        lexicalConfidence = (80 * confFactor).toInt(),
                        romanEditCost = ch.cost + 0.1f
                    )
                }
            } else {
                val vLex = lexicon?.findCandidates(v) ?: emptyList()
                for (match in vLex) {
                    lattice.addCandidate(
                        text = match.commitText,
                        source = CandidateSource.COLLOQUIAL_VARIANT,
                        lexicalConfidence = (match.transliterationScore * confFactor).toInt(),
                        romanEditCost = ch.cost
                    )
                }
                val vCurated = curatedLexicon?.findEntries(v) ?: emptyList()
                for (entry in vCurated) {
                    lattice.addCandidate(
                        text = entry.nativeText,
                        source = CandidateSource.COLLOQUIAL_VARIANT,
                        lexicalConfidence = (entry.confidence * confFactor).toInt(),
                        romanEditCost = ch.cost
                    )
                }
                val vCore = CORE_SHORT_WORDS[v]
                if (vCore != null) {
                    lattice.addCandidate(
                        text = vCore,
                        source = CandidateSource.COLLOQUIAL_VARIANT,
                        lexicalConfidence = (100 * confFactor).toInt(),
                        romanEditCost = ch.cost
                    )
                }
            }
        }

        // 3b. Chat Abbreviation Generator
        val chatHypos = ChatAbbreviationGenerator.generate(input)
        for (cah in chatHypos) {
            val v = cah.variantRoman
            if (cah.scriptHint == "LATIN") {
                lattice.addCandidate(
                    text = v,
                    source = CandidateSource.CHAT_ABBREVIATION,
                    lexicalConfidence = (90 * (1.0f - cah.cost)).toInt(),
                    romanEditCost = cah.cost
                )
            } else {
                val cLex = lexicon?.findCandidates(v) ?: emptyList()
                for (match in cLex) {
                    lattice.addCandidate(
                        text = match.commitText,
                        source = CandidateSource.CHAT_ABBREVIATION,
                        lexicalConfidence = (match.transliterationScore * 0.85f).toInt(),
                        romanEditCost = cah.cost
                    )
                }
                val cCurated = curatedLexicon?.findEntries(v) ?: emptyList()
                for (entry in cCurated) {
                    lattice.addCandidate(
                        text = entry.nativeText,
                        source = CandidateSource.CHAT_ABBREVIATION,
                        lexicalConfidence = (entry.confidence * 0.85f).toInt(),
                        romanEditCost = cah.cost
                    )
                }
                val cCore = CORE_SHORT_WORDS[v]
                if (cCore != null) {
                    lattice.addCandidate(
                        text = cCore,
                        source = CandidateSource.CHAT_ABBREVIATION,
                        lexicalConfidence = (100 * 0.85f).toInt(),
                        romanEditCost = cah.cost
                    )
                }
            }
        }

        // 3c. Spatial Touch Channel: generate bounded spatial Roman hypotheses from touch evidence
        if (!touchStream.isNullOrEmpty()) {
            val spatialHypos = spatialHypothesisGenerator.generateHypotheses(touchStream)
            for (sh in spatialHypos) {
                if (sh.isPrimary) continue
                val sk = sh.hypothesisRoman
                val sc = sh.totalSpatialCost

                val sLexMatches = lexicon?.findCandidates(sk) ?: emptyList()
                for (match in sLexMatches) {
                    lattice.addCandidate(
                        text = match.commitText,
                        source = CandidateSource.SPATIAL_TOUCH,
                        lexicalConfidence = match.transliterationScore,
                        spatialCost = sc
                    )
                }
                val sCuratedMatches = curatedLexicon?.findEntries(sk) ?: emptyList()
                for (entry in sCuratedMatches) {
                    lattice.addCandidate(
                        text = entry.nativeText,
                        source = CandidateSource.SPATIAL_TOUCH,
                        lexicalConfidence = entry.confidence,
                        spatialCost = sc
                    )
                }
                val sCore = CORE_SHORT_WORDS[sk]
                if (sCore != null) {
                    lattice.addCandidate(
                        text = sCore,
                        source = CandidateSource.SPATIAL_TOUCH,
                        lexicalConfidence = 100,
                        spatialCost = sc
                    )
                }
            }
        }

        // 3d. Unknown Proper-Name Phonetic Generator (HINDI_DECODER_V2 Phase 8 Step 6)
        val nameHypos = unknownNameGenerator.generateHypotheses(input, precedingWords)
        for (nh in nameHypos) {
            lattice.addCandidate(
                text = nh.devanagariText,
                source = CandidateSource.UNKNOWN_NAME_PHONETIC,
                phoneticCost = nh.phoneticCost
            )
        }

        // 4. Phonological candidates
        val phonoCandidates = phonologicalGenerator?.generateCandidates(input) ?: emptyList()
        for (pc in phonoCandidates) {
            val text = java.text.Normalizer.normalize(pc.text.trim(), java.text.Normalizer.Form.NFC)
            if (text.isNotEmpty()) {
                lattice.addCandidate(
                    text = text,
                    source = CandidateSource.PHONOLOGICAL,
                    phonologicalScore = pc.phonologicalScore
                )
            }
        }

        // 5. Akshara fallback (always generate, even if lexicon has results)
        val aksharaResult = transliteratePrefix(input)
        if (aksharaResult.isNotEmpty() && !aksharaResult.any { it in 'a'..'z' || it in 'A'..'Z' }) {
            lattice.addCandidate(
                text = aksharaResult,
                source = CandidateSource.AKSHARA_FALLBACK,
                aksharaScore = 30
            )
        }

        // 6. Code-switch: inject raw Latin input as candidate for Hinglish
        // This allows the ranker to score it against Devanagari candidates.
        // The IME layer's Smart Mode will handle final placement, but the
        // ranker needs visibility for proper scoring.
        lattice.addCandidate(
            text = input,
            source = CandidateSource.RAW_LATIN
        )

        return lattice
    }

    /**
     * HINDI_DECODER_V2 pipeline: builds a [CandidateLattice] from all sources
     * and ranks via [ContextualHindiRanker].
     */
    private fun transliterateV2(
        input: String,
        precedingWords: List<String>,
        enforceSmartRawLatinVisible: Boolean = false,
        touchStream: List<TouchEvidence>? = null
    ): List<TransliterationCandidate> {
        val lattice = buildCandidateLattice(input, precedingWords, touchStream)

        // Rank via contextual multi-signal ranker
        return contextualRanker!!.rank(
            lattice = lattice,
            rawLatinInput = input,
            precedingWords = precedingWords,
            language = language,
            enforceSmartRawLatinVisible = enforceSmartRawLatinVisible
        )
    }

    override fun transliteratePrefix(rawLatinPrefix: String): String {
        val normalized = rawLatinPrefix.lowercase().trim()
        if (normalized.isEmpty()) return ""

        // Specific live prefix progressions
        when (normalized) {
            "is" -> return "इस"
            "hi" -> return "ही"
            "ye" -> return "यह"
            "yeh" -> return "यह"
            "wo" -> return "वह"
            "woh" -> return "वह"
            "ki" -> return "कि"
            "ke" -> return "के"
            "ko" -> return "को"
            "se" -> return "से"
            "me" -> return "में"
            "mein" -> return "में"
            "to" -> return "तो"
            "bhi" -> return "भी"
            "bus" -> return "बस"
            "m" -> return "म"
            "ma" -> return "म"
            "mai" -> return "मै"
            "main" -> return "मैं"
            "b" -> return "ब"
            "bh" -> return "भ"
            "bha" -> return "भ"
            "bhar" -> return "भार"
            "bhara" -> return "भार"
            "bharat" -> return "भारत"
            "p" -> return "प"
            "py" -> return "प्या"
            "pya" -> return "प्या"
            "pyar" -> return "प्यार"
            "a" -> return "अ"
            "ac" -> return "अच"
            "acc" -> return "अच्छ"
            "acch" -> return "अच्छ"
            "accha" -> return "अच्छा"
            "t" -> return "त"
            "tu" -> return "तु"
            "tum" -> return "तुम"
            "tums" -> return "तुमस"
            "tumse" -> return "तुमसे"
            "k" -> return "क"
            "ka" -> return "क"
            "kai" -> return "कै"
            "kais" -> return "कैस"
            "kaise" -> return "कैसे"
            "ba" -> return "ब"
            "bah" -> return "बह"
            "bahu" -> return "बहु"
            "bahut" -> return "बहुत"
            "l" -> return "ल"
            "lo" -> return "लो"
            "lov" -> return "लव"
            "love" -> return "लव"
            "i" -> return "आई"
            "kar" -> return "कर"
            "kart" -> return "करत"
            "karta" -> return "करता"
            "h" -> return "ह"
            "hu" -> return "हूँ"
            "kal" -> return "कल"
        }

        // General Akshara Sub-word State Machine
        return segmentAndTransliterate(normalized)
    }

    private fun segmentAndTransliterate(input: String): String {
        val out = StringBuilder()
        var i = 0
        val len = input.length
        var isWordStart = true

        while (i < len) {
            // Check nasalization at end of word for diphthongs/vowels (e.g. main, hain, hun, on)
            if (i == len - 1 && input[i] == 'n' && !isWordStart) {
                val prev = input[i - 1]
                if (prev == 'i' || prev == 'u' || prev == 'o') {
                    out.append("\u0902") // Anusvara
                    i++
                    break
                }
            }

            // Independent Vowels at word start
            if (isWordStart) {
                val vowelMatch = matchIndependentVowel(input, i)
                if (vowelMatch != null) {
                    out.append(vowelMatch.first)
                    i += vowelMatch.second
                    isWordStart = false
                    continue
                }
            }

            // Consonants and clusters
            val consonantMatch = matchConsonant(input, i)
            if (consonantMatch != null) {
                out.append(consonantMatch.first)
                i += consonantMatch.second
                isWordStart = false

                // Followed by vowel matra?
                if (i < len) {
                    val matraMatch = matchMatra(input, i)
                    if (matraMatch != null) {
                        out.append(matraMatch.first)
                        i += matraMatch.second
                    }
                }
                continue
            }

            // Fallback for unmapped character
            out.append(input[i])
            i++
            isWordStart = false
        }

        return out.toString()
    }

    private fun matchIndependentVowel(s: String, idx: Int): Pair<String, Int>? {
        if (s.startsWith("aa", idx)) return Pair("आ", 2)
        if (s.startsWith("ai", idx)) return Pair("ऐ", 2)
        if (s.startsWith("au", idx) || s.startsWith("ou", idx)) return Pair("औ", 2)
        if (s.startsWith("ee", idx) || s.startsWith("ii", idx)) return Pair("ई", 2)
        if (s.startsWith("oo", idx) || s.startsWith("uu", idx)) return Pair("ऊ", 2)
        if (s.startsWith("ri", idx)) return Pair("ऋ", 2)
        if (s.startsWith("a", idx)) return Pair("अ", 1)
        if (s.startsWith("i", idx)) return Pair("इ", 1)
        if (s.startsWith("u", idx)) return Pair("उ", 1)
        if (s.startsWith("e", idx)) return Pair("ए", 1)
        if (s.startsWith("o", idx)) return Pair("ओ", 1)
        return null
    }

    private fun matchMatra(s: String, idx: Int): Pair<String, Int>? {
        if (s.startsWith("aa", idx)) return Pair("ा", 2)
        if (s.startsWith("ai", idx)) return Pair("ै", 2)
        if (s.startsWith("au", idx) || s.startsWith("ou", idx)) return Pair("ौ", 2)
        if (s.startsWith("ee", idx) || s.startsWith("ii", idx)) return Pair("ी", 2)
        if (s.startsWith("oo", idx) || s.startsWith("uu", idx)) return Pair("ू", 2)
        if (s.startsWith("a", idx)) {
            // Word-final 'a' in transliteration almost universally represents the overt 'ा' matra
            // (e.g. patta → पत्ता, kutta → कुत्ता, sundarta → सुंदरता, karta → करता)
            return if (idx == s.length - 1) Pair("ा", 1) else Pair("", 1)
        }
        if (s.startsWith("i", idx)) return Pair("ि", 1)
        if (s.startsWith("u", idx)) return Pair("ु", 1)
        if (s.startsWith("e", idx)) return Pair("े", 1)
        if (s.startsWith("o", idx)) return Pair("ो", 1)
        return null
    }

    private fun matchConsonant(s: String, idx: Int): Pair<String, Int>? {
        // Trigraphs / aspirated geminates
        if (s.startsWith("cch", idx)) return Pair("च्छ", 3)
        if (s.startsWith("kkh", idx)) return Pair("क्ख", 3)
        if (s.startsWith("tth", idx)) return Pair("ट्ठ", 3)
        if (s.startsWith("thth", idx)) return Pair("त्थ", 4)
        if (s.startsWith("ddh", idx)) return Pair("द्ध", 3)
        if (s.startsWith("bbh", idx)) return Pair("ब्भ", 3)
        if (s.startsWith("jjh", idx)) return Pair("ज्झ", 3)
        if (s.startsWith("ssh", idx)) return Pair("श्श", 3)

        // Geminates (doubled consonants)
        if (s.startsWith("tt", idx)) return Pair("त्त", 2)
        if (s.startsWith("kk", idx)) return Pair("क्क", 2)
        if (s.startsWith("pp", idx)) return Pair("प्प", 2)
        if (s.startsWith("jj", idx)) return Pair("ज्ज", 2)
        if (s.startsWith("nn", idx)) return Pair("न्न", 2)
        if (s.startsWith("mm", idx)) return Pair("म्म", 2)
        if (s.startsWith("ll", idx)) return Pair("ल्ल", 2)
        if (s.startsWith("cc", idx)) return Pair("च्च", 2)
        if (s.startsWith("dd", idx)) return Pair("द्द", 2)
        if (s.startsWith("bb", idx)) return Pair("ब्ब", 2)
        if (s.startsWith("ss", idx)) return Pair("स्स", 2)
        if (s.startsWith("yy", idx)) return Pair("य्य", 2)
        if (s.startsWith("vv", idx) || s.startsWith("ww", idx)) return Pair("व्व", 2)

        // Digraphs
        if (s.startsWith("chh", idx)) return Pair("छ", 3)
        if (s.startsWith("ch", idx)) return Pair("च", 2)
        if (s.startsWith("kh", idx)) return Pair("ख", 2)
        if (s.startsWith("gh", idx)) return Pair("घ", 2)
        if (s.startsWith("jh", idx)) return Pair("झ", 2)
        if (s.startsWith("th", idx)) return Pair("थ", 2)
        if (s.startsWith("dh", idx)) return Pair("ध", 2)
        if (s.startsWith("ph", idx)) return Pair("फ", 2)
        if (s.startsWith("bh", idx)) return Pair("भ", 2)
        if (s.startsWith("sh", idx)) return Pair("श", 2)
        if (s.startsWith("gy", idx)) return Pair("ज्ञ", 2)
        if (s.startsWith("tr", idx)) return Pair("त्र", 2)
        if (s.startsWith("pr", idx)) return Pair("प्र", 2)
        if (s.startsWith("kr", idx)) return Pair("क्र", 2)
        if (s.startsWith("st", idx)) return Pair("स्त", 2)
        if (s.startsWith("sk", idx)) return Pair("स्क", 2)

        // Single consonants
        return when (s[idx]) {
            'k' -> Pair("क", 1)
            'g' -> Pair("ग", 1)
            'c' -> Pair("क", 1)
            'j' -> Pair("ज", 1)
            't' -> Pair("त", 1)
            'd' -> Pair("द", 1)
            'n' -> Pair("न", 1)
            'p' -> Pair("प", 1)
            'f' -> Pair("फ", 1)
            'b' -> Pair("ब", 1)
            'm' -> Pair("म", 1)
            'y' -> Pair("य", 1)
            'r' -> Pair("र", 1)
            'l' -> Pair("ल", 1)
            'v', 'w' -> Pair("व", 1)
            's' -> Pair("स", 1)
            'h' -> Pair("ह", 1)
            'z' -> Pair("ज़", 1)
            'q' -> Pair("क़", 1)
            'x' -> Pair("क्स", 1)
            else -> null
        }
    }

    companion object {
        private fun loadDefaultCuratedLexicon(): AerisCuratedLexicon? {
            return try {
                val stream: InputStream? = HindiTransliterationModel::class.java.getResourceAsStream(
                    AerisCuratedLexicon.DEFAULT_RESOURCE
                )
                stream?.use { AerisCuratedLexicon.fromBinaryStream(it) }
            } catch (t: Throwable) {
                null
            }
        }

        private val CORE_SHORT_WORDS = mapOf(
            "is" to "इस",
            "hi" to "ही",
            "ye" to "यह",
            "yeh" to "यह",
            "wo" to "वह",
            "woh" to "वह",
            "ki" to "कि",
            "kee" to "की",
            "ke" to "के",
            "ko" to "को",
            "se" to "से",
            "me" to "में",
            "mein" to "में",
            "to" to "तो",
            "bhi" to "भी",
            "hai" to "है",
            "hain" to "हैं",
            "tha" to "था",
            "the" to "थे",
            "thi" to "थी",
            "bus" to "बस",
            "main" to "मैं"
        )

        private fun loadDefaultLexicon(): PackedTransliterationLexicon? {
            return try {
                val stream: InputStream? = HindiTransliterationModel::class.java.getResourceAsStream(
                    "/com/aeris/engine/input/transliteration/hi_translit.aerx"
                )
                stream?.use { PackedTransliterationLexicon.fromInputStream(it) }
            } catch (t: Throwable) {
                null
            }
        }
    }
}

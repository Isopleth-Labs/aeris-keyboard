package com.aeris.engine.input.transliteration

import java.text.Normalizer

/**
 * Phonetic hypothesis generated for an unseen proper name, toponym, or entity
 * (HINDI_DECODER_V2 Phase 8 Step 6).
 *
 * @param rawRoman Raw Roman input token.
 * @param devanagariText Transliterated Devanagari string.
 * @param phoneticCost Accumulated phonetic discrepancy cost (0.0 = perfect match).
 * @param source Candidate source provenance (default [CandidateSource.UNKNOWN_NAME_PHONETIC]).
 */
data class PhoneticNameHypothesis(
    val rawRoman: String,
    val devanagariText: String,
    val phoneticCost: Float,
    val source: CandidateSource = CandidateSource.UNKNOWN_NAME_PHONETIC
)

/**
 * Bounded phonetic candidate generator for unknown proper names, Indian toponyms,
 * foreign names, and entities.
 *
 * Invariants:
 * 1. Independent from [ProperNameLexicon] (which handles known names via exact lexical lookup).
 * 2. Distinct from generic [RomanPhonologicalCandidateGenerator] and [AksharaFallback].
 * 3. Strictly bounded beam search (default max 6 hypotheses, beam width 12) preventing combinatorial explosion.
 * 4. Causal left-context only; zero future context; zero personal contact inspection; zero network calls.
 * 5. Preserves raw Roman input for SMART/Hinglish mode Latin representation.
 */
open class UnknownNamePhoneticGenerator(
    val maxHypotheses: Int = 6,
    val beamWidth: Int = 12,
    val enableRetroflexFlapR: Boolean = true,
    val enableWordFinalY: Boolean = true,
    val enableRetroflexGeminates: Boolean = true,
    val enableStemSchwaBalance: Boolean = false
) {

    companion object {
        /** Causal left-context words that signal an upcoming proper name. */
        val NAME_CONTEXT_TRIGGERS: Set<String> = setOf(
            "dr", "mr", "mrs", "ms", "smt", "shri", "shree", "prof", "er", "adv",
            "col", "maj", "capt", "hello", "hi", "hey", "dear", "meet", "meeting",
            "named", "name", "call", "called", "bhai", "ji", "beta", "sahab", "saheb"
        )

        /** Foreign / irregular common bilingual names with verified Devanagari renderings. */
        private val FOREIGN_NAMES: Map<String, List<String>> = mapOf(
            "michael" to listOf("माइकल", "माईकल", "मिकेल"),
            "david" to listOf("डेविड", "दाऊद"),
            "john" to listOf("जॉन", "जोन"),
            "sarah" to listOf("सारा"),
            "emma" to listOf("एम्मा"),
            "alex" to listOf("एलेक्स"),
            "zoya" to listOf("ज़ोया", "जोया"),
            "fatima" to listOf("फातिमा", "फ़ातिमा"),
            "ali" to listOf("अली"),
            "omar" to listOf("उमर", "ओमर"),
            "tariq" to listOf("तारिक", "तारिक़"),
            "paul" to listOf("पॉल", "पोल"),
            "peter" to listOf("पीटर"),
            "mary" to listOf("मैरी"),
            "james" to listOf("जेम्स"),
            "robert" to listOf("रॉबर्ट", "रोबर्ट"),
            "william" to listOf("विलियम"),
            "joseph" to listOf("जोसेफ", "जोज़ेफ़"),
            "thomas" to listOf("थॉमस", "थॉमस"),
            "charles" to listOf("चार्ल्स"),
            "daniel" to listOf("डेनियल"),
            "george" to listOf("जॉर्ज"),
            "edward" to listOf("एडवर्ड"),
            "brian" to listOf("ब्रायन"),
            "kevin" to listOf("केविन"),
            "jason" to listOf("जेसन"),
            "ryan" to listOf("रायन", "रयान"),
            "eric" to listOf("एरिक"),
            "mark" to listOf("मार्क"),
            "lisa" to listOf("लिसा"),
            "rahul" to listOf("राहुल"),
            "shatabdi" to listOf("शताब्दी", "शताबदी"),
            "aarav" to listOf("आरव"),
            "tanmay" to listOf("तन्मय", "तनमय")
        )

        /** Toponym and patronymic compound suffixes with standard Devanagari forms. */
        private val TOPONYM_SUFFIXES: List<Pair<String, List<String>>> = listOf(
            "shrivastava" to listOf("श्रीवास्तव"),
            "kulshreshtha" to listOf("कुलश्रेष्ठ"),
            "bhatnagar" to listOf("भटनागर"),
            "vijayvargiya" to listOf("विजयवर्गीय"),
            "chaurasia" to listOf("चौरसिया"),
            "khandelwal" to listOf("खंडेलवाल"),
            "maheshwari" to listOf("माहेश्वरी"),
            "bharadwaj" to listOf("भारद्वाज"),
            "parashar" to listOf("पाराशर"),
            "kashyap" to listOf("कश्यप"),
            "saxena" to listOf("सक्सेना"),
            "shekhawat" to listOf("शेखावत"),
            "upadhyay" to listOf("उपाध्याय"),
            "tiwari" to listOf("तिवारी"),
            "tripathi" to listOf("त्रिपाठी"),
            "mishra" to listOf("मिश्रा"),
            "shukla" to listOf("शुक्ला"),
            "pandey" to listOf("पांडेय", "पाण्डेय"),
            "verma" to listOf("वर्मा"),
            "sharma" to listOf("शर्मा"),
            "gupta" to listOf("गुप्ता"),
            "singh" to listOf("सिंह"),
            "chauhan" to listOf("चौहान"),
            "rajput" to listOf("राजपूत"),
            "yadav" to listOf("यादव"),
            "kumar" to listOf("कुमार"),
            "sagar" to listOf("सागर"),
            "kandi" to listOf("कांडी", "कंडी"),
            "patti" to listOf("पट्टी"),
            "nagar" to listOf("नगर"),
            "puram" to listOf("पुरम"),
            "pur" to listOf("पुर"),
            "garh" to listOf("गढ़"),
            "bad" to listOf("बाद"),
            "ganj" to listOf("गंज"),
            "khed" to listOf("खेड़"),
            "kheda" to listOf("खेड़ा"),
            "gaon" to listOf("गाँव", "गांव"),
            "wadi" to listOf("वाड़ी"),
            "dih" to listOf("डीह"),
            "ghat" to listOf("घाट"),
            "kund" to listOf("कुंड"),
            "dham" to listOf("धाम"),
            "kot" to listOf("कोट"),
            "durg" to listOf("दुर्ग"),
            "bazar" to listOf("बाज़ार", "बाजार"),
            "tola" to listOf("टोला"),
            "mandi" to listOf("मंडी"),
            "sarai" to listOf("सराय"),
            "tal" to listOf("ताल"),
            "giri" to listOf("गिरि", "गिरी"),
            "hat" to listOf("हाट"),
            "wal" to listOf("वाल"),
            "kar" to listOf("कर"),
            "war" to listOf("वार"),
            "iya" to listOf("इया", "िया"),
            "awat" to listOf("ावत"),
            "dhan" to listOf("धन"),
            "vardhan" to listOf("वर्धन"),
            "wardhan" to listOf("वर्धन"),
            "jee" to listOf("जी"),
            "acharya" to listOf("चार्य", "आचार्य")
        )

        private val STOP_CHARS = setOf('k', 'g', 'c', 'j', 't', 'd', 'p', 'b')
        private val VOWELS = setOf('a', 'e', 'i', 'o', 'u')

        private data class ConsonantCand(val text: String, val cost: Float)

        private val CONSONANT_RULES: List<Pair<String, List<ConsonantCand>>> = listOf(
            "kh" to listOf(ConsonantCand("ख", 0.0f), ConsonantCand("ख़", 0.5f)),
            "gh" to listOf(ConsonantCand("घ", 0.0f), ConsonantCand("ग़", 0.6f)),
            "ch" to listOf(ConsonantCand("च", 0.0f)),
            "jh" to listOf(ConsonantCand("झ", 0.0f)),
            "th" to listOf(ConsonantCand("थ", 0.1f), ConsonantCand("ठ", 0.15f)),
            "dh" to listOf(ConsonantCand("ध", 0.1f), ConsonantCand("ढ", 0.15f), ConsonantCand("ढ़", 0.3f)),
            "ph" to listOf(ConsonantCand("फ", 0.1f), ConsonantCand("फ़", 0.3f)),
            "bh" to listOf(ConsonantCand("भ", 0.0f)),
            "sh" to listOf(ConsonantCand("श", 0.0f), ConsonantCand("ष", 0.3f)),
            "wh" to listOf(ConsonantCand("व", 0.0f)),
            "zh" to listOf(ConsonantCand("ज़", 0.0f)),
            "k" to listOf(ConsonantCand("क", 0.0f), ConsonantCand("क़", 0.6f)),
            "g" to listOf(ConsonantCand("ग", 0.0f)),
            "c" to listOf(ConsonantCand("क", 0.1f), ConsonantCand("स", 0.4f)),
            "j" to listOf(ConsonantCand("ज", 0.0f), ConsonantCand("ज़", 0.3f)),
            "t" to listOf(ConsonantCand("त", 0.1f), ConsonantCand("ट", 0.1f)),
            "d" to listOf(ConsonantCand("द", 0.1f), ConsonantCand("ड", 0.1f), ConsonantCand("ड़", 0.25f)),
            "n" to listOf(ConsonantCand("न", 0.0f), ConsonantCand("ण", 0.3f)),
            "p" to listOf(ConsonantCand("प", 0.0f)),
            "f" to listOf(ConsonantCand("फ़", 0.0f), ConsonantCand("फ", 0.2f)),
            "b" to listOf(ConsonantCand("ब", 0.0f)),
            "m" to listOf(ConsonantCand("म", 0.0f)),
            "y" to listOf(ConsonantCand("य", 0.0f)),
            "r" to listOf(ConsonantCand("र", 0.0f)),
            "l" to listOf(ConsonantCand("ल", 0.0f)),
            "v" to listOf(ConsonantCand("व", 0.0f)),
            "w" to listOf(ConsonantCand("व", 0.0f)),
            "s" to listOf(ConsonantCand("स", 0.0f), ConsonantCand("श", 0.2f)),
            "z" to listOf(ConsonantCand("ज़", 0.0f), ConsonantCand("ज", 0.2f)),
            "h" to listOf(ConsonantCand("ह", 0.0f)),
            "q" to listOf(ConsonantCand("क़", 0.0f), ConsonantCand("क", 0.2f)),
            "x" to listOf(ConsonantCand("क्स", 0.0f))
        )

        private data class ConjunctRule(val roman: String, val deva: String, val cost: Float)

        private val KNOWN_CONJUNCTS: List<ConjunctRule> = listOf(
            ConjunctRule("cch", "च्छ", 0.0f),
            ConjunctRule("chh", "छ", 0.0f),
            ConjunctRule("kkh", "क्ख", 0.0f),
            ConjunctRule("tth", "ट्ठ", 0.0f),
            ConjunctRule("ddh", "द्ध", 0.0f),
            ConjunctRule("bbh", "ब्भ", 0.0f),
            ConjunctRule("jjh", "ज्झ", 0.0f),
            ConjunctRule("ssh", "श्श", 0.0f),
            ConjunctRule("ksh", "क्ष", 0.0f),
            ConjunctRule("shr", "श्र", 0.0f),
            ConjunctRule("jny", "ज्ञ", 0.0f),
            ConjunctRule("gy", "ज्ञ", 0.1f),
            ConjunctRule("shn", "श्न", 0.1f),
            ConjunctRule("shn", "ष्ण", 0.2f),
            ConjunctRule("pr", "प्र", 0.0f),
            ConjunctRule("br", "ब्र", 0.0f),
            ConjunctRule("gr", "ग्र", 0.0f),
            ConjunctRule("kr", "क्र", 0.0f),
            ConjunctRule("dr", "द्र", 0.0f),
            ConjunctRule("tr", "त्र", 0.0f),
            ConjunctRule("st", "स्त", 0.1f),
            ConjunctRule("st", "स्ट", 0.15f),
            ConjunctRule("sp", "स्प", 0.0f),
            ConjunctRule("sk", "स्क", 0.0f),
            ConjunctRule("sm", "स्म", 0.0f),
            ConjunctRule("sn", "स्न", 0.0f),
            ConjunctRule("sw", "स्व", 0.0f),
            ConjunctRule("sv", "स्व", 0.0f),
            ConjunctRule("tt", "त्त", 0.0f),
            ConjunctRule("kk", "क्क", 0.0f),
            ConjunctRule("pp", "प्प", 0.0f),
            ConjunctRule("jj", "ज्ज", 0.0f),
            ConjunctRule("nn", "न्न", 0.0f),
            ConjunctRule("mm", "म्म", 0.0f),
            ConjunctRule("ll", "ल्ल", 0.0f),
            ConjunctRule("cc", "च्च", 0.0f),
            ConjunctRule("dd", "द्द", 0.0f),
            ConjunctRule("bb", "ब्ब", 0.0f),
            ConjunctRule("ss", "स्स", 0.0f),
            ConjunctRule("yy", "य्य", 0.0f),
            ConjunctRule("vv", "व्व", 0.0f),
            ConjunctRule("ww", "व्व", 0.0f),
            ConjunctRule("bd", "ब्द", 0.0f),
            ConjunctRule("nm", "न्म", 0.0f),
            ConjunctRule("rh", "रह", 0.0f),
            ConjunctRule("rh", "ढ़", 0.1f)
        )

        private data class VowelRule(val roman: String, val indep: String, val matra: String, val cost: Float)

        private val VOWEL_RULES: List<VowelRule> = listOf(
            VowelRule("aa", "आ", "ा", 0.0f),
            VowelRule("ee", "ई", "ी", 0.0f),
            VowelRule("oo", "ऊ", "ू", 0.0f),
            VowelRule("ai", "ऐ", "ै", 0.0f),
            VowelRule("au", "औ", "ौ", 0.0f),
            VowelRule("ou", "औ", "ौ", 0.1f),
            VowelRule("ae", "ऐ", "ै", 0.2f),
            VowelRule("a", "अ", "", 0.0f),
            VowelRule("a", "आ", "ा", 0.08f),
            VowelRule("i", "इ", "ि", 0.0f),
            VowelRule("i", "ई", "ी", 0.05f),
            VowelRule("u", "उ", "ु", 0.0f),
            VowelRule("u", "ऊ", "ू", 0.05f),
            VowelRule("u", "अ", "", 0.15f),
            VowelRule("e", "ए", "े", 0.0f),
            VowelRule("e", "ऐ", "ै", 0.2f),
            VowelRule("o", "ओ", "ो", 0.0f),
            VowelRule("o", "औ", "ौ", 0.2f)
        )
    }

    /**
     * Generate N-best plausible Devanagari renderings for an unknown proper name.
     *
     * @param rawRoman Raw Roman input token.
     * @param precedingWords Causal left-context words (optional).
     * @return Bounded list of [PhoneticNameHypothesis] sorted by phonetic cost.
     */
    open fun generateHypotheses(
        rawRoman: String,
        precedingWords: List<String> = emptyList()
    ): List<PhoneticNameHypothesis> {
        val raw = rawRoman.lowercase().trim()
        if (raw.isEmpty()) return emptyList()

        // 1. Fast path: Foreign / irregular known names
        val foreignMatch = FOREIGN_NAMES[raw]
        if (foreignMatch != null) {
            return foreignMatch.take(maxHypotheses).mapIndexed { idx, deva ->
                PhoneticNameHypothesis(
                    rawRoman = raw,
                    devanagariText = Normalizer.normalize(deva, Normalizer.Form.NFC),
                    phoneticCost = idx * 0.1f
                )
            }
        }

        val resultsMap = LinkedHashMap<String, Float>()

        // 2. Toponym / surname compound suffix decomposition
        for ((sRom, sDevList) in TOPONYM_SUFFIXES) {
            if (raw.endsWith(sRom) && raw.length > sRom.length + 1) {
                val stem = raw.substring(0, raw.length - sRom.length)
                val stemsToTry = if (enableStemSchwaBalance && stem.endsWith("a") && stem.length > 3) {
                    listOf(stem, stem.substring(0, stem.length - 1))
                } else {
                    listOf(stem)
                }
                for (st in stemsToTry) {
                    val stemHypos = transliterateStem(st)
                    for (sh in stemHypos) {
                        for (sDev in sDevList) {
                            val comb = Normalizer.normalize(sh.text + sDev, Normalizer.Form.NFC)
                            if (!resultsMap.containsKey(comb)) {
                                resultsMap[comb] = sh.cost
                            }
                        }
                    }
                }
            }
        }

        // 3. Full-word phonetic beam search
        val wordHypos = transliterateStem(raw)
        for (wh in wordHypos) {
            val norm = Normalizer.normalize(wh.text, Normalizer.Form.NFC)
            if (!resultsMap.containsKey(norm)) {
                resultsMap[norm] = wh.cost
            }
        }

        return resultsMap.entries
            .sortedBy { it.value }
            .take(maxHypotheses)
            .map {
                PhoneticNameHypothesis(
                    rawRoman = raw,
                    devanagariText = it.key,
                    phoneticCost = it.value
                )
            }
    }

    private data class BeamState(
        val pos: Int,
        val text: String,
        val cost: Float,
        val lastWasConsonant: Boolean
    )

    private data class StemHypo(val text: String, val cost: Float)

    private fun transliterateStem(stem: String): List<StemHypo> {
        var beam = listOf(BeamState(pos = 0, text = "", cost = 0.0f, lastWasConsonant = false))
        val n = stem.length

        while (beam.isNotEmpty() && beam.any { it.pos < n }) {
            val nextBeam = ArrayList<BeamState>()

            for (state in beam) {
                val pos = state.pos
                val text = state.text
                val cost = state.cost
                val lastCons = state.lastWasConsonant

                if (pos >= n) {
                    nextBeam.add(state)
                    continue
                }

                val rem = stem.substring(pos)
                val isStart = (pos == 0)
                val isEnd = (pos == n - 1)

                // Special suffix "ia" -> "िया" / "इया"
                if (rem == "ia") {
                    if (lastCons) {
                        nextBeam.add(BeamState(n, text + "िया", cost + 0.0f, false))
                    } else {
                        nextBeam.add(BeamState(n, text + "इया", cost + 0.0f, false))
                    }
                    continue
                }

                // 1. Multi-char known conjuncts
                for (conj in KNOWN_CONJUNCTS) {
                    if (rem.startsWith(conj.roman)) {
                        nextBeam.add(
                            BeamState(
                                pos = pos + conj.roman.length,
                                text = text + conj.deva,
                                cost = cost + conj.cost,
                                lastWasConsonant = true
                            )
                        )
                    }
                }
                if (enableRetroflexGeminates) {
                    if (rem.startsWith("tt")) {
                        nextBeam.add(BeamState(pos + 2, text + "ट्ट", cost + 0.05f, true))
                    }
                    if (rem.startsWith("dd")) {
                        nextBeam.add(BeamState(pos + 2, text + "ड्ड", cost + 0.05f, true))
                    }
                }

                // 2. Nasal + Stop consonant (Anusvara: 'n'/'m' before stop)
                if ((rem.startsWith("n") || rem.startsWith("m")) && rem.length >= 2 && rem[1] in STOP_CHARS) {
                    if (text.isNotEmpty()) {
                        nextBeam.add(BeamState(pos + 1, text + "ं", cost + 0.0f, false))
                    } else {
                        nextBeam.add(BeamState(pos + 1, "अं", cost + 0.1f, false))
                    }
                }

                // 3. Vocalic Repha (r + consonant, excluding rh)
                if (rem.startsWith("r") && rem.length >= 2 && rem[1] !in VOWELS && rem[1] != 'h') {
                    nextBeam.add(BeamState(pos + 1, text + "र्", cost + 0.0f, true))
                }

                // 3b. Word-final 'y' vowel rendering (e.g. Reddy -> रेड्डी, Chaudhary -> चौधरी)
                if (enableWordFinalY && rem == "y") {
                    if (lastCons) {
                        nextBeam.add(BeamState(n, text + "ी", cost + 0.05f, false))
                        nextBeam.add(BeamState(n, text + "ि", cost + 0.15f, false))
                    } else {
                        nextBeam.add(BeamState(n, text + "ई", cost + 0.1f, false))
                    }
                }

                // 4. Standard Consonants
                for ((cRom, cCands) in CONSONANT_RULES) {
                    if (rem.startsWith(cRom)) {
                        val nextPos = pos + cRom.length
                        val hasFollowingCons = (nextPos < n && stem[nextPos] !in VOWELS)

                        for (cand in cCands) {
                            nextBeam.add(
                                BeamState(
                                    pos = nextPos,
                                    text = text + cand.text,
                                    cost = cost + cand.cost,
                                    lastWasConsonant = true
                                )
                            )
                            if (hasFollowingCons && !cand.text.endsWith("्")) {
                                nextBeam.add(
                                    BeamState(
                                        pos = nextPos,
                                        text = text + cand.text + "्",
                                        cost = cost + cand.cost + 0.1f,
                                        lastWasConsonant = true
                                    )
                                )
                            }
                        }
                        if (enableRetroflexFlapR && cRom == "r" && !isStart) {
                            nextBeam.add(
                                BeamState(
                                    pos = nextPos,
                                    text = text + "ड़",
                                    cost = cost + 0.25f,
                                    lastWasConsonant = true
                                )
                            )
                        }
                        break
                    }
                }

                // 5. Vowels
                val matchingVowels = VOWEL_RULES.filter { rem.startsWith(it.roman) }
                if (matchingVowels.isNotEmpty()) {
                    val maxLen = matchingVowels.maxOf { it.roman.length }
                    val candidates = matchingVowels.filter { it.roman.length == maxLen }
                    for (vRule in candidates) {
                        if (vRule.roman == "a" && isEnd && lastCons) {
                            nextBeam.add(BeamState(pos + 1, text + "ा", cost + 0.0f, false))
                            val schwaCost = if (enableStemSchwaBalance && stem.length >= 4) 0.06f else 0.2f
                            nextBeam.add(BeamState(pos + 1, text, cost + schwaCost, false))
                            continue
                        }

                        if (isStart) {
                            nextBeam.add(BeamState(pos + vRule.roman.length, text + vRule.indep, cost + vRule.cost, false))
                        } else if (lastCons) {
                            nextBeam.add(BeamState(pos + vRule.roman.length, text + vRule.matra, cost + vRule.cost, false))
                        } else {
                            nextBeam.add(BeamState(pos + vRule.roman.length, text + vRule.indep, cost + vRule.cost + 0.1f, false))
                        }
                    }
                }
            }

            // Prune beam keeping lowest cost per text
            val bestByText = HashMap<String, BeamState>()
            for (state in nextBeam) {
                val existing = bestByText[state.text]
                if (existing == null || state.cost < existing.cost) {
                    bestByText[state.text] = state
                }
            }
            beam = bestByText.values.sortedBy { it.cost }.take(beamWidth)
        }

        val seen = HashSet<String>()
        val finalHypos = ArrayList<StemHypo>()
        for (state in beam) {
            if (state.pos >= n && seen.add(state.text)) {
                finalHypos.add(StemHypo(state.text, state.cost))
            }
        }
        return finalHypos
    }
}

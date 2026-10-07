package com.aeris.engine.input.transliteration

import org.junit.Before
import org.junit.Test

/**
 * Expanded Held-Out Diagnostic Corpus — HINDI_DECODER_V2 Component 9.
 *
 * Evaluates the Decoder V2 pipeline (RomanInputNormalizer, RomanErrorChannel,
 * ProperNameLexicon, CandidateLattice, ContextualHindiRanker, HindiNgramModel,
 * CodeSwitchModel) against baseline across 5 held-out partitions:
 *
 * 1. HELD_OUT_ROMAN_VARIANTS (elongations, slang lengthening, colloquial spellings)
 * 2. HELD_OUT_PRODUCTIVE_MORPHOLOGY (productive suffixes: -kar, -ke, -ta, -alu, -wan, -purvak)
 * 3. HELD_OUT_NAMES_PLACES (Indian cities, states, pilgrimage centers, historical names)
 * 4. HELD_OUT_REALISTIC_TYPOS (QWERTY distance-1 keyboard slips)
 * 5. CODE_SWITCH_CONTEXT (cross-script homographs disambiguated by preceding token context)
 *
 * Plus 6 core linguistic diagnostic categories:
 * - AMBIGUOUS_ROMAN, SHORT_TOKEN, PROPER_NAME, GEMINATION, NASALIZATION, COMMON_CONVERSATIONAL.
 */
class HeldOutDiagnosticCorpusTest {

    private lateinit var v2Model: HindiTransliterationModel
    private lateinit var baselineModel: HindiTransliterationModel

    @Before
    fun setup() {
        val ngramModel = HindiNgramModel.bootstrapConversational()
        val ranker = ContextualHindiRanker(ngramModel = ngramModel)
        val properNames = ProperNameLexicon.bootstrapHindi()
        val phonoGen = RomanPhonologicalCandidateGenerator()

        // Decoder V2: Multi-signal contextual pipeline
        v2Model = HindiTransliterationModel(
            contextualRanker = ranker,
            properNameLexicon = properNames,
            phonologicalGenerator = phonoGen
        )

        // Baseline: Legacy direct lexicon lookup + prefix fallback (no V2 components)
        baselineModel = HindiTransliterationModel()
    }

    data class DiagCase(
        val roman: String,
        val expected: String,
        val context: List<String> = emptyList()
    )

    data class DiagResult(
        val roman: String,
        val expected: String,
        val got: String,
        val isTop1: Boolean,
        val isTop3: Boolean,
        val rank: Int
    )

    data class PartitionReport(
        val name: String,
        val total: Int,
        val baseTop1: Int,
        val baseTop3: Int,
        val v2Top1: Int,
        val v2Top3: Int
    )

    private fun evaluateCandidate(
        model: HindiTransliterationModel,
        case: DiagCase
    ): DiagResult {
        val candidates = model.transliterate(case.roman, case.context)
        val top = candidates.firstOrNull()?.commitText ?: ""
        val expNorm = java.text.Normalizer.normalize(case.expected, java.text.Normalizer.Form.NFC)
        val isTop1 = java.text.Normalizer.normalize(top, java.text.Normalizer.Form.NFC).equals(expNorm, ignoreCase = true)
        val isTop3 = candidates.take(3).any {
            java.text.Normalizer.normalize(it.commitText, java.text.Normalizer.Form.NFC).equals(expNorm, ignoreCase = true)
        }
        val rank = candidates.indexOfFirst {
            java.text.Normalizer.normalize(it.commitText, java.text.Normalizer.Form.NFC).equals(expNorm, ignoreCase = true)
        }
        return DiagResult(case.roman, case.expected, top, isTop1, isTop3, rank)
    }

    private fun runPartition(name: String, cases: List<DiagCase>): PartitionReport {
        val baseResults = cases.map { evaluateCandidate(baselineModel, it) }
        val v2Results = cases.map { evaluateCandidate(v2Model, it) }

        val bTop1 = baseResults.count { it.isTop1 }
        val bTop3 = baseResults.count { it.isTop3 }
        val vTop1 = v2Results.count { it.isTop1 }
        val vTop3 = v2Results.count { it.isTop3 }

        println("── $name (${cases.size} cases) ──")
        for (i in cases.indices) {
            val c = cases[i]
            val vr = v2Results[i]
            val br = baseResults[i]
            val mark = if (vr.isTop1) "✓" else if (vr.isTop3) "△" else "✗"
            val delta = if (vr.isTop1 && !br.isTop1) " [GAINED]" else if (!vr.isTop1 && br.isTop1) " [REGRESSED]" else ""
            val ctxStr = if (c.context.isNotEmpty()) " (ctx: ${c.context.joinToString(" ")})" else ""
            println("  $mark ${c.roman}$ctxStr → expected: ${c.expected}, V2: ${vr.got} (rank: ${vr.rank}) | Base: ${br.got}$delta")
        }
        val bPct1 = String.format("%.1f%%", bTop1.toFloat() / cases.size * 100)
        val bPct3 = String.format("%.1f%%", bTop3.toFloat() / cases.size * 100)
        val vPct1 = String.format("%.1f%%", vTop1.toFloat() / cases.size * 100)
        val vPct3 = String.format("%.1f%%", vTop3.toFloat() / cases.size * 100)
        println("  Baseline  : Top-1: $bTop1/${cases.size} ($bPct1) | Top-3: $bTop3/${cases.size} ($bPct3)")
        println("  Decoder V2: Top-1: $vTop1/${cases.size} ($vPct1) | Top-3: $vTop3/${cases.size} ($vPct3)")

        return PartitionReport(name, cases.size, bTop1, bTop3, vTop1, vTop3)
    }

    @Test
    fun `held-out diagnostic corpus evaluation`() {
        println("═══════════════════════════════════════════════════════════════════════════")
        println("       HINDI_DECODER_V2 EXPANDED HELD-OUT DIAGNOSTIC EVALUATION")
        println("═══════════════════════════════════════════════════════════════════════════")

        val partitions = mutableListOf<PartitionReport>()

        // ═════════════════════════════════════════════════════════════════
        // 1. HELD_OUT_ROMAN_VARIANTS (Colloquial elongations & slang)
        // ═════════════════════════════════════════════════════════════════
        partitions.add(runPartition("HELD_OUT_ROMAN_VARIANTS", listOf(
            DiagCase("kyaaa", "क्या"),
            DiagCase("kyaaaa", "क्या"),
            DiagCase("haaan", "हाँ"),
            DiagCase("haaaan", "हाँ"),
            DiagCase("nahiii", "नहीं"),
            DiagCase("nahiiii", "नहीं"),
            DiagCase("achhaaa", "अच्छा"),
            DiagCase("achaa", "अच्छा"),
            DiagCase("acchaa", "अच्छा"),
            DiagCase("sachiii", "सच्ची"),
            DiagCase("bhaarat", "भारत"),
            DiagCase("bhaaaarat", "भारत"),
            DiagCase("samaye", "समय"),
            DiagCase("namastey", "नमस्ते"),
            DiagCase("dhanyawaad", "धन्यवाद"),
            DiagCase("dhanyawad", "धन्यवाद"),
            DiagCase("pyaar", "प्यार"),
            DiagCase("pyaaar", "प्यार"),
            DiagCase("bahuttt", "बहुत"),
            DiagCase("sundarrr", "सुंदर"),
            DiagCase("khushiii", "खुशी"),
            DiagCase("dosttt", "दोस्त"),
            DiagCase("kaiseee", "कैसे"),
            DiagCase("kidhaaar", "किधर"),
            DiagCase("kahaaan", "कहाँ"),
            DiagCase("jahaaan", "जहाँ"),
            DiagCase("yahaaan", "यहाँ"),
            DiagCase("wahaaan", "वहाँ"),
            DiagCase("zindagiii", "ज़िंदगी"),
            DiagCase("zaruraaat", "ज़रूरत"),
            DiagCase("shukriyaaa", "शुक्रिया"),
            DiagCase("alvidaaa", "अलविदा"),
            DiagCase("pakkaaa", "पक्का"),
            DiagCase("badhiyaaa", "बढ़िया"),
            DiagCase("masttt", "मस्त"),
            DiagCase("zabardasttt", "ज़बरदस्त"),
            DiagCase("shaandaaar", "शानदार"),
            DiagCase("theekkk", "ठीक"),
            DiagCase("sahiii", "सही"),
            DiagCase("karooo", "करो"),
            DiagCase("sunooo", "सुनो"),
            DiagCase("dekhnaaa", "देखना"),
            DiagCase("bataooo", "बताओ"),
            DiagCase("bolooo", "बोलो"),
            DiagCase("aaooo", "आओ"),
            DiagCase("jaaooo", "जाओ"),
            DiagCase("ruknaaa", "रुकना"),
            DiagCase("chalooo", "चलो"),
            DiagCase("sochnaaa", "सोचना"),
            DiagCase("samajhnaaa", "समझना")
        )))

        // ═════════════════════════════════════════════════════════════════
        // 2. HELD_OUT_PRODUCTIVE_MORPHOLOGY (Suffixation and affixation)
        // ═════════════════════════════════════════════════════════════════
        partitions.add(runPartition("HELD_OUT_PRODUCTIVE_MORPHOLOGY", listOf(
            DiagCase("karwakar", "करवाकर"),
            DiagCase("dekhkar", "देखकर"),
            DiagCase("sunkar", "सुनकर"),
            DiagCase("samajhkar", "समझकर"),
            DiagCase("bolkar", "बोलकर"),
            DiagCase("jaakar", "जाकर"),
            DiagCase("aakar", "आकर"),
            DiagCase("padhkar", "पढ़कर"),
            DiagCase("likhkar", "लिखकर"),
            DiagCase("daudkar", "दौड़कर"),
            DiagCase("rukkar", "रुककर"),
            DiagCase("haskar", "हंसकर"),
            DiagCase("chalke", "चलके"),
            DiagCase("hoke", "होके"),
            DiagCase("aake", "आके"),
            DiagCase("sundarta", "सुंदरता"),
            DiagCase("kathinta", "कठिनता"),
            DiagCase("saralta", "सरलता"),
            DiagCase("manavta", "मानवता"),
            DiagCase("yogyata", "योग्यता"),
            DiagCase("sakriyata", "सक्रियता"),
            DiagCase("safalta", "सफलता"),
            DiagCase("asafalta", "असफलता"),
            DiagCase("durbalta", "दुर्बलता"),
            DiagCase("dayalu", "दयालु"),
            DiagCase("kripalu", "कृपालु"),
            DiagCase("jhagralu", "झगड़ालू"),
            DiagCase("dhanwan", "धनवान"),
            DiagCase("gunwan", "गुणवान"),
            DiagCase("balwan", "बलवान"),
            DiagCase("shaktiman", "शक्तिमान"),
            DiagCase("buddhimaan", "बुद्धिमान"),
            DiagCase("dhairya", "धैर्य"),
            DiagCase("dhyanpurvak", "ध्यानपूर्वक"),
            DiagCase("shantipurvak", "शांतिपूर्वक"),
            DiagCase("premparvak", "प्रेमपूर्वक"),
            DiagCase("adhikansh", "अधिकांश"),
            DiagCase("anukul", "अनुकूल"),
            DiagCase("patta", "पत्ता"),
            DiagCase("kutta", "कुत्ता")
        )))

        // ═════════════════════════════════════════════════════════════════
        // 3. HELD_OUT_NAMES_PLACES (Proper names & geographic centers)
        // ═════════════════════════════════════════════════════════════════
        partitions.add(runPartition("HELD_OUT_NAMES_PLACES", listOf(
            DiagCase("bengaluru", "बेंगलुरु"),
            DiagCase("ahmedabad", "अहमदाबाद"),
            DiagCase("hyderabad", "हैदराबाद"),
            DiagCase("lucknow", "लखनऊ"),
            DiagCase("varanasi", "वाराणसी"),
            DiagCase("dehradun", "देहरादून"),
            DiagCase("amritsar", "अमृतसर"),
            DiagCase("chandigarh", "चंडीगढ़"),
            DiagCase("guwahati", "गुवाहाटी"),
            DiagCase("bhubaneswar", "भुवनेश्वर"),
            DiagCase("thiruvananthapuram", "तिरुवनंतपुरम"),
            DiagCase("ranchi", "राँची"),
            DiagCase("shillong", "शिलांग"),
            DiagCase("gangtok", "गंगटोक"),
            DiagCase("itanagar", "ईटानगर"),
            DiagCase("agartala", "अगरतला"),
            DiagCase("imphal", "इम्फाल"),
            DiagCase("aizawl", "आइज़ोल"),
            DiagCase("panaji", "पणजी"),
            DiagCase("puducherry", "पुदुचेरी"),
            DiagCase("haridwar", "हरिद्वार"),
            DiagCase("rishikesh", "ऋषिकेश"),
            DiagCase("kedarnath", "केदारनाथ"),
            DiagCase("badrinath", "बद्रीनाथ"),
            DiagCase("prayagraj", "प्रयागराज"),
            DiagCase("ayodhya", "अयोध्या"),
            DiagCase("mathura", "मथुरा"),
            DiagCase("vrindavan", "वृन्दावन"),
            DiagCase("tirupati", "तिरुपति"),
            DiagCase("madurai", "मदुरै"),
            DiagCase("rameshwaram", "रामेश्वरम"),
            DiagCase("kanyakumari", "कन्याकुमारी"),
            DiagCase("chhatrapati", "छत्रपति"),
            DiagCase("shivaji", "शिवाजी"),
            DiagCase("maharana", "महाराणा"),
            DiagCase("pratap", "प्रताप"),
            DiagCase("chanakya", "चाणक्य"),
            DiagCase("chandragupta", "चंद्रगुप्त"),
            DiagCase("ashoka", "अशोक"),
            DiagCase("kalidasa", "कालिदास"),
            DiagCase("aryabhata", "आर्यभट"),
            DiagCase("varahamihira", "वराहमिहिर"),
            DiagCase("brahmagupta", "ब्रह्मगुप्त"),
            DiagCase("sushruta", "सुश्रुत"),
            DiagCase("charaka", "चरक"),
            DiagCase("patanjali", "पतंजलि"),
            DiagCase("bhaskara", "भास्कर"),
            DiagCase("ramanujan", "रामानुजन"),
            DiagCase("vivekananda", "विवेकानंद"),
            DiagCase("aurobindo", "अरविंद")
        )))

        // ═════════════════════════════════════════════════════════════════
        // 4. HELD_OUT_REALISTIC_TYPOS (QWERTY distance-1 keyboard slips)
        // ═════════════════════════════════════════════════════════════════
        partitions.add(runPartition("HELD_OUT_REALISTIC_TYPOS", listOf(
            DiagCase("namsste", "नमस्ते"),
            DiagCase("bhatat", "भारत"),
            DiagCase("bhsrat", "भारत"),
            DiagCase("dhanyawat", "धन्यवाद"),
            DiagCase("bshut", "बहुत"),
            DiagCase("acxha", "अच्छा"),
            DiagCase("pyat", "प्यार"),
            DiagCase("dosh", "देश"),
            DiagCase("kamxoor", "कमज़ोर"),
            DiagCase("zindwgi", "ज़िंदगी"),
            DiagCase("shsnri", "शांति"),
            DiagCase("samwy", "समय"),
            DiagCase("khusji", "खुशी"),
            DiagCase("dostt", "दोस्त"),
            DiagCase("pahle", "पहले"),
            DiagCase("sukriya", "शुक्रिया"),
            DiagCase("alvids", "अलविदा"),
            DiagCase("kisaan", "किसान"),
            DiagCase("dunita", "दुनिया"),
            DiagCase("khabqr", "खबर"),
            DiagCase("pattw", "पत्ता"),
            DiagCase("kuttq", "कुत्ता"),
            DiagCase("pakkq", "पक्का"),
            DiagCase("mumbwi", "मुंबई"),
            DiagCase("delhji", "दिल्ली")
        )))

        // ═════════════════════════════════════════════════════════════════
        // 5. CODE_SWITCH_CONTEXT (Cross-script contextual disambiguation)
        // ═════════════════════════════════════════════════════════════════
        partitions.add(runPartition("CODE_SWITCH_CONTEXT", listOf(
            DiagCase("main", "मैं", listOf("ghar", "ja", "raha")),
            DiagCase("main", "main", listOf("on", "the")),
            DiagCase("is", "इस", listOf("ghar", "me")),
            DiagCase("is", "is", listOf("this")),
            DiagCase("is", "is", listOf("what")),
            DiagCase("hi", "ही", listOf("ye")),
            DiagCase("hi", "Hi", emptyList()),
            DiagCase("bus", "बस", listOf("aa", "gayi")),
            DiagCase("bus", "bus", listOf("school")),
            DiagCase("bus", "bus", listOf("city")),
            DiagCase("me", "में", listOf("kamre")),
            DiagCase("me", "me", listOf("call")),
            DiagCase("to", "तो", listOf("kya", "kare")),
            DiagCase("to", "to", listOf("go")),
            DiagCase("par", "पर", listOf("chhat")),
            DiagCase("par", "par", listOf("below")),
            DiagCase("door", "दूर", listOf("bahut")),
            DiagCase("door", "door", listOf("open", "the")),
            DiagCase("din", "दिन", listOf("aaj", "ka")),
            DiagCase("din", "din", listOf("have"))
        )))

        // ═════════════════════════════════════════════════════════════════
        // 6. Linguistic Diagnostic Categories (Regression & Stability)
        // ═════════════════════════════════════════════════════════════════
        partitions.add(runPartition("AMBIGUOUS_ROMAN", listOf(
            DiagCase("kal", "कल"),
            DiagCase("din", "दिन"),
            DiagCase("par", "पर"),
            DiagCase("kaam", "काम"),
            DiagCase("pyar", "प्यार"),
            DiagCase("log", "लोग"),
            DiagCase("raat", "रात"),
            DiagCase("desh", "देश")
        )))

        partitions.add(runPartition("SHORT_TOKEN", listOf(
            DiagCase("ka", "का"),
            DiagCase("ki", "कि"),
            DiagCase("ke", "के"),
            DiagCase("se", "से"),
            DiagCase("me", "में"),
            DiagCase("hu", "हूँ"),
            DiagCase("ha", "हा"),
            DiagCase("to", "तो")
        )))

        partitions.add(runPartition("GEMINATION", listOf(
            DiagCase("accha", "अच्छा"),
            DiagCase("patta", "पत्ता"),
            DiagCase("kutta", "कुत्ता"),
            DiagCase("pakka", "पक्का"),
            DiagCase("sajjan", "सज्जन")
        )))

        partitions.add(runPartition("NASALIZATION", listOf(
            DiagCase("main", "मैं"),
            DiagCase("hain", "हैं"),
            DiagCase("nahi", "नहीं"),
            DiagCase("kahan", "कहाँ"),
            DiagCase("yahan", "यहाँ")
        )))

        // ═════════════════════════════════════════════════════════════════
        // Master Aggregate Summary Table
        // ═════════════════════════════════════════════════════════════════
        val totalCases = partitions.sumOf { it.total }
        val totalBaseTop1 = partitions.sumOf { it.baseTop1 }
        val totalBaseTop3 = partitions.sumOf { it.baseTop3 }
        val totalV2Top1 = partitions.sumOf { it.v2Top1 }
        val totalV2Top3 = partitions.sumOf { it.v2Top3 }

        println("\n═══════════════════════════════════════════════════════════════════════════")
        println("                 EXPANDED HELD-OUT MASTER COMPARISON REPORT")
        println("═══════════════════════════════════════════════════════════════════════════")
        println(String.format("  %-32s | %-5s | %-15s | %-15s | %-8s", "Partition", "Count", "Baseline Top1/3", "Decoder V2 Top1/3", "Δ Top-1"))
        println("  " + "─".repeat(84))

        for (p in partitions) {
            val baseStr = String.format("%4.1f%% / %4.1f%%", p.baseTop1.toFloat() / p.total * 100, p.baseTop3.toFloat() / p.total * 100)
            val v2Str = String.format("%4.1f%% / %4.1f%%", p.v2Top1.toFloat() / p.total * 100, p.v2Top3.toFloat() / p.total * 100)
            val deltaTop1 = (p.v2Top1 - p.baseTop1).toFloat() / p.total * 100
            val deltaStr = String.format("%+5.1f%%", deltaTop1)
            println(String.format("  %-32s | %5d | %-15s | %-15s | %-8s", p.name, p.total, baseStr, v2Str, deltaStr))
        }

        println("  " + "─".repeat(84))
        val totBaseStr = String.format("%4.1f%% / %4.1f%%", totalBaseTop1.toFloat() / totalCases * 100, totalBaseTop3.toFloat() / totalCases * 100)
        val totV2Str = String.format("%4.1f%% / %4.1f%%", totalV2Top1.toFloat() / totalCases * 100, totalV2Top3.toFloat() / totalCases * 100)
        val totDelta = (totalV2Top1 - totalBaseTop1).toFloat() / totalCases * 100
        val totDeltaStr = String.format("%+5.1f%%", totDelta)
        println(String.format("  %-32s | %5d | %-15s | %-15s | %-8s", "MASTER AGGREGATE", totalCases, totBaseStr, totV2Str, totDeltaStr))
        println("═══════════════════════════════════════════════════════════════════════════")
    }
}

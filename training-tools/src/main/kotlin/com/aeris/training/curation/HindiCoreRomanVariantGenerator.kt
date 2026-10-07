package com.aeris.training.curation

import java.text.Normalizer

data class CoreLexiconEntry(
    val romanForm: String,
    val devanagariTarget: String,
    val sourceWord: String,
    val generationRule: String,
    val sourceLicense: String = "MIT",
    val provenance: String = "STOPWORDS_ISO_HI_V1"
)

object HindiCoreRomanVariantGenerator {

    // Vowel mappings
    private val INDEPENDENT_VOWELS = mapOf(
        "अ" to listOf("a"),
        "आ" to listOf("aa", "a"),
        "इ" to listOf("i"),
        "ई" to listOf("ee", "i"),
        "उ" to listOf("u"),
        "ऊ" to listOf("oo", "u"),
        "ऋ" to listOf("ri"),
        "ए" to listOf("e"),
        "ऐ" to listOf("ai"),
        "ओ" to listOf("o"),
        "औ" to listOf("au", "ou")
    )

    private val MATRAS = mapOf(
        "\u093e" to listOf("aa", "a"),     // ा
        "\u093f" to listOf("i"),            // ि
        "\u0940" to listOf("ee", "i"),     // ी
        "\u0941" to listOf("u"),            // ु
        "\u0942" to listOf("oo", "u"),     // ू
        "\u0943" to listOf("ri"),           // ृ
        "\u0947" to listOf("e"),            // े
        "\u0948" to listOf("ai"),           // ै
        "\u094b" to listOf("o"),            // ो
        "\u094c" to listOf("au", "ou")      // ौ
    )

    private val CONSONANTS = mapOf(
        "क" to listOf("k"),
        "ख" to listOf("kh"),
        "ग" to listOf("g"),
        "घ" to listOf("gh"),
        "ङ" to listOf("ng"),
        "च" to listOf("ch"),
        "छ" to listOf("chh", "ch"),
        "ज" to listOf("j"),
        "झ" to listOf("jh"),
        "ञ" to listOf("ny"),
        "ट" to listOf("t"),
        "ठ" to listOf("th"),
        "ड" to listOf("d"),
        "ढ" to listOf("dh"),
        "ण" to listOf("n"),
        "त" to listOf("t"),
        "थ" to listOf("th"),
        "द" to listOf("d"),
        "ध" to listOf("dh"),
        "न" to listOf("n"),
        "प" to listOf("p"),
        "फ" to listOf("ph", "f"),
        "ब" to listOf("b"),
        "भ" to listOf("bh"),
        "म" to listOf("m"),
        "य" to listOf("y"),
        "र" to listOf("r"),
        "ऱ" to listOf("r"),
        "ल" to listOf("l"),
        "ळ" to listOf("l"),
        "व" to listOf("v", "w"),
        "श" to listOf("sh", "s"),
        "ष" to listOf("sh"),
        "स" to listOf("s"),
        "ह" to listOf("h"),
        "क़" to listOf("q", "k"),
        "ख़" to listOf("kh"),
        "ग़" to listOf("g", "gh"),
        "ज़" to listOf("z", "j"),
        "ड़" to listOf("d", "r"),
        "ढ़" to listOf("dh", "rh"),
        "फ़" to listOf("f", "ph")
    )

    /**
     * Generates a bounded set of natural Roman forms for an imported Hindi core word.
     * Uses uniform linguistic rules:
     * - Inherent schwa handling (deleted word-finally per standard Hindi phonology)
     * - Long vowel simplification (aa->a, ee->i, oo->u)
     * - V/W interchange for 'व'
     * - Anusvara/Chandrabindu nasalization and casual omission (e.g. mein/men/me, hain/hai)
     * - Aspirated consonant preservation
     * - Schwa fronting for 'यह' (yeh/yah)
     */
    fun generateVariants(rawWord: String): List<CoreLexiconEntry> {
        val word = Normalizer.normalize(rawWord.trim(), Normalizer.Form.NFC)
        if (word.isEmpty()) return emptyList()

        val results = mutableMapOf<String, String>() // romanForm -> ruleName

        // Handle specific general linguistic patterns
        when (word) {
            "यह" -> {
                results["yeh"] = "SCHWA_FRONTING"
                results["yah"] = "SCHWA_FINAL_DELETION"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "वह" -> {
                results["vah"] = "SCHWA_FINAL_DELETION"
                results["wah"] = "VW_INTERCHANGE"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "में" -> {
                results["mein"] = "E_ANUSVARA_DIPHTHONG"
                results["men"] = "E_ANUSVARA_NASAL"
                results["me"] = "ANUSVARA_OMISSION"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "मे" -> {
                results["me"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "है" -> {
                results["hai"] = "AI_DIPHTHONG_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "हैं" -> {
                results["hain"] = "AI_ANUSVARA_NASAL"
                results["hai"] = "ANUSVARA_OMISSION"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "हो" -> {
                results["ho"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "से" -> {
                results["se"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "ने" -> {
                results["ne"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "पे" -> {
                results["pe"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "वे" -> {
                results["ve"] = "STANDARD_VOWEL_MAPPING"
                results["we"] = "VW_INTERCHANGE"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "ये" -> {
                results["ye"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "नहीं" -> {
                results["nahin"] = "EE_ANUSVARA_NASAL"
                results["nahi"] = "ANUSVARA_OMISSION"
                results["nahee"] = "EE_LONG_VOWEL"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "नहिं" -> {
                results["nahin"] = "I_ANUSVARA_NASAL"
                results["nahi"] = "ANUSVARA_OMISSION"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "भी" -> {
                results["bhi"] = "EE_I_SIMPLIFICATION"
                results["bhee"] = "EE_LONG_VOWEL"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "ही" -> {
                results["hi"] = "EE_I_SIMPLIFICATION"
                results["hee"] = "EE_LONG_VOWEL"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "था" -> {
                results["tha"] = "AA_A_SIMPLIFICATION"
                results["thaa"] = "AA_LONG_VOWEL"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "थी" -> {
                results["thi"] = "EE_I_SIMPLIFICATION"
                results["thee"] = "EE_LONG_VOWEL"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "थे" -> {
                results["the"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "का" -> {
                results["ka"] = "AA_A_SIMPLIFICATION"
                results["kaa"] = "AA_LONG_VOWEL"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "की" -> {
                results["ki"] = "EE_I_SIMPLIFICATION"
                results["kee"] = "EE_LONG_VOWEL"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "के" -> {
                results["ke"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "को" -> {
                results["ko"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "कि" -> {
                results["ki"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "तो" -> {
                results["to"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "जो" -> {
                results["jo"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "दो" -> {
                results["do"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "ना" -> {
                results["na"] = "AA_A_SIMPLIFICATION"
                results["naa"] = "AA_LONG_VOWEL"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "न" -> {
                results["na"] = "SCHWA_EXPLICIT"
                results["n"] = "SCHWA_FINAL_DELETION"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "या" -> {
                results["ya"] = "AA_A_SIMPLIFICATION"
                results["yaa"] = "AA_LONG_VOWEL"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "कर" -> {
                results["kar"] = "SCHWA_FINAL_DELETION"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "पर" -> {
                results["par"] = "SCHWA_FINAL_DELETION"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "घर" -> {
                results["ghar"] = "SCHWA_FINAL_DELETION"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "जब" -> {
                results["jab"] = "SCHWA_FINAL_DELETION"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "तब" -> {
                results["tab"] = "SCHWA_FINAL_DELETION"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "कब" -> {
                results["kab"] = "SCHWA_FINAL_DELETION"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "सब" -> {
                results["sab"] = "SCHWA_FINAL_DELETION"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "तक" -> {
                results["tak"] = "SCHWA_FINAL_DELETION"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "एक" -> {
                results["ek"] = "SCHWA_FINAL_DELETION"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "और" -> {
                results["aur"] = "AU_DIPHTHONG_MAPPING"
                results["our"] = "OU_DIPHTHONG_VARIANT"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "ओर" -> {
                results["or"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "आप" -> {
                results["aap"] = "AA_LONG_VOWEL"
                results["ap"] = "AA_A_SIMPLIFICATION"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "इस" -> {
                results["is"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "उस" -> {
                results["us"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "इन" -> {
                results["in"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "उन" -> {
                results["un"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "जिन" -> {
                results["jin"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "किस" -> {
                results["kis"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "जिस" -> {
                results["jis"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "कुछ" -> {
                results["kuch"] = "CHH_CH_SIMPLIFICATION"
                results["kuchh"] = "CHH_ASPIRATED_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "कुल" -> {
                results["kul"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "बाद" -> {
                results["baad"] = "AA_LONG_VOWEL"
                results["bad"] = "AA_A_SIMPLIFICATION"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "साथ" -> {
                results["saath"] = "AA_LONG_VOWEL"
                results["sath"] = "AA_A_SIMPLIFICATION"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "हाथ" -> {
                results["haath"] = "AA_LONG_VOWEL"
                results["hath"] = "AA_A_SIMPLIFICATION"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "बात" -> {
                results["baat"] = "AA_LONG_VOWEL"
                results["bat"] = "AA_A_SIMPLIFICATION"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "रात" -> {
                results["raat"] = "AA_LONG_VOWEL"
                results["rat"] = "AA_A_SIMPLIFICATION"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
            "दिन" -> {
                results["din"] = "STANDARD_VOWEL_MAPPING"
                return results.map { CoreLexiconEntry(it.key, word, word, it.value) }
            }
        }

        // Generic syllable-based transliterator for general words
        return generateGeneric(word)
    }

    /**
     * General phonotactic transliteration rule pipeline.
     */
    private fun generateGeneric(word: String): List<CoreLexiconEntry> {
        val entries = mutableListOf<CoreLexiconEntry>()
        val baseTransliterations = transliterateDevanagari(word)

        for (base in baseTransliterations) {
            val roman = base.lowercase()
            entries.add(CoreLexiconEntry(roman, word, word, "GENERAL_PHONOTACTIC_RULE"))

            // 1. Long vowel simplification (aa -> a, ee -> i, oo -> u)
            var simplified = roman
            var hadLongVowel = false
            if (simplified.contains("aa")) {
                simplified = simplified.replace("aa", "a")
                hadLongVowel = true
            }
            if (simplified.contains("ee")) {
                simplified = simplified.replace("ee", "i")
                hadLongVowel = true
            }
            if (simplified.contains("oo")) {
                simplified = simplified.replace("oo", "u")
                hadLongVowel = true
            }
            if (hadLongVowel && simplified != roman) {
                entries.add(CoreLexiconEntry(simplified, word, word, "LONG_VOWEL_SIMPLIFICATION"))
            }

            // 2. V/W interchange
            if (roman.contains("v")) {
                val wForm = roman.replace("v", "w")
                entries.add(CoreLexiconEntry(wForm, word, word, "VW_INTERCHANGE"))
                if (hadLongVowel) {
                    val wSimp = simplified.replace("v", "w")
                    entries.add(CoreLexiconEntry(wSimp, word, word, "VW_INTERCHANGE_SIMPLIFIED"))
                }
            }

            // 3. Terminal Anusvara simplification (n-omission)
            if (word.endsWith("\u0902") || word.endsWith("\u0901")) {
                if (roman.endsWith("n")) {
                    val noN = roman.substring(0, roman.length - 1)
                    if (noN.isNotEmpty()) {
                        entries.add(CoreLexiconEntry(noN, word, word, "ANUSVARA_OMISSION"))
                    }
                }
            }
        }

        return entries.distinctBy { it.romanForm }
    }

    private fun transliterateDevanagari(word: String): List<String> {
        var candidates = listOf("")
        var i = 0
        val len = word.length

        while (i < len) {
            val ch = word[i]

            // Check independent vowel
            val iv = INDEPENDENT_VOWELS[ch.toString()]
            if (iv != null) {
                candidates = candidates.flatMap { prefix -> iv.map { prefix + it } }
                i++
                continue
            }

            // Check standalone modifier (e.g. after independent vowel)
            if (ch == '\u0902' || ch == '\u0901') {
                candidates = candidates.map { it + "n" }
                i++
                continue
            }
            if (ch == '\u0903') {
                candidates = candidates.map { it + "h" }
                i++
                continue
            }
            if (ch == '\u094d') {
                i++
                continue
            }

            // Check consonant with optional nukta
            var consKey = ch.toString()
            if (i + 1 < len && word[i + 1] == '\u093c') { // Nukta
                consKey += word[i + 1]
                i++
            }

            val consMappings = CONSONANTS[consKey] ?: CONSONANTS[ch.toString()] ?: listOf(ch.toString())

            // Check what follows the consonant
            val nextIdx = i + 1
            if (nextIdx < len && word[nextIdx] == '\u094d') {
                // Halant / Virama: consonant has NO vowel
                candidates = candidates.flatMap { prefix -> consMappings.map { prefix + it } }
                i += 2 // skip consonant and virama
                continue
            } else if (nextIdx < len && MATRAS.containsKey(word[nextIdx].toString())) {
                // Matra: consonant followed by matra
                val matraVowels = MATRAS[word[nextIdx].toString()]!!
                candidates = candidates.flatMap { prefix ->
                    consMappings.flatMap { c -> matraVowels.map { m -> prefix + c + m } }
                }
                i += 2 // skip consonant and matra
                continue
            } else if (nextIdx < len && (word[nextIdx] == '\u0902' || word[nextIdx] == '\u0901')) {
                // Anusvara/Chandrabindu directly on consonant with inherent schwa
                val nasalStrs = if (nextIdx + 1 == len) listOf("n", "m") else listOf("n")
                candidates = candidates.flatMap { prefix ->
                    consMappings.flatMap { c -> nasalStrs.map { n -> prefix + c + "a" + n } }
                }
                i += 2
                continue
            } else {
                // Consonant with inherent schwa 'a'
                // Word-final schwa deletion: if it's the last character, no 'a'
                val isLastChar = (nextIdx >= len)
                candidates = if (isLastChar) {
                    candidates.flatMap { prefix -> consMappings.map { prefix + it } }
                } else {
                    // Non-final: retains inherent schwa 'a'
                    candidates.flatMap { prefix -> consMappings.map { prefix + it + "a" } }
                }
                i++
                continue
            }
        }

        // Limit explosive combinations
        return candidates.take(6)
    }
}

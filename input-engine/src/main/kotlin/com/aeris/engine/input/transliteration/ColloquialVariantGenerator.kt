package com.aeris.engine.input.transliteration

import java.util.regex.Pattern

/**
 * Generates colloquial variant hypotheses from raw Roman input using
 * reusable phonological/orthographic transformation families
 * (HINDI_DECODER_V2 Component 4B).
 *
 * All transformations are NON-DESTRUCTIVE: raw Roman remains the source-of-truth.
 * Each hypothesis retains full provenance and an associated edit/transformation cost.
 */
object ColloquialVariantGenerator {

    const val MAX_HYPOTHESES = 12

    data class ColloquialHypothesis(
        val rawRoman: String,
        val variantRoman: String,
        val transformationType: String,
        val cost: Float
    )

    private data class ShorteningExpansion(
        val expanded: String,
        val cost: Float,
        val transformationType: String
    )

    // Reusable auxiliary / verb shortening restorations (bidirectional expansions)
    private val SHORTENING_EXPANSIONS = mapOf(
        "kr" to listOf(ShorteningExpansion("kar", 0.15f, "AUX_SHORTENING")),
        "krn" to listOf(ShorteningExpansion("karn", 0.2f, "AUX_SHORTENING")),
        "krna" to listOf(ShorteningExpansion("karna", 0.15f, "AUX_SHORTENING")),
        "krne" to listOf(ShorteningExpansion("karne", 0.15f, "AUX_SHORTENING")),
        "krta" to listOf(ShorteningExpansion("karta", 0.15f, "AUX_SHORTENING")),
        "krti" to listOf(ShorteningExpansion("karti", 0.15f, "AUX_SHORTENING")),
        "krte" to listOf(ShorteningExpansion("karte", 0.15f, "AUX_SHORTENING")),
        "krke" to listOf(ShorteningExpansion("karke", 0.15f, "AUX_SHORTENING")),
        "krega" to listOf(ShorteningExpansion("karega", 0.15f, "AUX_SHORTENING")),
        "kregi" to listOf(ShorteningExpansion("karegi", 0.15f, "AUX_SHORTENING")),
        "krdo" to listOf(
            ShorteningExpansion("kardo", 0.15f, "AUX_SHORTENING"),
            ShorteningExpansion("kar do", 0.25f, "AUX_SHORTENING")
        ),
        "krde" to listOf(
            ShorteningExpansion("karde", 0.15f, "AUX_SHORTENING"),
            ShorteningExpansion("kar de", 0.25f, "AUX_SHORTENING")
        ),
        "krdia" to listOf(
            ShorteningExpansion("kardiya", 0.15f, "AUX_SHORTENING"),
            ShorteningExpansion("kar diya", 0.25f, "AUX_SHORTENING")
        ),
        "rha" to listOf(ShorteningExpansion("raha", 0.15f, "AUX_SHORTENING")),
        "rhi" to listOf(ShorteningExpansion("rahi", 0.15f, "AUX_SHORTENING")),
        "rhe" to listOf(ShorteningExpansion("rahe", 0.15f, "AUX_SHORTENING")),
        "nhi" to listOf(
            ShorteningExpansion("nahi", 0.15f, "AUX_SHORTENING"),
            ShorteningExpansion("nahin", 0.25f, "AUX_SHORTENING")
        ),
        "nai" to listOf(
            ShorteningExpansion("nahin", 0.25f, "AUX_SHORTENING"),
            ShorteningExpansion("nahi", 0.2f, "AUX_SHORTENING")
        ),
        "pta" to listOf(ShorteningExpansion("pata", 0.15f, "AUX_SHORTENING")),
        "mje" to listOf(ShorteningExpansion("mujhe", 0.2f, "AUX_SHORTENING")),
        "muje" to listOf(ShorteningExpansion("mujhe", 0.15f, "AUX_SHORTENING")),
        "tuje" to listOf(ShorteningExpansion("tujhe", 0.15f, "AUX_SHORTENING")),
        "kyu" to listOf(
            ShorteningExpansion("kyun", 0.15f, "AUX_SHORTENING"),
            ShorteningExpansion("kyon", 0.2f, "AUX_SHORTENING")
        ),
        "smjh" to listOf(ShorteningExpansion("samajh", 0.2f, "AUX_SHORTENING")),
        "smjha" to listOf(
            ShorteningExpansion("samjha", 0.15f, "AUX_SHORTENING"),
            ShorteningExpansion("samajha", 0.2f, "AUX_SHORTENING")
        ),
        "smjhi" to listOf(
            ShorteningExpansion("samjhi", 0.15f, "AUX_SHORTENING"),
            ShorteningExpansion("samajhi", 0.2f, "AUX_SHORTENING")
        ),
        "smjho" to listOf(
            ShorteningExpansion("samjho", 0.15f, "AUX_SHORTENING"),
            ShorteningExpansion("samajho", 0.2f, "AUX_SHORTENING")
        ),
        "mtlb" to listOf(ShorteningExpansion("matlab", 0.2f, "AUX_SHORTENING")),
        "bht" to listOf(
            ShorteningExpansion("bahut", 0.2f, "AUX_SHORTENING"),
            ShorteningExpansion("bhut", 0.15f, "AUX_SHORTENING")
        ),
        "bhut" to listOf(ShorteningExpansion("bahut", 0.15f, "AUX_SHORTENING")),
        "thk" to listOf(
            ShorteningExpansion("theek", 0.2f, "AUX_SHORTENING"),
            ShorteningExpansion("thik", 0.15f, "AUX_SHORTENING")
        ),
        "chl" to listOf(ShorteningExpansion("chal", 0.15f, "AUX_SHORTENING")),
        "chlo" to listOf(ShorteningExpansion("chalo", 0.15f, "AUX_SHORTENING")),
        "chlte" to listOf(ShorteningExpansion("chalte", 0.15f, "AUX_SHORTENING")),
        "bta" to listOf(ShorteningExpansion("bata", 0.15f, "AUX_SHORTENING")),
        "btao" to listOf(ShorteningExpansion("batao", 0.15f, "AUX_SHORTENING")),
        "btaya" to listOf(ShorteningExpansion("bataya", 0.15f, "AUX_SHORTENING")),
        "btade" to listOf(
            ShorteningExpansion("batade", 0.15f, "AUX_SHORTENING"),
            ShorteningExpansion("bata de", 0.25f, "AUX_SHORTENING")
        ),
        "gya" to listOf(ShorteningExpansion("gaya", 0.15f, "AUX_SHORTENING")),
        "gyi" to listOf(
            ShorteningExpansion("gayi", 0.15f, "AUX_SHORTENING"),
            ShorteningExpansion("gai", 0.2f, "AUX_SHORTENING")
        ),
        "dkh" to listOf(ShorteningExpansion("dekh", 0.15f, "AUX_SHORTENING")),
        "dkhna" to listOf(ShorteningExpansion("dekhna", 0.15f, "AUX_SHORTENING")),
        "hogya" to listOf(
            ShorteningExpansion("hogaya", 0.15f, "AUX_SHORTENING"),
            ShorteningExpansion("ho gaya", 0.25f, "AUX_SHORTENING")
        ),
        "hogyi" to listOf(
            ShorteningExpansion("hogayi", 0.15f, "AUX_SHORTENING"),
            ShorteningExpansion("ho gayi", 0.25f, "AUX_SHORTENING")
        ),
        "horha" to listOf(ShorteningExpansion("ho raha", 0.2f, "AUX_SHORTENING")),
        "kuchnhi" to listOf(
            ShorteningExpansion("kuch nahi", 0.2f, "AUX_SHORTENING"),
            ShorteningExpansion("kuch nahin", 0.25f, "AUX_SHORTENING")
        ),
        "kyahua" to listOf(ShorteningExpansion("kya hua", 0.2f, "AUX_SHORTENING")),
        "aajao" to listOf(ShorteningExpansion("aa jao", 0.2f, "AUX_SHORTENING")),
        "chaljao" to listOf(ShorteningExpansion("chal jao", 0.2f, "AUX_SHORTENING")),
        "dekhlo" to listOf(ShorteningExpansion("dekh lo", 0.2f, "AUX_SHORTENING")),
        "lejao" to listOf(ShorteningExpansion("le jao", 0.2f, "AUX_SHORTENING")),
        "dekhle" to listOf(ShorteningExpansion("dekh le", 0.2f, "AUX_SHORTENING")),
        "nikalja" to listOf(ShorteningExpansion("nikal ja", 0.2f, "AUX_SHORTENING")),
        "dedo" to listOf(ShorteningExpansion("de do", 0.2f, "AUX_SHORTENING")),
        "lelo" to listOf(ShorteningExpansion("le lo", 0.2f, "AUX_SHORTENING")),
        "krege" to listOf(ShorteningExpansion("karege", 0.15f, "AUX_SHORTENING")),
        "kro" to listOf(ShorteningExpansion("karo", 0.15f, "AUX_SHORTENING"))
    )

    private val AA_A_VARIATION = Pattern.compile("aa")
    private val A_AA_VARIATION = Pattern.compile("(?<![a])a(?![aeiou])")
    private val EE_I_VARIATION = Pattern.compile("ee")
    private val I_EE_VARIATION = Pattern.compile("(?<![aeiou])i(?![aeiou])")
    private val CONSONANT_CLUSTER = Pattern.compile("([bcdfghjklmnpqrstvwxyz]{3,})")

    private val ASPIRATION_PAIRS = listOf(
        Pair("kh", "k"), Pair("gh", "g"), Pair("ch", "c"), Pair("jh", "j"),
        Pair("th", "t"), Pair("dh", "d"), Pair("ph", "p"), Pair("bh", "b"),
        Pair("sh", "s")
    )

    internal fun visitShortenings(input: String, emit: (String, Float) -> Unit) {
        for (entry in SHORTENING_EXPANSIONS[input].orEmpty()) emit(entry.expanded, entry.cost)
    }

    /**
     * Generate colloquial variant hypotheses from raw Roman input.
     */
    fun generate(rawRoman: String): List<ColloquialHypothesis> {
        val raw = rawRoman.trim().lowercase()
        if (raw.length < 2) return emptyList()

        val hypotheses = mutableListOf<ColloquialHypothesis>()
        val seen = mutableSetOf(raw)

        fun addHypothesis(variant: String, transformType: String, cost: Float) {
            val v = variant.trim().lowercase()
            if (v.isNotEmpty() && v !in seen && hypotheses.size < MAX_HYPOTHESES) {
                seen.add(v)
                hypotheses.add(
                    ColloquialHypothesis(
                        rawRoman = raw,
                        variantRoman = v,
                        transformationType = transformType,
                        cost = cost
                    )
                )
            }
        }

        // Family 1: Direct shortening expansion lookup
        val expansions = SHORTENING_EXPANSIONS[raw]
        if (expansions != null) {
            for (exp in expansions) {
                addHypothesis(exp.expanded, exp.transformationType, exp.cost)
            }
        }

        // Family 2: aa/a variation
        if (raw.contains("aa")) {
            val collapsed = AA_A_VARIATION.matcher(raw).replaceFirst("a")
            addHypothesis(collapsed, "AA_TO_A_VARIATION", 0.25f)
        } else {
            val matcher = A_AA_VARIATION.matcher(raw)
            var count = 0
            while (matcher.find() && count < 2) {
                val start = matcher.start()
                val end = matcher.end()
                val expanded = raw.substring(0, start) + "aa" + raw.substring(end)
                addHypothesis(expanded, "A_TO_AA_VARIATION", 0.35f)
                count++
            }
        }

        // Family 3: ee/i variation
        if (raw.contains("ee")) {
            val collapsed = EE_I_VARIATION.matcher(raw).replaceFirst("i")
            addHypothesis(collapsed, "EE_TO_I_VARIATION", 0.25f)
        } else if (raw.contains("i") && raw.length > 3) {
            val matcher = I_EE_VARIATION.matcher(raw)
            if (matcher.find()) {
                val start = matcher.start()
                val end = matcher.end()
                val expanded = raw.substring(0, start) + "ee" + raw.substring(end)
                addHypothesis(expanded, "I_TO_EE_VARIATION", 0.35f)
            }
        }

        // Family 4: Aspiration variation (adding/dropping 'h')
        for ((aspirated, unaspirated) in ASPIRATION_PAIRS) {
            if (raw.contains(aspirated)) {
                val variant = raw.replaceFirst(aspirated, unaspirated)
                addHypothesis(variant, "ASPIRATION_DROP", 0.3f)
            }
            if (raw.contains(unaspirated) && !raw.contains(aspirated)) {
                val idx = raw.indexOf(unaspirated)
                if (idx >= 0 && (idx + unaspirated.length >= raw.length || raw[idx + unaspirated.length] != 'h')) {
                    val variant = raw.substring(0, idx) + aspirated + raw.substring(idx + unaspirated.length)
                    addHypothesis(variant, "ASPIRATION_ADD", 0.35f)
                }
            }
        }

        // Family 5: Schwa insertion for dense consonant clusters
        val clusterMatcher = CONSONANT_CLUSTER.matcher(raw)
        if (clusterMatcher.find() && raw.length >= 3) {
            val cluster = clusterMatcher.group(1)
            val start = clusterMatcher.start()
            val end = clusterMatcher.end()
            if (cluster != null && cluster.length >= 3) {
                val expanded = raw.substring(0, start) + cluster[0] + "a" + cluster.substring(1) +
                        (if (end < raw.length) raw.substring(end) else "")
                if (expanded.length <= raw.length + 2) {
                    addHypothesis(expanded, "SCHWA_INSERTION", 0.3f)
                }
            }
        }

        return hypotheses
    }
}

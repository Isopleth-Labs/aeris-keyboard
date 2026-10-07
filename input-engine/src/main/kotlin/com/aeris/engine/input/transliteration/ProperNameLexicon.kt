package com.aeris.engine.input.transliteration

/**
 * Proper Name Lexicon — HINDI_DECODER_V2 Component 3.
 *
 * Named entity channel for Indian person names, city names, and
 * culturally significant proper nouns that require exact Devanagari rendering.
 *
 * These entries often fail in general transliteration because:
 * - Names have non-standard phonological patterns ("Amit" → "अमित", not "अमिट")
 * - Places have established spellings ("Mumbai" → "मुंबई", "Pune" → "पुणे")
 * - Cultural terms have canonical forms ("Diwali" → "दिवाली", "Holi" → "होली")
 *
 * Design Constraints:
 * 1. All entries tagged with [CandidateSource.PROPER_NAME] provenance.
 * 2. Names receive a prior bonus in [ContextualHindiRanker] scoring.
 * 3. Compact in-memory hash lookup — no disk I/O at query time.
 * 4. Immutable, thread-safe.
 * 5. Provenance: AERIS_EXTENSION (curated by Aeris team).
 */
class ProperNameLexicon private constructor(
    private val nameMap: Map<String, List<String>>
) {

    /**
     * Find proper name candidates for a Roman input.
     *
     * @param romanInput Lowercase, trimmed Roman input.
     * @return List of canonical Devanagari name forms, or empty if no match.
     */
    fun findNames(romanInput: String): List<String> {
        return nameMap[romanInput] ?: emptyList()
    }

    /** Number of distinct Roman keys in the lexicon. */
    val size: Int get() = nameMap.size

    companion object {

        /**
         * Build a proper name lexicon from a map of roman → devanagari names.
         */
        fun build(entries: Map<String, List<String>>): ProperNameLexicon {
            return ProperNameLexicon(entries)
        }

        /**
         * Bootstrap proper name lexicon with common Indian names, cities,
         * and culturally significant terms.
         *
         * Source: Curated from publicly available Census name frequency data
         * and official city name transliterations. Tagged as AERIS_EXTENSION provenance.
         */
        fun bootstrapHindi(): ProperNameLexicon {
            val entries = mapOf(
                // ── Common Male Names ─────────────────────────────
                "amit" to listOf("अमित"),
                "rahul" to listOf("राहुल"),
                "suresh" to listOf("सुरेश"),
                "rajesh" to listOf("राजेश"),
                "mukesh" to listOf("मुकेश"),
                "vikram" to listOf("विक्रम"),
                "arun" to listOf("अरुण"),
                "vijay" to listOf("विजय"),
                "ajay" to listOf("अजय"),
                "sanjay" to listOf("संजय"),
                "manoj" to listOf("मनोज"),
                "deepak" to listOf("दीपक"),
                "ravi" to listOf("रवि"),
                "sunil" to listOf("सुनील"),
                "anil" to listOf("अनिल"),
                "ram" to listOf("राम"),
                "shyam" to listOf("श्याम"),
                "mohan" to listOf("मोहन"),
                "rohan" to listOf("रोहन"),
                "arjun" to listOf("अर्जुन"),
                "karan" to listOf("करण"),
                "sachin" to listOf("सचिन"),
                "nitin" to listOf("नितिन"),
                "varun" to listOf("वरुण"),
                "gaurav" to listOf("गौरव"),
                "prashant" to listOf("प्रशांत"),
                "anand" to listOf("आनंद"),
                "vishal" to listOf("विशाल"),
                "ashok" to listOf("अशोक"),
                "dinesh" to listOf("दिनेश"),
                "naresh" to listOf("नरेश"),
                "pankaj" to listOf("पंकज"),
                "sandeep" to listOf("संदीप"),
                "harish" to listOf("हरीश"),
                "rakesh" to listOf("राकेश"),

                // ── Common Female Names ───────────────────────────
                "priya" to listOf("प्रिया"),
                "pooja" to listOf("पूजा"),
                "neha" to listOf("नेहा"),
                "sunita" to listOf("सुनीता"),
                "anita" to listOf("अनीता"),
                "rekha" to listOf("रेखा"),
                "sita" to listOf("सीता"),
                "geeta" to listOf("गीता"),
                "meera" to listOf("मीरा"),
                "kavita" to listOf("कविता"),
                "seema" to listOf("सीमा"),
                "ritu" to listOf("रितु"),
                "divya" to listOf("दिव्या"),
                "nisha" to listOf("निशा"),
                "asha" to listOf("आशा"),
                "lata" to listOf("लता"),
                "mamta" to listOf("ममता"),
                "jyoti" to listOf("ज्योति"),
                "swati" to listOf("स्वाति"),
                "shweta" to listOf("श्वेता"),
                "anjali" to listOf("अंजलि"),
                "kajal" to listOf("काजल"),

                // ── Major Cities & Centers ─────────────────────────
                "delhi" to listOf("दिल्ली"),
                "mumbai" to listOf("मुंबई"),
                "kolkata" to listOf("कोलकाता"),
                "chennai" to listOf("चेन्नई"),
                "bangalore" to listOf("बेंगलुरु", "बैंगलोर"),
                "bengaluru" to listOf("बेंगलुरु"),
                "hyderabad" to listOf("हैदराबाद"),
                "pune" to listOf("पुणे"),
                "ahmedabad" to listOf("अहमदाबाद"),
                "jaipur" to listOf("जयपुर"),
                "lucknow" to listOf("लखनऊ"),
                "kanpur" to listOf("कानपुर"),
                "nagpur" to listOf("नागपुर"),
                "patna" to listOf("पटना"),
                "bhopal" to listOf("भोपाल"),
                "varanasi" to listOf("वाराणसी"),
                "dehradun" to listOf("देहरादून"),
                "amritsar" to listOf("अमृतसर"),
                "chandigarh" to listOf("चंडीगढ़"),
                "guwahati" to listOf("गुवाहाटी"),
                "bhubaneswar" to listOf("भुवनेश्वर"),
                "thiruvananthapuram" to listOf("तिरुवनंतपुरम"),
                "ranchi" to listOf("राँची"),
                "shillong" to listOf("शिलांग"),
                "gangtok" to listOf("गंगटोक"),
                "itanagar" to listOf("ईटानगर"),
                "agartala" to listOf("अगरतला"),
                "imphal" to listOf("इम्फाल"),
                "aizawl" to listOf("आइज़ोल"),
                "panaji" to listOf("पणजी"),
                "puducherry" to listOf("पुदुचेरी"),
                "haridwar" to listOf("हरिद्वार"),
                "rishikesh" to listOf("ऋषिकेश"),
                "kedarnath" to listOf("केदारनाथ"),
                "badrinath" to listOf("बद्रीनाथ"),
                "prayagraj" to listOf("प्रयागराज"),
                "ayodhya" to listOf("अयोध्या"),
                "mathura" to listOf("मथुरा"),
                "vrindavan" to listOf("वृन्दावन"),
                "tirupati" to listOf("तिरुपति"),
                "madurai" to listOf("मदुरै"),
                "rameshwaram" to listOf("रामेश्वरम"),
                "kanyakumari" to listOf("कन्याकुमारी"),
                "agra" to listOf("आगरा"),
                "surat" to listOf("सूरत"),
                "indore" to listOf("इंदौर"),
                "noida" to listOf("नोएडा"),
                "gurgaon" to listOf("गुरुग्राम", "गुड़गाँव"),

                // ── States ───────────────────────────────────────
                "rajasthan" to listOf("राजस्थान"),
                "maharashtra" to listOf("महाराष्ट्र"),
                "gujarat" to listOf("गुजरात"),
                "bihar" to listOf("बिहार"),
                "karnataka" to listOf("कर्नाटक"),
                "kerala" to listOf("केरल"),
                "punjab" to listOf("पंजाब"),
                "haryana" to listOf("हरियाणा"),

                // ── Countries & Regions ──────────────────────────
                "bharat" to listOf("भारत"),
                "hindustan" to listOf("हिंदुस्तान"),
                "pakistan" to listOf("पाकिस्तान"),
                "america" to listOf("अमेरिका"),
                "china" to listOf("चीन"),
                "japan" to listOf("जापान"),
                "england" to listOf("इंग्लैंड"),

                // ── Cultural & Historical Figures ────────────────
                "chhatrapati" to listOf("छत्रपति"),
                "shivaji" to listOf("शिवाजी"),
                "maharana" to listOf("महाराणा"),
                "pratap" to listOf("प्रताप"),
                "chanakya" to listOf("चाणक्य"),
                "chandragupta" to listOf("चंद्रगुप्त"),
                "ashoka" to listOf("अशोक"),
                "kalidasa" to listOf("कालिदास"),
                "aryabhata" to listOf("आर्यभट"),
                "varahamihira" to listOf("वराहमिहिर"),
                "brahmagupta" to listOf("ब्रह्मगुप्त"),
                "sushruta" to listOf("सुश्रुत"),
                "charaka" to listOf("चरक"),
                "patanjali" to listOf("पतंजलि"),
                "bhaskara" to listOf("भास्कर"),
                "ramanujan" to listOf("रामानुजन"),
                "vivekananda" to listOf("विवेकानंद"),
                "aurobindo" to listOf("अरविंद"),

                // ── Cultural & Religious Terms ───────────────────
                "diwali" to listOf("दिवाली"),
                "holi" to listOf("होली"),
                "navratri" to listOf("नवरात्रि"),
                "dussehra" to listOf("दशहरा"),
                "raksha bandhan" to listOf("रक्षा बंधन"),
                "ganesh" to listOf("गणेश"),
                "krishna" to listOf("कृष्ण"),
                "shiva" to listOf("शिव"),
                "vishnu" to listOf("विष्णु"),
                "lakshmi" to listOf("लक्ष्मी"),
                "durga" to listOf("दुर्गा"),
                "hanuman" to listOf("हनुमान"),
                "ganga" to listOf("गंगा"),
                "yamuna" to listOf("यमुना"),
                "himalaya" to listOf("हिमालय"),

                // ── Common Surnames / Family Names ────────────────
                "sharma" to listOf("शर्मा"),
                "verma" to listOf("वर्मा"),
                "gupta" to listOf("गुप्ता"),
                "singh" to listOf("सिंह"),
                "kumar" to listOf("कुमार"),
                "jain" to listOf("जैन"),
                "joshi" to listOf("जोशी"),
                "pandey" to listOf("पांडेय"),
                "mishra" to listOf("मिश्रा"),
                "tiwari" to listOf("तिवारी"),
                "yadav" to listOf("यादव"),
                "chauhan" to listOf("चौहान"),
                "rajput" to listOf("राजपूत"),
                "dubey" to listOf("दुबे"),
                "srivastava" to listOf("श्रीवास्तव"),
                "agarwal" to listOf("अग्रवाल"),
                "saxena" to listOf("सक्सेना"),
                "kapoor" to listOf("कपूर"),
                "chopra" to listOf("चोपड़ा"),
                "malhotra" to listOf("मल्होत्रा"),

                // ── Political / Public Figures ───────────────────
                "modi" to listOf("मोदी"),
                "gandhi" to listOf("गांधी"),
                "nehru" to listOf("नेहरू"),
                "ambedkar" to listOf("अंबेडकर")
            )

            return ProperNameLexicon(entries)
        }
    }
}

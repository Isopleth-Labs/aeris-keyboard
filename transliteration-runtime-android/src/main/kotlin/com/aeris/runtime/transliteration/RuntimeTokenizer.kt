package com.aeris.runtime.transliteration

import java.text.Normalizer

/**
 * Standard runtime tokenizer contract for Aeris multilingual transliteration.
 */
interface RuntimeTokenizer {
    val name: String
    val vocabSize: Int
    val padTokenId: Int
    val bosTokenId: Int
    val eosTokenId: Int
    val unkTokenId: Int

    fun tokenIdFor(token: String): Int
    fun tokenForId(id: Int): String
    fun encode(text: String, maxLen: Int = 64): IntArray
    fun decode(tokenIds: List<Int>): String
    fun viramaTokenId(): Int
}

/**
 * Canonical 64-token Latin/ASCII source tokenizer.
 */
object AsciiRuntimeTokenizer : RuntimeTokenizer {
    override val name: String = "AerisStudentCharTokenizer_V1_Source"
    override val vocabSize: Int = 64
    override val padTokenId: Int = 0
    override val bosTokenId: Int = 1
    override val eosTokenId: Int = 2
    override val unkTokenId: Int = 3

    val vocab: List<String> by lazy {
        val base = mutableListOf("<pad>", "<s>", "</s>", "<unk>")
        for (c in 'a'..'z') base.add(c.toString())
        for (c in '0'..'9') base.add(c.toString())
        val punct = listOf(" ", "-", "'", ".", ",", "!", "?")
        for (p in punct) {
            if (!base.contains(p)) base.add(p)
        }
        while (base.size < 64) {
            base.add("<reserved_${base.size}>")
        }
        base.take(64)
    }

    private val tokenToId: Map<String, Int> by lazy {
        vocab.mapIndexed { idx, tok -> tok to idx }.toMap()
    }

    override fun tokenIdFor(token: String): Int = tokenToId[token] ?: unkTokenId
    override fun tokenForId(id: Int): String = if (id in vocab.indices) vocab[id] else "<unk>"

    override fun encode(text: String, maxLen: Int): IntArray {
        val norm = Normalizer.normalize(text.trim().lowercase(), Normalizer.Form.NFC)
        val ids = mutableListOf(bosTokenId)
        for (c in norm) {
            ids.add(tokenIdFor(c.toString()))
            if (ids.size >= maxLen - 1) break
        }
        ids.add(eosTokenId)
        return ids.toIntArray()
    }

    override fun decode(tokenIds: List<Int>): String {
        val sb = StringBuilder()
        for (id in tokenIds) {
            if (id == padTokenId || id == bosTokenId || id == eosTokenId || id == unkTokenId) continue
            val tok = tokenForId(id)
            if (!tok.startsWith("<reserved_")) sb.append(tok)
        }
        return Normalizer.normalize(sb.toString(), Normalizer.Form.NFC)
    }

    override fun viramaTokenId(): Int = -1
}

/**
 * Canonical 128-token Devanagari target tokenizer (Hindi & Marathi).
 */
object DevanagariRuntimeTokenizer : RuntimeTokenizer {
    override val name: String = "AerisStudentCharTokenizer_V1_Devanagari"
    override val vocabSize: Int = 128
    override val padTokenId: Int = 0
    override val bosTokenId: Int = 1
    override val eosTokenId: Int = 2
    override val unkTokenId: Int = 3

    val vocab: List<String> by lazy {
        val base = mutableListOf("<pad>", "<s>", "</s>", "<unk>")
        val chars = listOf(
            "अ", "आ", "इ", "ई", "उ", "ऊ", "ऋ", "ए", "ऐ", "ओ", "औ",
            "ऑ", "ऍ",
            "क", "ख", "ग", "घ", "ङ",
            "च", "छ", "ज", "झ", "ञ",
            "ट", "ठ", "ड", "ढ", "ण",
            "त", "थ", "द", "ध", "न",
            "प", "फ", "ब", "भ", "म",
            "य", "र", "ल", "व",
            "श", "ष", "स", "ह",
            "क़", "ख़", "ग़", "ज़", "ड़", "ढ़", "फ़", "य़", "ऩ", "ऴ", "ऱ",
            "ा", "ि", "ी", "ु", "ू", "ृ", "े", "ै", "ो", "ौ",
            "ॉ", "ॅ", "ॊ",
            "ं", "ः", "ँ", "्", "़", "ऽ",
            "ॐ", "ॠ", "ळ",
            "।", "॥", "-", "'", " ", ".", ",", "?", "!",
            "०", "१", "२", "३", "४", "५", "६", "७", "८", "९",
            "0", "1", "2", "3", "4", "5", "6", "7", "8", "9"
        )
        for (c in chars) {
            val norm = Normalizer.normalize(c, Normalizer.Form.NFC)
            if (!base.contains(norm)) base.add(norm)
        }
        while (base.size < 128) {
            base.add("<reserved_${base.size}>")
        }
        base.take(128)
    }

    private val tokenToId: Map<String, Int> by lazy {
        vocab.mapIndexed { idx, tok -> tok to idx }.toMap()
    }

    override fun tokenIdFor(token: String): Int {
        val norm = Normalizer.normalize(token, Normalizer.Form.NFC)
        return tokenToId[norm] ?: unkTokenId
    }

    override fun tokenForId(id: Int): String = if (id in vocab.indices) vocab[id] else "<unk>"

    override fun encode(text: String, maxLen: Int): IntArray {
        val norm = Normalizer.normalize(text.trim(), Normalizer.Form.NFC)
        val ids = mutableListOf(bosTokenId)
        for (c in norm) {
            ids.add(tokenIdFor(c.toString()))
            if (ids.size >= maxLen - 1) break
        }
        ids.add(eosTokenId)
        return ids.toIntArray()
    }

    override fun decode(tokenIds: List<Int>): String {
        val sb = StringBuilder()
        for (id in tokenIds) {
            if (id == padTokenId || id == bosTokenId || id == eosTokenId || id == unkTokenId) continue
            val tok = tokenForId(id)
            if (!tok.startsWith("<reserved_")) sb.append(tok)
        }
        return Normalizer.normalize(sb.toString(), Normalizer.Form.NFC)
    }

    override fun viramaTokenId(): Int = tokenIdFor("्")
}

/**
 * Canonical 128-token Gujarati target tokenizer.
 */
object GujaratiRuntimeTokenizer : RuntimeTokenizer {
    override val name: String = "AerisGujaratiStudentCharTokenizer_V1"
    override val vocabSize: Int = 128
    override val padTokenId: Int = 0
    override val bosTokenId: Int = 1
    override val eosTokenId: Int = 2
    override val unkTokenId: Int = 3

    val vocab: List<String> by lazy {
        val base = mutableListOf("<pad>", "<s>", "</s>", "<unk>")
        val chars = listOf(
            // Independent vowels
            "અ", "આ", "ઇ", "ઈ", "ઉ", "ઊ", "ઋ", "ૠ", "ઌ", "ૡ",
            "ઍ", "એ", "ઐ", "ઑ", "ઓ", "ઔ",
            // Consonants
            "ક", "ખ", "ગ", "ઘ", "ઙ",
            "ચ", "છ", "જ", "ઝ", "ઞ",
            "ટ", "ઠ", "ડ", "ઢ", "ણ",
            "ત", "થ", "દ", "ધ", "ન",
            "પ", "ફ", "બ", "ભ", "મ",
            "ય", "ર", "લ", "વ",
            "શ", "ષ", "સ", "હ", "ળ",
            // Matras / Vowel signs
            "ા", "િ", "ી", "ુ", "ૂ", "ૃ", "ૄ", "ૅ", "ે", "ૈ", "ૉ", "ો", "ૌ", "ૢ", "ૣ",
            // Signs
            "ં", "ઃ", "ઁ", "્", "઼", "ઽ",
            // Specials
            "ૐ", "૰", "૱",
            // Punctuation
            "।", "॥", "-", "'", " ", ".", ",", "?", "!",
            // Gujarati Digits
            "૦", "૧", "૨", "૩", "૪", "૫", "૬", "૭", "૮", "૯",
            // ASCII Digits
            "0", "1", "2", "3", "4", "5", "6", "7", "8", "9"
        )
        for (c in chars) {
            val norm = Normalizer.normalize(c, Normalizer.Form.NFC)
            if (!base.contains(norm)) base.add(norm)
        }
        while (base.size < 128) {
            base.add("<reserved_${base.size}>")
        }
        base.take(128)
    }

    private val tokenToId: Map<String, Int> by lazy {
        vocab.mapIndexed { idx, tok -> tok to idx }.toMap()
    }

    override fun tokenIdFor(token: String): Int {
        val norm = Normalizer.normalize(token, Normalizer.Form.NFC)
        return tokenToId[norm] ?: unkTokenId
    }

    override fun tokenForId(id: Int): String = if (id in vocab.indices) vocab[id] else "<unk>"

    override fun encode(text: String, maxLen: Int): IntArray {
        val norm = Normalizer.normalize(text.trim(), Normalizer.Form.NFC)
        val ids = mutableListOf(bosTokenId)
        for (c in norm) {
            ids.add(tokenIdFor(c.toString()))
            if (ids.size >= maxLen - 1) break
        }
        ids.add(eosTokenId)
        return ids.toIntArray()
    }

    override fun decode(tokenIds: List<Int>): String {
        val sb = StringBuilder()
        for (id in tokenIds) {
            if (id == padTokenId || id == bosTokenId || id == eosTokenId || id == unkTokenId) continue
            val tok = tokenForId(id)
            if (!tok.startsWith("<reserved_")) sb.append(tok)
        }
        return Normalizer.normalize(sb.toString(), Normalizer.Form.NFC)
    }

    override fun viramaTokenId(): Int = tokenIdFor("્")
}

/**
 * Canonical 128-token Gurmukhi target tokenizer (Punjabi).
 */
object GurmukhiRuntimeTokenizer : RuntimeTokenizer {
    override val name: String = "AerisPunjabiStudentCharTokenizer_V1"
    override val vocabSize: Int = 128
    override val padTokenId: Int = 0
    override val bosTokenId: Int = 1
    override val eosTokenId: Int = 2
    override val unkTokenId: Int = 3

    val vocab: List<String> by lazy {
        val base = mutableListOf("<pad>", "<s>", "</s>", "<unk>")
        val chars = listOf(
            // Independent vowels
            "ਅ", "ਆ", "ਇ", "ਈ", "ਉ", "ਊ", "ਏ", "ਐ", "ਓ", "ਔ",
            // Consonants
            "ਕ", "ਖ", "ਗ", "ਘ", "ਙ",
            "ਚ", "ਛ", "ਜ", "ਝ", "ਞ",
            "ਟ", "ਠ", "ਡ", "ਢ", "ਣ",
            "ਤ", "ਥ", "ਦ", "ਧ", "ਨ",
            "ਪ", "ਫ", "ਬ", "ਭ", "ਮ",
            "ਯ", "ਰ", "ਲ", "ਵ", "ਸ", "ਹ",
            "ੜ",
            // Matras / Vowel signs
            "ਾ", "ਿ", "ੀ", "ੁ", "ੂ", "ੇ", "ੈ", "ੋ", "ੌ",
            // Signs
            "ਂ", "ੰ", "ੱ", "਼", "੍", "ਃ",
            // Additional consonants & specials
            "ਸ਼", "ਖ਼", "ਗ਼", "ਜ਼", "ਫ਼", "ਲ਼",
            "ੳ", "ੲ", "ੴ",
            // Punctuation
            "।", "॥", "-", "'", " ", ".", ",", "?", "!",
            // Gurmukhi Digits
            "੦", "੧", "੨", "੩", "੪", "੫", "੬", "੭", "੮", "੯",
            // ASCII Digits
            "0", "1", "2", "3", "4", "5", "6", "7", "8", "9"
        )
        for (c in chars) {
            val norm = Normalizer.normalize(c, Normalizer.Form.NFC)
            if (!base.contains(norm)) base.add(norm)
        }
        while (base.size < 128) {
            base.add("<reserved_${base.size}>")
        }
        base.take(128)
    }

    private val tokenToId: Map<String, Int> by lazy {
        vocab.mapIndexed { idx, tok -> tok to idx }.toMap()
    }

    override fun tokenIdFor(token: String): Int {
        val norm = Normalizer.normalize(token, Normalizer.Form.NFC)
        return tokenToId[norm] ?: unkTokenId
    }

    override fun tokenForId(id: Int): String = if (id in vocab.indices) vocab[id] else "<unk>"

    override fun encode(text: String, maxLen: Int): IntArray {
        val norm = Normalizer.normalize(text.trim(), Normalizer.Form.NFC)
        val ids = mutableListOf(bosTokenId)
        for (c in norm) {
            ids.add(tokenIdFor(c.toString()))
            if (ids.size >= maxLen - 1) break
        }
        ids.add(eosTokenId)
        return ids.toIntArray()
    }

    override fun decode(tokenIds: List<Int>): String {
        val sb = StringBuilder()
        for (id in tokenIds) {
            if (id == padTokenId || id == bosTokenId || id == eosTokenId || id == unkTokenId) continue
            val tok = tokenForId(id)
            if (!tok.startsWith("<reserved_")) sb.append(tok)
        }
        return Normalizer.normalize(sb.toString(), Normalizer.Form.NFC)
    }

    override fun viramaTokenId(): Int = tokenIdFor("੍")
}

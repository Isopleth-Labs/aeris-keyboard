package com.aeris.tools.tokenizer

import com.aeris.tools.storage.AerisTokenizer
import com.aeris.tools.storage.TokenizedSequence
import java.security.MessageDigest
import java.text.Normalizer

object CanonicalGujaratiTokenizer : AerisTokenizer {
    override val name: String = "AerisGujaratiStudentCharTokenizer_V1"

    const val PAD_TOKEN_ID = 0
    const val BOS_TOKEN_ID = 1
    const val EOS_TOKEN_ID = 2
    const val UNK_TOKEN_ID = 3

    val targetVocab: List<String> by lazy {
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

    val sourceVocab: List<String> by lazy {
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

    private val targetMap: Map<String, Int> by lazy {
        targetVocab.mapIndexed { idx, tok -> tok to idx }.toMap()
    }

    private val sourceMap: Map<String, Int> by lazy {
        sourceVocab.mapIndexed { idx, tok -> tok to idx }.toMap()
    }

    val VIRAMA_TOKEN_ID: Int by lazy {
        val virama = Normalizer.normalize("્", Normalizer.Form.NFC)
        targetMap[virama] ?: error("Gujarati Virama (્) not found in target vocabulary")
    }

    override val hash: String by lazy {
        val content = (sourceVocab + targetVocab).joinToString("\n")
        val digest = MessageDigest.getInstance("SHA-256")
        digest.digest(content.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    override fun encodeSource(text: String, maxLen: Int): TokenizedSequence {
        val clean = text.trim().lowercase()
        val ids = mutableListOf<Int>()
        ids.add(BOS_TOKEN_ID)
        for (i in 0 until clean.length) {
            val ch = clean[i].toString()
            val id = sourceMap[ch] ?: UNK_TOKEN_ID
            ids.add(id)
        }
        ids.add(EOS_TOKEN_ID)

        val truncated = if (ids.size > maxLen) ids.take(maxLen - 1) + listOf(EOS_TOKEN_ID) else ids
        val padCount = maxOf(0, maxLen - truncated.size)
        val padded = truncated + List(padCount) { PAD_TOKEN_ID }
        val mask = truncated.map { 0.toByte() } + List(padCount) { 1.toByte() }

        return TokenizedSequence(
            tokenIds = padded,
            length = truncated.size,
            paddingMask = mask
        )
    }

    override fun encodeTarget(text: String, maxLen: Int): TokenizedSequence {
        val norm = Normalizer.normalize(text.trim(), Normalizer.Form.NFC)
        val ids = mutableListOf<Int>()
        ids.add(BOS_TOKEN_ID)

        var idx = 0
        while (idx < norm.length) {
            val codePoint = norm.codePointAt(idx)
            val charCount = Character.charCount(codePoint)
            val s = String(Character.toChars(codePoint))
            val id = targetMap[s] ?: UNK_TOKEN_ID
            ids.add(id)
            idx += charCount
        }
        ids.add(EOS_TOKEN_ID)

        val truncated = if (ids.size > maxLen) ids.take(maxLen - 1) + listOf(EOS_TOKEN_ID) else ids
        val padCount = maxOf(0, maxLen - truncated.size)
        val padded = truncated + List(padCount) { PAD_TOKEN_ID }
        val mask = truncated.map { 0.toByte() } + List(padCount) { 1.toByte() }

        return TokenizedSequence(
            tokenIds = padded,
            length = truncated.size,
            paddingMask = mask
        )
    }

    fun decodeTargetTokenIds(tokenIds: List<Int>): String {
        val sb = StringBuilder()
        for (id in tokenIds) {
            if (id == BOS_TOKEN_ID) continue
            if (id == EOS_TOKEN_ID || id == PAD_TOKEN_ID) break
            if (id in targetVocab.indices) {
                val tok = targetVocab[id]
                if (!tok.startsWith("<")) sb.append(tok)
            }
        }
        return sb.toString()
    }
}

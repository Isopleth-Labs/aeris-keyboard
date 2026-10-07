package com.aeris.engine.input.indic

/**
 * RemingtonUnicodeResolver
 *
 * Implements the audited stateful keystroke transformation pipeline for the
 * Remington GAIL Devanagari layout, resolving keystrokes into canonical Devanagari Unicode.
 *
 * Provenance Authority:
 * - Specification: SIL Global Remington GAIL 1.1 (keymanapp/keyboards, commit dd59433095d60ed30ca2104fc3afb44d3c28767e)
 * - License: MIT (SPDX: MIT)
 * - Government Usage Evidence: MP CPCT & CRPF HCM Official Recruitment Guidelines (GOVERNMENT_USAGE_REFERENCE)
 * - Classification:
 *   - Core keycap mapping: REFERENCE_IMPLEMENTATION
 *   - Mobile touch adaptation: PLATFORM_ADAPTATION
 *   - Dual reph/chhoti-i/decomposed nukta rules: AERIS_EXTENSION
 */
class RemingtonUnicodeResolver {

    data class ResolverAction(
        val charsToDeleteBeforeCursor: Int = 0,
        val textToCommit: String = ""
    )

    private var pendingChhotiI: Boolean = false
    private val composingBuffer = StringBuilder()

    fun reset() {
        pendingChhotiI = false
        composingBuffer.clear()
    }

    /**
     * Resolves a key tap (Devanagari touch key or ASCII hardware key) into an atomic commit action.
     */
    fun onKeyInput(input: String, textBeforeCursor: String = ""): ResolverAction {
        val token = normalizeInputToken(input)

        // 1. Backspace synchronization
        if (token == "\b") {
            if (pendingChhotiI) {
                pendingChhotiI = false
                return ResolverAction(0, "")
            }
            if (composingBuffer.isNotEmpty()) {
                composingBuffer.deleteCharAt(composingBuffer.length - 1)
            }
            return ResolverAction(1, "")
        }

        // 2. Chhoti-I ('ि' / 'f')
        if (token == "\u093F" || token == "f") {
            val baseText = if (composingBuffer.isNotEmpty()) composingBuffer.toString() else textBeforeCursor
            if (baseText.isNotEmpty() && isDevanagariConsonant(baseText.last())) {
                // Reference Remington GAIL behavior: typed after consonant
                composingBuffer.append("\u093F")
                return ResolverAction(charsToDeleteBeforeCursor = 0, textToCommit = "\u093F")
            }
            // Aeris Extension: typewriter muscle memory (typed before consonant)
            pendingChhotiI = true
            return ResolverAction(charsToDeleteBeforeCursor = 0, textToCommit = "")
        }

        // 3. Resolve pending Chhoti-I when base consonant arrives
        if (pendingChhotiI) {
            pendingChhotiI = false
            if (isDevanagariConsonantToken(token)) {
                composingBuffer.append(token)
                composingBuffer.append("\u093F")
                return ResolverAction(charsToDeleteBeforeCursor = 0, textToCommit = "$token\u093F")
            } else {
                composingBuffer.append("\u093F")
                composingBuffer.append(token)
                return ResolverAction(charsToDeleteBeforeCursor = 0, textToCommit = "\u093F$token")
            }
        }

        // 4. Standing Stem Completion via 'k' ('ा')
        // In Remington GAIL: half consonants end with halant (U+094D). 'k' removes halant to make it full.
        val baseText = if (composingBuffer.isNotEmpty()) composingBuffer.toString() else textBeforeCursor
        if ((token == "k" || token == "\u093E") && baseText.isNotEmpty()) {
            if (baseText.endsWith("\u094D")) {
                // Remove trailing halant from half consonant
                composingBuffer.setLength(composingBuffer.length.coerceAtLeast(1) - 1)
                return ResolverAction(charsToDeleteBeforeCursor = 1, textToCommit = "")
            }

            // Independent vowel synthesis: अ + k -> आ
            if (baseText.endsWith("\u0905")) {
                composingBuffer.setLength(composingBuffer.length.coerceAtLeast(1) - 1)
                composingBuffer.append("\u0906")
                return ResolverAction(charsToDeleteBeforeCursor = 1, textToCommit = "\u0906")
            }
        }

        // 5. Post-Consonant Matra / Vowel Syntheses from remington_gail.kmn
        if (baseText.isNotEmpty()) {
            val lastChar = baseText.last()

            // आ + s (े) -> ओ
            if (lastChar == '\u0906' && (token == "\u0947" || token == "s")) {
                composingBuffer.setLength(composingBuffer.length - 1)
                composingBuffer.append("\u0913")
                return ResolverAction(charsToDeleteBeforeCursor = 1, textToCommit = "\u0913")
            }

            // आ + S (ै) -> औ
            if (lastChar == '\u0906' && (token == "\u0948" || token == "S")) {
                composingBuffer.setLength(composingBuffer.length - 1)
                composingBuffer.append("\u0914")
                return ResolverAction(charsToDeleteBeforeCursor = 1, textToCommit = "\u0914")
            }

            // इ + Z (र्) -> ई
            if (lastChar == '\u0907' && (token == "\u0930\u094D" || token == "Z")) {
                composingBuffer.setLength(composingBuffer.length - 1)
                composingBuffer.append("\u0908")
                return ResolverAction(charsToDeleteBeforeCursor = 1, textToCommit = "\u0908")
            }

            // उ + q (ु) -> ऊ
            if (lastChar == '\u0909' && (token == "\u0941" || token == "q")) {
                composingBuffer.setLength(composingBuffer.length - 1)
                composingBuffer.append("\u090A")
                return ResolverAction(charsToDeleteBeforeCursor = 1, textToCommit = "\u090A")
            }

            // ए + s (े) -> ऐ
            if (lastChar == '\u090F' && (token == "\u0947" || token == "s")) {
                composingBuffer.setLength(composingBuffer.length - 1)
                composingBuffer.append("\u0910")
                return ResolverAction(charsToDeleteBeforeCursor = 1, textToCommit = "\u0910")
            }

            // ा + s (े) -> ो
            if (lastChar == '\u093E' && (token == "\u0947" || token == "s")) {
                composingBuffer.setLength(composingBuffer.length - 1)
                composingBuffer.append("\u094B")
                return ResolverAction(charsToDeleteBeforeCursor = 1, textToCommit = "\u094B")
            }

            // ा + S (ै) -> ौ
            if (lastChar == '\u093E' && (token == "\u0948" || token == "S")) {
                composingBuffer.setLength(composingBuffer.length - 1)
                composingBuffer.append("\u094C")
                return ResolverAction(charsToDeleteBeforeCursor = 1, textToCommit = "\u094C")
            }

            // ॅ + a (ं) -> ँ
            if (lastChar == '\u0945' && (token == "\u0902" || token == "a")) {
                composingBuffer.setLength(composingBuffer.length - 1)
                composingBuffer.append("\u0901")
                return ResolverAction(charsToDeleteBeforeCursor = 1, textToCommit = "\u0901")
            }

            // । + Shift+1 -> ॥
            if (lastChar == '\u0964' && (token == "\u0964" || token == "!")) {
                composingBuffer.setLength(composingBuffer.length - 1)
                composingBuffer.append("\u0965")
                return ResolverAction(charsToDeleteBeforeCursor = 1, textToCommit = "\u0965")
            }

            // Nukta application via backquote '`' or touch alternative '+'
            if (token == "`" || token == "\u093C" || token == "+") {
                val nuktaResult = resolveCanonicalNukta(lastChar)
                if (nuktaResult != null) {
                    composingBuffer.setLength(composingBuffer.length - 1)
                    composingBuffer.append(nuktaResult)
                    return ResolverAction(charsToDeleteBeforeCursor = 1, textToCommit = nuktaResult)
                }
            }
        }

        // 6. Reph 'Z' ('र्') in Remington GAIL: [SHIFT K_Z] > U+0930 U+094D
        // Typed before a consonant/conjunct (e.g. d + Z + e -> क + र् + म = कर्म)
        if (token == "Z" || token == "\u0930\u094D") {
            composingBuffer.append("\u0930\u094D")
            return ResolverAction(charsToDeleteBeforeCursor = 0, textToCommit = "\u0930\u094D")
        }

        // Standard commit
        composingBuffer.append(token)
        return ResolverAction(charsToDeleteBeforeCursor = 0, textToCommit = token)
    }

    /**
     * Resolves a full string of Remington GAIL keystrokes.
     */
    fun resolveKeystrokes(keystrokes: String): String {
        reset()
        val result = StringBuilder()
        for (ch in keystrokes) {
            val action = onKeyInput(ch.toString(), result.toString())
            if (action.charsToDeleteBeforeCursor > 0) {
                val deleteCount = action.charsToDeleteBeforeCursor.coerceAtMost(result.length)
                result.delete(result.length - deleteCount, result.length)
            }
            if (action.textToCommit.isNotEmpty()) {
                result.append(action.textToCommit)
            }
        }
        return result.toString()
    }

    private fun isDevanagariConsonant(c: Char): Boolean {
        return c in '\u0915'..'\u0939' || c in '\u0958'..'\u095F'
    }

    private fun isDevanagariConsonantToken(token: String): Boolean {
        if (token.isEmpty()) return false
        return isDevanagariConsonant(token.first())
    }

    private data class ClusterInfo(val length: Int)

    private fun findPrecedingConsonantCluster(text: String): ClusterInfo? {
        if (text.isEmpty()) return null

        val matras = "\u0902\u0903\u0901\u093E\u093F\u0940\u0941\u0942\u0943\u0947\u0948\u094B\u094C\u0945\u0949\u093C"
        var idx = text.length - 1

        while (idx >= 0 && matras.contains(text[idx])) {
            idx--
        }

        if (idx < 0) return null

        if (isDevanagariConsonant(text[idx])) {
            val clusterStartIndex = idx
            return ClusterInfo(length = text.length - clusterStartIndex)
        }

        return null
    }

    private fun resolveCanonicalNukta(c: Char): String? {
        return when (c) {
            '\u0915' -> "\u0915\u093C" // क़ (U+0915 U+093C)
            '\u092B' -> "\u092B\u093C" // फ़ (U+092B U+093C)
            '\u091C' -> "\u091C\u093C" // ज़ (U+091C U+093C)
            '\u0921' -> "\u0921\u093C" // ड़ (U+0921 U+093C)
            '\u0922' -> "\u0922\u093C" // ढ़ (U+0922 U+093C)
            '\u0916' -> "\u0916\u093C" // ख़ (U+0916 U+093C)
            '\u0917' -> "\u0917\u093C" // ग़ (U+0917 U+093C)
            else -> null
        }
    }

    private fun normalizeInputToken(input: String): String {
        if (input.length > 1) {
            return input
        }

        val ch = input.firstOrNull() ?: return ""
        return when (ch) {
            // Row 1 - Number Row
            '1' -> "1"
            '!' -> "\u0964"       // । (Purna Viram)
            '2' -> "2"
            '@' -> "/"
            '3' -> "3"
            '#' -> "\u0903"       // ः (Visarga)
            '4' -> "4"
            '$' -> "*"
            '5' -> "5"
            '%' -> "-"
            '6' -> "6"
            '^' -> "\u2018"       // ‘
            '7' -> "7"
            '&' -> "\u2019"       // ’
            '8' -> "8"
            '*' -> "\u0926\u094D\u0927" // द्ध
            '9' -> "9"
            '(' -> "\u0924\u094D\u0930" // त्र
            '0' -> "0"
            ')' -> "\u090B"       // ऋ
            '-' -> ";"
            '_' -> "."
            '=' -> "\u0943"       // ृ (vocalic r matra)
            '+' -> "\u094D"       // ् (Halant)

            // Row 2 - QWERTY
            'q' -> "\u0941"       // ु
            'Q' -> "\u092B"       // फ
            'w' -> "\u0942"       // ू
            'W' -> "\u0945"       // ॅ (candra e)
            'e' -> "\u092E"       // म
            'E' -> "\u092E\u094D" // म्
            'r' -> "\u0924"       // त
            'R' -> "\u0924\u094D" // त्
            't' -> "\u091C"       // ज
            'T' -> "\u091C\u094D" // ज्
            'y' -> "\u0932"       // ल
            'Y' -> "\u0932\u094D" // ल्
            'u' -> "\u0928"       // न
            'U' -> "\u0928\u094D" // न्
            'i' -> "\u092A"       // प
            'I' -> "\u092A\u094D" // प्
            'o' -> "\u0935"       // व
            'O' -> "\u0935\u094D" // व्
            'p' -> "\u091A"       // च
            'P' -> "\u091A\u094D" // च्
            '[' -> "\u0916\u094D" // ख्
            '{' -> "\u0915\u094D\u0937\u094D" // क्ष्
            ']' -> ","
            '}' -> "\u0926\u094D\u0935" // द्व

            // Row 3 - Home Row
            'a' -> "\u0902"       // ं
            'A' -> "\u093E"       // ा
            's' -> "\u0947"       // े
            'S' -> "\u0948"       // ै
            'd' -> "\u0915"       // क
            'D' -> "\u0915\u094D" // क्
            'f' -> "\u093F"       // ि
            'F' -> "\u0925\u094D" // थ्
            'g' -> "\u0939"       // ह
            'G' -> "\u0933"       // ळ
            'h' -> "\u0940"       // ी
            'H' -> "\u092D\u094D" // भ्
            'j' -> "\u0930"       // र
            'J' -> "\u0936\u094D\u0930" // श्र
            'k' -> "\u093E"       // ा
            'K' -> "\u091C\u094D\u091E" // ज्ञ
            'l' -> "\u0938"       // स
            'L' -> "\u0938\u094D" // स्
            ';' -> "\u092F"       // य
            ':' -> "\u0930\u0942" // रू
            '\'' -> "\u0936\u094D"// श्
            '"' -> "\u0937\u094D" // ष्

            // Row 4 - Bottom Row
            '`' -> "`"            // nukta trigger
            '~' -> "\u0926\u094D\u092F" // द्य
            'z' -> "\u094D\u0930" // rakar (् + र)
            'Z' -> "\u0930\u094D" // reph (र्)
            'x' -> "\u0917"       // ग
            'X' -> "\u0917\u094D" // ग्
            'c' -> "\u092C"       // ब
            'C' -> "\u092C\u094D" // ब्
            'v' -> "\u0905"       // अ
            'V' -> "\u091F"       // ट
            'b' -> "\u0907"       // इ
            'B' -> "\u0920"       // ठ
            'n' -> "\u0926"       // द
            'N' -> "\u091B"       // छ
            'm' -> "\u0909"       // उ
            'M' -> "\u0921"       // ड
            ',' -> "\u090F"       // ए
            '<' -> "\u0922"       // ढ
            '.' -> "\u0923\u094D" // ण्
            '>' -> "\u091D"       // झ
            '/' -> "\u0927\u094D" // ध्
            '?' -> "\u0918\u094D" // घ्

            else -> ch.toString()
        }
    }
}

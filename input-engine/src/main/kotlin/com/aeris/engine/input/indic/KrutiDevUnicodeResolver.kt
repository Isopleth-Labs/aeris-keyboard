package com.aeris.engine.input.indic

/**
 * KrutiDevUnicodeResolver
 *
 * Implements the empirical stateful keystroke transformation pipeline for KrutiDev typing muscle memory,
 * resolving legacy keystrokes directly into pure canonical Unicode Devanagari output.
 *
 * Provenance:
 * - Base mapping: LEGACY_BEHAVIOR_RECONSTRUCTION
 * - Mobile grid adaptation: PLATFORM_ADAPTATION
 * - Stateful resolution rules: AERIS_EXTENSION
 *
 * Sourced empirically from Himachal Pradesh Government eCabinet Reference Converter (KtoU.html / fontConverter.min.js)
 * and High Court of Judicature at Patna technical examination typing specifications.
 */
class KrutiDevUnicodeResolver {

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
     * Resolves a key tap (either Devanagari touch key or ASCII hardware key) into a commit action.
     */
    fun onKeyInput(input: String, textBeforeCursor: String = ""): ResolverAction {
        // 1. Normalize ASCII input to KrutiDev touch symbol if arriving from physical/hardware keyboard
        val token = normalizeInputToken(input)

        // 2. Handle Backspace notification to keep internal state synchronized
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

        // 3. Pre-consonant Chhoti-I ('ि' or 'f')
        if (token == "\u093F" || token == "f") {
            // Check if there is already a consonant before cursor (modern touch typing habit: consonant + ि)
            val baseText = if (composingBuffer.isNotEmpty()) composingBuffer.toString() else textBeforeCursor
            if (baseText.isNotEmpty() && isDevanagariConsonant(baseText.last())) {
                composingBuffer.append("\u093F")
                return ResolverAction(charsToDeleteBeforeCursor = 0, textToCommit = "\u093F")
            }
            // Traditional KrutiDev typewriter habit: tap ि before consonant
            pendingChhotiI = true
            return ResolverAction(charsToDeleteBeforeCursor = 0, textToCommit = "")
        }

        // 4. If pending Chhoti-I is active and a consonant or half-consonant arrives:
        if (pendingChhotiI) {
            if (token.endsWith("\u094D") && token.length > 1) {
                // Half-consonant in a conjunct (e.g. क् in क्ति): keep pendingChhotiI active for final consonant
                composingBuffer.append(token)
                return ResolverAction(charsToDeleteBeforeCursor = 0, textToCommit = token)
            } else if (isDevanagariConsonantToken(token)) {
                pendingChhotiI = false
                val commit = token + "\u093F"
                composingBuffer.append(commit)
                return ResolverAction(charsToDeleteBeforeCursor = 0, textToCommit = commit)
            } else {
                // Non-consonant cancels pending state
                pendingChhotiI = false
            }
        }

        // 5. Standing Stem Completion: user taps 'ा' (k / \u093E) after a half-consonant
        val currentContext = if (composingBuffer.isNotEmpty()) composingBuffer.toString() else textBeforeCursor
        if ((token == "\u093E" || token == "k") && currentContext.isNotEmpty() && currentContext.endsWith("\u094D")) {
            // Check independent vowels first: अ + k -> आ
            if (currentContext.endsWith("\u0905")) {
                composingBuffer.deleteCharAt(composingBuffer.length - 1)
                composingBuffer.append("\u0906")
                return ResolverAction(charsToDeleteBeforeCursor = 1, textToCommit = "\u0906")
            }
            // Half-consonant + standing stem -> completes half-consonant into full consonant
            // By deleting the trailing virama (\u094D)
            if (composingBuffer.isNotEmpty() && composingBuffer.endsWith("\u094D")) {
                composingBuffer.deleteCharAt(composingBuffer.length - 1)
            }
            return ResolverAction(charsToDeleteBeforeCursor = 1, textToCommit = "")
        }

        // 6. Independent Vowel Combinations:
        // अ + ा -> आ
        if ((token == "\u093E" || token == "k") && currentContext.endsWith("\u0905")) {
            if (composingBuffer.isNotEmpty()) composingBuffer.deleteCharAt(composingBuffer.length - 1)
            composingBuffer.append("\u0906")
            return ResolverAction(charsToDeleteBeforeCursor = 1, textToCommit = "\u0906")
        }
        // आ + े (s) -> ओ
        if ((token == "\u0947" || token == "s") && currentContext.endsWith("\u0906")) {
            if (composingBuffer.isNotEmpty()) composingBuffer.deleteCharAt(composingBuffer.length - 1)
            composingBuffer.append("\u0913")
            return ResolverAction(charsToDeleteBeforeCursor = 1, textToCommit = "\u0913")
        }
        // आ + ै (S) -> औ
        if ((token == "\u0948" || token == "S") && currentContext.endsWith("\u0906")) {
            if (composingBuffer.isNotEmpty()) composingBuffer.deleteCharAt(composingBuffer.length - 1)
            composingBuffer.append("\u0914")
            return ResolverAction(charsToDeleteBeforeCursor = 1, textToCommit = "\u0914")
        }
        // इ + र् (Z) -> ई
        if ((token == "\u0930\u094D" || token == "Z") && currentContext.endsWith("\u0907")) {
            if (composingBuffer.isNotEmpty()) composingBuffer.deleteCharAt(composingBuffer.length - 1)
            composingBuffer.append("\u0908")
            return ResolverAction(charsToDeleteBeforeCursor = 1, textToCommit = "\u0908")
        }
        // ए + े (s) -> ऐ
        if ((token == "\u0947" || token == "s") && currentContext.endsWith("\u090F")) {
            if (composingBuffer.isNotEmpty()) composingBuffer.deleteCharAt(composingBuffer.length - 1)
            composingBuffer.append("\u0910")
            return ResolverAction(charsToDeleteBeforeCursor = 1, textToCommit = "\u0910")
        }

        // 7. Trailing Reph Repositioning ('र्' / 'Z')
        if (token == "\u0930\u094D" || token == "Z") {
            if (currentContext.isNotEmpty()) {
                val clusterInfo = findPrecedingConsonantCluster(currentContext)
                if (clusterInfo != null) {
                    val clusterLength = clusterInfo.length
                    val clusterText = currentContext.substring(currentContext.length - clusterLength)
                    val transformed = "\u0930\u094D$clusterText"

                    if (composingBuffer.length >= clusterLength) {
                        composingBuffer.delete(composingBuffer.length - clusterLength, composingBuffer.length)
                        composingBuffer.append(transformed)
                    }

                    return ResolverAction(
                        charsToDeleteBeforeCursor = clusterLength,
                        textToCommit = transformed
                    )
                }
            }
            // Fallback: standalone reph
            composingBuffer.append("\u0930\u094D")
            return ResolverAction(0, "\u0930\u094D")
        }

        // 8. Nukta Composition ('+' / '़')
        if (token == "\u093C" || token == "+") {
            if (currentContext.isNotEmpty()) {
                val lastChar = currentContext.last()
                val decomposedNukta = when (lastChar) {
                    '\u0915' -> "\u0915\u093C" // क़
                    '\u0916' -> "\u0916\u093C" // ख़
                    '\u0917' -> "\u0917\u093C" // ग़
                    '\u091C' -> "\u091C\u093C" // ज़
                    '\u0921' -> "\u0921\u093C" // ड़
                    '\u0922' -> "\u0922\u093C" // ढ़
                    '\u092B' -> "\u092B\u093C" // फ़
                    '\u092F' -> "\u092F\u093C" // य़
                    else -> null
                }
                if (decomposedNukta != null) {
                    if (composingBuffer.isNotEmpty()) composingBuffer.deleteCharAt(composingBuffer.length - 1)
                    composingBuffer.append(decomposedNukta)
                    return ResolverAction(charsToDeleteBeforeCursor = 1, textToCommit = decomposedNukta)
                }
            }
            composingBuffer.append("\u093C")
            return ResolverAction(0, "\u093C")
        }

        // 9. Standard Commit
        composingBuffer.append(token)
        return ResolverAction(charsToDeleteBeforeCursor = 0, textToCommit = token)
    }

    /**
     * Resolves a full string of legacy ASCII keystrokes (e.g. for testing or external physical keyboards).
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
        val first = token.first()
        return isDevanagariConsonant(first)
    }

    private data class ClusterInfo(val length: Int)

    private fun findPrecedingConsonantCluster(text: String): ClusterInfo? {
        if (text.isEmpty()) return null

        val matras = "\u0902\u0903\u0901\u093E\u093F\u0940\u0941\u0942\u0943\u0947\u0948\u094B\u094C\u0945\u0949\u093C"
        var idx = text.length - 1

        // Skip any trailing matras/anusvara
        while (idx >= 0 && matras.contains(text[idx])) {
            idx--
        }

        if (idx < 0) return null

        // Expect consonant at idx
        if (isDevanagariConsonant(text[idx])) {
            val clusterStartIndex = idx
            return ClusterInfo(length = text.length - clusterStartIndex)
        }

        return null
    }

    private fun normalizeInputToken(input: String): String {
        // If length > 1 and not ASCII escape, return directly
        if (input.length > 1 && input != "f=" && input != "=k") {
            return input
        }

        val ch = input.firstOrNull() ?: return ""
        return when (ch) {
            // Lowercase ASCII -> KrutiDev Devanagari
            'a' -> "\u0902"       // Anusvara
            'b' -> "\u0907"       // Vowel I
            'c' -> "\u092C"       // Ba
            'd' -> "\u0915"       // Ka
            'e' -> "\u092E"       // Ma
            'f' -> "\u093F"       // Matra Chhoti I
            'g' -> "\u0939"       // Ha
            'h' -> "\u0940"       // Matra Badi I
            'i' -> "\u092A"       // Pa
            'j' -> "\u0930"       // Ra
            'k' -> "\u093E"       // Matra Aa / Standing stem
            'l' -> "\u0938"       // Sa
            'm' -> "\u0909"       // Vowel U
            'n' -> "\u0926"       // Da
            'o' -> "\u0935"       // Va
            'p' -> "\u091A"       // Cha
            'q' -> "\u0941"       // Matra Chhota U
            'r' -> "\u0924"       // Ta
            's' -> "\u0947"       // Matra E
            't' -> "\u091C"       // Ja
            'u' -> "\u0928"       // Na
            'v' -> "\u0905"       // Vowel A
            'w' -> "\u0942"       // Matra Bada U
            'x' -> "\u0917"       // Ga
            'y' -> "\u0932"       // La
            'z' -> "\u094D\u0930" // Subjoined Rakar

            // Uppercase ASCII -> KrutiDev Devanagari
            'A' -> "\u0964"       // Danda ।
            'B' -> "\u0920"       // Ttha
            'C' -> "\u092C\u094D" // Half Ba
            'D' -> "\u0915\u094D" // Half Ka
            'E' -> "\u092E\u094D" // Half Ma
            'F' -> "\u0925\u094D" // Half Tha
            'G' -> "\u0933"       // Lla
            'H' -> "\u092D\u094D" // Half Bha
            'I' -> "\u092A\u094D" // Half Pa
            'J' -> "\u0936\u094D\u0930" // Shra
            'K' -> "\u091C\u094D\u091E" // Jnya (Gya)
            'L' -> "\u0938\u094D" // Half Sa
            'M' -> "\u0921"       // Dda
            'N' -> "\u091B"       // Chha
            'O' -> "\u0935\u094D" // Half Va
            'P' -> "\u091A\u094D" // Half Cha
            'Q' -> "\u092B"       // Pha
            'R' -> "\u0924\u094D" // Half Ta
            'S' -> "\u0948"       // Matra Ai
            'T' -> "\u091C\u094D" // Half Ja
            'U' -> "\u0928\u094D" // Half Na
            'V' -> "\u091F"       // Tta
            'W' -> "\u0945"       // Chandra E
            'X' -> "\u0917\u094D" // Half Ga
            'Y' -> "\u0932\u094D" // Half La
            'Z' -> "\u0930\u094D" // Reph

            // Punctuation & Symbols
            '[' -> "\u0916\u094D" // Half Kha
            '{' -> "\u0915\u094D\u0937\u094D" // Half Ksha
            ']' -> ","
            '}' -> "\u0926\u094D\u0935" // Dva
            ';' -> "\u092F"       // Ya
            ':' -> "\u0930\u0942" // Ruu
            '\'' -> "\u0936\u094D" // Half Sha
            '"' -> "\u0937\u094D" // Half Shha
            ',' -> "\u090F"       // Vowel E
            '<' -> "\u0922"       // Ddha
            '.' -> "\u0923\u094D" // Half Nna
            '>' -> "\u091D"       // Jha
            '/' -> "\u0927\u094D" // Half Dha
            '?' -> "\u0918\u094D" // Half Gha
            '=' -> "\u0924\u094D\u0930" // Tra
            '+' -> "\u093C"       // Nukta
            '#' -> "\u0930\u0941" // Ru
            '%' -> "\u0903"       // Visarga
            ')' -> "\u0926\u094D\u0927" // Ddha conjunct (द्ध)
            '`' -> "\u0943"       // Matra Vocalic R
            '_' -> "\u090B"       // Vowel Vocalic R
            '\u00A1' -> "\u0901"  // 0xA1 -> Chandrabindu
            '~' -> "\u094D"       // Halant
            else -> input
        }
    }
}

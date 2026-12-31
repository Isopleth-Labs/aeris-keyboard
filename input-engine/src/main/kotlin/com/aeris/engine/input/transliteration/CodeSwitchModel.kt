package com.aeris.engine.input.transliteration

import java.text.Normalizer

/**
 * Code-Switch & Hinglish Context Model — HINDI_DECODER_V2 Component 7.
 *
 * Provides context-aware disambiguation between English (Latin) and Hindi (Devanagari)
 * tokens during Hinglish conversational typing.
 *
 * Responsibilities:
 * 1. Recognizes common English vocabulary used in Hinglish communication.
 * 2. Distinguishes ambiguous cross-script homophones (e.g. "main", "is", "hi", "bus", "me", "to").
 * 3. Uses preceding word context (English collocations vs Hindi collocations) to score
 *    the [CandidateSource.RAW_LATIN] candidate against Devanagari candidates.
 * 4. Tracks script momentum (runs of Latin vs Devanagari words) across token boundaries.
 *
 * Design Constraints:
 * - Deterministic scoring: same inputs → same scores, always.
 * - Sub-0.05ms lookup latency (hash-based sets).
 * - Compact in-memory representation.
 * - Provenance: AERIS_EXTENSION (curated standard Hinglish conversational data).
 */
class CodeSwitchModel private constructor(
    private val commonEnglishWords: Set<String>,
    /** Same loanword vocabulary, separated from English function words. */
    val contentWords: Set<String>,
    private val ambiguousWords: Set<String>,
    private val englishPrecedingCollocations: Map<String, Set<String>>,
    private val englishFollowingCollocations: Map<String, Set<String>>,
    private val hindiPrecedingCollocations: Map<String, Set<String>>
) {

    enum class Script {
        LATIN,
        DEVANAGARI,
        OTHER
    }

    /**
     * Determines whether [text] is primarily Latin, Devanagari, or other script.
     */
    fun detectScript(text: String): Script {
        if (text.isEmpty()) return Script.OTHER
        var hasLatin = false
        var hasDevanagari = false
        for (ch in text) {
            when (ch) {
                in 'a'..'z', in 'A'..'Z' -> hasLatin = true
                in '\u0900'..'\u097F' -> hasDevanagari = true
            }
        }
        return when {
            hasDevanagari -> Script.DEVANAGARI
            hasLatin -> Script.LATIN
            else -> Script.OTHER
        }
    }

    /**
     * Checks if [word] is a recognized common English word in Hinglish text.
     */
    fun isCommonEnglishWord(word: String): Boolean {
        return commonEnglishWords.contains(word.lowercase().trim())
    }

    /**
     * Checks if [word] is an ambiguous cross-script token (valid in both Latin English and Roman Hindi).
     */
    fun isAmbiguousCrossScript(word: String): Boolean {
        return ambiguousWords.contains(word.lowercase().trim())
    }

    /**
     * Estimates continuous script intent evidence [0.0 = Devanagari, 1.0 = Latin]
     * using explicit lightweight contextual features for safe commit decisions.
     */
    fun estimateScriptIntentEvidence(
        rawLatinInput: String,
        precedingWords: List<String>
    ): Float {
        val input = rawLatinInput.lowercase().trim()
        if (input.isEmpty()) return 0.5f

        val isEnglish = isCommonEnglishWord(input)
        val isAmbiguous = isAmbiguousCrossScript(input)
        val lastWord = precedingWords.lastOrNull()?.lowercase()?.trim() ?: ""
        val lastWordScript = if (lastWord.isNotEmpty()) detectScript(lastWord) else Script.OTHER

        // 1. Unambiguous common English word
        if (isEnglish && !isAmbiguous) {
            return when (lastWordScript) {
                Script.LATIN -> 0.95f
                Script.OTHER -> 0.85f
                Script.DEVANAGARI -> 0.70f
            }
        }

        // 2. Ambiguous cross-script token
        if (isAmbiguous) {
            val engPreceders = englishPrecedingCollocations[input]
            if (engPreceders != null && lastWord.isNotEmpty() && engPreceders.contains(lastWord)) {
                return 0.85f
            }
            val hinPreceders = hindiPrecedingCollocations[input]
            if (hinPreceders != null && lastWord.isNotEmpty() && hinPreceders.contains(lastWord)) {
                return 0.15f
            }
            return when (lastWordScript) {
                Script.LATIN -> 0.80f
                Script.DEVANAGARI -> 0.20f
                Script.OTHER -> 0.50f
            }
        }

        // 3. Fallback: contextual momentum
        val latinRun = precedingWords.takeLastWhile { detectScript(it) == Script.LATIN }.size
        val devaRun = precedingWords.takeLastWhile { detectScript(it) == Script.DEVANAGARI }.size
        return when {
            latinRun >= 2 -> 0.80f
            latinRun == 1 -> 0.65f
            devaRun >= 2 -> 0.10f
            devaRun == 1 -> 0.25f
            else -> 0.50f
        }
    }

    /**
     * Computes the code-switch prior score for [CandidateSource.RAW_LATIN] given the input
     * and preceding token history.
     *
     * @param rawLatinInput The raw Roman input token typed by the user.
     * @param precedingWords The sequence of committed preceding words.
     * @return Score delta to apply to the RAW_LATIN candidate (can be positive or negative).
     */
    fun computeCodeSwitchScore(
        rawLatinInput: String,
        precedingWords: List<String>
    ): Float {
        val input = rawLatinInput.lowercase().trim()
        if (input.isEmpty()) return 0f

        val isEnglish = commonEnglishWords.contains(input)
        val isAmbiguous = ambiguousWords.contains(input)
        val lastWord = precedingWords.lastOrNull()?.lowercase()?.trim() ?: ""
        val lastWordScript = if (lastWord.isNotEmpty()) detectScript(lastWord) else Script.OTHER

        // ── 1. Unambiguous Pure English Word (e.g. "meeting", "download", "project") ──
        if (isEnglish && !isAmbiguous) {
            // High positive score ensures pure English words rank #1 Latin or high in Top-3
            var score = 125f
            // Extra boost if preceded by Latin words (conversational momentum)
            if (lastWordScript == Script.LATIN) {
                score += 20f
            }
            return score
        }

        // ── 2. Ambiguous Cross-Script Token (e.g. "is", "main", "hi", "bus", "me", "to") ──
        if (isAmbiguous) {
            return scoreAmbiguousToken(input, lastWord, lastWordScript, precedingWords)
        }

        // ── 3. Unrecognized Token (not in English lexicon) ──
        // If not recognized as English, baseline low code-switch prior
        return if (lastWordScript == Script.LATIN && precedingWords.takeLast(2).all { detectScript(it) == Script.LATIN }) {
            // User is actively in an English sentence (2+ Latin words), slightly boost raw Latin
            25f
        } else {
            5f // Default baseline
        }
    }

    /**
     * Detailed contextual disambiguation for cross-script ambiguous tokens.
     */
    private fun scoreAmbiguousToken(
        input: String,
        lastWord: String,
        lastWordScript: Script,
        precedingWords: List<String>
    ): Float {
        // Check for specific English preceding collocations
        val engPreceders = englishPrecedingCollocations[input]
        if (engPreceders != null && lastWord.isNotEmpty() && engPreceders.contains(lastWord)) {
            // Strong English bigram match (e.g. "this is", "school bus", "the main", "for me", "go to")
            return 120f
        }

        // Check for specific Hindi preceding collocations
        val hinPreceders = hindiPrecedingCollocations[input]
        if (hinPreceders != null && lastWord.isNotEmpty() && hinPreceders.contains(lastWord)) {
            // Strong Hindi bigram match (e.g. "ye hi", "ghar me", "is baar")
            return -40f
        }

        // Check script momentum
        if (lastWordScript == Script.LATIN) {
            val latinRunLength = precedingWords.takeLastWhile { detectScript(it) == Script.LATIN }.size
            if (latinRunLength >= 2) {
                // Strong English sentence run: prefer Latin
                return 80f
            }
            // Single preceding Latin word: moderate Latin preference
            return 40f
        }

        if (lastWordScript == Script.DEVANAGARI) {
            val devaRunLength = precedingWords.takeLastWhile { detectScript(it) == Script.DEVANAGARI }.size
            if (devaRunLength >= 2) {
                // Strong Hindi sentence run: prefer Devanagari
                return -50f
            }
            return -30f
        }

        // Sentence initial position (no preceding context)
        return when (input) {
            "main" -> -40f // In Hindi, "मैं" is the #1 pronoun; "main" as English adjective rarely starts standalone
            "is" -> -40f   // In Hindi, "इस" is demonstrative pronoun; standalone "is" at start is rare in Hinglish
            "hi" -> 110f   // Greeting "Hi" at start of message; enclitic "ही" cannot start sentence
            "bus" -> 10f   // Ambiguous; both "बस" and "bus" common
            "me", "to", "in", "so", "no", "do", "us", "am" -> -20f // Vastly more common as Hindi grammar
            else -> 0f
        }
    }

    companion object {

        /**
         * Builds default CodeSwitchModel instance populated with curated Hinglish lexicon
         * and contextual collocations.
         */
        fun default(): CodeSwitchModel {
            val englishWords = HashSet<String>(600)

            // Technology, office, daily life nouns & verbs
            val content = linkedSetOf(
                "meeting", "project", "report", "call", "office", "work", "client", "team", "manager",
                "status", "update", "email", "send", "receive", "check", "verify", "code", "branch",
                "commit", "merge", "review", "bug", "issue", "fix", "deploy", "server", "app", "mobile",
                "phone", "screen", "keyboard", "device", "login", "password", "settings", "profile",
                "link", "click", "download", "install", "test", "demo", "video", "audio", "message",
                "chat", "online", "busy", "free", "urgent", "important", "nice", "good", "great",
                "cool", "super", "ok", "okay", "fine", "sure", "thanks", "please", "sorry", "welcome",
                "happy", "sad", "tired", "ready", "done", "pending", "cancel", "confirm", "start",
                "stop", "finish", "late", "early", "today", "tomorrow", "yesterday", "weekend",
                "morning", "evening", "night", "lunch", "dinner", "coffee", "tea", "food", "party",
                "trip", "travel", "flight", "train", "ticket", "hotel", "car", "drive", "traffic",
                "road", "home", "family", "friend", "help", "support", "idea", "plan", "target",
                "address", "account", "bank", "bill", "card", "cash", "charge", "company", "doctor",
                "group", "hospital", "job", "order", "price", "room", "salary", "service", "system",
                "table", "website", "easy", "hard", "fast", "slow", "best", "better", "direct",
                "clear", "fresh", "final", "heavy", "light", "next", "past", "real", "safe", "simple",
                "special", "strong", "total", "true", "whole", "share", "save", "open", "close",
                "join", "leave", "book", "pay", "upload", "create", "delete", "select", "type",
                "connect", "disconnect", "track", "search", "follow", "print", "copy", "paste",
                "hello", "bye", "yes", "yeah", "yep", "nope", "school", "college", "class", "exam",
                "score", "game", "match", "movie", "show", "song", "music", "photo", "pic", "camera",
                "file", "data", "time", "day", "week", "month", "year", "problem",
                // Technology, commerce, banking & everyday Hinglish loanwords (Fast Track F1)
                "software", "backup", "sync", "cloud", "build", "crash", "launch", "upi",
                "otp", "invoice", "dispatch", "payment", "debit", "credit", "refund",
                "delivery", "discount", "voucher", "wallet", "cart", "items", "booking",
                "highway", "latest", "return", "date", "delay", "shares", "slides",
                "sound", "waiting", "achieve", "postpone", "announce", "engineer",
                "prepare", "request", "scene", "voting", "cricket", "film", "theatre",
                "tournament", "viral", "scan", "sprint", "actors", "admit", "approve",
                "commission", "failure", "station", "market", "presentation", "chill",
                "river", "auto",

            )
            englishWords.addAll(content)
            val vocabulary = listOf(
                // Common English grammatical & function words
                "the", "this", "that", "these", "those", "there", "here", "what", "which", "who",
                "how", "when", "where", "why", "and", "but", "or", "because", "so", "if", "then",
                "with", "for", "from", "to", "in", "on", "at", "by", "of", "is", "am", "are",
                "was", "were", "be", "been", "being", "have", "has", "had", "do", "does", "did",
                "will", "would", "can", "could", "should", "my", "your", "his", "her", "our",
                "their", "its", "me", "us", "him", "them", "it", "all", "any", "some", "no", "not",
                "main", "hi", "bus", "bad", "mat", "par", "din", "man", "fit", "set"
            )
            englishWords.addAll(vocabulary)

            // Ambiguous cross-script tokens: valid in English AND Roman Hindi
            val ambiguous = setOf(
                "main", "hi", "is", "bus", "me", "to", "in", "so", "no", "do", "us", "am",
                "on", "bad", "mat", "par", "din", "man", "fit", "set", "he"
            )

            // English preceding collocations: if preceded by these words, the ambiguous token is Latin
            val engPreceders = mapOf(
                "is" to setOf(
                    "this", "that", "it", "there", "what", "who", "which", "he", "she",
                    "how", "where", "time", "today", "work", "everything", "nothing", "anything"
                ),
                "bus" to setOf(
                    "school", "city", "local", "tour", "metro", "red", "next", "our", "the",
                    "by", "charter", "mini", "public", "delhi", "mumbai"
                ),
                "main" to setOf(
                    "the", "our", "a", "one", "this", "its", "their", "your", "my", "in", "on"
                ),
                "hi" to setOf(
                    "say", "said"
                ),
                "me" to setOf(
                    "for", "with", "to", "give", "tell", "call", "send", "ping", "help",
                    "let", "show", "ask", "teach", "remind", "hear", "email"
                ),
                "to" to setOf(
                    "go", "going", "want", "wanted", "need", "needed", "how", "back", "come",
                    "came", "ready", "try", "tried", "start", "started", "able", "send"
                ),
                "in" to setOf(
                    "all", "log", "sign", "check", "fill", "come", "lock", "stay", "believe",
                    "participate", "interested", "built", "put", "live"
                ),
                "so" to setOf(
                    "and", "it", "not", "why", "just", "is", "was", "are", "were"
                ),
                "no" to setOf(
                    "say", "said", "have", "got", "there", "is", "was"
                ),
                "do" to setOf(
                    "to", "can", "will", "please", "we", "they", "you", "i", "just"
                ),
                "am" to setOf(
                    "i"
                ),
                "us" to setOf(
                    "for", "with", "to", "give", "tell", "call", "send", "let", "help", "show", "join"
                )
            )

            // English following collocations: if followed by these, ambiguous token is likely Latin
            val engFollowing = mapOf(
                "main" to setOf(
                    "road", "gate", "branch", "door", "office", "server", "reason", "issue",
                    "problem", "line", "point", "page", "menu", "screen", "feature", "building"
                ),
                "is" to setOf(
                    "fine", "good", "ready", "done", "late", "open", "closed", "not", "great",
                    "ok", "okay", "possible", "clear", "available", "important", "urgent"
                ),
                "bus" to setOf(
                    "stop", "stand", "driver", "pass", "route", "ticket", "station", "late", "service"
                ),
                "hi" to setOf(
                    "all", "team", "everyone", "there", "guys", "bro", "sir", "mam", "friends", "amit"
                )
            )

            // Hindi preceding collocations: if preceded by these, the ambiguous token is Devanagari
            val hinPreceding = mapOf(
                "hi" to setOf(
                    "ये", "यह", "वो", "वह", "वही", "सही", "आज", "अभी", "एक", "ऐसे", "वैसे",
                    "ye", "yeh", "wo", "woh", "vahi", "sahi", "aaj", "abhi", "ek"
                ),
                "me" to setOf(
                    "घर", "दिन", "रात", "काम", "बात", "समय", "देश", "शहर", "रास्ते", "कार",
                    "ghar", "din", "raat", "kaam", "baat", "samay", "desh", "shahar", "room"
                ),
                "to" to setOf(
                    "हम", "तुम", "आप", "वह", "यह", "मैं", "कल", "आज", "अगर", "अब",
                    "hum", "tum", "aap", "woh", "yeh", "mai", "kal", "aaj", "agar", "ab"
                ),
                "main" to setOf(
                    "aur", "lekin", "par", "ki", "tab", "jab", "और", "लेकिन", "पर", "कि", "तब", "जब"
                ),
                "is" to setOf(
                    "aur", "lekin", "par", "ki", "और", "लेकिन", "पर", "कि"
                ),
                "bus" to setOf(
                    "aur", "ab", "yeh", "ye", "और", "अब", "यह", "ये"
                )
            )

            return CodeSwitchModel(
                commonEnglishWords = englishWords,
                contentWords = content,
                ambiguousWords = ambiguous,
                englishPrecedingCollocations = engPreceders,
                englishFollowingCollocations = engFollowing,
                hindiPrecedingCollocations = hinPreceding
            )
        }
    }
}

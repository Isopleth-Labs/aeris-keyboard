package com.aeris.engine.prediction.personal

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.PredictionPolicy

interface PersonalVocabularyStore {
    fun learnWord(word: String, policy: PredictionPolicy)
    fun findCandidates(prefix: String, limit: Int = 3): List<PredictionCandidate>
    fun clear()
    val size: Int get() = 0
}

class InMemoryPersonalVocabularyStore(
    private val maxCapacity: Int = 1000
) : PersonalVocabularyStore {

    private val wordFrequencies = LinkedHashMap<String, Int>(maxCapacity, 0.75f, true)

    private val urlPattern = Regex("^(https?://|www\\.)", RegexOption.IGNORE_CASE)
    private val emailPattern = Regex("^[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}$", RegexOption.IGNORE_CASE)
    private val numericOrOtpPattern = Regex("^\\d{3,}$")

    @Synchronized
    override fun learnWord(word: String, policy: PredictionPolicy) {
        if (!policy.learningAllowed) return
        val trimmed = word.trim()
        if (trimmed.length < 2 || trimmed.length > 30) return

        // Strict privacy filtering
        if (urlPattern.containsMatchIn(trimmed)) return
        if (emailPattern.matches(trimmed)) return
        if (numericOrOtpPattern.matches(trimmed)) return

        val count = wordFrequencies.getOrDefault(trimmed, 0)
        if (wordFrequencies.size >= maxCapacity && !wordFrequencies.containsKey(trimmed)) {
            val oldestKey = wordFrequencies.keys.firstOrNull()
            if (oldestKey != null) {
                wordFrequencies.remove(oldestKey)
            }
        }
        wordFrequencies[trimmed] = (count + 1).coerceAtMost(255)
    }

    @Synchronized
    override fun findCandidates(prefix: String, limit: Int): List<PredictionCandidate> {
        if (prefix.isBlank()) return emptyList()
        val lowerPrefix = prefix.lowercase()

        return wordFrequencies.entries
            .filter { (word, _) -> word.lowercase().startsWith(lowerPrefix) && !word.equals(prefix, ignoreCase = true) }
            .sortedByDescending { it.value }
            .take(limit)
            .map { (word, freq) ->
                PredictionCandidate(
                    displayText = word,
                    commitText = word,
                    kind = CandidateKind.PERSONAL,
                    source = "personal_vocab",
                    score = 200 + freq.coerceAtMost(55),
                    languageTag = "en"
                )
            }
    }

    @Synchronized
    override fun clear() {
        wordFrequencies.clear()
    }

    override val size: Int
        @Synchronized get() = wordFrequencies.size
}

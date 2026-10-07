package com.aeris.engine.prediction.autocorrect

/**
 * Bootstrap lookup table for high-frequency English typographical errors
 * and common non-apostrophe contractions.
 */
object KnownCorrectionTable {

    private val corrections: Map<String, String> = mapOf(
        // High-confidence transposed / typographical errors
        "teh" to "the",
        "recieve" to "receive",
        "recieved" to "received",
        "recieving" to "receiving",
        "wierd" to "weird",
        "wierdly" to "weirdly",
        "definately" to "definitely",
        "seperate" to "separate",
        "seperated" to "separated",
        "untill" to "until",
        "occured" to "occurred",
        "tommorow" to "tomorrow",
        "alot" to "a lot",
        "accommodate" to "accommodate",
        "goverment" to "government",
        "truely" to "truly",
        "beleive" to "believe",
        "neccessary" to "necessary",
        "thier" to "their",
        "freind" to "friend",
        "freinds" to "friends",

        // Common contractions missing apostrophe
        "dont" to "don't",
        "im" to "I'm",
        "cant" to "can't",
        "wont" to "won't",
        "didnt" to "didn't",
        "couldnt" to "couldn't",
        "shouldnt" to "shouldn't",
        "wouldnt" to "wouldn't",
        "isnt" to "isn't",
        "arent" to "aren't",
        "wasnt" to "wasn't",
        "werent" to "weren't",
        "havent" to "haven't",
        "hasnt" to "hasn't",
        "hadnt" to "hadn't",
        "youre" to "you're",
        "theyre" to "they're",
        "weve" to "we've",
        "youve" to "you've",
        "theyve" to "they've",
        "ive" to "I've",
        "youll" to "you'll",
        "theyll" to "they'll"
    )

    fun findCorrection(rawToken: String): String? {
        if (rawToken.isBlank()) return null
        val lower = rawToken.lowercase()
        val match = corrections[lower] ?: return null

        return formatCasing(match, rawToken)
    }

    fun containsCorrection(rawToken: String): Boolean {
        return corrections.containsKey(rawToken.lowercase())
    }

    private fun formatCasing(correction: String, rawOriginal: String): String {
        if (rawOriginal.isEmpty()) return correction
        val isAllUpper = rawOriginal.all { it.isUpperCase() } && rawOriginal.length > 1
        val isTitleCase = rawOriginal.first().isUpperCase()

        return when {
            isAllUpper -> correction.uppercase()
            isTitleCase -> correction.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            else -> correction
        }
    }
}

package com.aeris.engine.prediction.lexicon.data

/**
 * Common global first names, surnames, and major cities/countries.
 */
object NamesAndPlacesVocabulary {
    val words: List<Pair<String, Int>> = listOf(
        // Common First Names
        "john" to 140, "david" to 140, "michael" to 140, "james" to 140,
        "robert" to 135, "william" to 135, "joseph" to 130, "thomas" to 130,
        "charles" to 125, "daniel" to 135, "matthew" to 135, "anthony" to 130,
        "mark" to 135, "paul" to 135, "steven" to 130, "andrew" to 135,
        "alex" to 145, "sam" to 140, "chris" to 140, "ben" to 135,
        "ryan" to 135, "jake" to 130, "luke" to 130, "jack" to 135,
        "mary" to 135, "patricia" to 125, "jennifer" to 130, "elizabeth" to 130,
        "linda" to 125, "barbara" to 120, "susan" to 125, "jessica" to 130,
        "sarah" to 140, "karen" to 125, "nancy" to 120, "lisa" to 125,
        "emma" to 140, "olivia" to 140, "sophia" to 135, "ava" to 130,
        "isabella" to 130, "mia" to 130, "charlotte" to 130, "amelia" to 130,
        "rahul" to 140, "amit" to 140, "priya" to 140, "rohan" to 135,
        "sneha" to 135, "vikram" to 130, "ananya" to 135, "neha" to 135,
        "arjun" to 135, "aditya" to 135, "pooja" to 130, "suresh" to 125,
        "raj" to 135, "deepak" to 130, "manish" to 130, "sanjay" to 130,
        "ali" to 135, "ahmed" to 135, "mohammed" to 140, "fatima" to 130,
        "carlos" to 130, "juan" to 130, "maria" to 135, "ana" to 130,
        "chen" to 130, "wei" to 130, "li" to 135, "zhang" to 130,
        "kim" to 135, "park" to 130, "lee" to 135, "tanaka" to 125,

        // Common Surnames
        "smith" to 140, "johnson" to 135, "williams" to 135, "brown" to 135,
        "jones" to 135, "garcia" to 130, "miller" to 130, "davis" to 130,
        "rodriguez" to 125, "martinez" to 125, "hernandez" to 125, "lopez" to 125,
        "gonzalez" to 125, "wilson" to 130, "anderson" to 130, "thomas" to 130,
        "taylor" to 130, "moore" to 125, "jackson" to 130, "martin" to 130,
        "patel" to 140, "sharma" to 140, "singh" to 145, "kumar" to 140,
        "gupta" to 135, "verma" to 130, "reddy" to 130, "shah" to 135,

        // Major Places & Countries
        "india" to 150, "america" to 145, "usa" to 150, "uk" to 145,
        "canada" to 140, "australia" to 135, "germany" to 135, "france" to 135,
        "japan" to 140, "china" to 140, "brazil" to 130, "london" to 145,
        "paris" to 140, "tokyo" to 140, "delhi" to 145, "mumbai" to 145,
        "bangalore" to 140, "bengaluru" to 135, "california" to 135, "texas" to 130,
        "york" to 145, "chicago" to 130, "sydney" to 130, "dubai" to 140
    )
}

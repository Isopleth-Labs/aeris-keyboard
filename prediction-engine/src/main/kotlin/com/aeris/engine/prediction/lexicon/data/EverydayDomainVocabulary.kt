package com.aeris.engine.prediction.lexicon.data

/**
 * Everyday domain vocabulary: food, nature, clothing, travel, common objects, and verified rare words.
 */
object EverydayDomainVocabulary {
    val words: List<Pair<String, Int>> = listOf(
        // Food, Drink & Dining
        "coffee" to 155, "tea" to 145, "water" to 160, "food" to 160,
        "pizza" to 145, "burger" to 135, "bread" to 130, "rice" to 135,
        "pasta" to 130, "soup" to 125, "salad" to 130, "fruit" to 130,
        "apple" to 145, "banana" to 130, "orange" to 135, "chocolate" to 140,
        "cake" to 135, "ice" to 135, "cream" to 135, "sugar" to 130,
        "milk" to 140, "juice" to 135, "beer" to 135, "wine" to 135,
        "lunch" to 150, "dinner" to 150, "breakfast" to 145, "meal" to 135,
        "snack" to 130, "restaurant" to 140, "cafe" to 135, "menu" to 135,
        "cook" to 130, "cooking" to 125, "bake" to 120, "taste" to 130,
        "delicious" to 135, "sweet" to 140, "salty" to 120, "spicy" to 130,

        // Travel, Transit & Locations
        "trip" to 145, "flight" to 145, "plane" to 135, "airport" to 140,
        "train" to 140, "bus" to 135, "metro" to 130, "station" to 135,
        "hotel" to 145, "room" to 140, "stay" to 140, "travel" to 140,
        "vacation" to 140, "holiday" to 140, "ticket" to 140, "passport" to 130,
        "luggage" to 125, "bag" to 135, "map" to 135, "drive" to 135,
        "driver" to 130, "ride" to 140, "cab" to 130, "taxi" to 135,
        "traffic" to 135, "road" to 135, "street" to 135, "highway" to 125,

        // Home, Lifestyle & Everyday Objects
        "bed" to 135, "sleep" to 145, "wake" to 135, "alarm" to 130,
        "chair" to 130, "table" to 135, "desk" to 130, "couch" to 125,
        "tv" to 140, "television" to 125, "movie" to 145, "music" to 150,
        "shirt" to 130, "pants" to 125, "shoes" to 135, "jacket" to 125,
        "hat" to 120, "dress" to 125, "watch" to 135, "clock" to 125,
        "phone" to 160, "wallet" to 130, "keys" to 135, "card" to 140,
        "cash" to 135, "bank" to 140, "store" to 140, "shop" to 140,
        "shopping" to 140, "package" to 135, "delivery" to 140, "order" to 150,

        // Nature, Weather & Seasons
        "sun" to 135, "sunny" to 130, "rain" to 140, "raining" to 130,
        "snow" to 130, "wind" to 125, "cloud" to 130, "storm" to 120,
        "summer" to 135, "winter" to 135, "spring" to 130, "autumn" to 120,
        "fall" to 130, "tree" to 130, "flower" to 130, "grass" to 120,
        "sea" to 130, "ocean" to 130, "river" to 125, "mountain" to 125,
        "beach" to 140, "sky" to 130, "star" to 130, "moon" to 130,

        // Animals & Pets
        "dog" to 145, "cat" to 145, "puppy" to 130, "kitten" to 120,
        "bird" to 130, "fish" to 135, "horse" to 125, "fox" to 130,
        "brown" to 140, "jumps" to 120, "quick" to 150, "lazy" to 110,

        // Valid Rare Words (Must never be falsely autocorrected)
        "iota" to 95, "zen" to 110, "quay" to 85, "fife" to 80,
        "gnu" to 90, "hex" to 105, "lynx" to 90, "byte" to 115,
        "sync" to 130, "unix" to 110, "vim" to 110, "emacs" to 95,
        "sql" to 130, "cli" to 115, "gui" to 115, "sdk" to 125
    )
}

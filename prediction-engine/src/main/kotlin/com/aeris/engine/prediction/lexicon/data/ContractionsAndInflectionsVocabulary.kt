package com.aeris.engine.prediction.lexicon.data

/**
 * Standard English contractions and common inflected forms.
 */
object ContractionsAndInflectionsVocabulary {
    val words: List<Pair<String, Int>> = listOf(
        // Contractions
        "don't" to 220, "can't" to 210, "won't" to 200, "i'm" to 230, "you're" to 210,
        "we're" to 200, "they're" to 195, "it's" to 225, "that's" to 210, "what's" to 190,
        "there's" to 185, "who's" to 160, "how's" to 150, "where's" to 140, "when's" to 130,
        "why's" to 120, "here's" to 170, "let's" to 200, "i've" to 210, "you've" to 180,
        "we've" to 180, "they've" to 170, "i'd" to 200, "you'd" to 160, "he'd" to 140,
        "she'd" to 140, "we'd" to 160, "they'd" to 150, "i'll" to 215, "you'll" to 180,
        "he'll" to 150, "she'll" to 150, "we'll" to 190, "they'll" to 160, "it'll" to 140,
        "didn't" to 200, "couldn't" to 180, "shouldn't" to 170, "wouldn't" to 180,
        "doesn't" to 190, "isn't" to 185, "aren't" to 170, "wasn't" to 175, "weren't" to 160,
        "haven't" to 170, "hasn't" to 165, "hadn't" to 150, "ain't" to 130,

        // Common Inflections (Verbs & Nouns)
        "thinking" to 155, "looking" to 150, "working" to 145, "doing" to 160,
        "coming" to 145, "going" to 170, "getting" to 150, "making" to 145,
        "taking" to 140, "seeing" to 135, "knowing" to 130, "saying" to 135,
        "calling" to 130, "trying" to 135, "asking" to 125, "needing" to 120,
        "feeling" to 130, "becoming" to 115, "leaving" to 125, "putting" to 120,
        "meaning" to 125, "keeping" to 125, "letting" to 120, "beginning" to 110,
        "starting" to 130, "showing" to 125, "hearing" to 120, "playing" to 125,
        "running" to 130, "moving" to 125, "living" to 125, "believing" to 120,
        "holding" to 120, "bringing" to 125, "happening" to 130, "writing" to 130,
        "providing" to 120, "sitting" to 115, "standing" to 115, "losing" to 110,
        "paying" to 120, "meeting" to 135, "including" to 120, "continuing" to 115,
        "setting" to 120, "learning" to 130, "changing" to 125, "leading" to 115,
        "understanding" to 125, "watching" to 125, "following" to 120, "stopping" to 115,
        "creating" to 125, "speaking" to 120, "reading" to 125, "allowing" to 110,
        "adding" to 115, "spending" to 115, "growing" to 115, "opening" to 120,
        "walking" to 120, "winning" to 115, "offering" to 110, "remembering" to 120,
        "loving" to 135, "waiting" to 130, "sending" to 130, "building" to 120,
        "staying" to 125, "falling" to 110, "cutting" to 110, "reaching" to 110,
        "suggesting" to 105, "raising" to 105, "passing" to 110, "selling" to 110,
        "requiring" to 105, "reporting" to 110, "deciding" to 110, "pulling" to 105,
        "breaking" to 105, "receiving" to 130, "supporting" to 115, "hitting" to 105,
        "eating" to 115, "covering" to 105, "catching" to 105, "drawing" to 100,
        "choosing" to 110, "causing" to 100, "pointing" to 105, "listening" to 115,
        "talking" to 130, "telling" to 125, "testing" to 135, "checking" to 140,

        // Common Plurals
        "people" to 140, "men" to 120, "women" to 125, "children" to 120,
        "years" to 135, "days" to 135, "weeks" to 130, "months" to 125,
        "hours" to 125, "minutes" to 130, "seconds" to 120, "times" to 135,
        "things" to 145, "words" to 130, "numbers" to 125, "places" to 120,
        "friends" to 135, "hands" to 120, "eyes" to 125, "sides" to 115,
        "teams" to 120, "groups" to 120, "members" to 115, "problems" to 125,
        "questions" to 130, "answers" to 125, "results" to 120, "changes" to 120,
        "calls" to 125, "messages" to 135, "emails" to 135, "notes" to 125,
        "photos" to 135, "pictures" to 130, "videos" to 135, "songs" to 120,
        "books" to 120, "games" to 125, "devices" to 120, "apps" to 140,
        "files" to 130, "links" to 125, "keys" to 125, "cards" to 120,
        "cars" to 120, "homes" to 120, "houses" to 120, "doors" to 115,
        "rooms" to 120, "schools" to 115, "stores" to 115, "cities" to 120
    )
}

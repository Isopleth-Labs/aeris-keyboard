package com.aeris.engine.prediction.lexicon.data

/**
 * Conversational English vocabulary, greetings, informal expressions, and colloquial terms.
 */
object ConversationalVocabulary {
    val words: List<Pair<String, Int>> = listOf(
        // Greetings & Social niceties
        "hello" to 235, "help" to 215, "held" to 160, "hell" to 140, "helicopter" to 90,
        "hey" to 210, "hi" to 220, "goodbye" to 180, "bye" to 190, "thanks" to 235,
        "thank" to 245, "welcome" to 190, "please" to 225, "sorry" to 210, "pardon" to 120,
        "excuse" to 140, "cheers" to 150, "congrats" to 160, "congratulations" to 140,
        "appreciate" to 135, "regards" to 130, "sweet" to 140, "cool" to 170, "awesome" to 180,
        "amazing" to 160, "wonderful" to 140, "fantastic" to 135, "perfect" to 160, "super" to 150,
        "brilliant" to 130, "excellent" to 145, "outstanding" to 110, "solid" to 130,

        // Informal & Slang / Chat
        "yeah" to 210, "yep" to 170, "yes" to 220, "nope" to 160, "nah" to 150,
        "lol" to 180, "haha" to 180, "hehe" to 140, "lmao" to 130, "rofl" to 110,
        "dude" to 140, "bro" to 160, "buddy" to 140, "mate" to 130, "guys" to 160,
        "folks" to 130, "man" to 150, "girl" to 140, "chick" to 110, "pal" to 110,
        "alright" to 170, "alrighty" to 120, "okay" to 200, "ok" to 220, "k" to 140,
        "sure" to 210, "fine" to 190, "definitely" to 170, "absolutely" to 160, "totally" to 150,
        "literally" to 135, "basically" to 140, "honestly" to 140, "seriously" to 135,
        "anyway" to 140, "anyways" to 130, "whatever" to 130, "meanwhile" to 110,
        "btw" to 160, "fyi" to 150, "asap" to 150, "tbh" to 140, "imo" to 130,
        "imho" to 110, "idc" to 120, "tldr" to 110, "omg" to 150, "wow" to 160,
        "oops" to 140, "yay" to 130, "ouch" to 110, "gosh" to 120, "damn" to 130,
        "crap" to 120, "duh" to 110, "huh" to 120, "hmm" to 140, "hm" to 130,
        "ah" to 140, "oh" to 180, "uh" to 130, "um" to 140,

        // Common descriptive & emotional states
        "glad" to 140, "proud" to 130, "excited" to 150, "bored" to 120, "tired" to 140,
        "exhausted" to 110, "busy" to 145, "free" to 140, "crazy" to 130, "mad" to 120,
        "sick" to 130, "ill" to 120, "healthy" to 120, "lucky" to 130, "scared" to 115,
        "afraid" to 120, "worried" to 125, "anxious" to 110, "calm" to 135, "quiet" to 120,
        "loud" to 115, "weird" to 140, "strange" to 120, "funny" to 135, "silly" to 120,
        "dumb" to 115, "smart" to 135, "clever" to 120, "kind" to 135, "nice" to 160,
        "mean" to 125, "rude" to 115, "polite" to 110, "gentle" to 110, "tough" to 125,
        "fun" to 160, "boring" to 120, "interesting" to 140, "fascinating" to 110,
        "lazy" to 110, "quick" to 130, "slow" to 115, "smooth" to 125, "rough" to 110
    )
}

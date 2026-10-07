package com.aeris.engine.input.transliteration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Code-Switch & Hinglish Decoder Evaluator — HINDI_DECODER_V2 Component 7.
 *
 * Evaluates context-aware disambiguation between English (Latin) and Hindi (Devanagari)
 * tokens WITHOUT oracle leakage. The engine receives only the Roman input and preceding
 * committed words, deciding the script and candidate ranking purely from context.
 *
 * Test Suites:
 * 1. Critical Ambiguous Homophone Pairs:
 *    - main ghar ja raha hu (main -> मैं) vs the main road (main -> main)
 *    - hi Amit (hi -> hi) vs ye hi sahi hai (hi -> ही)
 *    - is ghar me koi hai (is -> इस) vs this is fine (is -> is)
 *    - bus aa gayi (bus -> बस) vs school bus late hai (bus -> bus)
 * 2. Mixed Conversational Hinglish Sentences (evaluates Latin preservation & Hindi transliteration)
 * 3. Script Selection Metrics:
 *    - CODE_SWITCH_TOKEN_ACCURACY
 *    - LATIN_TOP1_PRECISION / RECALL
 *    - HINDI_TOP1_PRECISION / RECALL
 *    - SCRIPT_SELECTION_ERROR_RATE
 */
class CodeSwitchEvaluatorTest {

    private lateinit var model: HindiTransliterationModel
    private lateinit var ranker: ContextualHindiRanker
    private lateinit var ngramModel: HindiNgramModel
    private lateinit var codeSwitchModel: CodeSwitchModel

    @Before
    fun setup() {
        ngramModel = HindiNgramModel.bootstrapConversational()
        codeSwitchModel = CodeSwitchModel.default()
        ranker = ContextualHindiRanker(
            ngramModel = ngramModel,
            codeSwitchModel = codeSwitchModel
        )
        model = HindiTransliterationModel(
            contextualRanker = ranker,
            properNameLexicon = ProperNameLexicon.bootstrapHindi(),
            phonologicalGenerator = RomanPhonologicalCandidateGenerator()
        )
    }

    data class TokenEval(
        val input: String,
        val expectedScript: CodeSwitchModel.Script,
        val expectedText: String? = null // Optional exact text match
    )

    data class EvalSentence(
        val tokens: List<TokenEval>,
        val description: String
    )

    data class TokenResult(
        val input: String,
        val expectedScript: CodeSwitchModel.Script,
        val actualScript: CodeSwitchModel.Script,
        val expectedText: String?,
        val actualTopText: String,
        val isScriptCorrect: Boolean,
        val isTop1TextCorrect: Boolean
    )

    private fun evaluateSentence(sentence: EvalSentence): List<TokenResult> {
        val results = mutableListOf<TokenResult>()
        val committedWords = mutableListOf<String>()

        for (token in sentence.tokens) {
            val candidates = model.transliterate(token.input, committedWords)
            val topCandidate = candidates.firstOrNull()
            val topText = topCandidate?.commitText ?: token.input
            val actualScript = codeSwitchModel.detectScript(topText)

            val scriptCorrect = (actualScript == token.expectedScript)
            val textCorrect = if (token.expectedText != null) {
                topText == token.expectedText
            } else {
                scriptCorrect
            }

            results.add(
                TokenResult(
                    input = token.input,
                    expectedScript = token.expectedScript,
                    actualScript = actualScript,
                    expectedText = token.expectedText,
                    actualTopText = topText,
                    isScriptCorrect = scriptCorrect,
                    isTop1TextCorrect = textCorrect
                )
            )

            // Commit the top text (or expected text for continuing the test realistically)
            committedWords.add(topText)
        }

        return results
    }

    // ── Suite 1: Critical Ambiguous Homophone Pairs ───────────────────

    @Test
    fun `ambiguous pair - is - this is fine vs is ghar me koi hai`() {
        // "this is fine" -> "is" must resolve to Latin "is"
        val englishSentence = EvalSentence(
            tokens = listOf(
                TokenEval("this", CodeSwitchModel.Script.LATIN, "this"),
                TokenEval("is", CodeSwitchModel.Script.LATIN, "is"),
                TokenEval("fine", CodeSwitchModel.Script.LATIN, "fine")
            ),
            description = "this is fine (all English)"
        )
        val engResults = evaluateSentence(englishSentence)
        val isEngToken = engResults[1]
        println("[EVAL] 'this is fine' → 'is' resolved to '${isEngToken.actualTopText}' (${isEngToken.actualScript})")
        assertEquals("Latin 'is' expected after 'this'", "is", isEngToken.actualTopText)
        assertEquals("Script should be LATIN", CodeSwitchModel.Script.LATIN, isEngToken.actualScript)

        // "is ghar me koi hai" -> "is" must resolve to Devanagari "इस"
        val hindiSentence = EvalSentence(
            tokens = listOf(
                TokenEval("is", CodeSwitchModel.Script.DEVANAGARI, "इस"),
                TokenEval("ghar", CodeSwitchModel.Script.DEVANAGARI, "घर"),
                TokenEval("me", CodeSwitchModel.Script.DEVANAGARI, "में"),
                TokenEval("koi", CodeSwitchModel.Script.DEVANAGARI, "कोई"),
                TokenEval("hai", CodeSwitchModel.Script.DEVANAGARI, "है")
            ),
            description = "is ghar me koi hai (all Hindi)"
        )
        val hinResults = evaluateSentence(hindiSentence)
        val isHinToken = hinResults[0]
        println("[EVAL] 'is ghar me' → 'is' resolved to '${isHinToken.actualTopText}' (${isHinToken.actualScript})")
        assertEquals("Devanagari 'इस' expected at sentence start", "इस", isHinToken.actualTopText)
        assertEquals("Script should be DEVANAGARI", CodeSwitchModel.Script.DEVANAGARI, isHinToken.actualScript)
    }

    @Test
    fun `ambiguous pair - bus - school bus late hai vs bus aa gayi`() {
        // "school bus late hai" -> "bus" after "school" must resolve to Latin "bus"
        val schoolBus = EvalSentence(
            tokens = listOf(
                TokenEval("school", CodeSwitchModel.Script.LATIN, "school"),
                TokenEval("bus", CodeSwitchModel.Script.LATIN, "bus"),
                TokenEval("late", CodeSwitchModel.Script.LATIN, "late"),
                TokenEval("hai", CodeSwitchModel.Script.DEVANAGARI, "है")
            ),
            description = "school bus late hai (Hinglish compound)"
        )
        val busResults = evaluateSentence(schoolBus)
        val busToken = busResults[1]
        println("[EVAL] 'school bus' → 'bus' resolved to '${busToken.actualTopText}' (${busToken.actualScript})")
        assertEquals("Latin 'bus' expected after 'school'", "bus", busToken.actualTopText)
        assertEquals("Script should be LATIN", CodeSwitchModel.Script.LATIN, busToken.actualScript)

        // "bus aa gayi" -> "bus" must resolve to Devanagari "बस"
        val busAaGayi = EvalSentence(
            tokens = listOf(
                TokenEval("bus", CodeSwitchModel.Script.DEVANAGARI, "बस"),
                TokenEval("aa", CodeSwitchModel.Script.DEVANAGARI, "आ"),
                TokenEval("gayi", CodeSwitchModel.Script.DEVANAGARI, "गई")
            ),
            description = "bus aa gayi (Hindi)"
        )
        val aaResults = evaluateSentence(busAaGayi)
        val hinBusToken = aaResults[0]
        println("[EVAL] 'bus aa gayi' → 'bus' resolved to '${hinBusToken.actualTopText}' (${hinBusToken.actualScript})")
        assertEquals("Devanagari 'बस' expected", "बस", hinBusToken.actualTopText)
        assertEquals("Script should be DEVANAGARI", CodeSwitchModel.Script.DEVANAGARI, hinBusToken.actualScript)
    }

    @Test
    fun `ambiguous pair - hi - hi Amit vs ye hi sahi hai`() {
        // "hi Amit" -> sentence initial "hi" greeting must resolve to Latin "hi"
        val hiGreeting = EvalSentence(
            tokens = listOf(
                TokenEval("hi", CodeSwitchModel.Script.LATIN, "hi"),
                TokenEval("amit", CodeSwitchModel.Script.DEVANAGARI, "अमित")
            ),
            description = "hi Amit (greeting)"
        )
        val hiResults = evaluateSentence(hiGreeting)
        val hiToken = hiResults[0]
        println("[EVAL] 'hi Amit' → 'hi' resolved to '${hiToken.actualTopText}' (${hiToken.actualScript})")
        assertEquals("Latin 'hi' expected at start", "hi", hiToken.actualTopText)
        assertEquals("Script should be LATIN", CodeSwitchModel.Script.LATIN, hiToken.actualScript)

        // "ye hi sahi hai" -> "hi" after "ye" must resolve to Devanagari "ही"
        val yeHi = EvalSentence(
            tokens = listOf(
                TokenEval("ye", CodeSwitchModel.Script.DEVANAGARI, "यह"),
                TokenEval("hi", CodeSwitchModel.Script.DEVANAGARI, "ही"),
                TokenEval("sahi", CodeSwitchModel.Script.DEVANAGARI, "सही"),
                TokenEval("hai", CodeSwitchModel.Script.DEVANAGARI, "है")
            ),
            description = "ye hi sahi hai (Hindi emphatic particle)"
        )
        val yeHiResults = evaluateSentence(yeHi)
        val yeHiToken = yeHiResults[1]
        println("[EVAL] 'ye hi' → 'hi' resolved to '${yeHiToken.actualTopText}' (${yeHiToken.actualScript})")
        assertEquals("Devanagari 'ही' expected after 'ye/यह'", "ही", yeHiToken.actualTopText)
        assertEquals("Script should be DEVANAGARI", CodeSwitchModel.Script.DEVANAGARI, yeHiToken.actualScript)
    }

    @Test
    fun `ambiguous pair - main - the main road vs main ghar ja raha hu`() {
        // "the main road" -> "main" preceded by "the" must resolve to Latin "main"
        val mainRoad = EvalSentence(
            tokens = listOf(
                TokenEval("the", CodeSwitchModel.Script.LATIN, "the"),
                TokenEval("main", CodeSwitchModel.Script.LATIN, "main"),
                TokenEval("road", CodeSwitchModel.Script.LATIN, "road")
            ),
            description = "the main road (English)"
        )
        val roadResults = evaluateSentence(mainRoad)
        val mainToken = roadResults[1]
        println("[EVAL] 'the main road' → 'main' resolved to '${mainToken.actualTopText}' (${mainToken.actualScript})")
        assertEquals("Latin 'main' expected after 'the'", "main", mainToken.actualTopText)
        assertEquals("Script should be LATIN", CodeSwitchModel.Script.LATIN, mainToken.actualScript)

        // "main ghar ja raha hu" -> "main" at start of Hindi clause must resolve to Devanagari "मैं"
        val mainGhar = EvalSentence(
            tokens = listOf(
                TokenEval("main", CodeSwitchModel.Script.DEVANAGARI, "मैं"),
                TokenEval("ghar", CodeSwitchModel.Script.DEVANAGARI, "घर"),
                TokenEval("ja", CodeSwitchModel.Script.DEVANAGARI, "जा"),
                TokenEval("raha", CodeSwitchModel.Script.DEVANAGARI, "रहा"),
                TokenEval("hu", CodeSwitchModel.Script.DEVANAGARI, "हूँ")
            ),
            description = "main ghar ja raha hu (Hindi pronoun)"
        )
        val gharResults = evaluateSentence(mainGhar)
        val hinMainToken = gharResults[0]
        println("[EVAL] 'main ghar' → 'main' resolved to '${hinMainToken.actualTopText}' (${hinMainToken.actualScript})")
        assertEquals("Devanagari 'मैं' expected", "मैं", hinMainToken.actualTopText)
        assertEquals("Script should be DEVANAGARI", CodeSwitchModel.Script.DEVANAGARI, hinMainToken.actualScript)
    }

    // ── Suite 2: Comprehensive Hinglish Benchmark & Metrics ───────────

    @Test
    fun `comprehensive hinglish code-switch benchmark without oracle leakage`() {
        val testCorpus = listOf(
            // 1. Office / Tech Hinglish
            EvalSentence(
                tokens = listOf(
                    TokenEval("aaj", CodeSwitchModel.Script.DEVANAGARI, "आज"),
                    TokenEval("ka", CodeSwitchModel.Script.DEVANAGARI, "का"),
                    TokenEval("meeting", CodeSwitchModel.Script.LATIN, "meeting"),
                    TokenEval("bahut", CodeSwitchModel.Script.DEVANAGARI, "बहुत"),
                    TokenEval("important", CodeSwitchModel.Script.LATIN, "important"),
                    TokenEval("hai", CodeSwitchModel.Script.DEVANAGARI, "है")
                ),
                description = "aaj ka meeting bahut important hai"
            ),
            // 2. Project Status
            EvalSentence(
                tokens = listOf(
                    TokenEval("mera", CodeSwitchModel.Script.DEVANAGARI, "मेरा"),
                    TokenEval("project", CodeSwitchModel.Script.LATIN, "project"),
                    TokenEval("report", CodeSwitchModel.Script.LATIN, "report"),
                    TokenEval("ready", CodeSwitchModel.Script.LATIN, "ready"),
                    TokenEval("hai", CodeSwitchModel.Script.DEVANAGARI, "है")
                ),
                description = "mera project report ready hai"
            ),
            // 3. Email & Communication
            EvalSentence(
                tokens = listOf(
                    TokenEval("please", CodeSwitchModel.Script.LATIN, "please"),
                    TokenEval("link", CodeSwitchModel.Script.LATIN, "link"),
                    TokenEval("email", CodeSwitchModel.Script.LATIN, "email"),
                    TokenEval("pe", CodeSwitchModel.Script.DEVANAGARI, "पे"),
                    TokenEval("send", CodeSwitchModel.Script.LATIN, "send"),
                    TokenEval("karo", CodeSwitchModel.Script.DEVANAGARI, "करो")
                ),
                description = "please link email pe send karo"
            ),
            // 4. Ambiguous token in English context
            EvalSentence(
                tokens = listOf(
                    TokenEval("this", CodeSwitchModel.Script.LATIN, "this"),
                    TokenEval("is", CodeSwitchModel.Script.LATIN, "is"),
                    TokenEval("very", CodeSwitchModel.Script.LATIN, "very"),
                    TokenEval("urgent", CodeSwitchModel.Script.LATIN, "urgent")
                ),
                description = "this is very urgent (English clause)"
            ),
            // 5. Ambiguous token in Hindi context
            EvalSentence(
                tokens = listOf(
                    TokenEval("is", CodeSwitchModel.Script.DEVANAGARI, "इस"),
                    TokenEval("baat", CodeSwitchModel.Script.DEVANAGARI, "बात"),
                    TokenEval("par", CodeSwitchModel.Script.DEVANAGARI, "पर"),
                    TokenEval("dhyan", CodeSwitchModel.Script.DEVANAGARI, "ध्यान"),
                    TokenEval("do", CodeSwitchModel.Script.DEVANAGARI, "दो")
                ),
                description = "is baat par dhyan do (Hindi clause)"
            ),
            // 6. Travel & Transport
            EvalSentence(
                tokens = listOf(
                    TokenEval("hum", CodeSwitchModel.Script.DEVANAGARI, "हम"),
                    TokenEval("log", CodeSwitchModel.Script.DEVANAGARI, "लोग"),
                    TokenEval("school", CodeSwitchModel.Script.LATIN, "school"),
                    TokenEval("bus", CodeSwitchModel.Script.LATIN, "bus"),
                    TokenEval("se", CodeSwitchModel.Script.DEVANAGARI, "से"),
                    TokenEval("jaayenge", CodeSwitchModel.Script.DEVANAGARI, "जाएंगे")
                ),
                description = "hum log school bus se jaayenge"
            ),
            // 7. Everyday Hindi conversation
            EvalSentence(
                tokens = listOf(
                    TokenEval("aap", CodeSwitchModel.Script.DEVANAGARI, "आप"),
                    TokenEval("kaise", CodeSwitchModel.Script.DEVANAGARI, "कैसे"),
                    TokenEval("hain", CodeSwitchModel.Script.DEVANAGARI, "हैं"),
                    TokenEval("sab", CodeSwitchModel.Script.DEVANAGARI, "सब"),
                    TokenEval("theek", CodeSwitchModel.Script.DEVANAGARI, "ठीक"),
                    TokenEval("hai", CodeSwitchModel.Script.DEVANAGARI, "है")
                ),
                description = "aap kaise hain sab theek hai (pure Hindi)"
            )
        )

        var totalTokens = 0
        var correctScriptTokens = 0
        var totalLatinExpected = 0
        var latinPredicted = 0
        var truePositiveLatin = 0
        var totalHindiExpected = 0
        var hindiPredicted = 0
        var truePositiveHindi = 0

        println("═════════════════════════════════════════════════════════════")
        println("  HINDI_DECODER_V2 CODE-SWITCH BENCHMARK REPORT (NO ORACLE)")
        println("═════════════════════════════════════════════════════════════")

        for (sent in testCorpus) {
            val results = evaluateSentence(sent)
            println("\nSentence: '${sent.description}'")
            for (r in results) {
                totalTokens++
                val mark = if (r.isScriptCorrect) "✓" else "✗"
                println("  $mark [${r.input}] -> got '${r.actualTopText}' (${r.actualScript}), expected ${r.expectedScript}")

                if (r.isScriptCorrect) correctScriptTokens++

                if (r.expectedScript == CodeSwitchModel.Script.LATIN) {
                    totalLatinExpected++
                    if (r.actualScript == CodeSwitchModel.Script.LATIN) {
                        truePositiveLatin++
                    }
                }

                if (r.actualScript == CodeSwitchModel.Script.LATIN) {
                    latinPredicted++
                }

                if (r.expectedScript == CodeSwitchModel.Script.DEVANAGARI) {
                    totalHindiExpected++
                    if (r.actualScript == CodeSwitchModel.Script.DEVANAGARI) {
                        truePositiveHindi++
                    }
                }

                if (r.actualScript == CodeSwitchModel.Script.DEVANAGARI) {
                    hindiPredicted++
                }
            }
        }

        val accuracy = (correctScriptTokens.toFloat() / totalTokens) * 100f
        val latinPrecision = if (latinPredicted > 0) (truePositiveLatin.toFloat() / latinPredicted) * 100f else 0f
        val latinRecall = if (totalLatinExpected > 0) (truePositiveLatin.toFloat() / totalLatinExpected) * 100f else 0f
        val hindiPrecision = if (hindiPredicted > 0) (truePositiveHindi.toFloat() / hindiPredicted) * 100f else 0f
        val hindiRecall = if (totalHindiExpected > 0) (truePositiveHindi.toFloat() / totalHindiExpected) * 100f else 0f
        val scriptErrorRate = 100f - accuracy

        println("\n═════════════════════════════════════════════════════════════")
        println(String.format("  CODE_SWITCH_TOKEN_ACCURACY      = %.2f%% (%d / %d)", accuracy, correctScriptTokens, totalTokens))
        println(String.format("  LATIN_TOP1_PRECISION            = %.2f%% (%d / %d)", latinPrecision, truePositiveLatin, latinPredicted))
        println(String.format("  LATIN_TOP1_RECALL               = %.2f%% (%d / %d)", latinRecall, truePositiveLatin, totalLatinExpected))
        println(String.format("  HINDI_TOP1_PRECISION            = %.2f%% (%d / %d)", hindiPrecision, truePositiveHindi, hindiPredicted))
        println(String.format("  HINDI_TOP1_RECALL               = %.2f%% (%d / %d)", hindiRecall, truePositiveHindi, totalHindiExpected))
        println(String.format("  SCRIPT_SELECTION_ERROR_RATE     = %.2f%%", scriptErrorRate))
        println("═════════════════════════════════════════════════════════════")

        // Quality Gate: Code-switch accuracy >= 90%
        assertTrue("Code-switch accuracy must be >= 90%", accuracy >= 90f)
        assertTrue("Latin recall must be >= 85%", latinRecall >= 85f)
        assertTrue("Hindi recall must be >= 85%", hindiRecall >= 85f)
    }
}

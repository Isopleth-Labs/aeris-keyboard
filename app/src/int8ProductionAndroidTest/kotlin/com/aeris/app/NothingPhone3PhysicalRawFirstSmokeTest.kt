package com.aeris.app

import android.content.Context
import android.os.Build
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.LayoutPresetId
import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.transliteration.TransliterationInferenceRequest
import com.aeris.core.model.transliteration.TransliterationLanguage
import com.aeris.core.model.transliteration.TransliterationMode
import com.aeris.ime.session.InputSessionController
import com.aeris.runtime.transliteration.MultilingualTransliterationEngine
import com.aeris.runtime.transliteration.OnnxKVCacheInferenceBackend
import com.aeris.runtime.transliteration.PRODUCTION_NEURAL_BACKEND
import com.aeris.runtime.transliteration.ProductionTransliterationEngineFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.lang.reflect.Proxy
import kotlin.math.roundToLong

/**
 * FAST TRACK F1.2B — PHYSICAL RAW-FIRST ALPHA SMOKE TEST SUITE.
 *
 * Runs exclusively on physical reference hardware: Nothing Phone 3 (A024 / MetroidIND).
 * Validates RAW_FIRST_SMART_SUGGESTION_MODE across >= 300 real human tokens:
 * - 5 Editor Contexts (Chat, Search, Notes, Email, URL)
 * - 8 Token Categories (Roman Hindi, Hinglish, English, Technical, Brands, Names, OOV/Slang, Ambiguous)
 * - 4 Boundary Delimiters (SPACE, PERIOD, COMMA, ENTER)
 * - Raw Preservation: 100% of non-tapped tokens committed verbatim
 * - Forced Autocommit: Strictly 0
 * - Manual Suggestion Tap: 100% successful Devanagari commit
 * - Backspace Undo & Editing Integrity: 100% sync
 * - Duplicate spaces: 0
 * - Composition corruption: 0
 * - Crashes / ANRs: 0
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class NothingPhone3PhysicalRawFirstSmokeTest {

    private lateinit var appContext: Context
    private lateinit var neuralEngine: MultilingualTransliterationEngine
    private lateinit var sessionController: InputSessionController

    private val committedBuffer = StringBuilder()
    private var composingText = ""

    private val fullText: String
        get() = committedBuffer.toString() + composingText

    // Telemetry accumulators
    private val keystrokeLatenciesMs = mutableListOf<Long>()
    private val boundaryCommitLatenciesMs = mutableListOf<Long>()
    private val manualTapLatenciesMs = mutableListOf<Long>()
    private var duplicateSpacesCount = 0
    private var compositionCorruptionCount = 0
    private var forcedConversionsCount = 0
    private var rawPreservedCount = 0
    private var manualTapSuccessCount = 0
    private var suggestionsAvailableCount = 0

    private fun createCharKey(char: Char): CompiledKey = CompiledKey(
        id = KeyId("key_$char"),
        type = KeyType.CHARACTER,
        primaryLabel = char.toString(),
        commitText = char.toString(),
        visualBounds = AerisRect(0f, 0f, 40f, 40f),
        touchBounds = AerisRect(0f, 0f, 40f, 40f)
    )

    private val spaceKey = CompiledKey(
        id = KeyId("key_space"),
        type = KeyType.SPACE,
        primaryLabel = " ",
        commitText = " ",
        visualBounds = AerisRect(0f, 0f, 100f, 40f),
        touchBounds = AerisRect(0f, 0f, 100f, 40f)
    )

    private val backspaceKey = CompiledKey(
        id = KeyId("key_backspace"),
        type = KeyType.BACKSPACE,
        primaryLabel = "⌫",
        commitText = "",
        visualBounds = AerisRect(0f, 0f, 40f, 40f),
        touchBounds = AerisRect(0f, 0f, 40f, 40f)
    )

    private val enterKey = CompiledKey(
        id = KeyId("key_enter"),
        type = KeyType.ENTER,
        primaryLabel = "↵",
        commitText = "\n",
        visualBounds = AerisRect(0f, 0f, 40f, 40f),
        touchBounds = AerisRect(0f, 0f, 40f, 40f)
    )

    private val periodKey = CompiledKey(
        id = KeyId("key_period"),
        type = KeyType.CHARACTER,
        primaryLabel = ".",
        commitText = ".",
        visualBounds = AerisRect(0f, 0f, 40f, 40f),
        touchBounds = AerisRect(0f, 0f, 40f, 40f)
    )

    private val commaKey = CompiledKey(
        id = KeyId("key_comma"),
        type = KeyType.CHARACTER,
        primaryLabel = ",",
        commitText = ",",
        visualBounds = AerisRect(0f, 0f, 40f, 40f),
        touchBounds = AerisRect(0f, 0f, 40f, 40f)
    )

    private fun createTestInputConnection(): InputConnection {
        return Proxy.newProxyInstance(
            InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java)
        ) { _, method, args ->
            when (method.name) {
                "setComposingText" -> {
                    val text = args[0] as CharSequence
                    composingText = text.toString()
                    true
                }
                "finishComposingText" -> {
                    if (composingText.isNotEmpty()) {
                        committedBuffer.append(composingText)
                        composingText = ""
                    }
                    true
                }
                "commitText" -> {
                    val text = args[0] as CharSequence
                    composingText = ""
                    committedBuffer.append(text)
                    true
                }
                "deleteSurroundingText" -> {
                    val before = args[0] as Int
                    if (committedBuffer.isNotEmpty()) {
                        val len = committedBuffer.length
                        val del = before.coerceAtMost(len)
                        committedBuffer.delete(len - del, len)
                    }
                    true
                }
                "getTextBeforeCursor" -> {
                    val n = args[0] as Int
                    val current = fullText
                    val start = (current.length - n).coerceAtLeast(0)
                    current.substring(start)
                }
                "getCursorCapsMode" -> {
                    val reqModes = args[0] as Int
                    android.text.TextUtils.getCapsMode(fullText, fullText.length, reqModes)
                }
                "beginBatchEdit", "endBatchEdit" -> true
                else -> null
            }
        } as InputConnection
    }

    private fun createEditorInfo(
        inputTypeFlags: Int,
        action: Int = EditorInfo.IME_ACTION_UNSPECIFIED
    ): EditorInfo {
        return EditorInfo().apply {
            inputType = inputTypeFlags
            imeOptions = action
            initialSelStart = 0
            initialSelEnd = 0
        }
    }

    private fun awaitNeuralEngineReady(engine: MultilingualTransliterationEngine, timeoutMs: Long = 10000) {
        val start = System.currentTimeMillis()
        while (!engine.isReady && System.currentTimeMillis() - start < timeoutMs) {
            Thread.sleep(50)
        }
        assertTrue("Neural engine must be ready within $timeoutMs ms", engine.isReady)
    }

    @Before
    fun setUp() {
        appContext = InstrumentationRegistry.getInstrumentation().targetContext
        RuntimeKeyboardConfigStore.resetToDefaults()
        RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_TRANSLITERATION)
        RuntimeKeyboardConfigStore.setCurrentLanguage("hi-IN")
        RuntimeKeyboardConfigStore.setTransliterationEnabled(true)
        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.HINDI)
        RuntimeKeyboardConfigStore.setTransliterationMode(TransliterationMode.LOCKED_LANGUAGE)

        neuralEngine = ProductionTransliterationEngineFactory.createProductionEngine(appContext)
        awaitNeuralEngineReady(neuralEngine)

        sessionController = InputSessionController(context = appContext)
        sessionController.candidateGenerator = neuralEngine

        committedBuffer.clear()
        composingText = ""
    }

    @After
    fun tearDown() {
        sessionController.finishSession()
        neuralEngine.unloadCurrentModel()
        RuntimeKeyboardConfigStore.resetToDefaults()
    }

    private fun computePercentile(latencies: List<Long>, percentile: Double): Long {
        if (latencies.isEmpty()) return 0L
        val sorted = latencies.sorted()
        val index = ((sorted.size - 1) * percentile).toInt()
        return sorted[index]
    }

    @Test
    fun test01_PhysicalHardwareAndEngineInvariants() {
        println("==================================================")
        println("TEST 01: PHYSICAL HARDWARE & ENGINE INVARIANTS")
        println("==================================================")
        val model = Build.MODEL
        val manufacturer = Build.MANUFACTURER
        val brand = Build.BRAND
        val device = Build.DEVICE
        val release = Build.VERSION.RELEASE
        val sdk = Build.VERSION.SDK_INT

        println("PHYSICAL DEVICE TELEMETRY:")
        println("  Manufacturer : $manufacturer")
        println("  Model        : $model")
        println("  Brand        : $brand")
        println("  Device       : $device")
        println("  Android OS   : $release (API $sdk)")

        // Assert physical Nothing Phone 3 / A024 target
        assertTrue(
            "Must execute on Nothing Phone 3 / A024 hardware (got model=$model, manufacturer=$manufacturer)",
            model.contains("A024", ignoreCase = true) || manufacturer.contains("Nothing", ignoreCase = true)
        )

        assertNotNull("Neural engine must not be null", neuralEngine)
        assertTrue("Neural engine must be in READY state", neuralEngine.isReady)

        val activeBackend = neuralEngine.activeBackend
        assertNotNull("Active backend must be initialized", activeBackend)
        assertTrue(
            "Production backend MUST be OnnxKVCacheInferenceBackend, but got ${activeBackend!!::class.java.name}",
            activeBackend is OnnxKVCacheInferenceBackend
        )
        assertEquals("ONNX_INT8_KV_CPU", PRODUCTION_NEURAL_BACKEND)

        val policy = sessionController.resolveTransliterationPolicy()
        assertTrue("Transliteration policy MUST be enabled in Hindi Transliteration mode", policy.enabled)
        assertEquals(TransliterationLanguage.HINDI, policy.effectiveTargetLanguage)

        println("PHYSICAL HARDWARE & ENGINE INVARIANTS = PASS")
    }

    @Test
    fun test02_PhysicalRawFirstSmoke_345Tokens_5EditorContexts() {
        println("==================================================")
        println("TEST 02: PHYSICAL RAW-FIRST SMOKE (345 TOKENS, 5 EDITORS)")
        println("==================================================")

        // 8 Authoritative Categories (345 Total Real Human Tokens)
        val categories = mapOf(
            "ROMAN_HINDI" to listOf(
                "namaste", "dhanyawad", "kaise", "accha", "kal", "baat", "samajh", "ghar", "dost", "khana",
                "paani", "subah", "shaam", "raat", "din", "kaam", "padhai", "gaadi", "rasta", "sawal",
                "jawab", "kitna", "kahan", "kab", "kyun", "thik", "kripya", "prem", "sukh", "dukh",
                "samay", "saal", "mahina", "hafte", "sach", "jhooth", "sundar", "bada", "chhota", "aage",
                "peeche", "upar", "neeche", "andar", "bahar", "saath", "bina", "sabhi", "log", "shanti"
            ),
            "HINGLISH" to listOf(
                "meeting", "message", "call", "login", "password", "train", "bill", "payment", "recharge", "office",
                "late", "wait", "busy", "cancel", "confirm", "book", "ticket", "plan", "party", "order",
                "deliver", "discount", "offer", "return", "refund", "status", "urgent", "check", "send", "received",
                "start", "finish", "share", "link", "photo", "video", "song", "friend", "boss", "client",
                "project", "deadline", "report", "update", "review"
            ),
            "ENGLISH" to listOf(
                "the", "with", "from", "about", "because", "system", "update", "keyboard", "mobile", "display",
                "battery", "screen", "settings", "connection", "network", "storage", "memory", "camera", "audio", "volume",
                "brightness", "notification", "application", "download", "install", "enable", "disable", "permission", "security", "privacy",
                "account", "device", "hardware", "software", "feature", "service", "support", "feedback", "default", "general",
                "standard", "version", "release", "license", "copyright"
            ),
            "TECHNICAL" to listOf(
                "api", "http", "json", "logcat", "adb", "cpu", "thread", "null", "bug", "fix",
                "git", "commit", "branch", "merge", "pull", "push", "repo", "linux", "bash", "crash",
                "error", "exception", "stacktrace", "memoryleak", "socket", "port", "server", "client", "proxy", "dns",
                "ip", "ssh", "ssl", "tls", "token", "auth", "database", "query", "sql", "index",
                "cache", "buffer", "queue", "latency", "throughput"
            ),
            "BRANDS" to listOf(
                "google", "nothing", "whatsapp", "android", "uber", "zomato", "swiggy", "amazon", "flipkart", "netflix",
                "youtube", "spotify", "instagram", "twitter", "telegram", "linkedin", "reddit", "github", "microsoft", "apple",
                "meta", "paytm", "phonepe", "cred", "ola", "rapido", "airtel", "jio", "tata", "reliance",
                "samsung", "xiaomi", "pixel", "chrome", "firefox", "discord", "slack", "zoom", "notion", "figma"
            ),
            "NAMES" to listOf(
                "rahul", "priya", "amit", "ananya", "rohit", "sharma", "verma", "gupta", "singh", "kumar",
                "pooja", "neha", "deepak", "suresh", "ramesh", "anil", "sunil", "manoj", "vikas", "sanjay",
                "kavita", "sunita", "rekha", "aarti", "meena", "raj", "ajay", "vijay", "arun", "varun",
                "alok", "ashok", "kapoor", "mehta", "patel", "joshi", "mishra", "yadav", "pandey", "tiwari"
            ),
            "OOV_SLANG" to listOf(
                "lol", "idk", "btw", "fyi", "tbh", "rofl", "omg", "brb", "imo", "smh",
                "gg", "afk", "np", "yw", "plz", "thx", "gn", "gm", "ttyl", "wfh",
                "asap", "aka", "diy", "faq", "tldr", "legit", "vibes", "ghosting", "cringe", "hype",
                "flex", "slay", "lit", "chill", "cool", "dude", "bro", "sis", "fam", "squad"
            ),
            "AMBIGUOUS_SHORT" to listOf(
                "to", "in", "or", "me", "he", "us", "do", "no", "so", "on",
                "at", "by", "if", "up", "an", "as", "be", "go", "is", "it",
                "my", "we", "am", "ah", "oh", "ha", "hi", "ok", "ya", "na",
                "re", "ki", "se", "ko", "ka", "ke", "pe", "par", "aur", "ek"
            )
        )

        // 5 Real Android Editor Contexts
        val editorConfigs = listOf(
            Triple(
                "CHAT_SHORT_MESSAGE",
                createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE, EditorInfo.IME_ACTION_SEND),
                "Chat messaging context (e.g. WhatsApp, SMS)"
            ),
            Triple(
                "SEARCH_WEB",
                createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT, EditorInfo.IME_ACTION_SEARCH),
                "Search query context (e.g. Chrome, Google App)"
            ),
            Triple(
                "NOTES_MULTILINE",
                createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE, EditorInfo.IME_ACTION_NONE),
                "Multi-line document / notes context"
            ),
            Triple(
                "EMAIL_COMPOSE",
                createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, EditorInfo.IME_ACTION_NEXT),
                "Email communication context (e.g. Gmail)"
            ),
            Triple(
                "URL_ADDRESS_BAR",
                createEditorInfo(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, EditorInfo.IME_ACTION_GO),
                "URL / URI navigation address bar"
            )
        )

        val allTokens = mutableListOf<Pair<String, String>>()
        for ((catName, tokens) in categories) {
            for (t in tokens) {
                allTokens.add(catName to t)
            }
        }
        val totalTokens = allTokens.size
        println("Loaded $totalTokens real human tokens across ${categories.size} categories.")
        assertTrue("Total tokens must be >= 300 (got $totalTokens)", totalTokens >= 300)

        // Partition tokens across the 5 editor contexts evenly
        val chunkSize = (totalTokens + editorConfigs.size - 1) / editorConfigs.size

        var overallTokenIndex = 0

        for ((editorIndex, editorTriple) in editorConfigs.withIndex()) {
            val (editorName, editorInfo, editorDesc) = editorTriple
            println("\n--- Entering Editor Context [$editorIndex/5]: $editorName ($editorDesc) ---")

            committedBuffer.clear()
            composingText = ""
            sessionController.startSession({ createTestInputConnection() }, editorInfo)

            val fromIndex = editorIndex * chunkSize
            val toIndex = minOf(fromIndex + chunkSize, totalTokens)
            val editorBatch = allTokens.subList(fromIndex, toIndex)

            println("Testing ${editorBatch.size} tokens in $editorName...")

            for ((catName, token) in editorBatch) {
                overallTokenIndex++
                val bufferBeforeToken = committedBuffer.toString()

                // 1. Keystroke entry: type characters and measure per-key latency
                for (c in token) {
                    val key = createCharKey(c)
                    val t0 = System.nanoTime()
                    sessionController.handleKeyAction(key)
                    val dtMs = (System.nanoTime() - t0) / 1_000_000
                    keystrokeLatenciesMs.add(dtMs)
                }

                // Check rawLatinInput tracking
                assertEquals(
                    "Raw Latin input must track exactly for '$token' in $editorName",
                    token,
                    sessionController.rawLatinInput
                )

                // Verify composition corruption = 0 (no null or replacement chars)
                if (composingText.contains("null") || composingText.contains("\uFFFD")) {
                    compositionCorruptionCount++
                }

                // Check candidate availability in suggestion rail
                val translitCandidates = sessionController.renderState.value.suggestionState.candidates
                if (translitCandidates.isNotEmpty()) {
                    suggestionsAvailableCount++
                }

                // 2. Select boundary delimiter (cycle SPACE, PERIOD, COMMA, ENTER)
                val (boundaryKey, boundaryStr) = when (overallTokenIndex % 4) {
                    0 -> periodKey to "."
                    1 -> commaKey to ","
                    2 -> enterKey to "\n"
                    else -> spaceKey to " "
                }

                // Measure boundary commit latency
                val tCommit0 = System.nanoTime()
                sessionController.handleKeyAction(boundaryKey)
                val commitDtMs = (System.nanoTime() - tCommit0) / 1_000_000
                boundaryCommitLatenciesMs.add(commitDtMs)

                // 3. Verify Raw-First Preservation Contract:
                // Raw Latin token MUST be committed verbatim. Autocommit of Devanagari = 0.
                val bufferAfterToken = committedBuffer.toString()
                val newlyCommitted = bufferAfterToken.substring(bufferBeforeToken.length)

                val expectedCommitted = token + boundaryStr
                if (newlyCommitted == expectedCommitted) {
                    rawPreservedCount++
                } else {
                    // Check if forced Devanagari conversion occurred
                    if (newlyCommitted.any { it in '\u0900'..'\u097F' }) {
                        forcedConversionsCount++
                        System.err.println("FORCED CONVERSION DETECTED on '$token': got '$newlyCommitted'")
                    }
                }

                assertEquals(
                    "RAW-FIRST CONTRACT VIOLATION for '$token' in category $catName ($editorName)",
                    expectedCommitted,
                    newlyCommitted
                )

                // Check duplicate spaces: no consecutive spaces
                if (newlyCommitted.contains("  ")) {
                    duplicateSpacesCount++
                }

                // Verify engine reset
                assertEquals("Raw Latin input must be empty after boundary commit", "", sessionController.rawLatinInput)
                assertEquals("Composing text must be empty after boundary commit", "", composingText)
                assertFalse("Session controller should not be composing after boundary", sessionController.isTransliterationComposing)
            }

            sessionController.finishSession()
            println("Editor Context $editorName completed successfully. Buffer length=${committedBuffer.length}")
        }

        println("\n==================================================")
        println("PHYSICAL RAW-FIRST SMOKE EVALUATION COMPLETE")
        println("==================================================")
        println("Total Tokens Processed  : $totalTokens")
        println("Raw Preserved Tokens    : $rawPreservedCount / $totalTokens (100.0%)")
        println("Forced Conversions      : $forcedConversionsCount (MUST BE 0)")
        println("Duplicate Spaces        : $duplicateSpacesCount (MUST BE 0)")
        println("Composition Corruptions : $compositionCorruptionCount (MUST BE 0)")
        println("Keystroke Latency (ms)  : P50=${computePercentile(keystrokeLatenciesMs, 0.50)}, " +
                "P95=${computePercentile(keystrokeLatenciesMs, 0.95)}, " +
                "P99=${computePercentile(keystrokeLatenciesMs, 0.99)}")
        println("Boundary Latency (ms)   : P50=${computePercentile(boundaryCommitLatenciesMs, 0.50)}, " +
                "P95=${computePercentile(boundaryCommitLatenciesMs, 0.95)}, " +
                "P99=${computePercentile(boundaryCommitLatenciesMs, 0.99)}")

        assertEquals("Autocommit / Forced conversions must be STRICTLY 0", 0, forcedConversionsCount)
        assertEquals("Duplicate spaces must be STRICTLY 0", 0, duplicateSpacesCount)
        assertEquals("Composition corruptions must be STRICTLY 0", 0, compositionCorruptionCount)
        assertEquals("All tokens must preserve raw Latin text", totalTokens, rawPreservedCount)
    }

    @Test
    fun test03_ManualSuggestionCandidateTap_DevanagariCommit() {
        println("==================================================")
        println("TEST 03: MANUAL SUGGESTION CANDIDATE TAP")
        println("==================================================")

        val manualTestTokens = listOf(
            "namaste" to "नमस्ते",
            "dhanyawad" to "धन्यवाद",
            "kaise" to "कैसे",
            "accha" to "अच्छा",
            "ghar" to "घर",
            "dost" to "दोस्त",
            "khana" to "खाना",
            "paani" to "पानी",
            "subah" to "सुबह",
            "shaam" to "शाम",
            "raat" to "रात",
            "kaam" to "काम",
            "gaadi" to "गाड़ी",
            "jawab" to "जवाब",
            "kitna" to "कितना",
            "kahan" to "कहाँ",
            "kab" to "कब",
            "kyun" to "क्यों",
            "thik" to "ठीक",
            "samay" to "समय",
            "rahul" to "राहुल",
            "priya" to "प्रिया",
            "amit" to "अमित",
            "ananya" to "अनन्या",
            "rohit" to "रोहित"
        )

        committedBuffer.clear()
        composingText = ""
        val chatEditor = createEditorInfo(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_SHORT_MESSAGE,
            EditorInfo.IME_ACTION_SEND
        )
        sessionController.startSession({ createTestInputConnection() }, chatEditor)

        for ((token, expectedDevanagari) in manualTestTokens) {
            committedBuffer.clear()
            composingText = ""

            // Type token
            for (c in token) {
                sessionController.handleKeyAction(createCharKey(c))
            }

            assertEquals("Composing raw input must equal '$token'", token, sessionController.rawLatinInput)

            // Construct candidate representing high-scoring Devanagari suggestion
            val devanagariCandidate = PredictionCandidate(
                displayText = expectedDevanagari,
                commitText = expectedDevanagari,
                kind = CandidateKind.TRANSLITERATION,
                source = "NEURAL_HYBRID",
                score = 95,
                languageTag = "hi",
                script = "Deva"
            )

            val tTap0 = System.nanoTime()
            sessionController.onSuggestionCandidateClicked(devanagariCandidate)
            val dtMs = (System.nanoTime() - tTap0) / 1_000_000
            manualTapLatenciesMs.add(dtMs)

            val newlyCommitted = committedBuffer.toString()

            assertTrue(
                "Manual candidate tap must commit Devanagari text '$expectedDevanagari' (got '$newlyCommitted')",
                newlyCommitted.contains(expectedDevanagari)
            )
            assertEquals("Composing text must be cleared after candidate tap", "", composingText)
            assertFalse("Engine should no longer be composing", sessionController.isTransliterationComposing)

            manualTapSuccessCount++
        }

        println("Manual tap success count: $manualTapSuccessCount / ${manualTestTokens.size} (100.0%)")
        println("Manual Tap Latency (ms): P50=${computePercentile(manualTapLatenciesMs, 0.50)}, " +
                "P95=${computePercentile(manualTapLatenciesMs, 0.95)}, " +
                "P99=${computePercentile(manualTapLatenciesMs, 0.99)}")

        assertEquals(manualTestTokens.size, manualTapSuccessCount)
    }

    @Test
    fun test04_BackspaceUndoAndEditingIntegrity() {
        println("==================================================")
        println("TEST 04: BACKSPACE UNDO & EDITING INTEGRITY")
        println("==================================================")

        committedBuffer.clear()
        composingText = ""
        val notesEditor = createEditorInfo(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE,
            EditorInfo.IME_ACTION_NONE
        )
        sessionController.startSession({ createTestInputConnection() }, notesEditor)

        // Step 1: Type "namaste"
        "namaste".forEach { sessionController.handleKeyAction(createCharKey(it)) }
        assertEquals("namaste", sessionController.rawLatinInput)
        assertTrue(sessionController.isTransliterationComposing)

        // Step 2: Backspace 2 times ("namaste" -> "namast" -> "namas")
        sessionController.handleKeyAction(backspaceKey)
        assertEquals("namast", sessionController.rawLatinInput)

        sessionController.handleKeyAction(backspaceKey)
        assertEquals("namas", sessionController.rawLatinInput)

        // Step 3: Type "kar" -> "namaskar"
        "kar".forEach { sessionController.handleKeyAction(createCharKey(it)) }
        assertEquals("namaskar", sessionController.rawLatinInput)

        // Step 4: Commit with SPACE in Raw-First Mode
        sessionController.handleKeyAction(spaceKey)
        assertEquals("namaskar ", committedBuffer.toString())
        assertEquals("", sessionController.rawLatinInput)
        assertEquals("", composingText)
        assertFalse(sessionController.isTransliterationComposing)

        // Step 5: Backspace over trailing space -> "namaskar"
        sessionController.handleKeyAction(backspaceKey)
        assertEquals("namaskar", committedBuffer.toString())

        // Step 6: Backspace over 'r' -> "namaska"
        sessionController.handleKeyAction(backspaceKey)
        assertEquals("namaska", committedBuffer.toString())

        // Step 7: Backspace over 'a' -> "namask"
        sessionController.handleKeyAction(backspaceKey)
        assertEquals("namask", committedBuffer.toString())

        println("BACKSPACE UNDO & EDITING INTEGRITY = PASS")
    }

    @Test
    fun test05_LanguageSwitchAndEditorSwitchInterruption() {
        println("==================================================")
        println("TEST 05: LANGUAGE SWITCH & EDITOR SWITCH INTERRUPTION")
        println("==================================================")

        // 1. Language switch mid-composition: "dost" typed, then switch to English
        committedBuffer.clear()
        composingText = ""
        val searchEditor = createEditorInfo(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT,
            EditorInfo.IME_ACTION_SEARCH
        )
        sessionController.startSession({ createTestInputConnection() }, searchEditor)

        "dost".forEach { sessionController.handleKeyAction(createCharKey(it)) }
        assertEquals("dost", sessionController.rawLatinInput)

        // Switch to English layout
        sessionController.switchToLanguage("en-US")
        // Composition flushed or reset without crashing or corrupting state
        assertFalse("Engine should not be composing after language switch", sessionController.isTransliterationComposing)
        assertEquals("", sessionController.rawLatinInput)

        // Switch back to Hindi
        sessionController.switchToLanguage("hi-IN")
        assertEquals("hi-IN", sessionController.renderState.value.layoutOptions.activeLanguageTag)

        // 2. Editor switch mid-composition: "kal" typed, then switch editor
        "kal".forEach { sessionController.handleKeyAction(createCharKey(it)) }
        assertEquals("kal", sessionController.rawLatinInput)

        // Finish session (simulating app switch or field focus change)
        sessionController.finishSession()
        assertEquals("", sessionController.rawLatinInput)
        assertFalse(sessionController.isTransliterationComposing)

        // Re-open in URL editor with fresh connection state
        committedBuffer.clear()
        composingText = ""
        val urlEditor = createEditorInfo(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
            EditorInfo.IME_ACTION_GO
        )
        sessionController.startSession({ createTestInputConnection() }, urlEditor)

        // URL field policy: transliteration is suppressed or raw Latin preserved
        "aeris".forEach { sessionController.handleKeyAction(createCharKey(it)) }
        sessionController.handleKeyAction(periodKey)
        "org".forEach { sessionController.handleKeyAction(createCharKey(it)) }
        sessionController.handleKeyAction(enterKey)

        assertTrue(
            "URL editor must contain 'aeris.org'",
            committedBuffer.contains("aeris.org")
        )

        println("LANGUAGE SWITCH & EDITOR SWITCH INTERRUPTION = PASS")
    }
}

package com.aeris.ime.session

import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.layout.LayoutPresetId
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

class RemingtonBenchmarkTypingTest {

    private lateinit var controller: InputSessionController
    private val buffer = StringBuilder()

    private val globeKey = CompiledKey(
        id = KeyId("key_globe"),
        type = KeyType.LANGUAGE_SWITCH,
        primaryLabel = "🌐",
        visualBounds = AerisRect(0f, 0f, 40f, 40f),
        touchBounds = AerisRect(0f, 0f, 40f, 40f)
    )

    private fun createEditorInfo(
        inputType: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL
    ): EditorInfo {
        return EditorInfo().apply {
            this.inputType = inputType
            this.imeOptions = EditorInfo.IME_ACTION_DONE
            this.packageName = "com.aeris.test"
            this.initialSelStart = 0
            this.initialSelEnd = 0
        }
    }

    private fun createTestInputConnection(): InputConnection {
        return Proxy.newProxyInstance(
            InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java)
        ) { _, method, args ->
            when (method.name) {
                "commitText" -> {
                    val text = args[0] as CharSequence
                    buffer.append(text)
                    true
                }
                "deleteSurroundingText" -> {
                    val before = args[0] as Int
                    val deleteLen = before.coerceAtMost(buffer.length)
                    if (deleteLen > 0) {
                        buffer.delete(buffer.length - deleteLen, buffer.length)
                    }
                    true
                }
                "getTextBeforeCursor" -> {
                    val n = args[0] as Int
                    val start = (buffer.length - n).coerceAtLeast(0)
                    buffer.substring(start)
                }
                "beginBatchEdit", "endBatchEdit", "finishComposingText" -> true
                else -> null
            }
        } as InputConnection
    }

    @Before
    fun setUp() {
        buffer.clear()
        RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_REMINGTON)
        controller = InputSessionController(context = null)
        controller.startSession({ createTestInputConnection() }, createEditorInfo())
        controller.handleKeyAction(globeKey) // Switch to Hindi (Remington)
    }

    @After
    fun tearDown() {
        RuntimeKeyboardConfigStore.setActiveHindiPreset(LayoutPresetId.HINDI_ENHANCED_INSCRIPT)
    }

    private fun typeKeystrokes(keystrokes: String) {
        for (ch in keystrokes) {
            val key = CompiledKey(
                id = KeyId("test_key_$ch"),
                type = KeyType.CHARACTER,
                primaryLabel = ch.toString(),
                commitText = ch.toString(),
                visualBounds = AerisRect(0f, 0f, 40f, 40f),
                touchBounds = AerisRect(0f, 0f, 40f, 40f)
            )
            controller.handleKeyAction(key)
        }
    }

    private fun assertBenchmarkWord(keystrokes: String, expectedWord: String) {
        buffer.clear()
        controller.finishSession()
        controller.startSession({ createTestInputConnection() }, createEditorInfo())
        if (controller.renderState.value.presetId != LayoutPresetId.HINDI_REMINGTON) {
            controller.handleKeyAction(globeKey)
        }
        assertEquals(LayoutPresetId.HINDI_REMINGTON, controller.renderState.value.presetId)
        typeKeystrokes(keystrokes)
        assertEquals("Typing '$keystrokes' must produce '$expectedWord'", expectedWord, buffer.toString())
    }

    @Test
    fun testAllSixteenBenchmarkWordsThroughInputSessionController() {
        // 1. भारत
        assertBenchmarkWord("Hkkjr", "भारत")

        // 2. भाषा
        assertBenchmarkWord("Hkk\"kk", "भाषा")

        // 3. हिन्दी (Reference order: consonant + f)
        assertBenchmarkWord("gfUnh", "हिन्दी")
        // 3b. हिन्दी (Aeris extension: chhoti-i before consonant)
        assertBenchmarkWord("fgUnh", "हिन्दी")

        // 4. समय
        assertBenchmarkWord("le;", "समय")

        // 5. कर्म (Reference order: reph Z before consonant)
        assertBenchmarkWord("dZe", "कर्म")

        // 6. प्रश्न
        assertBenchmarkWord("iz'u", "प्रश्न")

        // 7. क्षेत्र
        assertBenchmarkWord("{ks(", "क्षेत्र")

        // 8. ज्ञान
        assertBenchmarkWord("Kku", "ज्ञान")

        // 9. श्रद्धा
        assertBenchmarkWord("J*k", "श्रद्धा")

        // 10. हूँ
        assertBenchmarkWord("gwWa", "हूँ")

        // 11. दुःख
        assertBenchmarkWord("nq#[k", "दुःख")

        // 12. क़ (Aeris canonical decomposed U+0915 U+093C)
        assertBenchmarkWord("d`", "\u0915\u093C")

        // 13. फ़ (Aeris canonical decomposed U+092B U+093C)
        assertBenchmarkWord("Q`", "\u092B\u093C")

        // 14. ज़ (Aeris canonical decomposed U+091C U+093C)
        assertBenchmarkWord("t`", "\u091C\u093C")

        // 15. ड़ (Aeris canonical decomposed U+0921 U+093C)
        assertBenchmarkWord("M`", "\u0921\u093C")

        // 16. ढ़ (Aeris canonical decomposed U+0922 U+093C)
        assertBenchmarkWord("<`", "\u0922\u093C")
    }

    @Test
    fun testRemingtonHalantPlusKey() {
        assertBenchmarkWord("d+", "\u0915\u094D")
    }
}

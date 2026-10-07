package com.aeris.ime.session

import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import com.aeris.core.model.config.RuntimeKeyboardConfigStore
import com.aeris.core.model.geometry.AerisRect
import com.aeris.core.model.key.CompiledKey
import com.aeris.core.model.key.KeyId
import com.aeris.core.model.key.KeyType
import com.aeris.core.model.transliteration.TransliterationLanguage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.lang.reflect.Proxy

@OptIn(ExperimentalCoroutinesApi::class)
class KeypressDispatchBenchmarkTest {

    private lateinit var testScope: TestScope
    private lateinit var controller: InputSessionController
    private val committedBuffer = StringBuilder()
    private var composingText = ""

    private fun createKey(char: Char): CompiledKey {
        return CompiledKey(
            id = KeyId("key_$char"),
            type = KeyType.CHARACTER,
            primaryLabel = char.toString(),
            commitText = char.toString(),
            visualBounds = AerisRect(0f, 0f, 40f, 40f),
            touchBounds = AerisRect(0f, 0f, 40f, 40f)
        )
    }

    private fun createTestInputConnection(): InputConnection {
        return Proxy.newProxyInstance(
            InputConnection::class.java.classLoader,
            arrayOf(InputConnection::class.java)
        ) { _, method, args ->
            when (method.name) {
                "setComposingText" -> {
                    composingText = (args[0] as CharSequence).toString()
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
                    composingText = ""
                    committedBuffer.append(args[0] as CharSequence)
                    true
                }
                "getTextBeforeCursor" -> committedBuffer.toString() + composingText
                "beginBatchEdit", "endBatchEdit" -> true
                else -> null
            }
        } as InputConnection
    }

    private fun createEditorInfo(): EditorInfo {
        return EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_NORMAL
            initialSelStart = 0
            initialSelEnd = 0
        }
    }

    @Before
    fun setUp() {
        testScope = TestScope()
        RuntimeKeyboardConfigStore.resetToDefaults()
        RuntimeKeyboardConfigStore.setTransliterationEnabled(true)
        RuntimeKeyboardConfigStore.setTransliterationTargetLanguage(TransliterationLanguage.HINDI)

        controller = InputSessionController(coroutineScope = testScope)
        committedBuffer.clear()
        composingText = ""
        controller.startSession({ createTestInputConnection() }, createEditorInfo())
    }

    @After
    fun tearDown() {
        controller.finishSession()
        RuntimeKeyboardConfigStore.resetToDefaults()
    }

    @Test
    fun testKeypressRuntimeDispatchLatencyBenchmark() {
        val testKeys = "namastebharatghar".map { createKey(it) }

        // Warm-up 100 keystrokes
        for (i in 0 until 100) {
            val key = testKeys[i % testKeys.size]
            controller.handleKeyAction(key)
        }
        controller.finalizeTransliterationAndReset()

        // Benchmark 1,000 keystroke dispatches
        val timingsMs = ArrayList<Double>(1000)
        for (i in 0 until 1000) {
            val key = testKeys[i % testKeys.size]
            val t0 = System.nanoTime()
            controller.handleKeyAction(key)
            val dtMs = (System.nanoTime() - t0) / 1_000_000.0
            timingsMs.add(dtMs)
            if ((i + 1) % 7 == 0) {
                controller.finalizeTransliterationAndReset()
            }
        }

        timingsMs.sort()
        val p50 = timingsMs[(timingsMs.size * 0.50).toInt()]
        val p95 = timingsMs[(timingsMs.size * 0.95).toInt()]
        val p99 = timingsMs[(timingsMs.size * 0.99).toInt()]

        println("KEYPRESS_RUNTIME_DISPATCH_P50_MS: %.4f ms".format(p50))
        println("KEYPRESS_RUNTIME_DISPATCH_P95_MS: %.4f ms".format(p95))
        println("KEYPRESS_RUNTIME_DISPATCH_P99_MS: %.4f ms".format(p99))

        // Invariant assertion: Keypress dispatch must be sub-millisecond (non-blocking)
        assertTrue("KEYPRESS_RUNTIME_DISPATCH_P50_MS must be < 1.0ms (was $p50 ms)", p50 < 1.0)
        assertTrue("KEYPRESS_RUNTIME_DISPATCH_P95_MS must be < 5.0ms (was $p95 ms)", p95 < 5.0)
    }
}

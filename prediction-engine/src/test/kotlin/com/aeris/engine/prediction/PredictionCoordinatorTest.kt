package com.aeris.engine.prediction

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.PredictionPolicy
import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.core.model.prediction.PredictionResult
import com.aeris.engine.prediction.autocorrect.AutocorrectCandidate
import com.aeris.engine.prediction.coordinator.PredictionCoordinator
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PredictionCoordinatorTest {

    private class DelayedTestEngine(private val delayMs: Long = 20) : PredictionEngine {
        override suspend fun predict(request: PredictionRequest): PredictionResult {
            delay(delayMs)
            return PredictionResult(
                sessionGeneration = request.sessionGeneration,
                compositionRevision = request.compositionRevision,
                requestSequence = request.requestSequence,
                candidates = listOf(
                    PredictionCandidate(
                        displayText = "match_${request.composingPrefix}",
                        commitText = "match_${request.composingPrefix}",
                        kind = CandidateKind.COMPLETION,
                        source = "test",
                        score = 100
                    )
                )
            )
        }

        override fun evaluateWordCommit(token: String, policy: PredictionPolicy): AutocorrectCandidate? = null
        override fun learnWord(word: String, policy: PredictionPolicy) {}
    }

    @Test
    fun sameTurnRolloverPublishesTheNewestRevision() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val coordinator = PredictionCoordinator(DelayedTestEngine(), scope)
        scope.advanceUntilIdle()
        // Two completed taps drain synchronously when the oldest thumb lifts.
        for (i in 1L..2L) {
            coordinator.submitRequest(PredictionRequest(
                sessionGeneration = 1L, compositionRevision = i, requestSequence = i,
                composingPrefix = if (i == 1L) "a" else "ab"
            ))
        }
        scope.advanceUntilIdle()
        assertEquals(2L, coordinator.suggestionState.value.compositionRevision)
        assertEquals("match_ab", coordinator.suggestionState.value.candidates.single().displayText)
    }

    @Test
    fun firstCharacterIsNotLostBeforeCollectionStarts() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        val coordinator = PredictionCoordinator(DelayedTestEngine(), scope)
        coordinator.submitRequest(PredictionRequest(1, 1, 1, "m"))
        scope.advanceUntilIdle()
        assertEquals("match_m", coordinator.suggestionState.value.candidates.single().commitText)
        assertEquals("m", coordinator.suggestionState.value.composingPrefix)
    }

    @Test
    fun suppressionClearsTheFirstQueuedRequestAndRejectsFutureSequences() = runTest {
        val scope = TestScope(StandardTestDispatcher(testScheduler))
        var calls = 0
        val base = DelayedTestEngine()
        val bad = object : PredictionEngine by base {
            override suspend fun predict(request: PredictionRequest): PredictionResult {
                calls++
                return base.predict(request).copy(requestSequence = request.requestSequence + 1)
            }
        }
        val coordinator = PredictionCoordinator(bad, scope)
        val request = PredictionRequest(0, 0, 0, "a")
        coordinator.submitRequest(request)
        coordinator.submitRequest(request.copy(policy = PredictionPolicy.Suppressed))
        scope.advanceUntilIdle()
        assertEquals(0, calls)
        coordinator.submitRequest(request)
        scope.advanceUntilIdle()
        assertEquals(1, calls)
        assertFalse(coordinator.suggestionState.value.isVisible)
    }

    @Test
    fun testFreshnessDropsStaleResults() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val engine = DelayedTestEngine(delayMs = 50)
        val coordinator = PredictionCoordinator(engine, testScope)

        // Dispatched request 1
        coordinator.submitRequest(
            PredictionRequest(
                sessionGeneration = 1L,
                compositionRevision = 1L,
                requestSequence = 1L,
                composingPrefix = "a"
            )
        )

        testScope.advanceTimeBy(10)

        // Immediately submit request 2 with higher revision
        coordinator.submitRequest(
            PredictionRequest(
                sessionGeneration = 1L,
                compositionRevision = 2L,
                requestSequence = 2L,
                composingPrefix = "ab"
            )
        )

        testScope.advanceUntilIdle()

        val state = coordinator.suggestionState.value
        assertTrue(state.isVisible)
        assertEquals(1, state.candidates.size)
        assertEquals("match_ab", state.candidates[0].displayText)
        assertEquals(2L, state.compositionRevision)
    }

    @Test
    fun testSensitiveContextClearsSuggestions() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val engine = DelayedTestEngine(delayMs = 10)
        val coordinator = PredictionCoordinator(engine, testScope)

        coordinator.submitRequest(
            PredictionRequest(
                sessionGeneration = 1L,
                compositionRevision = 1L,
                requestSequence = 1L,
                composingPrefix = "secret",
                policy = PredictionPolicy.Suppressed
            )
        )

        testScope.advanceUntilIdle()
        assertFalse(coordinator.suggestionState.value.isVisible)
        assertTrue(coordinator.suggestionState.value.candidates.isEmpty())
    }

    @Test
    fun testLanguageSwitchDropsOldEnglishResultWhenSwitchingToHindi() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val engine = DelayedTestEngine(delayMs = 40)
        val coordinator = PredictionCoordinator(engine, testScope)

        // 1. English request in flight (generation 1)
        coordinator.submitRequest(
            PredictionRequest(
                sessionGeneration = 1L,
                compositionRevision = 1L,
                requestSequence = 1L,
                composingPrefix = "hel",
                policy = PredictionPolicy(true, true, true, "en-US")
            )
        )

        testScope.advanceTimeBy(10) // English request is still processing

        // 2. User switches language to Hindi: reset + generation increment to 2
        coordinator.reset()
        val hindiPolicy = PredictionPolicy(true, false, false, "hi-IN")
        coordinator.submitRequest(
            PredictionRequest(
                sessionGeneration = 2L,
                compositionRevision = 1L,
                requestSequence = 2L,
                composingPrefix = "भा",
                policy = hindiPolicy
            )
        )

        testScope.advanceUntilIdle()

        val state = coordinator.suggestionState.value
        assertTrue(state.isVisible)
        assertEquals(2L, state.sessionGeneration)
        assertEquals("match_भा", state.candidates[0].displayText)
        // Late English result (generation 1) was completely dropped
        assertFalse(state.candidates.any { it.displayText.contains("hel") })
    }

    @Test
    fun testLanguageSwitchDropsOldHindiResultWhenSwitchingToEnglish() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val engine = DelayedTestEngine(delayMs = 40)
        val coordinator = PredictionCoordinator(engine, testScope)

        // 1. Hindi request in flight (generation 2)
        coordinator.submitRequest(
            PredictionRequest(
                sessionGeneration = 2L,
                compositionRevision = 1L,
                requestSequence = 1L,
                composingPrefix = "भार",
                policy = PredictionPolicy(true, false, false, "hi-IN")
            )
        )

        testScope.advanceTimeBy(10) // Hindi request is processing

        // 2. User switches language back to English: reset + generation increment to 3
        coordinator.reset()
        val enPolicy = PredictionPolicy(true, true, true, "en-US")
        coordinator.submitRequest(
            PredictionRequest(
                sessionGeneration = 3L,
                compositionRevision = 1L,
                requestSequence = 2L,
                composingPrefix = "tha",
                policy = enPolicy
            )
        )

        testScope.advanceUntilIdle()

        val state = coordinator.suggestionState.value
        assertTrue(state.isVisible)
        assertEquals(3L, state.sessionGeneration)
        assertEquals("match_tha", state.candidates[0].displayText)
        // Late Hindi result (generation 2) was completely dropped
        assertFalse(state.candidates.any { it.displayText.contains("भार") })
    }

    @Test
    fun testRapidHindiTypingRevisionFreshness() = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        val testScope = TestScope(testDispatcher)
        val engine = DelayedTestEngine(delayMs = 30)
        val coordinator = PredictionCoordinator(engine, testScope)
        val hindiPolicy = PredictionPolicy(true, false, false, "hi-IN")

        // 1. Type "भ" (rev 1)
        coordinator.submitRequest(
            PredictionRequest(
                sessionGeneration = 1L,
                compositionRevision = 1L,
                requestSequence = 1L,
                composingPrefix = "भ",
                policy = hindiPolicy
            )
        )
        testScope.advanceTimeBy(5)

        // 2. Rapidly type "भा" (rev 2)
        coordinator.submitRequest(
            PredictionRequest(
                sessionGeneration = 1L,
                compositionRevision = 2L,
                requestSequence = 2L,
                composingPrefix = "भा",
                policy = hindiPolicy
            )
        )
        testScope.advanceTimeBy(5)

        // 3. Rapidly type "भार" (rev 3)
        coordinator.submitRequest(
            PredictionRequest(
                sessionGeneration = 1L,
                compositionRevision = 3L,
                requestSequence = 3L,
                composingPrefix = "भार",
                policy = hindiPolicy
            )
        )

        testScope.advanceUntilIdle()

        val state = coordinator.suggestionState.value
        assertTrue(state.isVisible)
        assertEquals(3L, state.compositionRevision)
        assertEquals("match_भार", state.candidates[0].displayText)
    }
}

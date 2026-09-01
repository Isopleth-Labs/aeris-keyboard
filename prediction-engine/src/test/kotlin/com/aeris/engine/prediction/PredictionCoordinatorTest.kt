package com.aeris.engine.prediction

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.PredictionRequest
import com.aeris.core.model.prediction.PredictionResult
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
                isSensitiveContext = true
            )
        )

        testScope.advanceUntilIdle()
        assertFalse(coordinator.suggestionState.value.isVisible)
        assertTrue(coordinator.suggestionState.value.candidates.isEmpty())
    }
}

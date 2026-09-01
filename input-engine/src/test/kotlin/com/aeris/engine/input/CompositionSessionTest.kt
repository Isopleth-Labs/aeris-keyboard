package com.aeris.engine.input

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompositionSessionTest {

    @Test
    fun testTypingAndBackspaceLifecycle() {
        val session = CompositionSession()
        session.startNewSession(isSensitive = false)

        val req1 = session.onCharacterTyped("h")
        assertEquals("h", req1.composingPrefix)
        assertEquals(1L, req1.compositionRevision)

        val req2 = session.onCharacterTyped("e")
        assertEquals("he", req2.composingPrefix)
        assertEquals(2L, req2.compositionRevision)

        val req3 = session.onCharacterTyped("l")
        assertEquals("hel", req3.composingPrefix)

        val reqBack = session.onBackspace()
        assertEquals("he", reqBack.composingPrefix)
        assertEquals(4L, reqBack.compositionRevision)

        val token = session.getActiveComposingToken()
        assertTrue(token.isComposingActive)
        assertEquals("he", token.text)
        assertEquals(2, token.replacementLength)
    }

    @Test
    fun testWordSeparatorAndHistoryTracking() {
        val session = CompositionSession()
        session.startNewSession(isSensitive = false)

        session.onCharacterTyped("t")
        session.onCharacterTyped("h")
        session.onCharacterTyped("e")

        val reqSep = session.onWordSeparator(" ")
        assertEquals("", reqSep.composingPrefix)
        assertEquals(listOf("the"), reqSep.precedingWords)

        val token = session.getActiveComposingToken()
        assertFalse(token.isComposingActive)
    }

    @Test
    fun testCandidateAcceptancePlan() {
        val session = CompositionSession()
        session.startNewSession(isSensitive = false)

        session.onCharacterTyped("h")
        session.onCharacterTyped("e")
        session.onCharacterTyped("l")

        val candidate = PredictionCandidate(
            displayText = "hello",
            commitText = "hello",
            kind = CandidateKind.COMPLETION,
            source = "dictionary",
            score = 100
        )

        val plan = session.createCandidateAcceptancePlan(candidate, addTrailingSpace = true)
        assertEquals(3, plan.charsToDeleteBeforeCursor)
        assertEquals("hello ", plan.textToCommit)
        assertEquals("", plan.postAcceptanceRequest.composingPrefix)
        assertEquals(listOf("hello"), plan.postAcceptanceRequest.precedingWords)
    }

    @Test
    fun testExternalCursorMoveResetsComposingState() {
        val session = CompositionSession()
        session.startNewSession(isSensitive = false)

        session.onCharacterTyped("a")
        session.onCharacterTyped("b")
        assertTrue(session.getActiveComposingToken().isComposingActive)

        session.onExternalCursorOrSelectionChange()
        assertFalse(session.getActiveComposingToken().isComposingActive)
    }
}

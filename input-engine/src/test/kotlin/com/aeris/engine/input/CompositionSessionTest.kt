package com.aeris.engine.input

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.PredictionPolicy
import com.aeris.core.model.prediction.SeparatorPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompositionSessionTest {

    @Test
    fun testTypingAndBackspaceLifecycle() {
        val session = CompositionSession()
        session.startNewSession(PredictionPolicy.Default)

        val req1 = session.onCharacterTyped("h")
        assertEquals("h", req1.composingPrefix)
        assertEquals(1L, req1.compositionRevision)

        val req2 = session.onCharacterTyped("e")
        assertEquals("he", req2.composingPrefix)
        assertEquals(2L, req2.compositionRevision)

        val req3 = session.onCharacterTyped("l")
        assertEquals("hel", req3.composingPrefix)

        val planBack = session.onBackspace()
        assertTrue(planBack is BackspacePlan.DeleteOne)
        val reqBack = (planBack as BackspacePlan.DeleteOne).postRequest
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
        session.startNewSession(PredictionPolicy.Default)

        session.onCharacterTyped("t")
        session.onCharacterTyped("h")
        session.onCharacterTyped("e")

        val planSep = session.onWordSeparator(" ")
        assertEquals(0, planSep.charsToDeleteBeforeCursor)
        assertEquals(" ", planSep.textToCommit)
        assertNull(planSep.transaction)
        assertEquals("", planSep.postRequest.composingPrefix)
        assertEquals(listOf("the"), planSep.postRequest.precedingWords)

        val token = session.getActiveComposingToken()
        assertFalse(token.isComposingActive)
    }

    @Test
    fun testAutocorrectAndImmediateBackspaceUndoCycle() {
        val session = CompositionSession()
        session.startNewSession(PredictionPolicy.Default)

        // Type "teh"
        session.onCharacterTyped("t")
        session.onCharacterTyped("e")
        session.onCharacterTyped("h")

        // User hits Space -> Autocorrect triggers "the"
        val sepPlan = session.onWordSeparator(" ", correctionCandidate = "the")
        assertEquals(3, sepPlan.charsToDeleteBeforeCursor) // delete "teh"
        assertEquals("the ", sepPlan.textToCommit) // commit "the "
        assertNotNull(sepPlan.transaction)
        assertEquals("teh", sepPlan.transaction?.originalToken)
        assertEquals("the", sepPlan.transaction?.correctedToken)

        // Immediate Backspace -> Reverts autocorrect
        val backPlan1 = session.onBackspace()
        assertTrue(backPlan1 is BackspacePlan.RevertAutocorrect)
        val revertPlan = backPlan1 as BackspacePlan.RevertAutocorrect
        assertEquals(4, revertPlan.charsToDelete) // delete "the "
        assertEquals("teh", revertPlan.textToRestore) // restore "teh"
        assertEquals("teh", revertPlan.postRequest.composingPrefix)

        // Second Backspace -> Normal deletion on restored token ("teh" -> "te")
        val backPlan2 = session.onBackspace()
        assertTrue(backPlan2 is BackspacePlan.DeleteOne)
        val deletePlan = backPlan2 as BackspacePlan.DeleteOne
        assertEquals("te", deletePlan.postRequest.composingPrefix)
    }

    @Test
    fun testAutocorrectRevertExpiresOnNewCharacter() {
        val session = CompositionSession()
        session.startNewSession(PredictionPolicy.Default)

        session.onCharacterTyped("t")
        session.onCharacterTyped("e")
        session.onCharacterTyped("h")

        session.onWordSeparator(" ", correctionCandidate = "the")
        assertNotNull(session.activeTransaction)

        // Type new character 'a' -> Invalidate revert state
        session.onCharacterTyped("a")
        assertNull(session.activeTransaction)

        // Backspace should now be a normal delete of 'a'
        val backPlan = session.onBackspace()
        assertTrue(backPlan is BackspacePlan.DeleteOne)
    }

    @Test
    fun testCandidateAcceptancePlan() {
        val session = CompositionSession()
        session.startNewSession(PredictionPolicy.Default)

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

        val plan = session.createCandidateAcceptancePlan(candidate, SeparatorPolicy.SPACE)
        assertEquals(3, plan.charsToDeleteBeforeCursor)
        assertEquals("hello ", plan.textToCommit)
        assertEquals("", plan.postAcceptanceRequest.composingPrefix)
        assertEquals(listOf("hello"), plan.postAcceptanceRequest.precedingWords)
    }

    @Test
    fun testExternalCursorMoveResetsComposingState() {
        val session = CompositionSession()
        session.startNewSession(PredictionPolicy.Default)

        session.onCharacterTyped("a")
        session.onCharacterTyped("b")
        assertTrue(session.getActiveComposingToken().isComposingActive)

        session.onExternalCursorOrSelectionChange()
        assertFalse(session.getActiveComposingToken().isComposingActive)
        assertNull(session.activeTransaction)
    }
}

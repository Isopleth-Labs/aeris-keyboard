package com.aeris.ime.ui

import com.aeris.core.model.prediction.CandidateKind
import com.aeris.core.model.prediction.PredictionCandidate
import com.aeris.core.model.prediction.SuggestionState
import org.junit.Assert.*
import org.junit.Test

class SuggestionSlotsTest {
    private val first = PredictionCandidate("one", "one", CandidateKind.COMPLETION, "test", 10)
    private val second = first.copy(displayText = "two", commitText = "two")
    private val third = first.copy(displayText = "three", commitText = "three")

    @Test fun bestResultStaysCenteredWhenAlternativesArrive() {
        val single = SuggestionState(listOf(first))
        assertEquals(SuggestionSlots(null, first, null, true), single.visibleSlots())
        assertEquals(SuggestionSlots(second, first, null, true), SuggestionState(listOf(first, second)).visibleSlots())
        val three = SuggestionState(listOf(first, second, third))
        assertEquals(SuggestionSlots(second, first, third, true), three.visibleSlots())
        assertEquals(three.visibleSlots(), three.copy(candidates = three.candidates + first).visibleSlots())
    }

    @Test fun romanChoiceStaysLeftOfTheLiveHindiPreview() {
        val roman = first.copy(source = "RAW_LATIN")
        val preview = second.copy(kind = CandidateKind.TRANSLITERATION)
        val slots = SuggestionState(listOf(roman, preview, third)).visibleSlots()
        assertSame(roman, slots.left)
        assertSame(preview, slots.center)
        assertSame(third, slots.right)
        assertSame(roman, SuggestionState(listOf(roman)).visibleSlots().center)
    }

    @Test fun ignoreRevisionOnlyChangesButPropagateCommitChanges() {
        val state = SuggestionState(listOf(first))
        assertEquals(state.visibleSlots(), state.copy(sessionGeneration = 2, compositionRevision = 9).visibleSlots())
        val replacement = first.copy(commitText = "different")
        val changed = state.copy(candidates = listOf(replacement)).visibleSlots()
        assertNotEquals(state.visibleSlots(), changed)
        assertSame(replacement, changed.center)
    }

    @Test fun clearingCandidatesRemovesAllTargets() {
        val idle = SuggestionState.Idle
        assertEquals(SuggestionSlots(null, null, null, false), idle.visibleSlots())
        assertEquals(SuggestionSlots(null, null, null, true), idle.copy(composingPrefix = "a").visibleSlots())
    }
}

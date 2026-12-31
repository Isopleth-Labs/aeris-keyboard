package com.aeris.ime.session

import com.aeris.ime.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticPrivacyTest {
    @Test fun releaseCannotOptInAndDisablingPurgesBufferedRecords() {
        val tracer = TransliterationDebugTracer
        try {
            tracer.isEnabled = true
            assertEquals(BuildConfig.DEBUG, tracer.isEnabled)
            tracer.recordToken(TransliterationDebugTracer.TokenTraceRecord(
                "test", "test", TransliterationDebugTracer.BoundaryDecision.SPACE,
                "hi", "test", null, emptyList(), emptyList(), emptyList(), "test", 1, 1
            ))
            assertEquals(if (BuildConfig.DEBUG) 1 else 0, tracer.getRecords().size)
            tracer.isEnabled = false
            assertTrue(tracer.getRecords().isEmpty())
        } finally {
            tracer.isEnabled = false
            tracer.clear()
        }
    }
}

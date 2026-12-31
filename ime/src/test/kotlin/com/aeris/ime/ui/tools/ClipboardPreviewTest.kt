package com.aeris.ime.ui.tools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClipboardPreviewTest {
    @Test fun plainTextRequiresCurrentItem() {
        val preview = requireNotNull(ClipboardPreview.create(10L, false, "sample"))
        assertEquals("sample", preview.label)
        assertEquals("sample", preview.pasteIfCurrent(10L, false, "sample"))
        assertNull(preview.pasteIfCurrent(11L, false, "sample"))
        assertNull(preview.pasteIfCurrent(10L, false, "changed"))
        assertNull(preview.pasteIfCurrent(10L, true, "sample"))
    }

    @Test fun sensitiveContentIsHiddenAndRequiresAnExplicitCurrentPaste() {
        val preview = requireNotNull(ClipboardPreview.create(10L, true, "synthetic"))
        assertEquals("Paste sensitive text", preview.label)
        assertNull(preview.pasteIfCurrent(11L, true, "changed"))
        assertNull(preview.pasteIfCurrent(10L, false, "synthetic"))
        assertNull(preview.pasteIfCurrent(10L, true, null))
        assertEquals("synthetic", preview.pasteIfCurrent(10L, true, "synthetic"))
    }

    @Test fun missingIdentityOrNonTextDoesNotProduceAPasteTarget() {
        assertNull(ClipboardPreview.create(0L, true, "hidden"))
        assertNull(ClipboardPreview.create(2L, false, null))
        assertNull(ClipboardPreview.create(2L, false, "  "))
    }
}

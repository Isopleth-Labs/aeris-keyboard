package com.aeris.ime.ui.tools

/** A marked clip must never leave its text in Compose state or accessibility labels. */
internal class ClipboardPreview private constructor(
    private val timestamp: Long,
    private val visibleText: String?
) {
    val label: String get() = visibleText ?: "Paste sensitive text"

    fun pasteIfCurrent(currentTimestamp: Long, sensitive: Boolean, text: CharSequence?): String? {
        if (timestamp != currentTimestamp || sensitive != (visibleText == null)) return null
        val value = text?.toString()?.takeIf { it.isNotBlank() } ?: return null
        return value.takeIf { sensitive || it == visibleText }
    }

    companion object {
        fun create(timestamp: Long, sensitive: Boolean, text: CharSequence?): ClipboardPreview? {
            if (text.isNullOrBlank()) return null
            // Without an identity we cannot safely revalidate an obscured preview.
            if (sensitive && timestamp <= 0L) return null
            return ClipboardPreview(timestamp, if (sensitive) null else text.toString())
        }
    }
}

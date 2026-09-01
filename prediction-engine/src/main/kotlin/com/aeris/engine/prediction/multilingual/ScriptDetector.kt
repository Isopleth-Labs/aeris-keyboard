package com.aeris.engine.prediction.multilingual

enum class ScriptType {
    LATIN,
    DEVANAGARI,
    GUJARATI,
    UNKNOWN
}

object ScriptDetector {

    fun detectScript(text: String): ScriptType {
        if (text.isEmpty()) return ScriptType.LATIN

        for (i in 0 until text.length) {
            val codePoint = text.codePointAt(i)
            when (codePoint) {
                in 0x0A80..0x0AFF -> return ScriptType.GUJARATI
                in 0x0900..0x097F -> return ScriptType.DEVANAGARI
                in 0x0041..0x005A, in 0x0061..0x007A, in 0x00C0..0x024F -> return ScriptType.LATIN
            }
        }
        return ScriptType.LATIN
    }
}

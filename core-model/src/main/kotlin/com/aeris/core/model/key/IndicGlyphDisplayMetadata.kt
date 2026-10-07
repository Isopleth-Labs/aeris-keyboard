package com.aeris.core.model.key

import kotlinx.serialization.Serializable

@Serializable
enum class IndicGlyphClassification {
    BASE,
    ABOVE_MARK,
    BELOW_MARK,
    LEFT_MATRA,
    RIGHT_MATRA,
    VIRAMA,
    NUKTA,
    CONJUNCT
}

@Serializable
data class IndicGlyphMetadata(
    val classification: IndicGlyphClassification,
    val displayLabel: String,
    val canonicalCommitText: String,
    val opticalScaleFactor: Float = 1.0f,
    val verticalOffsetDp: Float = 0.0f
) {
    companion object {
        const val DOTTED_CIRCLE = "◌" // U+25CC

        fun classify(text: String): IndicGlyphMetadata {
            if (text.isEmpty()) {
                return IndicGlyphMetadata(IndicGlyphClassification.BASE, text, text)
            }
            val raw = if (text.startsWith(DOTTED_CIRCLE)) text.removePrefix(DOTTED_CIRCLE) else text

            return when (raw) {
                // VIRAMA / HALANT (्)
                "\u094D" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.VIRAMA,
                    displayLabel = "$DOTTED_CIRCLE\u094D",
                    canonicalCommitText = "\u094D",
                    opticalScaleFactor = 1.05f,
                    verticalOffsetDp = 0.0f
                )
                // NUKTA (़)
                "\u093C" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.NUKTA,
                    displayLabel = "$DOTTED_CIRCLE\u093C",
                    canonicalCommitText = "\u093C",
                    opticalScaleFactor = 1.05f,
                    verticalOffsetDp = 0.0f
                )
                // LEFT MATRA (ि)
                "\u093F" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.LEFT_MATRA,
                    displayLabel = "$DOTTED_CIRCLE\u093F",
                    canonicalCommitText = "\u093F",
                    opticalScaleFactor = 1.0f,
                    verticalOffsetDp = 0.0f
                )
                // RIGHT MATRAS (ा, ी, ो, ौ)
                "\u093E" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.RIGHT_MATRA,
                    displayLabel = "$DOTTED_CIRCLE\u093E",
                    canonicalCommitText = "\u093E",
                    opticalScaleFactor = 1.0f
                )
                "\u0940" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.RIGHT_MATRA,
                    displayLabel = "$DOTTED_CIRCLE\u0940",
                    canonicalCommitText = "\u0940",
                    opticalScaleFactor = 1.0f
                )
                "\u094B" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.RIGHT_MATRA,
                    displayLabel = "$DOTTED_CIRCLE\u094B",
                    canonicalCommitText = "\u094B",
                    opticalScaleFactor = 1.0f
                )
                "\u094C" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.RIGHT_MATRA,
                    displayLabel = "$DOTTED_CIRCLE\u094C",
                    canonicalCommitText = "\u094C",
                    opticalScaleFactor = 1.0f
                )
                // ABOVE MARKS (ं, ँ, े, ै, ॅ, ॉ)
                "\u0902" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.ABOVE_MARK,
                    displayLabel = "$DOTTED_CIRCLE\u0902",
                    canonicalCommitText = "\u0902",
                    opticalScaleFactor = 1.05f
                )
                "\u0901" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.ABOVE_MARK,
                    displayLabel = "$DOTTED_CIRCLE\u0901",
                    canonicalCommitText = "\u0901",
                    opticalScaleFactor = 1.05f
                )
                "\u0947" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.ABOVE_MARK,
                    displayLabel = "$DOTTED_CIRCLE\u0947",
                    canonicalCommitText = "\u0947",
                    opticalScaleFactor = 1.05f
                )
                "\u0948" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.ABOVE_MARK,
                    displayLabel = "$DOTTED_CIRCLE\u0948",
                    canonicalCommitText = "\u0948",
                    opticalScaleFactor = 1.05f
                )
                "\u0945" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.ABOVE_MARK,
                    displayLabel = "$DOTTED_CIRCLE\u0945",
                    canonicalCommitText = "\u0945",
                    opticalScaleFactor = 1.05f
                )
                "\u0949" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.ABOVE_MARK,
                    displayLabel = "$DOTTED_CIRCLE\u0949",
                    canonicalCommitText = "\u0949",
                    opticalScaleFactor = 1.05f
                )
                // BELOW MARKS (ु, ू, ृ, ॄ)
                "\u0941" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.BELOW_MARK,
                    displayLabel = "$DOTTED_CIRCLE\u0941",
                    canonicalCommitText = "\u0941",
                    opticalScaleFactor = 1.05f
                )
                "\u0942" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.BELOW_MARK,
                    displayLabel = "$DOTTED_CIRCLE\u0942",
                    canonicalCommitText = "\u0942",
                    opticalScaleFactor = 1.05f
                )
                "\u0943" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.BELOW_MARK,
                    displayLabel = "$DOTTED_CIRCLE\u0943",
                    canonicalCommitText = "\u0943",
                    opticalScaleFactor = 1.05f
                )
                "\u0944" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.BELOW_MARK,
                    displayLabel = "$DOTTED_CIRCLE\u0944",
                    canonicalCommitText = "\u0944",
                    opticalScaleFactor = 1.05f
                )
                // CONJUNCTS (Canonical decomposition sequences)
                "क्ष", "\u0915\u094D\u0937" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.CONJUNCT,
                    displayLabel = "क्ष",
                    canonicalCommitText = "\u0915\u094D\u0937"
                )
                "त्र", "\u0924\u094D\u0930" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.CONJUNCT,
                    displayLabel = "त्र",
                    canonicalCommitText = "\u0924\u094D\u0930"
                )
                "ज्ञ", "\u091C\u094D\u091E" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.CONJUNCT,
                    displayLabel = "ज्ञ",
                    canonicalCommitText = "\u091C\u094D\u091E"
                )
                "श्र", "\u0936\u094D\u0930" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.CONJUNCT,
                    displayLabel = "श्र",
                    canonicalCommitText = "\u0936\u094D\u0930"
                )
                // VISARGA (ः)
                "\u0903" -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.RIGHT_MATRA,
                    displayLabel = "$DOTTED_CIRCLE\u0903",
                    canonicalCommitText = "\u0903"
                )
                else -> IndicGlyphMetadata(
                    classification = IndicGlyphClassification.BASE,
                    displayLabel = text,
                    canonicalCommitText = text
                )
            }
        }
    }
}

package com.aeris.tools.pack

import com.aeris.core.model.transliteration.LexiconClassification
import com.aeris.engine.prediction.indic.IndicUnicodeNormalizer
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.MessageDigest

data class CuratedLexiconCompilationResult(
    val bytes: ByteArray,
    val inputRowCount: Int,
    val acceptedRowCount: Int,
    val rejectedRowCount: Int,
    val duplicateCount: Int,
    val variantGroupCount: Int,
    val distinctRomanCount: Int,
    val sourceSha256: String,
    val artifactSha256: String,
    val rejectionDetails: List<String>
)

data class ValidatedCuratedRecord(
    val romanForm: String,
    val nativeForm: String,
    val variantGroup: String,
    val category: String,
    val priorityClass: String,
    val confidence: Int,
    val ambiguity: String,
    val source: String,
    val notes: String,
    val classification: LexiconClassification
)

/**
 * Validates canonical Aeris Curated Lexicon TSV lines and compiles them into
 * the compact AERC v1 binary runtime format.
 *
 * Pipeline:
 * 1. Independent validation (no hardcoded row acceptance).
 * 2. NFC canonical normalization of Devanagari surface.
 * 3. Classification mapping:
 *    - CORE + LOW -> VERIFIED_UNAMBIGUOUS_BONUS
 *    - CORE + MEDIUM/HIGH -> CONTEXTUAL_BONUS
 *    - ALTERNATIVE -> ALTERNATIVE_ONLY
 * 4. Index-table binary layout with alphabetically sorted keys for O(log N) lookup.
 */
object CuratedLexiconCompiler {

    private const val MAGIC_A = 'A'.code.toByte()
    private const val MAGIC_E = 'E'.code.toByte()
    private const val MAGIC_R = 'R'.code.toByte()
    private const val MAGIC_C = 'C'.code.toByte()
    private const val BINARY_VERSION: Short = 1

    fun compileFromTsvLines(
        lines: List<String>,
        languageTag: String = "hi-IN",
        scriptTag: String = "Deva",
        sourceRawBytes: ByteArray? = null
    ): CuratedLexiconCompilationResult {
        var inputRowCount = 0
        var acceptedRowCount = 0
        var rejectedRowCount = 0
        val rejections = mutableListOf<String>()

        val seenLines = mutableSetOf<String>()
        var duplicateCount = 0

        val acceptedRecords = mutableListOf<ValidatedCuratedRecord>()
        val variantGroups = mutableSetOf<String>()

        var isHeader = true
        for ((lineIdx, rawLine) in lines.withIndex()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue

            val parts = rawLine.split("\t")
            if (isHeader) {
                if (parts[0].trim().equals("roman_form", ignoreCase = true)) {
                    isHeader = false
                    continue
                }
                isHeader = false
            }

            inputRowCount++

            if (!seenLines.add(trimmed)) {
                duplicateCount++
            }

            if (parts.size < 7) {
                rejectedRowCount++
                rejections.add("Line ${lineIdx + 1}: expected at least 7 tab-delimited columns, found ${parts.size}")
                continue
            }

            val roman = parts[0].trim().lowercase()
            val rawNative = parts[1].trim()
            val variantGroup = parts[2].trim()
            val category = parts[3].trim()
            val priorityClass = parts[4].trim().uppercase()
            val rawConfidence = parts[5].trim()
            val ambiguity = parts[6].trim().uppercase()
            val source = if (parts.size > 7) parts[7].trim() else "AERIS_CURATED_LEXICON"
            val notes = if (parts.size > 8) parts[8].trim() else ""

            if (roman.isEmpty()) {
                rejectedRowCount++
                rejections.add("Line ${lineIdx + 1}: roman_form is empty")
                continue
            }

            // Unicode NFC normalization & validation
            val normResult = IndicUnicodeNormalizer.normalizeForCommit(rawNative)
            val native = normResult.value
            if (native.isEmpty()) {
                rejectedRowCount++
                rejections.add("Line ${lineIdx + 1}: native_form is empty after normalization")
                continue
            }

            // Must contain non-ASCII characters (Devanagari)
            val isAsciiOnly = native.all { it.code < 128 }
            if (isAsciiOnly) {
                rejectedRowCount++
                rejections.add("Line ${lineIdx + 1}: native_form '$native' contains ASCII only")
                continue
            }

            // Validate priority class
            if (priorityClass !in setOf("CORE", "ALTERNATIVE")) {
                rejectedRowCount++
                rejections.add("Line ${lineIdx + 1}: invalid priority_class '$priorityClass'")
                continue
            }

            // Validate ambiguity
            if (ambiguity !in setOf("LOW", "MEDIUM", "HIGH")) {
                rejectedRowCount++
                rejections.add("Line ${lineIdx + 1}: invalid ambiguity '$ambiguity'")
                continue
            }

            // Validate confidence
            val confidence = rawConfidence.toIntOrNull()
            if (confidence == null || confidence !in 0..100) {
                rejectedRowCount++
                rejections.add("Line ${lineIdx + 1}: invalid curated_confidence '$rawConfidence'")
                continue
            }

            // Map classification without automatically converting all CORE+LOW to hard overrides
            val classification = when {
                priorityClass == "ALTERNATIVE" -> LexiconClassification.ALTERNATIVE_ONLY
                ambiguity == "LOW" -> LexiconClassification.VERIFIED_UNAMBIGUOUS_BONUS
                else -> LexiconClassification.CONTEXTUAL_BONUS
            }

            if (variantGroup.isNotEmpty()) {
                variantGroups.add(variantGroup)
            }

            acceptedRecords.add(
                ValidatedCuratedRecord(
                    romanForm = roman,
                    nativeForm = native,
                    variantGroup = variantGroup,
                    category = category,
                    priorityClass = priorityClass,
                    confidence = confidence,
                    ambiguity = ambiguity,
                    source = source,
                    notes = notes,
                    classification = classification
                )
            )
            acceptedRowCount++
        }

        // Group records by Roman form
        val grouped = acceptedRecords.groupBy { it.romanForm }
        val sortedKeys = grouped.keys.sorted()
        val entryCount = sortedKeys.size

        // Binary encoding (AERC v1)
        val dataStream = ByteArrayOutputStream()
        val dos = DataOutputStream(dataStream)

        // Magic Header: 'A', 'E', 'R', 'C'
        dos.writeByte(MAGIC_A.toInt())
        dos.writeByte(MAGIC_E.toInt())
        dos.writeByte(MAGIC_R.toInt())
        dos.writeByte(MAGIC_C.toInt())
        dos.writeShort(BINARY_VERSION.toInt())

        // Language & Script tags
        val langBytes = languageTag.toByteArray(Charsets.UTF_8)
        dos.writeShort(langBytes.size)
        dos.write(langBytes)

        val scriptBytes = scriptTag.toByteArray(Charsets.UTF_8)
        dos.writeShort(scriptBytes.size)
        dos.write(scriptBytes)

        // Key count
        dos.writeInt(entryCount)

        // Index table offset calculations
        val headerSize = dos.size()
        val indexTableSize = entryCount * 8
        val payloadStartOffset = headerSize + indexTableSize

        val keyOffsets = IntArray(entryCount)
        val dataOffsets = IntArray(entryCount)

        val payloadStream = ByteArrayOutputStream()
        val pos = DataOutputStream(payloadStream)

        for ((idx, key) in sortedKeys.withIndex()) {
            keyOffsets[idx] = payloadStartOffset + pos.size()
            val keyBytes = key.toByteArray(Charsets.UTF_8)
            pos.writeShort(keyBytes.size)
            pos.write(keyBytes)

            dataOffsets[idx] = payloadStartOffset + pos.size()
            val candidateList = grouped[key]!!
                // Sort candidates by priority class (CORE first), then confidence descending
                .sortedWith(
                    compareBy<ValidatedCuratedRecord> { if (it.priorityClass == "CORE") 0 else 1 }
                        .thenByDescending { it.confidence }
                )
                .distinctBy { it.nativeForm }

            pos.writeByte(candidateList.size)
            for (c in candidateList) {
                val targetBytes = c.nativeForm.toByteArray(Charsets.UTF_8)
                pos.writeShort(targetBytes.size)
                pos.write(targetBytes)

                pos.writeByte(c.classification.ordinal)
                pos.writeByte(c.confidence)

                val vgBytes = c.variantGroup.toByteArray(Charsets.UTF_8)
                pos.writeShort(vgBytes.size)
                pos.write(vgBytes)

                val catBytes = c.category.toByteArray(Charsets.UTF_8)
                pos.writeShort(catBytes.size)
                pos.write(catBytes)
            }
        }

        for (i in 0 until entryCount) {
            dos.writeInt(keyOffsets[i])
            dos.writeInt(dataOffsets[i])
        }

        dos.write(payloadStream.toByteArray())
        dos.flush()

        val artifactBytes = dataStream.toByteArray()
        val sourceSha = if (sourceRawBytes != null) computeSha256(sourceRawBytes) else computeSha256(lines.joinToString("\n").toByteArray(Charsets.UTF_8))
        val artifactSha = computeSha256(artifactBytes)

        return CuratedLexiconCompilationResult(
            bytes = artifactBytes,
            inputRowCount = inputRowCount,
            acceptedRowCount = acceptedRowCount,
            rejectedRowCount = rejectedRowCount,
            duplicateCount = duplicateCount,
            variantGroupCount = variantGroups.size,
            distinctRomanCount = entryCount,
            sourceSha256 = sourceSha,
            artifactSha256 = artifactSha,
            rejectionDetails = rejections
        )
    }

    private fun computeSha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}

package com.aeris.training.vocab

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VocabularyCompatibilityGateTest {

    @Test
    fun testStudentVocabInvariants() {
        val vocab = VocabularyCompatibilityGate.STUDENT_TARGET_VOCAB

        // Exact 128 tokens
        assertEquals(128, vocab.size)

        // Special tokens
        assertEquals("<pad>", vocab[0])
        assertEquals("<s>", vocab[1])
        assertEquals("</s>", vocab[2])
        assertEquals("<unk>", vocab[3])

        // 0 Unicode collisions
        val collisions = VocabularyCompatibilityGate.checkUnicodeCollisions(vocab)
        assertEquals(0, collisions)

        // SHA-256 computation
        val hash = VocabularyCompatibilityGate.computeVocabSha256(vocab)
        assertTrue(hash.isNotEmpty())
        assertEquals(64, hash.length)
    }

    @Test
    fun testTrainingUnionCharacterCoverage() {
        val root = File("..")
        val baseDir = if (File("language-packs/hindi/transliteration").exists()) {
            File("language-packs/hindi/transliteration")
        } else {
            File(root, "language-packs/hindi/transliteration")
        }

        val genTsv = File(baseDir, "source/aeris_hindi_general_train.tsv")
        val colTsv = File(baseDir, "source/aeris_hindi_colloquial_train.tsv")
        val hctTsv = File(baseDir, "AERIS_HARDCASE_TRAIN_ROMAN_HINDI.tsv")

        if (genTsv.exists() && colTsv.exists() && hctTsv.exists()) {
            val report = VocabularyCompatibilityGate.auditFullTrainingUnion(genTsv, colTsv, hctTsv)

            println("Full Training Union target chars: ${report.fullTrainingTargetCharacterCount}")
            println("Full Training Union student UNK count: ${report.fullTrainingTargetUnkCount}")

            assertEquals("PASS", report.compatibilityStatus)
            assertEquals(0, report.unicodeCollisionCount)
            assertEquals(0L, report.fullTrainingTargetUnkCount)
            assertEquals(0.0, report.fullTrainingTargetUnkRate, 1e-9)
        }
    }
}

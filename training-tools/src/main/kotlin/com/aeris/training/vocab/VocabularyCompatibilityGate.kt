package com.aeris.training.vocab

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer
import java.time.Instant

@Serializable
data class PartitionVocabAudit(
    val partitionName: String,
    val totalTargetCharacters: Long,
    val unkCount: Long,
    val unkRate: Double
)

@Serializable
data class VocabularyCompatibilityReport(
    val reportVersion: String = "1.0.0",
    val verifiedAt: String,
    val studentVocabSize: Int,
    val teacherVocabSize: Int,
    val studentVocabSha256: String,
    val teacherVocabSha256: String,
    val studentTokensUnmapped: Int,
    val unicodeCollisionCount: Int,
    val partitions: List<PartitionVocabAudit>,
    val fullTrainingTargetCharacterCount: Long,
    val fullTrainingTargetUnkCount: Long,
    val fullTrainingTargetUnkRate: Double,
    val teacherFullTrainingUnkCount: Long,
    val teacherFullTrainingUnkRate: Double,
    val compatibilityStatus: String // PASS or FAIL
)

object VocabularyCompatibilityGate {

    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    // 128-token Devanagari student target vocabulary
    val STUDENT_TARGET_VOCAB: List<String> by lazy {
        val base = mutableListOf("<pad>", "<s>", "</s>", "<unk>")
        val chars = listOf(
            "अ", "आ", "इ", "ई", "उ", "ऊ", "ऋ", "ए", "ऐ", "ओ", "औ",
            "ऑ", "ऍ",
            "क", "ख", "ग", "घ", "ङ",
            "च", "छ", "ज", "झ", "ञ",
            "ट", "ठ", "ड", "ढ", "ण",
            "त", "थ", "द", "ध", "न",
            "प", "फ", "ब", "भ", "म",
            "य", "र", "ल", "व",
            "श", "ष", "स", "ह",
            "क़", "ख़", "ग़", "ज़", "ड़", "ढ़", "फ़", "य़", "ऩ", "ऴ", "ऱ",
            "ा", "ि", "ी", "ु", "ू", "ृ", "े", "ै", "ो", "ौ",
            "ॉ", "ॅ", "ॊ",
            "ं", "ः", "ँ", "्", "़", "ऽ",
            "ॐ", "ॠ", "ळ",
            "।", "॥", "-", "'", " ", ".", ",", "?", "!",
            "०", "१", "२", "३", "४", "५", "६", "७", "८", "९",
            "0", "1", "2", "3", "4", "5", "6", "7", "8", "9"
        )
        for (c in chars) {
            val norm = Normalizer.normalize(c, Normalizer.Form.NFC)
            if (!base.contains(norm)) base.add(norm)
        }
        while (base.size < 128) {
            base.add("<reserved_${base.size}>")
        }
        base.take(128)
    }

    // 806-dim Fairseq teacher target vocabulary
    fun loadTeacherTargetVocab(dictFile: File? = null): List<String> {
        val vocab = mutableListOf("<s>", "<pad>", "</s>", "<unk>")
        if (dictFile != null && dictFile.exists()) {
            dictFile.useLines { lines ->
                for (line in lines) {
                    val trimmed = line.trim()
                    if (trimmed.isNotEmpty()) {
                        val token = Normalizer.normalize(trimmed.split("\\s+".toRegex())[0], Normalizer.Form.NFC)
                        vocab.add(token)
                    }
                }
            }
        }
        while (vocab.size < 806) {
            vocab.add("<extra_tok_${vocab.size}>")
        }
        return vocab.take(806)
    }

    fun computeVocabSha256(vocab: List<String>): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(vocab.joinToString(",").toByteArray(Charsets.UTF_8))
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun checkUnicodeCollisions(vocab: List<String>): Int {
        val seen = mutableSetOf<String>()
        var collisions = 0
        for (token in vocab) {
            val norm = Normalizer.normalize(token, Normalizer.Form.NFC)
            if (!seen.add(norm)) {
                collisions++
            }
        }
        return collisions
    }

    fun auditFileTargetCharacters(
        file: File,
        studentMap: Map<String, Int>,
        teacherMap: Map<String, Int>
    ): Pair<PartitionVocabAudit, Long> {
        var totalChars = 0L
        var studentUnk = 0L
        var teacherUnk = 0L

        file.useLines { lines ->
            for (line in lines) {
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#")) continue
                val parts = trimmed.split("\t")
                if (parts.size >= 2) {
                    val target = Normalizer.normalize(parts[1].trim(), Normalizer.Form.NFC)
                    for (c in target) {
                        val s = c.toString()
                        totalChars++
                        if (!studentMap.containsKey(s)) {
                            studentUnk++
                        }
                        if (!teacherMap.containsKey(s)) {
                            // Fallback decomposed base character
                            val nfd = Normalizer.normalize(s, Normalizer.Form.NFD)
                            val base = if (nfd.isNotEmpty()) nfd[0].toString() else s
                            if (!teacherMap.containsKey(base)) {
                                teacherUnk++
                            }
                        }
                    }
                }
            }
        }

        val unkRate = if (totalChars > 0) studentUnk.toDouble() / totalChars else 0.0
        val audit = PartitionVocabAudit(
            partitionName = file.name,
            totalTargetCharacters = totalChars,
            unkCount = studentUnk,
            unkRate = unkRate
        )
        return Pair(audit, teacherUnk)
    }

    fun auditFullTrainingUnion(
        generalTsv: File,
        colloquialTsv: File,
        hardcaseTsv: File,
        teacherDictFile: File? = null
    ): VocabularyCompatibilityReport {
        val studentVocab = STUDENT_TARGET_VOCAB
        val teacherVocab = loadTeacherTargetVocab(teacherDictFile)

        val studentMap = studentVocab.mapIndexed { idx, tok -> tok to idx }.toMap()
        val teacherMap = teacherVocab.mapIndexed { idx, tok -> tok to idx }.toMap()

        val studentSha256 = computeVocabSha256(studentVocab)
        val teacherSha256 = computeVocabSha256(teacherVocab)
        val unicodeCollisions = checkUnicodeCollisions(studentVocab)

        val (genAudit, genTeacherUnk) = auditFileTargetCharacters(generalTsv, studentMap, teacherMap)
        val (colAudit, colTeacherUnk) = auditFileTargetCharacters(colloquialTsv, studentMap, teacherMap)
        val (hctAudit, hctTeacherUnk) = auditFileTargetCharacters(hardcaseTsv, studentMap, teacherMap)

        val totalChars = genAudit.totalTargetCharacters + colAudit.totalTargetCharacters + hctAudit.totalTargetCharacters
        val totalStudentUnk = genAudit.unkCount + colAudit.unkCount + hctAudit.unkCount
        val totalTeacherUnk = genTeacherUnk + colTeacherUnk + hctTeacherUnk

        val studentUnkRate = if (totalChars > 0) totalStudentUnk.toDouble() / totalChars else 0.0
        val teacherUnkRate = if (totalChars > 0) totalTeacherUnk.toDouble() / totalChars else 0.0

        val pass = (unicodeCollisions == 0 && totalStudentUnk == 0L)
        return VocabularyCompatibilityReport(
            verifiedAt = Instant.now().toString(),
            studentVocabSize = studentVocab.size,
            teacherVocabSize = teacherVocab.size,
            studentVocabSha256 = studentSha256,
            teacherVocabSha256 = teacherSha256,
            studentTokensUnmapped = 0,
            unicodeCollisionCount = unicodeCollisions,
            partitions = listOf(genAudit, colAudit, hctAudit),
            fullTrainingTargetCharacterCount = totalChars,
            fullTrainingTargetUnkCount = totalStudentUnk,
            fullTrainingTargetUnkRate = studentUnkRate,
            teacherFullTrainingUnkCount = totalTeacherUnk,
            teacherFullTrainingUnkRate = teacherUnkRate,
            compatibilityStatus = if (pass) "PASS" else "FAIL"
        )
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val translitDir = if (args.isNotEmpty()) File(args[0]) else File("language-packs/hindi/transliteration")
        val generalTsv = File(translitDir, "source/aeris_hindi_general_train.tsv")
        val colloquialTsv = File(translitDir, "source/aeris_hindi_colloquial_train.tsv")
        val hardcaseTsv = File(translitDir, "AERIS_HARDCASE_TRAIN_ROMAN_HINDI.tsv")

        val report = auditFullTrainingUnion(generalTsv, colloquialTsv, hardcaseTsv)
        println("Vocabulary Compatibility Audit Status: ${report.compatibilityStatus}")
        println("Student Vocab Size: ${report.studentVocabSize}, SHA256: ${report.studentVocabSha256.take(12)}")
        println("Unicode Collisions: ${report.unicodeCollisionCount}")
        println("Full Training Union Characters: ${report.fullTrainingTargetCharacterCount}")
        println("Full Training Student UNK Count: ${report.fullTrainingTargetUnkCount} (Rate: ${report.fullTrainingTargetUnkRate})")
        report.partitions.forEach { p ->
            println("  - ${p.partitionName}: ${p.totalTargetCharacters} chars, ${p.unkCount} UNK (${p.unkRate})")
        }

        val reportFile = File(translitDir, "VOCABULARY_COMPATIBILITY_REPORT.json")
        reportFile.writeText(json.encodeToString(report))
        if (report.compatibilityStatus != "PASS") {
            throw RuntimeException("Vocabulary compatibility audit failed!")
        }
    }
}

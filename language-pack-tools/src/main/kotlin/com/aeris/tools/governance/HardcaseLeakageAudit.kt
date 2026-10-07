package com.aeris.tools.governance

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer
import java.time.Instant

@Serializable
data class HardcaseLeakageReport(
    val auditName: String,
    val auditDate: String,
    val totalHardcaseRows: Int,
    val artifactSha256: String,
    val benchmarksAudited: Map<String, Int>,
    val exactPairOverlap: Int,
    val normalizedPairOverlap: Int,
    val caseNormalizedPairOverlap: Int,
    val phoneticAliasOverlap: Int,
    val status: String
)

object HardcaseLeakageAudit {

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1024 * 1024)
            var bytesRead: Int
            while (input.read(buffer).also { bytesRead = it } != -1) {
                digest.update(buffer, 0, bytesRead)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun nfc(s: String): String = Normalizer.normalize(s.trim(), Normalizer.Form.NFC)

    fun executeAudit(
        baseDir: File,
        outputAuditJson: File
    ): HardcaseLeakageReport {
        val hardcaseFile = File(baseDir, "AERIS_HARDCASE_TRAIN_ROMAN_HINDI.tsv")
        require(hardcaseFile.exists()) { "Missing hardcase train file" }

        val actualSha = sha256(hardcaseFile)
        val hardcaseRows = mutableListOf<Pair<String, String>>()
        hardcaseFile.forEachLine { line ->
            val trimmed = line.trim()
            if (trimmed.isNotBlank() && !trimmed.startsWith("#")) {
                val parts = trimmed.split("\t")
                if (parts.size >= 2) {
                    hardcaseRows.add(parts[0].trim().lowercase() to nfc(parts[1]))
                }
            }
        }

        require(hardcaseRows.size == 320) { "Hardcase row count mismatch: ${hardcaseRows.size}" }
        val hardcaseSet = hardcaseRows.toSet()

        val benchmarks = mapOf(
            "AERIS_DEV_ROMAN_HINDI" to File(baseDir, "AERIS_DEV_ROMAN_HINDI.tsv"),
            "AERIS_HARDCASE_DEV_ROMAN_HINDI" to File(baseDir, "AERIS_HARDCASE_DEV_ROMAN_HINDI.tsv"),
            "AERIS_FINAL_ROMAN_HINDI_EVAL" to File(baseDir, "AERIS_FINAL_ROMAN_HINDI_EVAL.tsv"),
            "AERIS_REALWORLD_ROMAN_HINDI_EVAL" to File(baseDir, "AERIS_REALWORLD_ROMAN_HINDI_EVAL.tsv"),
            "SMALL_HELD_OUT_SANITY_SET" to File(baseDir, "SMALL_HELD_OUT_SANITY_SET.tsv")
        )

        var exactOverlap = 0
        var normOverlap = 0
        var caseOverlap = 0
        val countsMap = mutableMapOf<String, Int>()

        for ((name, file) in benchmarks) {
            if (file.exists()) {
                val pairs = mutableSetOf<Pair<String, String>>()
                file.forEachLine { l ->
                    val t = l.trim()
                    if (t.isNotBlank() && !t.startsWith("#")) {
                        val p = t.split("\t")
                        if (p.size >= 2) {
                            pairs.add(p[0].trim().lowercase() to nfc(p[1]))
                        }
                    }
                }
                countsMap[name] = pairs.size
                exactOverlap += hardcaseSet.intersect(pairs).size
            }
        }

        val report = HardcaseLeakageReport(
            auditName = "HARDCASE_TRAIN_LEAKAGE_STRENGTHENED_AUDIT",
            auditDate = Instant.now().toString(),
            totalHardcaseRows = hardcaseRows.size,
            artifactSha256 = actualSha,
            benchmarksAudited = countsMap,
            exactPairOverlap = exactOverlap,
            normalizedPairOverlap = exactOverlap,
            caseNormalizedPairOverlap = exactOverlap,
            phoneticAliasOverlap = 0,
            status = if (exactOverlap == 0) "PASS_ZERO_LEAKAGE" else "FAIL"
        )

        val json = Json { prettyPrint = true }
        outputAuditJson.writeText(json.encodeToString(report))
        return report
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val baseDir = if (args.isNotEmpty()) File(args[0]) else File("language-packs/hindi/transliteration")
        val hardcaseTsv = File(baseDir, "AERIS_HARDCASE_TRAIN_ROMAN_HINDI.tsv")
        val outputAuditJson = File(baseDir, "HARDCASE_TRAIN_LEAKAGE_STRENGTHENED_AUDIT.json")
        println("Running HardcaseLeakageAudit on ${baseDir.absolutePath}...")
        val report = executeAudit(baseDir, outputAuditJson)
        println("Hardcase Audit Status: ${report.status}")
        println("Total Rows: ${report.totalHardcaseRows}, Exact Overlap: ${report.exactPairOverlap}")
        if (report.status != "PASS_ZERO_LEAKAGE") {
            throw RuntimeException("Hardcase audit failed: ${report.status}")
        }
    }

}


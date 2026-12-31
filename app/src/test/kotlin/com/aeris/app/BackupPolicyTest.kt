package com.aeris.app

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element

class BackupPolicyTest {
    private fun root(path: String): Element =
        DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/$path")).documentElement

    @Test fun applicationOptsOutOfBackup() {
        val app = root("AndroidManifest.xml").getElementsByTagName("application").item(0) as Element
        assertEquals("false", app.getAttribute("android:allowBackup"))
        assertEquals("false", app.getAttribute("android:fullBackupContent"))
        assertEquals("@xml/data_extraction_rules", app.getAttribute("android:dataExtractionRules"))
    }

    @Test fun modernRulesCoverBothCloudAndDeviceTransfer() {
        val rules = root("res/xml/data_extraction_rules.xml")
        val expected = setOf("root", "file", "database", "sharedpref", "external",
            "device_root", "device_file", "device_database", "device_sharedpref")
        for (mode in listOf("cloud-backup", "device-transfer")) {
            val section = rules.getElementsByTagName(mode).item(0) as Element
            val excluded = section.getElementsByTagName("exclude")
            val domains = (0 until excluded.length).map {
                val entry = excluded.item(it) as Element
                assertEquals(".", entry.getAttribute("path"))
                entry.getAttribute("domain")
            }
            assertEquals(mode, expected, domains.toSet())
        }
    }
}

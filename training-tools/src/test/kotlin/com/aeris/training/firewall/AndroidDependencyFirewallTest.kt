package com.aeris.training.firewall

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AndroidDependencyFirewallTest {

    private val prohibitedTrainingKeywords = listOf(
        "org.apache.arrow",
        "arrow-vector",
        "arrow-memory",
        "org.apache.parquet",
        "parquet-avro",
        "org.apache.hadoop",
        "hadoop-common",
        "training-tools",
        "language-pack-tools"
    )

    private val prohibitedProductionMlKeywords = listOf(
        "pytorch",
        "libtorch",
        "djl"
    )

    private val productionAndroidModules = listOf(
        "app",
        "ime",
        "input-engine",
        "prediction-engine"
    )

    @Test
    fun offlineStorageDoesNotLoadHadoopWebServices() {
        val loader = javaClass.classLoader
        listOf(
            "org/eclipse/jetty/http/HttpParser.class",
            "org/eclipse/jetty/server/Server.class",
            "org/eclipse/jetty/security/SecurityHandler.class",
            "org/eclipse/jetty/websocket/client/WebSocketClient.class"
        ).forEach { path ->
            org.junit.Assert.assertNull("Unexpected Hadoop HTTP dependency: $path", loader.getResource(path))
        }
    }

    @Test
    fun testAndroidRuntimeModulesDoNotContainTrainingDependencies() {
        val rootDir = findProjectRoot()

        // 1. Production IME & UI modules must contain neither training nor unapproved ML runtimes
        for (moduleName in productionAndroidModules) {
            val moduleDir = File(rootDir, moduleName)
            if (!moduleDir.exists()) continue

            val buildFile = File(moduleDir, "build.gradle.kts")
            assertTrue("Build file for $moduleName must exist", buildFile.exists())

            val content = buildFile.readText()
            for (keyword in prohibitedTrainingKeywords + prohibitedProductionMlKeywords) {
                assertFalse(
                    "DEPENDENCY FIREWALL VIOLATION: Production module ':$moduleName' includes prohibited dependency '$keyword'!",
                    content.contains(keyword, ignoreCase = true)
                )
            }
        }

        // 2. Transliteration runtime module must never contain training or data storage dependencies
        val runtimeDir = File(rootDir, "transliteration-runtime-android")
        if (runtimeDir.exists()) {
            val buildFile = File(runtimeDir, "build.gradle.kts")
            assertTrue("Build file for transliteration-runtime-android must exist", buildFile.exists())
            val content = buildFile.readText()
            for (keyword in prohibitedTrainingKeywords) {
                assertFalse(
                    "DEPENDENCY FIREWALL VIOLATION: Runtime module ':transliteration-runtime-android' includes prohibited training dependency '$keyword'!",
                    content.contains(keyword, ignoreCase = true)
                )
            }
        }
    }

    private fun findProjectRoot(): File {
        var dir = File(".").canonicalFile
        while (dir.parentFile != null) {
            if (File(dir, "settings.gradle.kts").exists()) {
                return dir
            }
            dir = dir.parentFile
        }
        return File(".").canonicalFile
    }
}

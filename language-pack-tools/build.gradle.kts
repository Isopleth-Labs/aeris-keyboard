plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    `java-library`
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":core-model"))
    implementation(project(":prediction-engine"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(platform(libs.nettysecurity))
    implementation(platform(libs.jacksonsecurity))
    implementation(platform(libs.kerbysecurity))
    implementation(platform(libs.jettysecurity))
    // Hadoop, Arrow and Parquet are host tools. Do not add their dependencies to Android.
    constraints {
        implementation(libs.snappysecurity)
        implementation(libs.aircompressorsecurity)
        implementation("org.bouncycastle:bcprov-jdk18on:1.87")
        implementation(libs.beanutilssecurity)
        implementation(libs.zookeepersecurity)
        implementation(libs.guavasecurity)
        implementation(libs.configurationsecurity)
        implementation(libs.nimbussecurity)
    }
    implementation(libs.arrow.vector)
    implementation(libs.arrow.memory.netty)
    implementation(libs.parquet.avro) {
        exclude(group = "org.slf4j")
    }
    // Local Parquet files need Hadoop's file APIs, never cluster web or YARN socket clients.
    fun ExternalModuleDependency.localFilesOnly() {
        exclude(group = "org.slf4j")
        exclude(group = "log4j")
        exclude(group = "ch.qos.reload4j")
        exclude(group = "org.eclipse.jetty", module = "jetty-server")
        exclude(group = "org.eclipse.jetty", module = "jetty-servlet")
        exclude(group = "org.eclipse.jetty", module = "jetty-webapp")
        exclude(group = "org.eclipse.jetty.websocket", module = "websocket-client")
    }
    implementation(libs.hadoop.common) { localFilesOnly() }
    implementation(libs.hadoop.mapreduce.client.core) { localFilesOnly() }
    testImplementation(libs.junit)
}

tasks.withType<Test> {
    jvmArgs(
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
}

tasks.register<JavaExec>("auditHindiGeneral") {
    group = "governance"
    description = "Audit Hindi general train derivation"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.tools.governance.GeneralTrainDerivationAudit")
    args = listOf(rootProject.file("language-packs/hindi/transliteration").absolutePath)
}

tasks.register<JavaExec>("auditHindiColloquial") {
    group = "governance"
    description = "Audit Hindi colloquial train dataset"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.tools.governance.ColloquialTrainGovernanceAudit")
    args = listOf(rootProject.file("language-packs/hindi/transliteration").absolutePath)
}

tasks.register<JavaExec>("auditHindiHardcase") {
    group = "governance"
    description = "Audit Hindi hardcase train dataset"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.tools.governance.HardcaseLeakageAudit")
    args = listOf(rootProject.file("language-packs/hindi/transliteration").absolutePath)
}

tasks.register<JavaExec>("compileHindiParquet") {
    group = "storage"
    description = "Compile canonical governed Hindi datasets into Apache Parquet"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.tools.storage.ParquetTrainingDataCompiler")
    args = listOf(
        rootProject.file("language-packs/hindi/transliteration").absolutePath,
        rootProject.file("language-packs/hindi/transliteration/parquet").absolutePath
    )
}

tasks.register<JavaExec>("compileHindiArrowCache") {
    group = "storage"
    description = "Compile Parquet Hindi datasets into sharded Arrow IPC file cache"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("com.aeris.tools.storage.ArrowTrainingCacheCompiler")
    jvmArgs(
        "--add-opens=java.base/java.nio=ALL-UNNAMED",
        "--add-opens=java.base/sun.nio.ch=ALL-UNNAMED"
    )
    args = listOf(
        rootProject.file("language-packs/hindi/transliteration/parquet").absolutePath,
        rootProject.file("language-packs/hindi/transliteration/arrow").absolutePath,
        "8" // Default 8 shards for General
    )
}



plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":core-model"))
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

val performanceCategory = "com.aeris.engine.prediction.PredictionPerformanceBenchmark"

tasks.test {
    useJUnit {
        excludeCategories(performanceCategory)
    }
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

// Keep real latency budgets as a strict, explicitly invoked benchmark task.
// Timing results are machine-dependent and must never be reused from the build cache.
tasks.register<Test>("performanceTest") {
    group = "verification"
    description = "Runs prediction latency benchmarks with their original performance budgets."
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    useJUnit {
        includeCategories(performanceCategory)
    }
    shouldRunAfter(tasks.test)
    maxParallelForks = 1
    outputs.upToDateWhen { false }
    outputs.doNotCacheIf("Wall-clock timings depend on the current host") { true }
    testLogging {
        events("passed", "failed", "skipped")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        showStandardStreams = true
    }
}

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.aeris.runtime.transliteration"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    flavorDimensions += listOf("distribution")
    productFlavors {
        create("int8Production") {
            dimension = "distribution"
        }
        create("benchmark") {
            dimension = "distribution"
        }
        create("baseApp") {
            dimension = "distribution"
        }
    }

    sourceSets {
        getByName("main") {
            assets.setSrcDirs(emptyList<String>())
        }
        getByName("int8Production") {
            assets.srcDirs("src/int8Production/assets")
        }
        getByName("benchmark") {
            java.srcDirs("src/benchmark/kotlin")
            assets.srcDirs("src/main/assets")
        }
        getByName("baseApp") {
            assets.setSrcDirs(emptyList<String>())
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(project(":core-model"))
    implementation(project(":input-engine"))

    // DJL Pinned 0.33.0 Android Native PyTorch Stack (Scoped strictly to Benchmark)
    "benchmarkImplementation"(project(":transliteration-model-core"))
    "benchmarkImplementation"("ai.djl:api:0.33.0")
    "benchmarkImplementation"("ai.djl.android:core:0.33.0")
    "benchmarkRuntimeOnly"("ai.djl.pytorch:pytorch-engine:0.33.0")
    "benchmarkRuntimeOnly"("ai.djl.android:pytorch-native:0.33.0")

    // Microsoft ONNX Runtime Mobile 1.30.0
    "int8ProductionImplementation"(libs.onnxruntime.android)
    "benchmarkImplementation"(libs.onnxruntime.android)
    "baseAppCompileOnly"(libs.onnxruntime.android)

    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.onnxruntime.jvm)
    testImplementation("org.json:json:20260814")
    "testBenchmarkImplementation"("ai.djl:api:0.33.0")
    "testBenchmarkImplementation"("ai.djl.android:core:0.33.0")

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.onnxruntime.android)
    "androidTestBenchmarkImplementation"("ai.djl:api:0.33.0")
    "androidTestBenchmarkImplementation"("ai.djl.android:core:0.33.0")
    "androidTestBenchmarkRuntimeOnly"("ai.djl.pytorch:pytorch-engine:0.33.0")
    "androidTestBenchmarkRuntimeOnly"("ai.djl.android:pytorch-native:0.33.0")
}


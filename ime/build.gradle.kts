plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.aeris.ime"
    compileSdk = 35

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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

    buildFeatures {
        compose = true
        buildConfig = true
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
    implementation(project(":layout-engine"))
    implementation(project(":touch-engine"))
    implementation(project(":gesture-engine"))
    implementation(project(":input-engine"))
    implementation(project(":prediction-engine"))
    implementation(project(":transliteration-runtime-android"))

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.savedstate)
    implementation(libs.androidx.savedstate.ktx)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.onnxruntime.jvm)
    testImplementation("org.json:json:20260814")
}

tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    // Only fixed-schema counts from bundled replay fixtures. Leave other test
    // output hidden, including editor mocks, candidate strings and touch traces.
    val aggregate = Regex("""Aeris replay (reference|updated|english|prefix|character|romanTwo|romanNext|mixedEnglish|romanAll|romanTime|romanWord)( [a-zA-Z][a-zA-Z0-9]*=[0-9]+)+""")
    addTestOutputListener { descriptor, event ->
        if (descriptor.className == "com.aeris.ime.session.TypingReplayTest") {
            val line = event.message.trim()
            if (aggregate.matches(line)) logger.lifecycle(line)
        }
    }
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

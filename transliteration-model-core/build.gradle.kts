plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    `java-library`
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    api(libs.djl.api)
    api(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}

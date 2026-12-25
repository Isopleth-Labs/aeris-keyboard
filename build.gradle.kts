buildscript {
    dependencies {
        // AGP signs and validates artifacts on the host. Keep all provider modules aligned.
        classpath(platform("org.bouncycastle:bc-jdk18on-bom:1.87"))
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}

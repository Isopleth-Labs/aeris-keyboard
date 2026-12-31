buildscript {
    dependencies {
        classpath(platform("com.google.protobuf:protobuf-bom:3.25.9"))
        // Keep AGP's gRPC transport on the patched Netty 4.1 family.
        classpath(platform("io.netty:netty-bom:4.1.142.Final"))
        // AGP signs and validates artifacts on the host. Keep all provider modules aligned.
        classpath(platform("org.bouncycastle:bc-jdk18on-bom:1.87"))
        constraints {
            add("classpath", "commons-io:commons-io:2.20.0")
            add("classpath", "org.jdom:jdom2:2.0.6.1")
            add("classpath", "org.bitbucket.b_c:jose4j:0.9.6")
            add("classpath", "org.apache.commons:commons-compress:1.28.0")
            add("classpath", "com.google.guava:guava:33.7.2-jre")
        }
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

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

// AGP resolves Unified Test Platform plugins separately from the buildscript.
// Inherit constraints without replacing the plugins' own default dependencies.
val utpPrefix = "_internal-unified-test-platform-"

fun Project.alignUtpHostDependencies() {
    val host = configurations.create("utpHostSecurity") {
        isCanBeConsumed = false
        isCanBeResolved = false
    }
    dependencies {
        add(host.name, platform("com.google.protobuf:protobuf-bom:3.25.9"))
        add(host.name, platform("io.netty:netty-bom:4.1.142.Final"))
        constraints {
            add(host.name, "commons-io:commons-io:2.20.0")
            add(host.name, "com.google.guava:guava:33.7.2-jre")
        }
    }
    configurations.configureEach {
        if (name.startsWith(utpPrefix)) extendsFrom(host)
    }
}

subprojects {
    pluginManager.withPlugin("com.android.application") { project.alignUtpHostDependencies() }
    pluginManager.withPlugin("com.android.library") { project.alignUtpHostDependencies() }
}

// UTP loads its plugins in separate JVMs. Check what Gradle actually selects,
// including the transitive modules absent from the app runtime classpath.
tasks.register("verifyUtpHostDependencies") {
    group = "verification"
    doLast {
        val hostModules = setOf(
            "io.netty:netty-handler", "com.google.protobuf:protobuf-java",
            "com.google.guava:guava", "commons-io:commons-io"
        )
        val hostVersions = rootProject.buildscript.configurations.getByName("classpath")
            .incoming.resolutionResult.allComponents.mapNotNull { it.moduleVersion }
            .associate { "${it.group}:${it.name}" to it.version }
        val checked = mutableSetOf<String>()
        val mismatches = mutableSetOf<String>()
        for (module in rootProject.subprojects) {
            for (config in module.configurations) {
                if (!config.isCanBeResolved || !config.name.startsWith(utpPrefix)) continue
                val graph = config.incoming.resolutionResult
                val unresolved = graph.allDependencies.filterIsInstance<org.gradle.api.artifacts.result.UnresolvedDependencyResult>()
                check(unresolved.isEmpty()) { "Unresolved UTP dependencies in ${module.path}:${config.name}: $unresolved" }
                for (component in graph.allComponents) {
                    val id = component.moduleVersion ?: continue
                    val key = "${id.group}:${id.name}"
                    if (key !in hostModules) continue
                    checked.add(key)
                    val expected = hostVersions.getValue(key)
                    if (id.version != expected) mismatches.add("$id (build classpath $expected)")
                }
            }
        }
        check(checked == hostModules) { "Missing UTP coverage for ${hostModules - checked}" }
        check(mismatches.isEmpty()) { "Diverging UTP host dependencies: $mismatches" }
    }
}

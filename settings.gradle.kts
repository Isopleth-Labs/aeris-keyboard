pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenLocal()
        google()
        mavenCentral()
    }
}

rootProject.name = "aeris-keyboard"

// Milestone 0 & 1 Modules
include(":app")
include(":ime")
include(":core-model")
include(":layout-engine")
include(":touch-engine")
include(":gesture-engine")
include(":input-engine")
include(":prediction-engine")
include(":language-pack-tools")
include(":training-tools")
include(":transliteration-model-core")
include(":transliteration-runtime-android")

pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
        maven { url = uri("https://jitpack.io") }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
        maven { url = uri("https://plugins.gradle.org/m2/") }
    }
}

rootProject.name = "AkaRead"
include(":app")
include(":extension-abi")
include(":core:common")
include(":core:model")
include(":core:preferences")
include(":core:network")
include(":core:storage")
include(":core:database")
include(":core:navigation")
include(":core:ui")
include(":domain:chapter")

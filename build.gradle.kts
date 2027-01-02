import org.gradle.api.tasks.testing.Test

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.parcelize) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.metro) apply false
    alias(libs.plugins.kotlinter)
    alias(libs.plugins.gradle.versions)
    alias(libs.plugins.google.services) apply false
    alias(libs.plugins.firebase.crashlytics) apply false
}

buildscript {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    dependencies {
        classpath("com.google.android.gms:oss-licenses-plugin:${libs.versions.ossLicensesPlugin.get()}")
    }
}

subprojects {
    apply(plugin = "org.jmailen.kotlinter")

    // ktlint in kotlinter 5.x can't parse Kotlin 2.5 context parameters yet.
    // OkHttpExtensions keeps them so the parseAs() JVM signature stays compatible with extensions.
    tasks.withType<org.jmailen.gradle.kotlinter.tasks.FormatTask>().configureEach {
        exclude("**/network/OkHttpExtensions.kt")
    }
    tasks.withType<org.jmailen.gradle.kotlinter.tasks.LintTask>().configureEach {
        exclude("**/network/OkHttpExtensions.kt")
    }
    tasks.withType<Test>().configureEach {
        maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1)
    }
}

tasks.named<com.github.benmanes.gradle.versions.updates.DependencyUpdatesTask>("dependencyUpdates").configure {
    rejectVersionIf {
        val stableKeyword = listOf("RELEASE", "FINAL", "GA").any { candidate.version.uppercase().contains(it) }
        val regex = "^[0-9,.v-]+(-r)?$".toRegex()
        !(stableKeyword || regex.matches(candidate.version))
    }
    checkForGradleUpdate = true
    outputFormatter = "json"
    outputDir = "build/dependencyUpdates"
    reportfileName = "report"
}

tasks.register<Delete>("clean") {
    delete(rootProject.layout.buildDirectory)
}

tasks.register("testAllUnitTests") {
    group = "verification"
    description = "Runs all JVM unit tests across every module."
    dependsOn(
        ":core:common:test",
        ":core:model:test",
        ":core:preferences:testDebugUnitTest",
        ":core:network:testDebugUnitTest",
        ":core:storage:testDebugUnitTest",
        ":core:database:testDebugUnitTest",
        ":core:navigation:testDebugUnitTest",
        ":domain:chapter:testDebugUnitTest",
        ":extension-abi:testDebugUnitTest",
        ":app:testDevDebugUnitTest",
    )
}

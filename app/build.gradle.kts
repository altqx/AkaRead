import com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension
import org.gradle.api.tasks.Copy
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.text.SimpleDateFormat
import java.util.Date
import java.util.TimeZone

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.metro)
    id("com.google.android.gms.oss-licenses-plugin")
    alias(libs.plugins.google.services) apply false
    alias(libs.plugins.firebase.crashlytics) apply false
}

val hasGoogleServicesConfig =
    file("google-services.json").exists() ||
        file("src/standard/google-services.json").exists()

if (hasGoogleServicesConfig) {
    apply(plugin = libs.plugins.google.services.get().pluginId)
    apply(plugin = libs.plugins.firebase.crashlytics.get().pluginId)
}

fun gitCommand(vararg args: String): String =
    providers
        .exec { commandLine("git", *args) }
        .standardOutput
        .asText
        .get()
        .trim()

fun getCommitCount(): String = runCatching { gitCommand("rev-list", "--count", "HEAD") }.getOrDefault("1")

fun getBetaCount(): String =
    runCatching {
        val versionName = libs.versions.versionName.get()
        val betaTags = gitCommand("tag", "-l", "--sort=refname", "v$versionName-b*")
        val next =
            if (betaTags.isNotEmpty()) {
                val last = betaTags.lineSequence().last().substringAfter("-b").toIntOrNull() ?: 0
                last + 1
            } else {
                1
            }
        String.format("%02d", next)
    }.getOrDefault("01")

fun getGitSha(): String = runCatching { gitCommand("rev-parse", "--short", "HEAD") }.getOrDefault("unknown")

fun getBuildTime(): String =
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm'Z'").apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }.format(Date())

val requestedTasks = gradle.startParameter.taskNames
val buildingStandard = requestedTasks.any { it.contains("Standard") }
val isCi = providers.environmentVariable("CI").isPresent
val useStableCiMetadata = isCi && !buildingStandard
val resolvedCommitCount = if (useStableCiMetadata) "0" else getCommitCount()
val resolvedBetaCount = if (useStableCiMetadata) "01" else getBetaCount()
val resolvedCommitSha = if (useStableCiMetadata) "dev" else getGitSha()
val resolvedBuildTime = if (buildingStandard) getBuildTime() else "1970-01-01T00:00Z"
val supportedAbis = setOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")

android {
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
        }
    }
    ndkVersion = libs.versions.ndk.get()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        applicationId = "app.akaread"
        versionCode = libs.versions.versionCode.get().toInt()
        versionName = libs.versions.versionName.get()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        buildConfigField("String", "COMMIT_COUNT", "\"$resolvedCommitCount\"")
        buildConfigField("String", "BETA_COUNT", "\"$resolvedBetaCount\"")
        buildConfigField("String", "COMMIT_SHA", "\"$resolvedCommitSha\"")
        buildConfigField("String", "BUILD_TIME", "\"$resolvedBuildTime\"")
        buildConfigField("Boolean", "INCLUDE_UPDATER", "false")
        buildConfigField("boolean", "BETA", "false")

        ndk {
            abiFilters += supportedAbis
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include(*supportedAbis.toTypedArray())
            isUniversalApk = true
        }
    }

    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".debug"
            versionNameSuffix = if (useStableCiMetadata) "-dev" else "-d$resolvedCommitCount"
        }
        getByName("release") {
            isShrinkResources = true
            isMinifyEnabled = true
            proguardFiles("proguard-android-optimize.txt", "proguard-rules.pro")
            if (hasGoogleServicesConfig) {
                configure<CrashlyticsExtension> {
                    mappingFileUploadEnabled = true
                    nativeSymbolUploadEnabled = true
                }
            }
        }
        create("beta") {
            initWith(getByName("release"))
            buildConfigField("boolean", "BETA", "true")
            versionNameSuffix = "-b$resolvedBetaCount"
            if (hasGoogleServicesConfig) {
                configure<CrashlyticsExtension> {
                    mappingFileUploadEnabled = true
                    nativeSymbolUploadEnabled = true
                }
            }
        }
    }

    buildFeatures {
        buildConfig = true
        viewBinding = true
        compose = true
        aidl = true
        renderScript = false
        shaders = false
    }

    flavorDimensions.add("default")

    productFlavors {
        create("standard") {
            buildConfigField("Boolean", "INCLUDE_UPDATER", "true")
        }
        create("dev") {
            if (!buildingStandard && requestedTasks.any { it.contains("Dev") }) {
                androidResources.localeFilters.clear()
                androidResources.localeFilters.add("en")
            }
        }
    }

    lint {
        disable.addAll(listOf("MissingTranslation", "ExtraTranslation"))
        abortOnError = false
        checkReleaseBuilds = false
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    namespace = "app.akaread"
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.generateKotlin", "true")
}

dependencies {
    implementation(project(":extension-abi"))
    implementation(project(":core:common"))
    implementation(project(":core:model"))
    implementation(project(":core:preferences"))
    implementation(project(":core:network"))
    implementation(project(":core:storage"))
    implementation(project(":core:database"))
    implementation(project(":core:navigation"))
    implementation(project(":core:ui"))
    implementation(project(":domain:chapter"))

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.sqlite.jdbc)
    coreLibraryDesugaring(libs.desugar.jdk)

    // Compose
    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.haze)
    implementation(libs.haze.blur)
    implementation(libs.reorderable)

    // Navigation 3 + predictive back + adaptive suite
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)
    implementation(libs.androidx.navigationevent.compose)
    implementation(libs.compose.material3.adaptive)
    implementation(libs.compose.material3.adaptive.layout)
    implementation(libs.compose.material3.adaptive.navigation)
    implementation(libs.compose.material3.adaptive.navigation.pane)
    implementation(libs.compose.material3.adaptive.navigation3)
    implementation(libs.androidx.paging.compose)

    // Image & Reader viewers
    implementation(libs.ssiv) {
        exclude(module = "image-decoder")
    }
    implementation(libs.webgpuviewer)
    implementation(libs.imagedecoder)

    // AndroidX libraries
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.cardview)
    implementation(libs.google.material)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.preference)
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.palette)
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.core.ktx)
    implementation(libs.google.flexbox)
    implementation(libs.androidx.window)
    implementation(libs.androidx.swiperefreshlayout)
    implementation(libs.androidx.constraintlayout)

    // Firebase
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.crashlytics.ndk)

    // Lifecycle
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.lifecycle.livedata.ktx)
    implementation(libs.androidx.lifecycle.common)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)

    // ReactiveX (extension ABI)
    implementation(libs.rxjava)
    implementation(libs.rxandroid)

    // Preferences
    implementation(libs.flow.preferences)

    // Network
    implementation(libs.okhttp.core)
    implementation(libs.okhttp.logging)
    implementation(libs.okhttp.dnsoverhttps)
    implementation(libs.okhttp.brotli)
    implementation(libs.okhttp.zstd)
    implementation(libs.okio)

    // Kotlin & Serialization
    implementation(libs.kotlin.stdlib)
    implementation(libs.kotlin.reflect)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.serialization.protobuf)
    implementation(libs.kotlinx.serialization.json.okio)

    // JavaScript engine & HTML parser
    implementation(libs.quickjs)
    implementation(libs.jsoup)

    // Disk & Archives
    implementation(libs.disklrucache)
    implementation(libs.unifile)
    implementation(libs.libarchive)

    // WorkManager
    implementation(libs.androidx.work.runtime)
    implementation(libs.guava)

    // Database (Room + SQLite)
    implementation(libs.androidx.sqlite.ktx)
    implementation(libs.requery.sqlite)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // DI (Injekt retained only for extension ABI; Metro replaces app DI)
    implementation(libs.injekt)

    // Image loading
    implementation(libs.coil.core)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.gif)
    implementation(libs.coil.svg)
    implementation(libs.coil.compose)

    // Logging, Sort, Markdown, Shizuku
    implementation(libs.timber)
    implementation(libs.nat.sort)
    implementation(libs.markwon.core)
    implementation(libs.markwon.linkify)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    implementation(libs.string.similarity)
    implementation(libs.play.services.oss.licenses)
    implementation(libs.conscrypt)

    // Legacy UI (to be deleted in Phase 6)
    implementation(libs.fastadapter.core)
    implementation(libs.fastadapter.binding)
    implementation(libs.flexibleadapter.core)
    implementation(libs.flexibleadapter.ui)
    implementation(libs.viewstatepageradapter)
    implementation(libs.photoview)
    implementation(libs.directionalviewpager)
    implementation(libs.viewtooltip)
    implementation(libs.taptargetview)
    implementation(libs.conductor)
    implementation(libs.conductor.preference)
}

tasks {
    withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile> {
        compilerOptions.freeCompilerArgs.addAll(
            "-opt-in=kotlin.RequiresOptIn",
            "-opt-in=kotlin.ExperimentalStdlibApi",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            "-opt-in=androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi",
            "-opt-in=androidx.compose.ui.ExperimentalComposeUiApi",
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=androidx.compose.animation.ExperimentalAnimationApi",
            "-opt-in=androidx.compose.animation.ExperimentalSharedTransitionApi",
            "-opt-in=coil3.annotation.ExperimentalCoilApi",
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
            "-opt-in=kotlinx.coroutines.FlowPreview",
            "-opt-in=kotlinx.coroutines.InternalCoroutinesApi",
            "-opt-in=kotlinx.serialization.ExperimentalSerializationApi",
        )
    }

    val copyHebrewStrings =
        register<Copy>("copyHebrewStrings") {
            from("./src/main/res/values-he")
            into("./src/main/res/values-iw")
            include("**/*")
        }

    named("preBuild") {
        dependsOn(named("formatKotlin"), copyHebrewStrings)
    }
}

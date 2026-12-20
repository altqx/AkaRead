plugins {
    alias(libs.plugins.akaread.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.metro)
}

android {
    namespace = "app.akaread.core.network"
}

dependencies {
    api(project(":extension-abi"))
    api(project(":core:common"))
    api(project(":core:preferences"))
    api(libs.okhttp.core)
    implementation(libs.okhttp.logging)
    implementation(libs.okhttp.dnsoverhttps)
    implementation(libs.okhttp.brotli)
    implementation(libs.okhttp.zstd)
    implementation(libs.okio)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.webkit)
    implementation(libs.timber)
    testImplementation(libs.kotlinx.coroutines.test)
}

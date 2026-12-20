plugins {
    alias(libs.plugins.akaread.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.akaread.extension.abi"
}

dependencies {
    api(libs.okhttp.core)
    api(libs.okio)
    api(libs.jsoup)
    api(libs.rxjava)
    api(libs.injekt)
    api(libs.androidx.preference)
    api(libs.kotlinx.coroutines.core)
    api(libs.kotlinx.serialization.json)
    api(libs.kotlinx.serialization.json.okio)

    implementation(libs.quickjs)
    implementation(libs.rxandroid)
    implementation(libs.androidx.webkit)
    implementation(libs.imagedecoder)
}

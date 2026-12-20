plugins {
    alias(libs.plugins.akaread.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.metro)
}

android {
    namespace = "app.akaread.core.preferences"
}

dependencies {
    api(project(":core:common"))
    api(project(":core:model"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.preference)
    implementation(libs.androidx.core.ktx)
    implementation(libs.timber)
    testImplementation(libs.kotlinx.coroutines.test)
}

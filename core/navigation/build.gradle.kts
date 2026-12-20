plugins {
    alias(libs.plugins.akaread.android.library)
    alias(libs.plugins.akaread.android.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.akaread.core.navigation"
}

dependencies {
    api(libs.androidx.navigation3.runtime)
    api(libs.androidx.navigation3.ui)
    api(libs.androidx.navigationevent.compose)
    implementation(libs.kotlinx.serialization.json)
}

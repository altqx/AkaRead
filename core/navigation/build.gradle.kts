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
    api(libs.compose.material3.adaptive)
    api(libs.compose.material3.adaptive.layout)
    api(libs.compose.material3.adaptive.navigation.pane)
    api(libs.compose.material3.adaptive.navigation3)
    implementation(libs.kotlinx.serialization.json)
}

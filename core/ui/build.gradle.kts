plugins {
    alias(libs.plugins.akaread.android.library)
    alias(libs.plugins.akaread.android.compose)
}

android {
    namespace = "app.akaread.core.ui"
}

dependencies {
    api(project(":core:common"))
    api(project(":core:model"))
    api(project(":core:preferences"))
    api(libs.haze)
    api(libs.haze.blur)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.androidx.core.ktx)
}

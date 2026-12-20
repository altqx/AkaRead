plugins {
    alias(libs.plugins.akaread.android.library)
    alias(libs.plugins.metro)
}

android {
    namespace = "app.akaread.core.storage"
}

dependencies {
    api(project(":extension-abi"))
    api(project(":core:common"))
    api(project(":core:model"))
    api(project(":core:preferences"))
    api(libs.unifile)
    api(libs.libarchive)
    implementation(libs.disklrucache)
    implementation(libs.jsoup)
    implementation(libs.okio)
    implementation(libs.androidx.core.ktx)
    implementation(libs.timber)
    testImplementation(libs.kotlinx.coroutines.test)
}

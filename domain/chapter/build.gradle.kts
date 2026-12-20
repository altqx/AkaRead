plugins {
    alias(libs.plugins.akaread.android.library)
    alias(libs.plugins.metro)
}

android {
    namespace = "app.akaread.domain.chapter"
}

dependencies {
    api(project(":extension-abi"))
    api(project(":core:common"))
    api(project(":core:model"))
    testImplementation(libs.kotlinx.coroutines.test)
}

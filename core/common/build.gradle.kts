plugins {
    alias(libs.plugins.akaread.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    api(libs.kotlinx.serialization.json)
    implementation(libs.nat.sort)
    implementation(libs.string.similarity)
    implementation(libs.okio)
    testImplementation(libs.kotlinx.coroutines.test)
}

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(libs.jellyfin.core)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    api(libs.kotlinx.collections.immutable)

    testImplementation(kotlin("test"))
    testImplementation(libs.kotlinx.coroutines.test)
}

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(project(":core:player-api"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.jna)
    implementation(libs.jna.platform)
    api(libs.kotlinx.collections.immutable)

    testImplementation(kotlin("test"))
    testImplementation(libs.kotlinx.coroutines.test)
}

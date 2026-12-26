plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

dependencies {
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    api(libs.coil3.compose)
    implementation(libs.coil3.network.okhttp)
    implementation(libs.material.color.utilities)
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(kotlin("test"))
}

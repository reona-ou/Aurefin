plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

dependencies {
    api(libs.compose.ui)
    api(libs.compose.foundation)
    api(libs.compose.material3)
    api(libs.compose.material.icons.extended)
    api(libs.material.kolor)
    api(libs.kotlinx.collections.immutable)

    testImplementation(kotlin("test"))
    testImplementation(compose.desktop.currentOs)
}

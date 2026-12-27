plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
}

kotlin {
    jvm("desktop")
    android {
        namespace = "dev.aurefin.core.player.api"
        compileSdk {
            version = release(37) {
                minorApiLevel = 1
            }
        }
        minSdk = 33
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.coroutines.core)
            api(libs.kotlinx.collections.immutable)
        }
    }
}

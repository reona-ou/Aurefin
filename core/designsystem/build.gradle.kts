plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    jvm("desktop")
    android {
        namespace = "dev.aurefin.core.designsystem"
        compileSdk {
            version = release(37) {
                minorApiLevel = 1
            }
        }
        minSdk = 33
    }

    sourceSets {
        val commonMain = getByName("commonMain")
        val desktopMain = getByName("desktopMain")
        val androidMain = getByName("androidMain")
        val desktopTest = getByName("desktopTest")
        val jvmCommonMain = create("jvmCommonMain") {
            dependsOn(commonMain)
        }

        desktopMain.dependsOn(jvmCommonMain)
        androidMain.dependsOn(jvmCommonMain)

        commonMain.dependencies {
            api(libs.compose.ui)
            api(libs.compose.foundation)
            api(libs.compose.material3)
            api(libs.compose.material.icons.extended)
            api(libs.material.kolor)
            api(libs.kotlinx.collections.immutable)
        }
        // Desktop-only font/zoetrope pipeline runs against Skia + AWT via desktopMain.
        desktopTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.compose.ui)
        }
    }
}

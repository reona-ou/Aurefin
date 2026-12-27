plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    jvm("desktop")
    android {
        namespace = "dev.aurefin.feature.player"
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

        jvmCommonMain.dependencies {
            implementation(project(":core:designsystem"))
            implementation(project(":core:image"))
            implementation(project(":core:jellyfin"))
            implementation(project(":core:database"))
            api(project(":core:player-api"))
            implementation(libs.compose.ui)
            implementation(libs.compose.foundation)
            implementation(libs.kotlinx.coroutines.core)
        }
        desktopMain.dependencies {
            // Desktop-only: libmpv HWND surface, JNA and WindowsHwndHelper must never leak into Android.
            implementation(project(":core:player-mpv"))
            implementation(libs.compose.ui)
            implementation(libs.compose.foundation)
        }
        desktopTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

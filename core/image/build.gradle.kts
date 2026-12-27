plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    jvm("desktop")
    android {
        namespace = "dev.aurefin.core.image"
        compileSdk {
            version = release(37) {
                minorApiLevel = 1
            }
        }
        minSdk = 33
    }

    sourceSets {
        val commonMain = getByName("commonMain")
        val commonTest = getByName("commonTest")
        val desktopMain = getByName("desktopMain")
        val androidMain = getByName("androidMain")
        val desktopTest = getByName("desktopTest")
        val jvmCommonMain = create("jvmCommonMain") {
            dependsOn(commonMain)
        }

        desktopMain.dependsOn(jvmCommonMain)
        androidMain.dependsOn(jvmCommonMain)

        commonMain.dependencies {
            implementation(libs.compose.ui)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            api(libs.coil3.compose)
            implementation(libs.kotlinx.coroutines.core)
        }
        jvmCommonMain.dependencies {
            implementation(libs.coil3.network.okhttp)
            implementation(libs.material.color.utilities)
            implementation(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        desktopTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

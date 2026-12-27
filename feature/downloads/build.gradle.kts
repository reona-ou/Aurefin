plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    jvm("desktop")
    android {
        namespace = "dev.aurefin.feature.downloads"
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
            implementation(project(":core:jellyfin"))
            implementation(project(":core:database"))
            implementation(project(":core:image"))
            implementation(libs.compose.ui)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.material.icons.extended)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.collections.immutable)
            implementation(libs.coil3.network.okhttp)
        }
        androidMain.dependencies {
            implementation(libs.androidx.work.runtime.ktx)
        }
        desktopTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

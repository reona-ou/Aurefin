plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    jvm("desktop")
    android {
        namespace = "dev.aurefin.shared"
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
        val jvmCommonMain = create("jvmCommonMain") {
            dependsOn(commonMain)
        }

        desktopMain.dependsOn(jvmCommonMain)
        androidMain.dependsOn(jvmCommonMain)

        jvmCommonMain.dependencies {
            api(project(":core:designsystem"))
            api(project(":core:jellyfin"))
            api(project(":core:database"))
            api(project(":core:image"))
            api(project(":core:player-api"))
            api(project(":feature:login"))
            api(project(":feature:home"))
            api(project(":feature:library"))
            api(project(":feature:detail"))
            api(project(":feature:player"))
            api(project(":feature:settings"))
            api(project(":feature:favorites"))
            api(project(":feature:search"))
            api(project(":feature:person"))
            api(project(":feature:downloads"))

            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.collections.immutable)
        }
    }
}

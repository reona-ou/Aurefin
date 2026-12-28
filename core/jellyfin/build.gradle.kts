plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvm("desktop")
    android {
        namespace = "dev.aurefin.core.jellyfin"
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

        // Jellyfin SDK + OkHttp/ktor client stack is shared JVM/Android bytecode (java.net, UUID, Locale).
        jvmCommonMain.dependencies {
            api(libs.jellyfin.core)
            api(libs.kotlinx.collections.immutable)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
        }
        desktopTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.slf4j.simple)
        }
    }
}

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.sqldelight)
}

sqldelight {
    databases {
        create("AurefinDatabase") {
            packageName.set("dev.aurefin.core.database")
            // Android 13 (API 33) ships SQLite 3.32. SQLDelight does not publish a 3.32 dialect;
            // 3.30 is the closest dialect that is guaranteed to be supported on API 33+ devices.
            dialect("app.cash.sqldelight:sqlite-3-30-dialect:${libs.versions.sqldelight.get()}")
        }
    }
}

kotlin {
    jvm("desktop")
    android {
        namespace = "dev.aurefin.core.database"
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
            api(libs.kotlinx.collections.immutable)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.sqldelight.coroutines)
        }
        jvmCommonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
        }
        desktopMain.dependencies {
            implementation(libs.sqldelight.sqlite.driver)
            implementation(libs.jna)
            implementation(libs.jna.platform)
        }
        androidMain.dependencies {
            implementation(libs.sqldelight.android.driver)
        }
        desktopTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

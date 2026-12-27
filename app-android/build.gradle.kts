plugins {
    // AGP 9 ships built-in Kotlin support; only the Compose compiler plugin is added on top.
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "dev.aurefin.android"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "dev.aurefin.android"
        minSdk = 33
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        ndk {
            // 32-bit Android TV boxes + 64-bit tablets/TVs
            abiFilters += listOf("armeabi-v7a", "arm64-v8a")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.all {
            it.useJUnit()
        }
    }
}

dependencies {
    implementation(project(":app-shared"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:jellyfin"))
    implementation(project(":core:database"))
    implementation(project(":core:image"))
    implementation(project(":core:player-api"))
    implementation(project(":core:player-android"))
    implementation(project(":feature:login"))
    implementation(project(":feature:home"))
    implementation(project(":feature:library"))
    implementation(project(":feature:detail"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:favorites"))
    implementation(project(":feature:search"))
    implementation(project(":feature:person"))
    implementation(project(":feature:player"))

    implementation(libs.androidx.activity.compose)
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    runtimeOnly(libs.slf4j.simple)

    testImplementation(kotlin("test-junit"))
}

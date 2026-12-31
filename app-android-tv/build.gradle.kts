plugins {
    // AGP 9 ships built-in Kotlin support; only the Compose compiler plugin is added on top.
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

android {
    namespace = "dev.aurefin.tv"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "dev.aurefin.tv"
        minSdk = 33
        targetSdk = 36
        versionCode = providers.gradleProperty("aurefinVersionCode").map(String::toInt).orElse(6).get()
        versionName = providers.gradleProperty("aurefinVersion").orElse("0.4.0").get()
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a")
            isUniversalApk = true
        }
    }

    buildTypes {
        release {
            // Enable R8 optimization + shrinking for smooth Compose TV performance on low-RAM SoCs.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Use debug keystore for local sideload/benchmarking until release keystore env vars are wired.
            signingConfig = signingConfigs.getByName("debug")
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
    implementation(libs.compose.material.icons.extended)
    implementation(libs.coil3.compose)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.collections.immutable)
    runtimeOnly(libs.slf4j.simple)

    testImplementation(kotlin("test-junit"))
}

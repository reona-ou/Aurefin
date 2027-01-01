import java.util.Properties

plugins {
    // AGP 9 ships built-in Kotlin support; only the Compose compiler plugin is added on top.
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

val aurefinLocalProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}
fun releaseSigningProp(envName: String, propName: String): String? =
    System.getenv(envName)?.takeIf { it.isNotBlank() }
        ?: aurefinLocalProps.getProperty(propName)?.takeIf { it.isNotBlank() }
val releaseKeystorePath = releaseSigningProp("AUREFIN_KEYSTORE_PATH", "aurefin.keystore.path")
val releaseKeystorePassword = releaseSigningProp("AUREFIN_KEYSTORE_PASSWORD", "aurefin.keystore.password")
val releaseKeyAlias = releaseSigningProp("AUREFIN_KEY_ALIAS", "aurefin.key.alias")
val releaseKeyPassword = releaseSigningProp("AUREFIN_KEY_PASSWORD", "aurefin.key.password")
val hasReleaseSigning = !releaseKeystorePath.isNullOrBlank() &&
    !releaseKeystorePassword.isNullOrBlank() &&
    !releaseKeyAlias.isNullOrBlank() &&
    !releaseKeyPassword.isNullOrBlank() &&
    rootProject.file(releaseKeystorePath).isFile
val allowDebugSigning = providers.gradleProperty("aurefinAllowDebugSigning")
    .map { it.equals("true", ignoreCase = true) }
    .orElse(false)
    .get()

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
        versionCode = providers.gradleProperty("aurefinVersionCode").map(String::toInt).orElse(7).get()
        versionName = providers.gradleProperty("aurefinVersion").orElse("0.4.1").get()
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a")
            isUniversalApk = true
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(releaseKeystorePath!!)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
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
            signingConfig = when {
                hasReleaseSigning -> signingConfigs.getByName("release")
                allowDebugSigning -> signingConfigs.getByName("debug")
                else -> null
            }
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

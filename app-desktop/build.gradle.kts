import org.gradle.api.tasks.bundling.Zip
import java.net.URI
import java.security.MessageDigest

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

dependencies {
    implementation(project(":app-shared"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:jellyfin"))
    implementation(project(":core:database"))
    implementation(project(":core:image"))
    implementation(project(":core:player-api"))
    implementation(project(":core:player-mpv"))
    implementation(project(":feature:player"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:favorites"))
    implementation(project(":feature:search"))
    implementation(project(":feature:person"))

    // Explicit Compose modules instead of the deprecated `compose.desktop.currentOs` alias;
    // Skiko native runtime is supplied transitively via ui-skiko-desktop.
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.kotlinx.serialization.json)
    runtimeOnly(libs.slf4j.simple)

    testImplementation(kotlin("test"))
    testImplementation(project(":feature:login"))
    testImplementation(project(":feature:home"))
    testImplementation(project(":feature:library"))
    testImplementation(project(":feature:detail"))
    testImplementation(project(":feature:player"))
    testImplementation(project(":feature:settings"))
}

val aurefinAppVersion: String = project.version.toString()
val aurefinGithubRepo: String = providers.gradleProperty("aurefinGithubRepo")
    .orElse("reona-ou/Aurefin")
    .get()
val defaultAurefinUpdateFeedUrl: String =
    URI("https", "api.github.com", "/repos/$aurefinGithubRepo/releases/latest", null).toASCIIString()
val aurefinUpdateFeedUrl: String = providers.gradleProperty("aurefinUpdateUrl")
    .orElse(providers.environmentVariable("AUREFIN_UPDATE_URL"))
    .orElse(defaultAurefinUpdateFeedUrl)
    .get()

val hostArchSlug: String = run {
    val arch = System.getProperty("os.arch").orEmpty().lowercase()
    when {
        arch.contains("aarch64") || arch.contains("arm64") -> "arm64"
        arch.contains("64") -> "x64"
        else -> "x86"
    }
}
val targetArchSlug: String = providers.gradleProperty("aurefinTargetArch")
    .orElse(hostArchSlug)
    .get()
    .lowercase()
val targetNativeSubdir: String = "win-$targetArchSlug"

val generatedBuildPropsDir = layout.buildDirectory.dir("generated/aurefin-build-props")
val generateAurefinBuildProperties = tasks.register("generateAurefinBuildProperties") {
    group = "build"
    description = "Generates aurefin-build.properties with single-source app version and update URL"
    inputs.property("appVersion", aurefinAppVersion)
    inputs.property("updateFeedUrl", aurefinUpdateFeedUrl)
    outputs.dir(generatedBuildPropsDir)
    doLast {
        val outFile = generatedBuildPropsDir.get().file("aurefin-build.properties").asFile
        outFile.parentFile.mkdirs()
        outFile.writeText(
            buildString {
                appendLine("app.version=$aurefinAppVersion")
                appendLine("update.feed.url=$aurefinUpdateFeedUrl")
            },
            Charsets.UTF_8,
        )
    }
}

sourceSets.named("main") {
    resources.srcDir(generatedBuildPropsDir)
}

tasks.named("processResources") {
    dependsOn(generateAurefinBuildProperties)
}

// Packaged JVM args (clean, zero build-machine paths)
val aurefinPackagedJvmArgs = buildList {
    val javaMajor = JavaVersion.current().majorVersion.toIntOrNull() ?: 25
    add("-Xms32m")
    add("-Xmx256m")
    add("-XX:+UseG1GC")
    add("-XX:MaxGCPauseMillis=20")
    add("-XX:G1PeriodicGCInterval=15000")
    add("-XX:MinHeapFreeRatio=10")
    add("-XX:MaxHeapFreeRatio=20")
    add("-XX:ReservedCodeCacheSize=64m")
    if (javaMajor >= 25) {
        add("-XX:+UseCompactObjectHeaders")
    }
    add("-Dskiko.renderApi=DIRECT3D")
    add("-Dskiko.vsync.enabled=true")
    if (javaMajor >= 24) {
        add("--enable-native-access=ALL-UNNAMED")
    }
}

/**
 * Stages ONLY the target architecture's native libmpv-2.dll into Compose Desktop's
 * `appResourcesRootDir` so `createReleaseDistributable` (packaged into an `.exe`
 * installer by Inno Setup via `scripts/packaging/aurefin.iss`) ships a working libmpv
 * cleanly (resolved automatically via `compose.application.resources.dir` in LibMpvLocator).
 */
val jpackageResourcesDir = layout.buildDirectory.dir("jpackage-resources")
val prepareJpackageNativeResources = tasks.register<Sync>("prepareJpackageNativeResources") {
    group = "distribution"
    description = "Copies matching architecture libmpv native binary into jpackage resources"
    inputs.property("targetNativeSubdir", targetNativeSubdir)
    into(jpackageResourcesDir.map { it.dir("windows") })
    val archSourceDir = rootProject.file("native-libs/$targetNativeSubdir")
    if (archSourceDir.exists()) {
        from(archSourceDir) {
            include("*.dll")
            into("native/$targetNativeSubdir")
        }
    }
}

compose.desktop {
    application {
        mainClass = "dev.aurefin.desktop.MainKt"
        jvmArgs += aurefinPackagedJvmArgs

        // Disable ProGuard in release packaging: JNA (libmpv + WinRT SMTC COM callbacks),
        // sqlite-jdbc, Ktor, and kotlinx.serialization rely on reflection/service-loaders,
        // while runtime size reduction is handled cleanly by jlink modules below.
        buildTypes.release.proguard {
            isEnabled.set(false)
        }

        nativeDistributions {
            // Standalone Windows .exe installers are built from `createReleaseDistributable`
            // via Inno Setup (`scripts/packaging/aurefin.iss`) without requiring WiX.
            packageName = "Aurefin"
            packageVersion = aurefinAppVersion
            description = "High-performance Material 3 Expressive Jellyfin Desktop Client"
            vendor = "Aurefin"
            appResourcesRootDir.set(jpackageResourcesDir)

            modules(
                "java.base",
                "java.desktop",
                "java.logging",
                "java.management",
                "java.naming",
                "java.net.http",
                "java.sql",
                "jdk.charsets",
                "jdk.crypto.ec",
                "jdk.unsupported",
            )

            windows {
                iconFile.set(project.file("icons/aurefin.ico"))
                menuGroup = "Aurefin"
                perUserInstall = true
                dirChooser = true
                shortcut = true
                upgradeUuid = "8d3d4a26-2d2b-47c3-9f25-3c3d0e6a41c2"
            }
        }
    }
}

tasks.matching {
    it.name in setOf(
        "prepareAppResources",
        "createDistributable",
        "createReleaseDistributable",
    )
}.configureEach {
    dependsOn(prepareJpackageNativeResources)
}

tasks.matching { it.name == "run" }.configureEach {
    if (this is JavaExec) {
        environment("SKIKO_RENDER_API", "DIRECT3D")
        jvmArgs("-Daurefin.native.dir=${rootProject.file("native-libs").absolutePath}")
    }
}

/**
 * Stages a cross-architecture portable distribution (app + all runtime JARs, including
 * skiko-windows-arm64.dll and sqlite-jdbc Windows/aarch64) for fast SSH deployment to
 * Windows on ARM64 without Fat-JAR service-loader merge issues.
 */
val stagePortableDist = tasks.register<Sync>("stagePortableDist") {
    group = "distribution"
    description = "Stages cross-arch runtime JARs and launch script into build/portable"
    dependsOn(tasks.named("jar"))
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE

    val outputDir = layout.buildDirectory.dir("portable")
    into(outputDir)

    from(tasks.named("jar")) {
        into("lib")
        rename { "aurefin-app-desktop.jar" }
    }
    from(configurations.runtimeClasspath) {
        into("lib")
    }
    from(rootProject.file("native-libs")) {
        include("**/*.dll", "**/*.so*", "**/*.dylib")
        into("native")
    }

    doLast {
        val launcher = outputDir.get().file("run-aurefin.bat").asFile
        launcher.writeText(
            """
            @echo off
            setlocal enabledelayedexpansion
            set "SKIKO_RENDER_API=DIRECT3D"
            set "APP_DIR=%~dp0"
            set "LOG_FILE=%APP_DIR%aurefin-launch.log"

            set "JAVA_BIN="
            for /f "delims=" %%i in ('where java.exe 2^>nul') do if not defined JAVA_BIN set "JAVA_BIN=%%i"
            if not defined JAVA_BIN (
                for /d %%d in ("C:\Program Files\Microsoft\jdk-25*" "C:\Program Files\Microsoft\jdk-21*" "C:\Program Files\Java\jdk-25*" "C:\Program Files\Java\jdk-21*") do (
                    if exist "%%~d\bin\java.exe" set "JAVA_BIN=%%~d\bin\java.exe"
                )
            )
            if not defined JAVA_BIN (
                echo [ERROR] java.exe not found in PATH or standard JDK locations. > "%LOG_FILE%"
                exit /b 1
            )

            set "JVER="
            set "JVER_TMP=%TEMP%\aurefin-jver-%RANDOM%.tmp"
            "%JAVA_BIN%" -version 2>"%JVER_TMP%"
            for /f "tokens=3" %%v in ('findstr /i "version" "%JVER_TMP%"') do set "JVER=%%~v"
            del /f /q "%JVER_TMP%" 2>nul
            set "JMAJOR=25"
            if defined JVER for /f "tokens=1 delims=." %%m in ("!JVER!") do set "JMAJOR=%%m"
            set "COMPACT_HEADERS="
            if !JMAJOR! GEQ 25 set "COMPACT_HEADERS=-XX:+UseCompactObjectHeaders"
            set "NATIVE_ACCESS="
            if !JMAJOR! GEQ 24 set "NATIVE_ACCESS=--enable-native-access=ALL-UNNAMED"
            set "AOT_OPT="
            if !JMAJOR! GEQ 25 if exist "%APP_DIR%aurefin.aot" set "AOT_OPT=-XX:AOTMode=auto -XX:AOTCache=%APP_DIR%aurefin.aot"

            echo [%DATE% %TIME%] Launching Aurefin with %JAVA_BIN% (!JVER!, major=!JMAJOR!, aot=!AOT_OPT!) > "%LOG_FILE%"
            "%JAVA_BIN%" -Xms32m -Xmx256m -XX:+UseG1GC -XX:MaxGCPauseMillis=20 -XX:G1PeriodicGCInterval=15000 -XX:MinHeapFreeRatio=10 -XX:MaxHeapFreeRatio=20 -XX:ReservedCodeCacheSize=64m !COMPACT_HEADERS! !AOT_OPT! -Dskiko.renderApi=DIRECT3D -Dskiko.vsync.enabled=true -Daurefin.native.dir="%APP_DIR%native" !NATIVE_ACCESS! -cp "%APP_DIR%lib\*" dev.aurefin.desktop.MainKt >> "%LOG_FILE%" 2>&1
            """.trimIndent() + "\r\n",
            Charsets.UTF_8,
        )

        val aotBuilder = outputDir.get().file("build-aot-cache.bat").asFile
        aotBuilder.writeText(
            """
            @echo off
            setlocal enabledelayedexpansion
            set "SKIKO_RENDER_API=DIRECT3D"
            set "APP_DIR=%~dp0"
            set "AOT_FILE=%APP_DIR%aurefin.aot"
            set "LOG_FILE=%APP_DIR%aurefin-aot-train.log"

            set "JAVA_BIN="
            for /f "delims=" %%i in ('where java.exe 2^>nul') do if not defined JAVA_BIN set "JAVA_BIN=%%i"
            if not defined JAVA_BIN (
                for /d %%d in ("C:\Program Files\Microsoft\jdk-25*" "C:\Program Files\Java\jdk-25*") do (
                    if exist "%%~d\bin\java.exe" set "JAVA_BIN=%%~d\bin\java.exe"
                )
            )
            if not defined JAVA_BIN (
                echo [ERROR] JDK 25 java.exe not found. > "%LOG_FILE%"
                exit /b 1
            )

            if exist "%AOT_FILE%" del /f /q "%AOT_FILE%"
            echo [%DATE% %TIME%] Recording JDK 25 AOT Cache to %AOT_FILE%... > "%LOG_FILE%"
            "%JAVA_BIN%" -Xms32m -Xmx256m -XX:+UseG1GC -XX:MaxGCPauseMillis=20 -XX:G1PeriodicGCInterval=15000 -XX:MinHeapFreeRatio=10 -XX:MaxHeapFreeRatio=20 -XX:ReservedCodeCacheSize=64m -XX:+UseCompactObjectHeaders -XX:AOTCacheOutput="%AOT_FILE%" -Dskiko.renderApi=DIRECT3D -Dskiko.vsync.enabled=true -Daurefin.native.dir="%APP_DIR%native" -Daurefin.aot.trainingExitMs=9000 --enable-native-access=ALL-UNNAMED -cp "%APP_DIR%lib\*" dev.aurefin.desktop.MainKt >> "%LOG_FILE%" 2>&1
            """.trimIndent() + "\r\n",
            Charsets.UTF_8,
        )
    }
}

/**
 * Builds an architecture-scoped portable release ZIP + SHA-256 checksum
 * (`Aurefin-<version>-win-<arch>-portable.zip`), excluding other architectures' native DLLs.
 */
val packagePortableZip = tasks.register<Zip>("packagePortableZip") {
    group = "distribution"
    description = "Packages an architecture-specific portable release ZIP and SHA-256 checksum"
    dependsOn(stagePortableDist)

    archiveFileName.set("Aurefin-$aurefinAppVersion-$targetNativeSubdir-portable.zip")
    destinationDirectory.set(layout.buildDirectory.dir("distributions"))

    from(layout.buildDirectory.dir("portable")) {
        exclude("native/**")
    }
    from(layout.buildDirectory.dir("portable/native/$targetNativeSubdir")) {
        into("native/$targetNativeSubdir")
    }

    doLast {
        val zipFile = archiveFile.get().asFile
        val digest = MessageDigest.getInstance("SHA-256")
        zipFile.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
        val shaFile = zipFile.parentFile.resolve("${zipFile.name}.sha256")
        shaFile.writeText("$shaHex  ${zipFile.name}\n", Charsets.UTF_8)
        logger.lifecycle("Packaged portable release: ${zipFile.name} (SHA-256: $shaHex)")
    }
}

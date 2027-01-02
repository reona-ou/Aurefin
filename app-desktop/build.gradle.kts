import java.net.URI
import java.security.MessageDigest
import java.util.zip.ZipFile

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

val enablePackagedAotCache: Boolean = providers.gradleProperty("aurefinEnableAotCache")
    .map { it.equals("true", ignoreCase = true) }
    .orElse(true)
    .get()

// Packaged JVM args (clean, zero build-machine paths)
val aurefinPackagedJvmArgs = buildList {
    val javaMajor = JavaVersion.current().majorVersion.toIntOrNull() ?: 25
    add("-Xms64m")
    add("-Xmx256m")
    add("-XX:MetaspaceSize=64m")
    add("-XX:+UseG1GC")
    add("-XX:MaxGCPauseMillis=20")
    add("-XX:G1PeriodicGCInterval=15000")
    add("-XX:MinHeapFreeRatio=10")
    add("-XX:MaxHeapFreeRatio=20")
    add("-XX:ReservedCodeCacheSize=96m")
    if (javaMajor >= 25) {
        add("-XX:+UseCompactObjectHeaders")
        if (enablePackagedAotCache) {
            add("-XX:AOTMode=auto")
            add("-XX:AOTCache=\$APPDIR/aurefin.aot")
            add("-Xlog:aot=off")
        }
    }
    // Aurefin renders 100% via Skia (no Swing UI components). Leaving Compose's default
    // `configure.swing.globals=true` installs WindowsLookAndFeel on EDT, which triggers
    // Java2D Win32FontManager.populateFontFileNameMap0 across every system & user font file
    // (1.4s warm, 6-12s+ cold on machines with large CJK font collections).
    add("-Dcompose.application.configure.swing.globals=false")
    add("-Dskiko.vsync.enabled=true")
    add("-Dsun.awt.noerasebackground=true")
    // Note: Do not force -Dskiko.renderApi=DIRECT3D here so DesktopRenderApiGuard in Main.kt can
    // honor -Daurefin.renderApi and auto-fall back to OPENGL/SOFTWARE after a D3D12 driver crash.
    // Load pre-extracted native DLLs directly from the install dir to avoid per-launch
    // JAR -> %TEMP% extraction and Windows Defender re-scanning.
    // Use forward slashes so Compose Desktop's jpackage arg passing does not interpret `\r`/`\n` as escapes.
    add("-Dskiko.library.path=\$APPDIR/resources/native/$targetNativeSubdir")
    add("-Dorg.sqlite.lib.path=\$APPDIR/resources/native/$targetNativeSubdir")
    add("-Dorg.sqlite.lib.name=sqlitejdbc.dll")
    add("-Djna.boot.library.path=\$APPDIR/resources/native/$targetNativeSubdir")
    if (javaMajor >= 24) {
        add("--enable-native-access=ALL-UNNAMED")
    }
}

/**
 * Stages ONLY the target architecture's native binaries (`libmpv-2.dll`, plus pre-extracted
 * `skiko-windows-<arch>.dll`, `sqlitejdbc.dll`, and `jnidispatch.dll`) into Compose Desktop's
 * `appResourcesRootDir` so `createReleaseDistributable` loads them in-place with zero %TEMP% unpack.
 */
val jpackageResourcesDir = layout.buildDirectory.dir("jpackage-resources")
val prepareJpackageNativeResources = tasks.register<Sync>("prepareJpackageNativeResources") {
    group = "distribution"
    description = "Copies matching architecture native DLLs into jpackage resources"
    inputs.property("targetNativeSubdir", targetNativeSubdir)
    inputs.files(configurations.runtimeClasspath)
    into(jpackageResourcesDir.map { it.dir("windows") })
    val archSourceDir = rootProject.file("native-libs/$targetNativeSubdir")
    if (archSourceDir.exists()) {
        from(archSourceDir) {
            include("*.dll")
            exclude("aurefin-render-bridge.dll", "libEGL.dll", "libGLESv2.dll")
            into("native/$targetNativeSubdir")
        }
    }
    val aotHelperScript = rootProject.file("scripts/packaging/build-aot-cache.ps1")
    if (aotHelperScript.isFile) {
        from(aotHelperScript)
    }
    doLast {
        val nativeOutDir = destinationDir.resolve("native/$targetNativeSubdir")
        nativeOutDir.mkdirs()
        val skikoEntry = "skiko-windows-$targetArchSlug.dll"
        val sqliteEntry = if (targetArchSlug == "arm64") {
            "org/sqlite/native/Windows/aarch64/sqlitejdbc.dll"
        } else {
            "org/sqlite/native/Windows/x86_64/sqlitejdbc.dll"
        }
        val jnaEntry = if (targetArchSlug == "arm64") {
            "com/sun/jna/win32-aarch64/jnidispatch.dll"
        } else {
            "com/sun/jna/win32-x86-64/jnidispatch.dll"
        }
        val wantedEntries = mapOf(
            skikoEntry to skikoEntry,
            "icudtl.dat" to "icudtl.dat",
            sqliteEntry to "sqlitejdbc.dll",
            jnaEntry to "jnidispatch.dll",
        )
        val candidateJars = buildList {
            if (targetArchSlug != hostArchSlug) {
                // Compose 1.13+ resolves Skiko natives via `skiko-awt-runtime-all`, so take the
                // version from any Skiko module on the runtime classpath instead of a fixed name.
                val skikoArtifact = configurations.runtimeClasspath.get().resolvedConfiguration.resolvedArtifacts
                    .firstOrNull { it.moduleVersion.id.group == "org.jetbrains.skiko" && it.name.startsWith("skiko") }
                val skikoVersion = skikoArtifact?.moduleVersion?.id?.version
                    ?: error("Could not resolve Skiko version from runtimeClasspath for cross-arch packaging ($targetNativeSubdir)")
                val crossSkikoConf = configurations.detachedConfiguration(
                    dependencies.create("org.jetbrains.skiko:skiko-awt-runtime-windows-$targetArchSlug:$skikoVersion"),
                ).apply { isTransitive = false }
                addAll(crossSkikoConf.resolve())
            }
            addAll(configurations.runtimeClasspath.get().files)
        }
        val extracted = mutableSetOf<String>()
        for (file in candidateJars) {
            if (!file.isFile || !file.name.endsWith(".jar", ignoreCase = true)) continue
            if (extracted.size == wantedEntries.size) break
            ZipFile(file).use { zip ->
                for ((entryPath, outName) in wantedEntries) {
                    if (outName in extracted) continue
                    val entry = zip.getEntry(entryPath) ?: continue
                    val outFile = nativeOutDir.resolve(outName)
                    zip.getInputStream(entry).use { input ->
                        outFile.outputStream().use { output -> input.copyTo(output) }
                    }
                    extracted.add(outName)
                }
            }
        }
        val missing = wantedEntries.values.filterNot { it in extracted }
        require(missing.isEmpty()) {
            "Missing pre-extracted native runtime files for $targetNativeSubdir: ${missing.joinToString(", ")}"
        }
        val allStaged = nativeOutDir.listFiles()?.map { it.name }?.sorted().orEmpty()
        logger.lifecycle("Staged native runtime files for $targetNativeSubdir (${allStaged.size}): ${allStaged.joinToString(", ")}")
    }
}

/**
 * Stages cross-architecture application JARs (replacing the host Skiko runtime JAR with the
 * target architecture's JAR) and writes `jvm-args.txt` for x64 -> ARM64 Inno Setup builds.
 */
val prepareCrossArchApp = tasks.register("prepareCrossArchApp") {
    group = "distribution"
    description = "Prepares cross-arch app JARs and jvm-args.txt for scripts/package-release.ps1"
    dependsOn(tasks.named("jar"), prepareJpackageNativeResources)
    val outRoot = layout.buildDirectory.dir("cross-arch/$targetNativeSubdir")
    val libsOutDir = outRoot.map { it.dir("app-libs") }
    // Declare upstream JARs/args as inputs so changed module JARs are always re-staged instead of
    // Gradle keeping a stale app-libs snapshot as UP-TO-DATE across incremental releases.
    inputs.property("targetArchSlug", targetArchSlug)
    inputs.property("packagedJvmArgs", aurefinPackagedJvmArgs)
    inputs.files(configurations.runtimeClasspath)
    inputs.files(tasks.named("jar").map { it.outputs.files })
    outputs.dir(outRoot)
    doLast {
        val libsDir = libsOutDir.get().asFile
        if (libsDir.exists()) libsDir.deleteRecursively()
        libsDir.mkdirs()

        val mainJar = tasks.named("jar").get().outputs.files.singleFile
        mainJar.copyTo(libsDir.resolve(mainJar.name), overwrite = true)

        val runtimeFiles = configurations.runtimeClasspath.get().files
        // Same-name jars may carry different content (e.g. Compose ships two
        // runtime-desktop-1.13.0 variants: a 4.9 KB stub and the real 2 MB runtime).
        // Copying by plain file name overwrites one with the other and breaks the app at
        // runtime with NoClassDefFoundError. Keep both like Compose Desktop's own jpackage
        // dedup does: suffix the loser with its content hash so app-libs, Aurefin.cfg
        // (generated from the staged dir) and the runtime classpath stay consistent.
        fun contentHashPrefix(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(1 shl 16)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }.take(32)
        }
        fun isSameContent(a: File, b: File): Boolean {
            if (a.length() != b.length()) return false
            return contentHashPrefix(a) == contentHashPrefix(b)
        }
        for (file in runtimeFiles) {
            if (!file.isFile || !file.name.endsWith(".jar", ignoreCase = true)) continue
            if (targetArchSlug != hostArchSlug && (
                    file.name.startsWith("skiko-awt-runtime-windows-$hostArchSlug") ||
                        file.name.startsWith("skiko-awt-runtime-all")
                    )
            ) {
                continue
            }
            val dest = libsDir.resolve(file.name)
            if (dest.exists() && !isSameContent(dest, file)) {
                val hashedName = file.name.removeSuffix(".jar") + "-" + contentHashPrefix(file) + ".jar"
                file.copyTo(libsDir.resolve(hashedName), overwrite = true)
                logger.lifecycle("Cross-arch app-libs: same-name jar conflict for ${file.name}; staged extra variant as $hashedName")
            } else {
                file.copyTo(dest, overwrite = true)
            }
        }

        if (targetArchSlug != hostArchSlug) {
            val skikoArtifact = configurations.runtimeClasspath.get().resolvedConfiguration.resolvedArtifacts
                .firstOrNull { it.moduleVersion.id.group == "org.jetbrains.skiko" && it.name.startsWith("skiko") }
            val skikoVersion = skikoArtifact?.moduleVersion?.id?.version
                ?: error("Could not resolve Skiko version from runtimeClasspath for cross-arch packaging ($targetNativeSubdir)")
            val crossSkikoConf = configurations.detachedConfiguration(
                dependencies.create("org.jetbrains.skiko:skiko-awt-runtime-windows-$targetArchSlug:$skikoVersion"),
            ).apply { isTransitive = false }
            for (jar in crossSkikoConf.resolve()) {
                jar.copyTo(libsDir.resolve(jar.name), overwrite = true)
            }
        }

        val jvmArgsFile = outRoot.get().file("jvm-args.txt").asFile
        jvmArgsFile.writeText(aurefinPackagedJvmArgs.joinToString("\n") + "\n", Charsets.UTF_8)
        logger.lifecycle("Prepared cross-arch app libs (${libsDir.listFiles()?.size ?: 0} JARs) and jvm-args.txt for $targetNativeSubdir")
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

// Compose Desktop's jpackage task appends `-Dskiko.library.path=$APPDIR` at the end of
// Aurefin.cfg, which overrides our pre-extracted `$APPDIR/resources/native/<arch>` path.
// Strip the duplicate plugin-injected entry after distributable generation.
tasks.matching { it.name in setOf("createDistributable", "createReleaseDistributable") }.configureEach {
    doLast {
        val cfgFile = outputs.files.files
            .flatMap { root -> root.walkTopDown().filter { it.isFile && it.name == "Aurefin.cfg" }.toList() }
            .firstOrNull()
        if (cfgFile != null) {
            val lines = cfgFile.readLines(Charsets.UTF_8)
            val hasCustomSkikoPath = lines.any { it.startsWith("java-options=-Dskiko.library.path=") && it.contains("resources/native/") }
            val filtered = lines.filterNot { line ->
                val trimmed = line.trim()
                trimmed == "java-options=-Dcompose.application.configure.swing.globals=true" ||
                    (hasCustomSkikoPath && trimmed == "java-options=-Dskiko.library.path=\$APPDIR")
            }
            if (filtered.size != lines.size) {
                cfgFile.writeText(filtered.joinToString("\r\n") + "\r\n", Charsets.UTF_8)
                logger.lifecycle("Cleaned plugin-injected Swing globals / duplicate Skiko path entries from ${cfgFile.absolutePath}")
            }
            if (hasCustomSkikoPath) {
                // Compose Desktop also unpacks skiko-windows-*.dll and icudtl.dat directly into app/,
                // duplicating our pre-extracted copies in app/resources/native/<arch> (~16.4 MB).
                val appDir = cfgFile.parentFile
                val stagedSkiko = appDir.resolve("resources/native/$targetNativeSubdir/skiko-windows-$targetArchSlug.dll")
                val stagedIcu = appDir.resolve("resources/native/$targetNativeSubdir/icudtl.dat")
                if (stagedSkiko.isFile && stagedIcu.isFile) {
                    val removed = mutableListOf<String>()
                    appDir.listFiles()?.forEach { f ->
                        if (f.isFile && (f.name == "icudtl.dat" || (f.name.startsWith("skiko-windows-") && f.name.endsWith(".dll")))) {
                            if (f.delete()) removed.add(f.name)
                        }
                    }
                    if (removed.isNotEmpty()) {
                        logger.lifecycle("Removed duplicate root Skiko runtime files from ${appDir.absolutePath}: ${removed.joinToString(", ")}")
                    }
                }
            }
        }
    }
}

tasks.matching { it.name == "run" }.configureEach {
    if (this is JavaExec) {
        environment("SKIKO_RENDER_API", "DIRECT3D")
        jvmArgs(
            "-Dcompose.application.configure.swing.globals=false",
            "-Daurefin.native.dir=${rootProject.file("native-libs").absolutePath}",
        )
    }
}

// `application.jvmArgs` carries jpackage-only `$APPDIR` placeholders (expanded solely by the
// packaged launcher). The Compose plugin also feeds them into the local `run` task, which makes
// Skiko/SQLite/JNA try to load a literal `$APPDIR\...` path. Strip those after evaluation so a
// debug `:app-desktop:run` falls back to the bundled JAR extraction instead.
afterEvaluate {
    val runTask = tasks.named("run", JavaExec::class.java).get()
    runTask.setJvmArgs(
        runTask.jvmArgs.orEmpty().filterNot { arg ->
            arg.contains("\$APPDIR") || arg.startsWith("-XX:AOTMode=") || arg.startsWith("-Xlog:aot=")
        },
    )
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
            "%JAVA_BIN%" -Xms32m -Xmx256m -XX:+UseG1GC -XX:MaxGCPauseMillis=20 -XX:G1PeriodicGCInterval=15000 -XX:MinHeapFreeRatio=10 -XX:MaxHeapFreeRatio=20 -XX:ReservedCodeCacheSize=96m !COMPACT_HEADERS! !AOT_OPT! -Dcompose.application.configure.swing.globals=false -Dskiko.renderApi=DIRECT3D -Dskiko.vsync.enabled=true -Daurefin.native.dir="%APP_DIR%native" !NATIVE_ACCESS! -cp "%APP_DIR%lib\*" dev.aurefin.desktop.MainKt >> "%LOG_FILE%" 2>&1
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
            "%JAVA_BIN%" -Xms32m -Xmx256m -XX:+UseG1GC -XX:MaxGCPauseMillis=20 -XX:G1PeriodicGCInterval=15000 -XX:MinHeapFreeRatio=10 -XX:MaxHeapFreeRatio=20 -XX:ReservedCodeCacheSize=96m -XX:+UseCompactObjectHeaders -XX:AOTCacheOutput="%AOT_FILE%" -Dcompose.application.configure.swing.globals=false -Dskiko.renderApi=DIRECT3D -Dskiko.vsync.enabled=true -Daurefin.native.dir="%APP_DIR%native" -Daurefin.aot.trainingExitMs=9000 --enable-native-access=ALL-UNNAMED -cp "%APP_DIR%lib\*" dev.aurefin.desktop.MainKt >> "%LOG_FILE%" 2>&1
            """.trimIndent() + "\r\n",
            Charsets.UTF_8,
        )
    }
}

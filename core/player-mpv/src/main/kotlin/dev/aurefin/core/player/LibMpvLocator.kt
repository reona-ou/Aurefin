package dev.aurefin.core.player

import com.sun.jna.Native
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

sealed interface LibMpvLoadResult {
    data class Loaded(
        val library: LibMpvLibrary,
        val resolvedPath: String,
    ) : LibMpvLoadResult

    data class Unavailable(
        val reason: String,
        val searchedPaths: List<String>,
    ) : LibMpvLoadResult
}

/**
 * Resolves and loads libmpv across Windows x64, Windows ARM64, and POSIX environments.
 */
object LibMpvLocator {
    private val windowsDllNames = listOf("libmpv-2.dll", "mpv-2.dll", "libmpv.dll")
    private val linuxLibNames = listOf("libmpv.so.2", "libmpv.so")
    private val macLibNames = listOf("libmpv.2.dylib", "libmpv.dylib")

    fun detectPlatformSubdir(
        osName: String = System.getProperty("os.name").orEmpty(),
        osArch: String = System.getProperty("os.arch").orEmpty(),
    ): String {
        val os = osName.lowercase()
        val arch = osArch.lowercase()
        val normArch = when {
            arch.contains("aarch64") || arch.contains("arm64") -> "arm64"
            arch.contains("64") -> "x64"
            else -> "x86"
        }
        val normOs = when {
            os.contains("win") -> "win"
            os.contains("mac") || os.contains("darwin") -> "macos"
            else -> "linux"
        }
        return "$normOs-$normArch"
    }

    fun candidateLibraryPaths(
        explicitPath: String? = System.getProperty("aurefin.libmpv.path")
            ?: System.getenv("AUREFIN_LIBMPV_PATH"),
        nativeDirOverride: String? = System.getProperty("aurefin.native.dir"),
        composeResourcesDir: String? = System.getProperty("compose.application.resources.dir"),
        workingDir: Path = Paths.get("").toAbsolutePath(),
        osName: String = System.getProperty("os.name").orEmpty(),
        osArch: String = System.getProperty("os.arch").orEmpty(),
    ): List<Path> {
        val subdir = detectPlatformSubdir(osName, osArch)
        val names = libraryFileNames(osName)
        val candidates = linkedSetOf<Path>()

        if (!explicitPath.isNullOrBlank()) {
            val path = Paths.get(explicitPath.trim())
            if (Files.isDirectory(path)) {
                names.forEach { candidates.add(path.resolve(it)) }
            } else {
                candidates.add(path)
            }
        }

        val baseDirs = buildList {
            if (!nativeDirOverride.isNullOrBlank()) {
                val dir = Paths.get(nativeDirOverride.trim())
                add(dir.resolve(subdir))
                add(dir)
            }
            if (!composeResourcesDir.isNullOrBlank()) {
                val resDir = Paths.get(composeResourcesDir.trim())
                add(resDir.resolve("native").resolve(subdir))
                add(resDir.resolve(subdir))
                add(resDir)
            }
            add(workingDir.resolve("native-libs").resolve(subdir))
            add(workingDir.resolve("native").resolve(subdir))
            add(workingDir.resolve("lib"))
            add(workingDir)
            workingDir.parent?.let { parent ->
                add(parent.resolve("native-libs").resolve(subdir))
                add(parent.resolve("native").resolve(subdir))
            }
            // Also check directory next to the running JAR (portable / jpackage layout)
            runCatching {
                val codeLocation = LibMpvLocator::class.java.protectionDomain?.codeSource?.location
                if (codeLocation != null) {
                    val jarDir = Paths.get(codeLocation.toURI()).parent
                    if (jarDir != null) {
                        add(jarDir)
                        add(jarDir.resolve(subdir))
                        add(jarDir.resolve("resources").resolve("native").resolve(subdir))
                        jarDir.parent?.let { appRoot ->
                            add(appRoot.resolve("native").resolve(subdir))
                            add(appRoot.resolve("native-libs").resolve(subdir))
                            add(appRoot.resolve("app").resolve("native").resolve(subdir))
                            add(appRoot.resolve("app").resolve("resources").resolve("native").resolve(subdir))
                        }
                    }
                }
            }
        }

        for (dir in baseDirs) {
            for (name in names) {
                candidates.add(dir.resolve(name).normalize())
            }
        }

        return candidates.toList()
    }

    fun load(): LibMpvLoadResult {
        val osName = System.getProperty("os.name").orEmpty()
        val osArch = System.getProperty("os.arch").orEmpty()
        val subdir = detectPlatformSubdir(osName, osArch)
        val candidates = candidateLibraryPaths(osName = osName, osArch = osArch)
        val errors = mutableListOf<String>()

        for (candidate in candidates) {
            if (Files.isRegularFile(candidate)) {
                val absPath = candidate.toAbsolutePath().toString()
                val loaded = runCatching {
                    Native.load(absPath, LibMpvLibrary::class.java)
                }
                if (loaded.isSuccess) {
                    return LibMpvLoadResult.Loaded(
                        library = loaded.getOrThrow(),
                        resolvedPath = absPath,
                    )
                } else {
                    errors += "$absPath: ${loaded.exceptionOrNull()?.message}"
                }
            }
        }

        // Fall back to OS loader / PATH lookup
        for (shortName in systemFallbackNames(osName)) {
            val loaded = runCatching {
                Native.load(shortName, LibMpvLibrary::class.java)
            }
            if (loaded.isSuccess) {
                return LibMpvLoadResult.Loaded(
                    library = loaded.getOrThrow(),
                    resolvedPath = shortName,
                )
            } else {
                errors += "PATH($shortName): ${loaded.exceptionOrNull()?.message}"
            }
        }

        val expectedFile = libraryFileNames(osName).first()
        val reason = buildString {
            append("未找到可用的 libmpv 原生库（预期目录：native-libs/$subdir/$expectedFile）。")
            if (errors.isNotEmpty()) {
                append(" 加载详情：")
                append(errors.first())
            }
        }
        return LibMpvLoadResult.Unavailable(
            reason = reason,
            searchedPaths = candidates.map { it.toString() }.take(8),
        )
    }

    private fun libraryFileNames(osName: String): List<String> {
        val os = osName.lowercase()
        return when {
            os.contains("win") -> windowsDllNames
            os.contains("mac") || os.contains("darwin") -> macLibNames
            else -> linuxLibNames
        }
    }

    private fun systemFallbackNames(osName: String): List<String> {
        val os = osName.lowercase()
        return when {
            os.contains("win") -> listOf("libmpv-2", "mpv-2", "libmpv")
            os.contains("mac") || os.contains("darwin") -> listOf("mpv")
            else -> listOf("mpv", "libmpv.so.2")
        }
    }
}

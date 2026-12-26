package dev.aurefin.core.player

import java.nio.file.Paths
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LibMpvLocatorTest {
    @Test
    fun `detectPlatformSubdir maps Windows x64 and ARM64 accurately`() {
        assertEquals("win-x64", LibMpvLocator.detectPlatformSubdir("Windows 11", "amd64"))
        assertEquals("win-arm64", LibMpvLocator.detectPlatformSubdir("Windows 11", "aarch64"))
        assertEquals("win-arm64", LibMpvLocator.detectPlatformSubdir("Windows 11", "arm64"))
        assertEquals("linux-x64", LibMpvLocator.detectPlatformSubdir("Linux", "amd64"))
        assertEquals("macos-arm64", LibMpvLocator.detectPlatformSubdir("Mac OS X", "aarch64"))
    }

    @Test
    fun `candidateLibraryPaths prioritizes explicit path and platform native-libs subdir`() {
        val workDir = Paths.get("D:/Dev/Aurefin")
        val paths = LibMpvLocator.candidateLibraryPaths(
            explicitPath = "C:/custom/libmpv-2.dll",
            nativeDirOverride = "D:/Portable/native",
            workingDir = workDir,
            osName = "Windows 11",
            osArch = "aarch64",
        ).map { it.toString().replace('\\', '/') }

        assertEquals("C:/custom/libmpv-2.dll", paths.first())
        assertTrue(paths.any { it.endsWith("D:/Portable/native/win-arm64/libmpv-2.dll") })
        assertTrue(paths.any { it.endsWith("D:/Dev/Aurefin/native-libs/win-arm64/libmpv-2.dll") })
    }

    @Test
    fun `candidateLibraryPaths resolves jpackage compose application resources dir`() {
        val paths = LibMpvLocator.candidateLibraryPaths(
            explicitPath = null,
            nativeDirOverride = null,
            composeResourcesDir = "C:/Users/Test/AppData/Local/Aurefin/app/resources",
            workingDir = Paths.get("D:/Dev/Aurefin"),
            osName = "Windows 11",
            osArch = "amd64",
        ).map { it.toString().replace('\\', '/') }

        assertTrue(
            paths.first().endsWith("C:/Users/Test/AppData/Local/Aurefin/app/resources/native/win-x64/libmpv-2.dll"),
            "Expected jpackage appResourcesRootDir path first, got ${paths.first()}",
        )
    }
}

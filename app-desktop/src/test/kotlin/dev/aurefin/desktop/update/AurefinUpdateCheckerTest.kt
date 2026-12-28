package dev.aurefin.desktop.update

import com.sun.net.httpserver.HttpServer
import dev.aurefin.feature.settings.UpdateReleaseAsset
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AurefinUpdateCheckerTest {
    @Test
    fun `SemVer compares versions and prereleases accurately`() {
        val v010 = SemVer.parse("0.1.0")!!
        val v020 = SemVer.parse("v0.2.0")!!
        val v020Beta = SemVer.parse("0.2.0-beta.1")!!
        val v100 = SemVer.parse("1.0.0")!!

        assertTrue(v010 < v020)
        assertTrue(v020Beta < v020)
        assertTrue(v020 < v100)
        assertEquals(0, v010.compareTo(SemVer.parse("0.1.0")!!))
    }

    @Test
    fun `parses Aurefin dual-arch latest json manifest for x64 and arm64`() {
        val manifest = """
            {
              "version": "0.2.0",
              "publishedAt": "2026-12-26T12:00:00Z",
              "releaseUrl": "https://github.com/example/aurefin/releases/tag/v0.2.0",
              "notes": "Phase 4 release with SMTC and MediaSegments.",
              "assets": {
                "win-x64": {
                  "msiUrl": "https://example.com/Aurefin-0.2.0-win-x64.msi",
                  "msiSha256": "aaa111"
                },
                "win-arm64": {
                  "msiUrl": "https://example.com/Aurefin-0.2.0-win-arm64.msi",
                  "msiSha256": "bbb222"
                }
              }
            }
        """.trimIndent()

        val checker = AurefinUpdateChecker()
        val x64 = checker.parseReleasePayload(manifest, "win-x64")
        assertNotNull(x64)
        assertEquals("0.2.0", x64.version)
        assertEquals("Aurefin-0.2.0-win-x64.msi", x64.matchingAsset?.fileName)
        assertEquals("aaa111", x64.matchingAsset?.sha256)

        val arm64 = checker.parseReleasePayload(manifest, "win-arm64")
        assertNotNull(arm64)
        assertEquals("Aurefin-0.2.0-win-arm64.msi", arm64.matchingAsset?.fileName)
        assertEquals("bbb222", arm64.matchingAsset?.sha256)
    }

    @Test
    fun `parses GitHub Releases API response with native asset digest and selects matching architecture MSI`() {
        val x64Sha = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        val arm64Sha = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210"
        val ghJson = """
            {
              "tag_name": "v0.3.1",
              "html_url": "https://github.com/example/aurefin/releases/tag/v0.3.1",
              "body": "Bugfixes and ARM64 polish",
              "assets": [
                {
                  "name": "Aurefin-0.3.1-win-x64-portable.zip",
                  "browser_download_url": "https://github.com/example/aurefin/releases/download/v0.3.1/Aurefin-0.3.1-win-x64-portable.zip",
                  "digest": "sha256:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
                },
                {
                  "name": "Aurefin-0.3.1-win-x64.msi",
                  "browser_download_url": "https://github.com/example/aurefin/releases/download/v0.3.1/Aurefin-0.3.1-win-x64.msi",
                  "digest": "sha256:${x64Sha.uppercase()}"
                },
                {
                  "name": "Aurefin-0.3.1-win-arm64.msi",
                  "browser_download_url": "https://github.com/example/aurefin/releases/download/v0.3.1/Aurefin-0.3.1-win-arm64.msi",
                  "digest": "sha256:$arm64Sha"
                }
              ]
            }
        """.trimIndent()

        val checker = AurefinUpdateChecker()
        val x64 = checker.parseReleasePayload(ghJson, "win-x64")
        assertNotNull(x64)
        assertEquals("0.3.1", x64.version)
        assertEquals("Aurefin-0.3.1-win-x64.msi", x64.matchingAsset?.fileName)
        assertEquals(x64Sha, x64.matchingAsset?.sha256)

        val arm64 = checker.parseReleasePayload(ghJson, "win-arm64")
        assertNotNull(arm64)
        assertEquals("Aurefin-0.3.1-win-arm64.msi", arm64.matchingAsset?.fileName)
        assertEquals(arm64Sha, arm64.matchingAsset?.sha256)
    }

    @Test
    fun `prefers matching architecture EXE installer over MSI and portable ZIP in GitHub Releases API`() {
        val x64Sha = "1111111111111111111111111111111111111111111111111111111111111111"
        val arm64Sha = "2222222222222222222222222222222222222222222222222222222222222222"
        val releaseHost = "https://" + "github.com/example/aurefin/releases"
        val ghJson = """
            {
              "tag_name": "v0.4.0",
              "html_url": "$releaseHost/tag/v0.4.0",
              "body": "Inno Setup EXE release",
              "assets": [
                {
                  "name": "Aurefin-0.4.0-win-x64-portable.zip",
                  "browser_download_url": "$releaseHost/download/v0.4.0/Aurefin-0.4.0-win-x64-portable.zip",
                  "digest": "sha256:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
                },
                {
                  "name": "Aurefin-0.4.0-win-x64.msi",
                  "browser_download_url": "$releaseHost/download/v0.4.0/Aurefin-0.4.0-win-x64.msi",
                  "digest": "sha256:bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
                },
                {
                  "name": "Aurefin-0.4.0-win-x64.exe",
                  "browser_download_url": "$releaseHost/download/v0.4.0/Aurefin-0.4.0-win-x64.exe",
                  "digest": "sha256:${x64Sha.uppercase()}"
                },
                {
                  "name": "Aurefin-0.4.0-win-arm64.exe",
                  "browser_download_url": "$releaseHost/download/v0.4.0/Aurefin-0.4.0-win-arm64.exe",
                  "digest": "sha256:$arm64Sha"
                }
              ]
            }
        """.trimIndent()

        val checker = AurefinUpdateChecker()
        val x64 = checker.parseReleasePayload(ghJson, "win-x64")
        assertNotNull(x64)
        assertEquals("0.4.0", x64.version)
        assertEquals("Aurefin-0.4.0-win-x64.exe", x64.matchingAsset?.fileName)
        assertEquals(x64Sha, x64.matchingAsset?.sha256)

        val arm64 = checker.parseReleasePayload(ghJson, "win-arm64")
        assertNotNull(arm64)
        assertEquals("0.4.0", arm64.version)
        assertEquals("Aurefin-0.4.0-win-arm64.exe", arm64.matchingAsset?.fileName)
        assertEquals(arm64Sha, arm64.matchingAsset?.sha256)
    }

    @Test
    fun `ignores invalid or non-sha256 GitHub asset digests`() {
        val ghJson = """
            {
              "tag_name": "v0.3.1",
              "assets": [
                {
                  "name": "Aurefin-0.3.1-win-x64.msi",
                  "browser_download_url": "https://github.com/example/aurefin/releases/download/v0.3.1/Aurefin-0.3.1-win-x64.msi",
                  "digest": "sha1:deadbeef"
                }
              ]
            }
        """.trimIndent()

        val checker = AurefinUpdateChecker()
        val x64 = checker.parseReleasePayload(ghJson, "win-x64")
        assertNotNull(x64)
        assertNull(x64.matchingAsset?.sha256)
    }

    @Test
    fun `caches ETag and reuses cached GitHub release payload on HTTP 304 Not Modified`() = runBlocking {
        val expectedSha = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789"
        val ghJson = """
            {
              "tag_name": "v0.3.1",
              "html_url": "https://github.com/example/aurefin/releases/tag/v0.3.1",
              "body": "Local release via GitHub Releases API",
              "assets": [
                {
                  "name": "Aurefin-0.3.1-win-x64.msi",
                  "browser_download_url": "https://github.com/example/aurefin/releases/download/v0.3.1/Aurefin-0.3.1-win-x64.msi",
                  "digest": "sha256:$expectedSha"
                }
              ]
            }
        """.trimIndent().toByteArray(Charsets.UTF_8)

        val expectedEtag = "\"aurefin-v0.3.1\""
        var requestCount = 0
        var secondIfNoneMatch: String? = null
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/releases/latest") { exchange ->
            requestCount += 1
            if (requestCount == 1) {
                exchange.responseHeaders.add("ETag", expectedEtag)
                exchange.sendResponseHeaders(200, ghJson.size.toLong())
                exchange.responseBody.use { it.write(ghJson) }
            } else {
                secondIfNoneMatch = exchange.requestHeaders.getFirst("If-None-Match")
                exchange.responseHeaders.add("ETag", expectedEtag)
                exchange.sendResponseHeaders(304, -1)
                exchange.close()
            }
        }
        server.start()

        try {
            val feedUrl = "http://127.0.0.1:${server.address.port}/releases/latest"
            val checker = AurefinUpdateChecker(
                currentVersionProvider = { "0.1.0" },
                platformArchProvider = { "win-x64" },
                feedUrlProvider = { feedUrl },
            )

            val first = checker.checkForUpdates()
            assertTrue(first is dev.aurefin.feature.settings.UpdateCheckResult.UpdateAvailable)
            assertEquals("0.3.1", first.release.version)
            assertEquals(expectedSha, first.release.matchingAsset?.sha256)

            val second = checker.checkForUpdates()
            assertEquals(expectedEtag, secondIfNoneMatch)
            assertTrue(second is dev.aurefin.feature.settings.UpdateCheckResult.UpdateAvailable)
            assertEquals("0.3.1", second.release.version)
            assertEquals(expectedSha, second.release.matchingAsset?.sha256)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `builds delayed self-exit installer command for MSI and EXE and returns null for portable ZIP`() {
        val checker = AurefinUpdateChecker()
        val msiCmd = checker.buildInstallerCommand(Path.of("C:\\temp\\Aurefin-0.2.0-win-x64.msi"), delayForSelfExit = true)
        assertNotNull(msiCmd)
        assertEquals("powershell.exe", msiCmd.first())
        assertTrue(msiCmd.last().contains("msiexec"))
        assertTrue(msiCmd.last().contains("/passive"))

        val directMsiCmd = checker.buildInstallerCommand(Path.of("C:\\temp\\Aurefin-0.2.0-win-x64.msi"), delayForSelfExit = false)
        assertNotNull(directMsiCmd)
        assertEquals("msiexec", directMsiCmd.first())

        val exeCmd = checker.buildInstallerCommand(Path.of("C:\\temp\\Aurefin-0.2.0-win-x64.exe"), delayForSelfExit = true)
        assertNotNull(exeCmd)
        assertEquals("powershell.exe", exeCmd.first())
        assertTrue(exeCmd.last().contains("/SILENT"))
        assertTrue(exeCmd.last().contains("/CLOSEAPPLICATIONS"))

        val directExeCmd = checker.buildInstallerCommand(Path.of("C:\\temp\\Aurefin-0.2.0-win-x64.exe"), delayForSelfExit = false)
        assertNotNull(directExeCmd)
        assertTrue(directExeCmd.contains("/SILENT"))

        val zipCmd = checker.buildInstallerCommand(Path.of("C:\\temp\\Aurefin-0.2.0-win-x64-portable.zip"), delayForSelfExit = true)
        assertNull(zipCmd)
    }

    @Test
    fun `downloads asset and verifies SHA-256 checksum and cleans up on mismatch`() = runBlocking {
        val payload = "Aurefin-Phase4-Release-Installer-Payload".toByteArray(Charsets.UTF_8)
        val expectedSha = MessageDigest.getInstance("SHA-256")
            .digest(payload)
            .joinToString("") { "%02x".format(it) }

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/Aurefin-0.2.0-win-x64.msi") { exchange ->
            exchange.sendResponseHeaders(200, payload.size.toLong())
            exchange.responseBody.use { it.write(payload) }
        }
        server.start()

        val tempDir = Files.createTempDirectory("aurefin-update-test")
        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}/Aurefin-0.2.0-win-x64.msi"
            val checker = AurefinUpdateChecker()

            val okResult = checker.downloadAndVerifyAsset(
                asset = UpdateReleaseAsset(
                    fileName = "Aurefin-0.2.0-win-x64.msi",
                    downloadUrl = baseUrl,
                    sha256 = expectedSha,
                    isInstaller = true,
                ),
                targetDirOverride = tempDir,
            )
            assertTrue(okResult.isSuccess, "Expected valid SHA-256 download to succeed: ${okResult.exceptionOrNull()}")
            val downloaded = okResult.getOrThrow()
            assertTrue(Files.exists(downloaded))
            assertEquals(payload.size.toLong(), Files.size(downloaded))

            val badResult = checker.downloadAndVerifyAsset(
                asset = UpdateReleaseAsset(
                    fileName = "Aurefin-0.2.0-win-x64-bad.msi",
                    downloadUrl = baseUrl,
                    sha256 = "0000000000000000000000000000000000000000000000000000000000000000",
                    isInstaller = true,
                ),
                targetDirOverride = tempDir,
            )
            assertTrue(badResult.isFailure, "Expected mismatched SHA-256 download to fail")
            assertFalse(Files.exists(tempDir.resolve("Aurefin-0.2.0-win-x64-bad.msi.part")))
            assertFalse(Files.exists(tempDir.resolve("Aurefin-0.2.0-win-x64-bad.msi")))
        } finally {
            server.stop(0)
            tempDir.toFile().deleteRecursively()
        }
    }

    @Test
    fun `SemVer compares numeric prerelease segments numerically per SemVer 2_0`() {
        val rc2 = SemVer.parse("0.3.0-rc.2")!!
        val rc10 = SemVer.parse("0.3.0-rc.10")!!
        val numSeg = SemVer.parse("0.3.0-1")!!
        val alpha = SemVer.parse("0.3.0-alpha")!!
        val alpha1 = SemVer.parse("0.3.0-alpha.1")!!
        val stable = SemVer.parse("0.3.0")!!

        assertTrue(rc10 > rc2)
        assertTrue(numSeg < alpha)
        assertTrue(alpha < alpha1)
        assertTrue(rc10 < stable)
    }

    @Test
    fun `rejects non-http schemes in openReleasePage and checkForUpdates`() = runBlocking {
        val checker = AurefinUpdateChecker()

        assertTrue(checker.openReleasePage("file:///C:/Windows/System32/calc.exe").isFailure)
        assertTrue(checker.openReleasePage("javascript:alert(1)").isFailure)
        assertTrue(checker.openReleasePage("https://").isFailure)

        val feedResult = checker.checkForUpdates(overrideFeedUrl = "file:///etc/passwd")
        assertTrue(feedResult is dev.aurefin.feature.settings.UpdateCheckResult.Failed)
    }
}

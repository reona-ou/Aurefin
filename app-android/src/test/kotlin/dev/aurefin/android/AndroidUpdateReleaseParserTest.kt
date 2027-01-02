package dev.aurefin.android

import dev.aurefin.feature.settings.AndroidUpdateTarget
import dev.aurefin.feature.settings.UpdateReleaseParser
import dev.aurefin.feature.settings.UpdateSemVer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AndroidUpdateReleaseParserTest {

    private val sampleGitHubRelease = """
        {
          "tag_name": "v0.4.2",
          "published_at": "2027-01-02T12:00:00Z",
          "html_url": "https://github.com/reona-ou/Aurefin/releases/tag/v0.4.2",
          "body": "Android online updater and subtitle fixes",
          "assets": [
            {
              "name": "Aurefin-0.4.2-win-x64.exe",
              "browser_download_url": "https://github.com/reona-ou/Aurefin/releases/download/v0.4.2/Aurefin-0.4.2-win-x64.exe",
              "digest": "sha256:0000000000000000000000000000000000000000000000000000000000000000"
            },
            {
              "name": "Aurefin-0.4.2-android.apk",
              "browser_download_url": "https://github.com/reona-ou/Aurefin/releases/download/v0.4.2/Aurefin-0.4.2-android.apk",
              "digest": "sha256:1111111111111111111111111111111111111111111111111111111111111111"
            },
            {
              "name": "Aurefin-0.4.2-android-tv-armeabi-v7a.apk",
              "browser_download_url": "https://github.com/reona-ou/Aurefin/releases/download/v0.4.2/Aurefin-0.4.2-android-tv-armeabi-v7a.apk",
              "digest": "sha256:2222222222222222222222222222222222222222222222222222222222222222"
            },
            {
              "name": "Aurefin-0.4.2-android-tv-arm64-v8a.apk",
              "browser_download_url": "https://github.com/reona-ou/Aurefin/releases/download/v0.4.2/Aurefin-0.4.2-android-tv-arm64-v8a.apk",
              "digest": "sha256:3333333333333333333333333333333333333333333333333333333333333333"
            },
            {
              "name": "Aurefin-0.4.2-android-tv-universal.apk",
              "browser_download_url": "https://github.com/reona-ou/Aurefin/releases/download/v0.4.2/Aurefin-0.4.2-android-tv-universal.apk",
              "digest": "sha256:4444444444444444444444444444444444444444444444444444444444444444"
            }
          ]
        }
    """.trimIndent()

    @Test
    fun selectsMobileApkIgnoringTvAndDesktopArtifacts() {
        val info = UpdateReleaseParser.parseAndroidReleasePayload(
            sampleGitHubRelease,
            AndroidUpdateTarget.Mobile("arm64-v8a"),
        )
        assertNotNull(info)
        assertEquals("0.4.2", info.version)
        assertEquals("Aurefin-0.4.2-android.apk", info.matchingAsset?.fileName)
        assertEquals("1111111111111111111111111111111111111111111111111111111111111111", info.matchingAsset?.sha256)
    }

    @Test
    fun selectsAbiMatchedTvApkAndFallsBackToUniversalForOtherAbis() {
        val arm64Tv = UpdateReleaseParser.parseAndroidReleasePayload(
            sampleGitHubRelease,
            AndroidUpdateTarget.Tv("arm64-v8a"),
        )
        assertNotNull(arm64Tv)
        assertEquals("Aurefin-0.4.2-android-tv-arm64-v8a.apk", arm64Tv.matchingAsset?.fileName)
        assertEquals("3333333333333333333333333333333333333333333333333333333333333333", arm64Tv.matchingAsset?.sha256)

        val arm32Tv = UpdateReleaseParser.parseAndroidReleasePayload(
            sampleGitHubRelease,
            AndroidUpdateTarget.Tv("armeabi-v7a"),
        )
        assertNotNull(arm32Tv)
        assertEquals("Aurefin-0.4.2-android-tv-armeabi-v7a.apk", arm32Tv.matchingAsset?.fileName)

        val x86Tv = UpdateReleaseParser.parseAndroidReleasePayload(
            sampleGitHubRelease,
            AndroidUpdateTarget.Tv("x86_64"),
        )
        assertNotNull(x86Tv)
        assertEquals("Aurefin-0.4.2-android-tv-universal.apk", x86Tv.matchingAsset?.fileName)
    }

    @Test
    fun neverSelectsWrongAbiTvApkWhenUniversalIsAbsent() {
        val onlyArm64 = """
            {
              "tag_name": "v0.4.2",
              "assets": [
                {
                  "name": "Aurefin-0.4.2-android-tv-arm64-v8a.apk",
                  "browser_download_url": "https://github.com/reona-ou/Aurefin/releases/download/v0.4.2/Aurefin-0.4.2-android-tv-arm64-v8a.apk"
                }
              ]
            }
        """.trimIndent()
        val arm32Tv = UpdateReleaseParser.parseAndroidReleasePayload(
            onlyArm64,
            AndroidUpdateTarget.Tv("armeabi-v7a"),
        )
        assertNotNull(arm32Tv)
        assertNull(arm32Tv.matchingAsset)
    }

    @Test
    fun semVerComparesPrereleasesAndReleases() {
        assertTrue(UpdateSemVer.parse("0.4.1")!! < UpdateSemVer.parse("0.4.2")!!)
        assertTrue(UpdateSemVer.parse("0.4.2-rc.1")!! < UpdateSemVer.parse("0.4.2")!!)
        assertTrue(UpdateSemVer.parse("0.4.2-rc.2")!! < UpdateSemVer.parse("0.4.2-rc.10")!!)
    }
}

package dev.aurefin.feature.player

import dev.aurefin.core.database.OfflineDownloadRecord
import dev.aurefin.core.database.OfflineDownloadStatus
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OfflinePlaybackFallbackTest {

    @Test
    fun resolveOfflineMediaPathRequiresCompletedExistingFile() {
        val tempFile = Files.createTempFile("aurefin-offline-test", ".mkv")
        try {
            val completed = OfflineDownloadRecord(
                serverId = "s1",
                userId = "u1",
                itemId = "m1",
                title = "Movie",
                status = OfflineDownloadStatus.COMPLETED,
                localMediaPath = tempFile.toAbsolutePath().toString(),
            )
            assertEquals(tempFile.toAbsolutePath().toString(), resolveOfflineMediaPath(completed))

            val downloading = completed.copy(status = OfflineDownloadStatus.DOWNLOADING)
            assertNull(resolveOfflineMediaPath(downloading))

            val missing = completed.copy(localMediaPath = "${tempFile.toAbsolutePath()}.missing")
            assertNull(resolveOfflineMediaPath(missing))

            assertNull(resolveOfflineMediaPath(null))
        } finally {
            Files.deleteIfExists(tempFile)
        }
    }
}

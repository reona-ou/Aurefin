package dev.aurefin.feature.downloads

import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.database.PendingPlaybackSyncRecord
import dev.aurefin.core.database.PendingSyncActionType

/**
 * Replays queued offline playback/state mutations in strict `recorded_at ASC` order when the
 * Jellyfin server becomes reachable again. Each row is deleted only after its remote call succeeds.
 */
class OfflineSyncReplayer(
    private val localStore: AurefinLocalStore,
    private val onReportProgress: suspend (itemId: String, positionTicks: Long) -> Result<Unit>,
    private val onSetPlayed: suspend (itemId: String, played: Boolean) -> Result<Unit>,
    private val onSetFavorite: suspend (itemId: String, isFavorite: Boolean) -> Result<Unit>,
) {
    suspend fun replayPending(serverId: String, userId: String): OfflineSyncSummary {
        val pending: List<PendingPlaybackSyncRecord> = localStore.listPendingSyncs(serverId, userId)
        if (pending.isEmpty()) {
            return OfflineSyncSummary(attempted = 0, succeeded = 0, failed = 0)
        }

        var succeeded = 0
        var failed = 0
        for (record in pending) {
            val result = when (record.actionType) {
                PendingSyncActionType.PROGRESS ->
                    onReportProgress(record.itemId, record.positionTicks)
                PendingSyncActionType.PLAYED ->
                    onSetPlayed(record.itemId, record.played == true)
                PendingSyncActionType.FAVORITE ->
                    onSetFavorite(record.itemId, record.isFavorite == true)
            }
            if (result.isSuccess) {
                localStore.deletePendingSync(record.id)
                succeeded++
            } else {
                failed++
            }
        }
        return OfflineSyncSummary(
            attempted = pending.size,
            succeeded = succeeded,
            failed = failed,
        )
    }
}

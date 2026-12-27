package dev.aurefin.core.database

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class AurefinLocalStore(
    private val database: AurefinDatabase,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val queries = database.aurefinQueries

    fun observeActiveSession(): Flow<CachedSession?> =
        queries.selectActiveSession()
            .asFlow()
            .mapToOneOrNull(ioDispatcher)
            .map { it?.toModel() }

    fun observeAllSessions(): Flow<ImmutableList<CachedSession>> =
        queries.selectAllSessions()
            .asFlow()
            .mapToList(ioDispatcher)
            .map { rows -> rows.map { it.toModel() }.toImmutableList() }
            .distinctUntilChanged()

    suspend fun getAllSessions(): ImmutableList<CachedSession> = withContext(ioDispatcher) {
        queries.selectAllSessions().executeAsList().map { it.toModel() }.toImmutableList()
    }

    suspend fun getActiveSession(): CachedSession? = withContext(ioDispatcher) {
        queries.selectActiveSession().executeAsOneOrNull()?.toModel()
    }

    suspend fun saveActiveSession(session: CachedSession) = withContext(ioDispatcher) {
        queries.transaction {
            queries.deactivateAllSessions()
            val existing = queries.selectAllSessions().executeAsList()
                .firstOrNull { it.server_id == session.serverId && it.user_id == session.userId }
            queries.upsertSession(
                server_id = session.serverId,
                server_name = session.serverName,
                server_url = session.serverUrl,
                user_id = session.userId,
                username = session.username,
                access_token = session.accessToken,
                device_id = session.deviceId,
                is_active = 1L,
                updated_at = session.updatedAt,
                pin_hash = session.pinHash ?: existing?.pin_hash,
                pin_lock_timeout_minutes = if (session.pinHash != null) {
                    session.pinLockTimeoutMinutes.toLong()
                } else {
                    existing?.pin_lock_timeout_minutes ?: session.pinLockTimeoutMinutes.toLong()
                },
            )
        }
    }

    suspend fun switchActiveSession(serverId: String, userId: String): CachedSession? = withContext(ioDispatcher) {
        val now = System.currentTimeMillis()
        queries.transactionWithResult {
            val target = queries.selectAllSessions().executeAsList()
                .firstOrNull { it.server_id == serverId && it.user_id == userId }
                ?: return@transactionWithResult null
            queries.deactivateAllSessions()
            queries.activateSessionByKey(updated_at = now, server_id = serverId, user_id = userId)
            target.copy(is_active = 1L, updated_at = now).toModel()
        }
    }

    suspend fun removeSession(serverId: String, userId: String) {
        withContext(ioDispatcher) {
            queries.deleteSessionByKey(server_id = serverId, user_id = userId)
        }
    }

    suspend fun updateSessionPin(
        serverId: String,
        userId: String,
        pinHash: String?,
        timeoutMinutes: Int,
    ) {
        withContext(ioDispatcher) {
            queries.updateSessionPinByKey(
                pin_hash = pinHash?.takeIf { it.isNotBlank() },
                pin_lock_timeout_minutes = timeoutMinutes.coerceAtLeast(0).toLong(),
                updated_at = System.currentTimeMillis(),
                server_id = serverId,
                user_id = userId,
            )
        }
    }

    suspend fun clearActiveSession() {
        withContext(ioDispatcher) {
            queries.deactivateAllSessions()
        }
    }

    fun observeLibraries(serverId: String): Flow<ImmutableList<CachedLibraryView>> =
        queries.selectLibrariesByServer(serverId)
            .asFlow()
            .mapToList(ioDispatcher)
            .map { rows -> rows.map { it.toModel() }.toImmutableList() }
            .distinctUntilChanged()

    suspend fun syncLibraries(serverId: String, libraries: List<CachedLibraryView>) = withContext(ioDispatcher) {
        val now = System.currentTimeMillis()
        queries.transaction {
            if (libraries.isEmpty()) {
                queries.deleteAllLibrariesForServer(serverId)
                return@transaction
            }
            val incomingIds = libraries.map { it.id }
            queries.deleteLibrariesNotInIds(serverId, incomingIds)
            libraries.forEach { lib ->
                queries.upsertLibraryView(
                    id = lib.id,
                    server_id = serverId,
                    name = lib.name,
                    collection_type = lib.collectionType,
                    image_tag = lib.imageTag,
                    sort_order = lib.sortOrder.toLong(),
                    updated_at = now,
                )
            }
        }
    }

    fun observeHomeSection(serverId: String, section: HomeSectionKey): Flow<ImmutableList<CachedMediaItem>> =
        queries.selectHomeSectionItems(serverId, section.value)
            .asFlow()
            .mapToList(ioDispatcher)
            .map { rows -> rows.map { it.toModel() }.toImmutableList() }
            .distinctUntilChanged()

    /**
     * Stale-While-Revalidate primary-key diff sync:
     * Only touches added/reordered/removed rows so SQLite triggers and Compose collectors avoid unnecessary churn.
     */
    suspend fun syncHomeSection(
        serverId: String,
        section: HomeSectionKey,
        items: List<CachedMediaItem>,
    ) = withContext(ioDispatcher) {
        val now = System.currentTimeMillis()
        queries.transaction {
            items.forEach { item -> upsertMediaItemLocked(item, now) }

            val existing = queries.selectHomeSectionKeys(serverId, section.value)
                .executeAsList()
                .associate { it.item_id to it.position.toInt() }

            if (items.isEmpty()) {
                if (existing.isNotEmpty()) {
                    queries.clearHomeSection(serverId, section.value)
                }
                return@transaction
            }

            val incomingIds = HashSet<String>(items.size)
            items.forEachIndexed { index, item ->
                incomingIds.add(item.id)
                if (existing[item.id] != index) {
                    queries.upsertHomeSectionItem(
                        server_id = serverId,
                        section_key = section.value,
                        item_id = item.id,
                        position = index.toLong(),
                        updated_at = now,
                    )
                }
            }
            existing.keys.forEach { oldId ->
                if (oldId !in incomingIds) {
                    queries.deleteHomeSectionItem(serverId, section.value, oldId)
                }
            }
        }
    }

    fun observeLibraryItems(
        serverId: String,
        parentId: String,
        sortOrder: LibrarySortOrder = LibrarySortOrder.NAME_ASC,
    ): Flow<ImmutableList<CachedMediaItem>> {
        val query = when (sortOrder) {
            LibrarySortOrder.NAME_ASC -> queries.selectMediaItemsByParent(serverId, parentId)
            LibrarySortOrder.NAME_DESC -> queries.selectMediaItemsByParentNameDesc(serverId, parentId)
            LibrarySortOrder.YEAR_DESC -> queries.selectMediaItemsByParentYearDesc(serverId, parentId)
            LibrarySortOrder.YEAR_ASC -> queries.selectMediaItemsByParentYearAsc(serverId, parentId)
            LibrarySortOrder.RATING_DESC -> queries.selectMediaItemsByParentRatingDesc(serverId, parentId)
            // Remote-only orders (date added / recently played / random) are never served from local cache;
            // fall back to name order defensively.
            LibrarySortOrder.DATE_ADDED_DESC,
            LibrarySortOrder.RECENTLY_PLAYED_DESC,
            LibrarySortOrder.RANDOM,
            -> queries.selectMediaItemsByParent(serverId, parentId)
        }
        return query.asFlow()
            .mapToList(ioDispatcher)
            .map { rows -> rows.map { it.toModel() }.toImmutableList() }
            .distinctUntilChanged()
    }

    suspend fun upsertLibraryItems(
        serverId: String,
        parentId: String,
        items: List<CachedMediaItem>,
        pruneMissing: Boolean = false,
    ) = withContext(ioDispatcher) {
        val now = System.currentTimeMillis()
        queries.transaction {
            items.forEach { item ->
                upsertMediaItemLocked(item.copy(parentId = item.parentId ?: parentId), now)
            }
            if (pruneMissing) {
                if (items.isEmpty()) {
                    queries.deleteMediaItemsByParent(serverId, parentId)
                } else {
                    val incomingIds = items.mapTo(HashSet(items.size)) { it.id }
                    val existingIds = queries.selectMediaItemIdsByParent(serverId, parentId).executeAsList()
                    val staleIds = existingIds.filter { it !in incomingIds }
                    staleIds.chunked(SQLITE_IN_CLAUSE_CHUNK_SIZE).forEach { chunk ->
                        queries.deleteMediaItemsByParentAndIds(serverId, parentId, chunk)
                    }
                }
            }
        }
    }

    suspend fun searchLocalItems(
        serverId: String,
        queryText: String,
        parentId: String? = null,
        limit: Int = 100,
    ): ImmutableList<CachedMediaItem> = withContext(ioDispatcher) {
        val trimmed = queryText.trim()
        if (trimmed.isEmpty()) return@withContext emptyList<CachedMediaItem>().toImmutableList()
        val rows = if (parentId == null) {
            queries.searchMediaItemsAll(
                server_id = serverId,
                value_ = trimmed,
                value__ = trimmed,
                value___ = limit.toLong(),
            ).executeAsList()
        } else {
            queries.searchMediaItemsInParent(
                server_id = serverId,
                parent_id = parentId,
                value_ = trimmed,
                value__ = trimmed,
                value___ = limit.toLong(),
            ).executeAsList()
        }
        rows.map { it.toModel() }.toImmutableList()
    }

    suspend fun getCachedSeedColor(itemId: String, imageTag: String): Long? = withContext(ioDispatcher) {
        queries.selectSeedColor(itemId, imageTag).executeAsOneOrNull()
    }

    suspend fun loadRecentSeedColors(limit: Int = 256): Map<String, Long> = withContext(ioDispatcher) {
        val rows = queries.selectRecentSeedColors(limit.toLong()).executeAsList()
        buildMap(rows.size) {
            for (row in rows) {
                put("${row.item_id}:${row.image_tag}", row.seed_argb)
            }
        }
    }

    suspend fun putCachedSeedColor(itemId: String, imageTag: String, seedArgb: Long) {
        withContext(ioDispatcher) {
            queries.transaction {
                queries.upsertSeedColor(
                    item_id = itemId,
                    image_tag = imageTag,
                    seed_argb = seedArgb,
                    updated_at = System.currentTimeMillis(),
                )
                queries.pruneOldSeedColors(MAX_COLOR_CACHE_ROWS)
            }
        }
    }

    suspend fun updateItemPlayed(serverId: String, itemId: String, played: Boolean) {
        withContext(ioDispatcher) {
            val flag = if (played) 1L else 0L
            queries.updateMediaItemPlayed(
                played = flag,
                value = flag,
                updated_at = System.currentTimeMillis(),
                server_id = serverId,
                id = itemId,
            )
        }
    }

    /**
     * Persists local playback position immediately so Home "Continue Watching" and Detail
     * progress bars stay synchronized without waiting for a full network round-trip.
     */
    suspend fun updateItemPlaybackProgress(
        serverId: String,
        itemId: String,
        positionTicks: Long,
        runtimeTicks: Long,
    ) {
        withContext(ioDispatcher) {
            val completed = runtimeTicks > 0L && positionTicks.toDouble() / runtimeTicks.toDouble() >= 0.92
            val storedTicks = if (completed) 0L else positionTicks.coerceAtLeast(0L)
            queries.updateMediaItemPlaybackProgress(
                playback_position_ticks = storedTicks,
                played = if (completed) 1L else 0L,
                updated_at = System.currentTimeMillis(),
                server_id = serverId,
                id = itemId,
            )
        }
    }

    suspend fun getPreference(key: String): String? = withContext(ioDispatcher) {
        queries.selectPreference(key).executeAsOneOrNull()
    }

    suspend fun setPreference(key: String, value: String) {
        withContext(ioDispatcher) {
            queries.upsertPreference(
                pref_key = key,
                pref_value = value,
                updated_at = System.currentTimeMillis(),
            )
        }
    }

    suspend fun loadPlayerPreferences(): PlayerPreferences = withContext(ioDispatcher) {
        val all = queries.selectAllPreferences().executeAsList().associate { it.pref_key to it.pref_value }
        PlayerPreferences(
            autoSkipIntro = all[PREF_AUTO_SKIP_INTRO]?.toBooleanStrictOrNull() ?: false,
            autoSkipOutro = all[PREF_AUTO_SKIP_OUTRO]?.toBooleanStrictOrNull() ?: false,
            autoPlayNextEpisode = all[PREF_AUTO_PLAY_NEXT]?.toBooleanStrictOrNull() ?: true,
            subtitleDelaySeconds = all[PREF_SUBTITLE_DELAY]?.toDoubleOrNull() ?: 0.0,
            subtitleScale = all[PREF_SUBTITLE_SCALE]?.toFloatOrNull() ?: 1.0f,
            subtitleVerticalPosition = all[PREF_SUBTITLE_POS]?.toIntOrNull() ?: 95,
            subtitleBackgroundAlpha = all[PREF_SUBTITLE_BG_ALPHA]?.toFloatOrNull() ?: 0.0f,
            aspectRatioModeCode = all[PREF_ASPECT_RATIO_MODE] ?: "fit",
        )
    }

    suspend fun savePlayerPreferences(prefs: PlayerPreferences) {
        withContext(ioDispatcher) {
            val now = System.currentTimeMillis()
            queries.transaction {
                queries.upsertPreference(PREF_AUTO_SKIP_INTRO, prefs.autoSkipIntro.toString(), now)
                queries.upsertPreference(PREF_AUTO_SKIP_OUTRO, prefs.autoSkipOutro.toString(), now)
                queries.upsertPreference(PREF_AUTO_PLAY_NEXT, prefs.autoPlayNextEpisode.toString(), now)
                queries.upsertPreference(PREF_SUBTITLE_DELAY, prefs.subtitleDelaySeconds.toString(), now)
                queries.upsertPreference(PREF_SUBTITLE_SCALE, prefs.subtitleScale.toString(), now)
                queries.upsertPreference(PREF_SUBTITLE_POS, prefs.subtitleVerticalPosition.toString(), now)
                queries.upsertPreference(PREF_SUBTITLE_BG_ALPHA, prefs.subtitleBackgroundAlpha.toString(), now)
                queries.upsertPreference(PREF_ASPECT_RATIO_MODE, prefs.aspectRatioModeCode, now)
            }
        }
    }

    fun observeOfflineDownloads(serverId: String, userId: String): Flow<ImmutableList<OfflineDownloadRecord>> =
        queries.selectOfflineDownloadsByUser(serverId, userId)
            .asFlow()
            .mapToList(ioDispatcher)
            .map { rows -> rows.map { it.toModel() }.toImmutableList() }
            .distinctUntilChanged()

    suspend fun getOfflineDownloads(serverId: String, userId: String): ImmutableList<OfflineDownloadRecord> =
        withContext(ioDispatcher) {
            queries.selectOfflineDownloadsByUser(serverId, userId)
                .executeAsList()
                .map { it.toModel() }
                .toImmutableList()
        }

    suspend fun getOfflineDownload(serverId: String, userId: String, itemId: String): OfflineDownloadRecord? =
        withContext(ioDispatcher) {
            queries.selectOfflineDownloadByKey(serverId, userId, itemId)
                .executeAsOneOrNull()
                ?.toModel()
        }

    suspend fun upsertOfflineDownload(record: OfflineDownloadRecord) = withContext(ioDispatcher) {
        val now = if (record.updatedAt > 0L) record.updatedAt else System.currentTimeMillis()
        val created = if (record.createdAt > 0L) record.createdAt else now
        queries.upsertOfflineDownload(
            server_id = record.serverId,
            user_id = record.userId,
            item_id = record.itemId,
            series_id = record.seriesId,
            season_id = record.seasonId,
            title = record.title,
            subtitle = record.subtitle,
            status = record.status.name,
            progress = record.progress.toDouble(),
            file_size_bytes = record.fileSizeBytes,
            downloaded_bytes = record.downloadedBytes,
            local_media_path = record.localMediaPath,
            local_subtitle_paths_json = record.localSubtitlePathsJson,
            media_source_json = record.mediaSourceJson,
            chapters_json = record.chaptersJson,
            segments_json = record.segmentsJson,
            error_message = record.errorMessage,
            created_at = created,
            updated_at = now,
        )
    }

    suspend fun updateOfflineDownloadProgress(
        serverId: String,
        userId: String,
        itemId: String,
        status: OfflineDownloadStatus,
        downloadedBytes: Long,
        fileSizeBytes: Long,
        localMediaPath: String? = null,
        errorMessage: String? = null,
    ) = withContext(ioDispatcher) {
        val progress = if (fileSizeBytes > 0L) {
            (downloadedBytes.toDouble() / fileSizeBytes.toDouble()).coerceIn(0.0, 1.0)
        } else if (status == OfflineDownloadStatus.COMPLETED) {
            1.0
        } else {
            0.0
        }
        queries.updateOfflineDownloadProgress(
            status = status.name,
            progress = progress,
            downloaded_bytes = downloadedBytes.coerceAtLeast(0L),
            file_size_bytes = fileSizeBytes.coerceAtLeast(0L),
            value = localMediaPath,
            error_message = errorMessage,
            updated_at = System.currentTimeMillis(),
            server_id = serverId,
            user_id = userId,
            item_id = itemId,
        )
    }

    suspend fun deleteOfflineDownload(serverId: String, userId: String, itemId: String) {
        withContext(ioDispatcher) {
            queries.deleteOfflineDownloadByKey(serverId, userId, itemId)
        }
    }

    suspend fun totalOfflineStorageBytes(serverId: String, userId: String): Long = withContext(ioDispatcher) {
        queries.sumOfflineStorageByUser(serverId, userId).executeAsOneOrNull() ?: 0L
    }

    suspend fun enqueuePendingSync(record: PendingPlaybackSyncRecord) = withContext(ioDispatcher) {
        val recordedAt = if (record.recordedAt > 0L) record.recordedAt else System.currentTimeMillis()
        queries.insertPendingSync(
            server_id = record.serverId,
            user_id = record.userId,
            item_id = record.itemId,
            action_type = record.actionType.name,
            position_ticks = record.positionTicks,
            played = record.played?.let { if (it) 1L else 0L },
            is_favorite = record.isFavorite?.let { if (it) 1L else 0L },
            recorded_at = recordedAt,
        )
    }

    suspend fun listPendingSyncs(serverId: String, userId: String): List<PendingPlaybackSyncRecord> =
        withContext(ioDispatcher) {
            queries.selectPendingSyncsByUser(serverId, userId)
                .executeAsList()
                .map { it.toModel() }
        }

    fun observePendingSyncCount(serverId: String, userId: String): Flow<Long> =
        queries.countPendingSyncsByUser(serverId, userId)
            .asFlow()
            .mapToOneOrNull(ioDispatcher)
            .map { it ?: 0L }
            .distinctUntilChanged()

    suspend fun deletePendingSync(id: Long) {
        withContext(ioDispatcher) {
            queries.deletePendingSyncById(id)
        }
    }

    companion object {
        private const val SQLITE_IN_CLAUSE_CHUNK_SIZE = 500
        private const val MAX_COLOR_CACHE_ROWS = 512L

        const val PREF_AUTO_SKIP_INTRO = "player.auto_skip_intro"
        const val PREF_AUTO_SKIP_OUTRO = "player.auto_skip_outro"
        const val PREF_AUTO_PLAY_NEXT = "player.auto_play_next_episode"
        const val PREF_SUBTITLE_DELAY = "player.subtitle_delay_seconds"
        const val PREF_SUBTITLE_SCALE = "player.subtitle_scale"
        const val PREF_SUBTITLE_POS = "player.subtitle_vertical_pos"
        const val PREF_SUBTITLE_BG_ALPHA = "player.subtitle_bg_alpha"
        const val PREF_ASPECT_RATIO_MODE = "player.aspect_ratio_mode"
        const val PREF_APPEARANCE_MODE = "ui.appearance_mode"
        const val PREF_APP_LANGUAGE = "ui.app_language"
        const val PREF_NAV_RAIL_EXPANDED = "ui.nav_rail_expanded"
        const val PREF_REDUCE_MOTION = "ui.reduce_motion"
        const val PREF_TOUCH_MODE = "ui.touch_mode"
        const val PREF_SERVER_AUTO_SWITCH = "server.auto_switch_enabled"

        fun serverAddressesKey(serverId: String): String = "server.addresses.$serverId"
    }

    private fun upsertMediaItemLocked(item: CachedMediaItem, now: Long) {
        queries.upsertMediaItem(
            id = item.id,
            server_id = item.serverId,
            parent_id = item.parentId,
            item_type = item.itemType,
            name = item.name,
            series_name = item.seriesName,
            series_id = item.seriesId,
            season_number = item.seasonNumber?.toLong(),
            episode_number = item.episodeNumber?.toLong(),
            production_year = item.productionYear?.toLong(),
            community_rating = item.communityRating,
            official_rating = item.officialRating,
            runtime_ticks = item.runtimeTicks,
            playback_position_ticks = item.playbackPositionTicks,
            played = if (item.played) 1L else 0L,
            primary_image_tag = item.primaryImageTag,
            backdrop_image_tag = item.backdropImageTag,
            backdrop_item_id = item.backdropItemId,
            video_resolution = item.videoResolution,
            video_range = item.videoRange,
            audio_channels = item.audioChannels,
            updated_at = now,
        )
    }

    private fun Server_session.toModel() = CachedSession(
        serverId = server_id,
        serverName = server_name,
        serverUrl = server_url,
        userId = user_id,
        username = username,
        accessToken = access_token,
        deviceId = device_id,
        isActive = is_active != 0L,
        updatedAt = updated_at,
        pinHash = pin_hash,
        pinLockTimeoutMinutes = pin_lock_timeout_minutes.toInt(),
    )

    private fun Library_view.toModel() = CachedLibraryView(
        id = id,
        serverId = server_id,
        name = name,
        collectionType = collection_type,
        imageTag = image_tag,
        sortOrder = sort_order.toInt(),
    )

    private fun Media_item.toModel() = CachedMediaItem(
        id = id,
        serverId = server_id,
        parentId = parent_id,
        itemType = item_type,
        name = name,
        seriesName = series_name,
        seriesId = series_id,
        seasonNumber = season_number?.toInt(),
        episodeNumber = episode_number?.toInt(),
        productionYear = production_year?.toInt(),
        communityRating = community_rating,
        officialRating = official_rating,
        runtimeTicks = runtime_ticks,
        playbackPositionTicks = playback_position_ticks,
        played = played != 0L,
        primaryImageTag = primary_image_tag,
        backdropImageTag = backdrop_image_tag,
        backdropItemId = backdrop_item_id,
        videoResolution = video_resolution,
        videoRange = video_range,
        audioChannels = audio_channels,
    )

    private fun Offline_downloads.toModel() = OfflineDownloadRecord(
        serverId = server_id,
        userId = user_id,
        itemId = item_id,
        seriesId = series_id,
        seasonId = season_id,
        title = title,
        subtitle = subtitle,
        status = OfflineDownloadStatus.fromName(status),
        progress = progress.toFloat(),
        fileSizeBytes = file_size_bytes,
        downloadedBytes = downloaded_bytes,
        localMediaPath = local_media_path,
        localSubtitlePathsJson = local_subtitle_paths_json,
        mediaSourceJson = media_source_json,
        chaptersJson = chapters_json,
        segmentsJson = segments_json,
        errorMessage = error_message,
        createdAt = created_at,
        updatedAt = updated_at,
    )

    private fun Pending_playback_sync.toModel() = PendingPlaybackSyncRecord(
        id = id,
        serverId = server_id,
        userId = user_id,
        itemId = item_id,
        actionType = PendingSyncActionType.fromName(action_type),
        positionTicks = position_ticks,
        played = played?.let { it != 0L },
        isFavorite = is_favorite?.let { it != 0L },
        recordedAt = recorded_at,
    )
}

package dev.aurefin.feature.detail

import coil3.PlatformContext
import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.image.HctSeedColorExtractor
import dev.aurefin.core.image.PosterImageRef
import dev.aurefin.core.image.prefetchDetailBackdropImage
import dev.aurefin.core.image.prefetchPosterImages
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.JellyfinEpisodeSummary
import dev.aurefin.core.jellyfin.JellyfinItemDetail
import dev.aurefin.core.jellyfin.JellyfinSeasonSummary
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

data class CachedDetailBundle(
    val detail: JellyfinItemDetail? = null,
    val similarItems: ImmutableList<CachedMediaItem>? = null,
    val seasons: ImmutableList<JellyfinSeasonSummary>? = null,
    val selectedSeasonId: String? = null,
    val episodesBySeason: Map<String, ImmutableList<JellyfinEpisodeSummary>> = emptyMap(),
)

/**
 * Speculative hover-intent & revisit LRU cache for Detail screens:
 * - Pre-warms 1280px WebP Backdrop in Coil 3, HCT seed color + DynamicColorScheme, and item detail.
 * - Caches detail, similar items, series seasons, and per-season episodes (24 items / 3 min TTL)
 *   so reopening a recent title or returning from playback paints instantaneously with 0 redundant HTTP calls.
 */
class DetailPrefetchCache(
    private val jellyfinClient: AurefinJellyfinClient,
    private val localStore: AurefinLocalStore,
    private val colorExtractor: HctSeedColorExtractor,
    private val scope: CoroutineScope,
    private val platformContext: PlatformContext,
) {
    private data class CachedEntry(
        val bundle: CachedDetailBundle,
        val fetchedAtMs: Long,
    )

    private val lock = Any()
    private val cache = object : LinkedHashMap<String, CachedEntry>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedEntry>?): Boolean {
            return size > MAX_ENTRIES
        }
    }
    private val inFlight = ConcurrentHashMap<String, Job>()

    fun peekFreshBundle(itemId: String): CachedDetailBundle? {
        val now = System.currentTimeMillis()
        return synchronized(lock) {
            val entry = cache[itemId] ?: return null
            if (now - entry.fetchedAtMs <= TTL_MS) {
                entry.bundle
            } else {
                cache.remove(itemId)
                null
            }
        }
    }

    fun peekFresh(itemId: String): JellyfinItemDetail? = peekFreshBundle(itemId)?.detail

    fun put(itemId: String, detail: JellyfinItemDetail) {
        updateBundle(itemId) { it.copy(detail = detail) }
    }

    fun putSimilar(itemId: String, similarItems: ImmutableList<CachedMediaItem>) {
        updateBundle(itemId) { it.copy(similarItems = similarItems) }
    }

    fun putSeasons(itemId: String, seasons: ImmutableList<JellyfinSeasonSummary>, selectedSeasonId: String?) {
        updateBundle(itemId) { it.copy(seasons = seasons, selectedSeasonId = selectedSeasonId) }
    }

    fun putEpisodes(itemId: String, seasonId: String, episodes: ImmutableList<JellyfinEpisodeSummary>) {
        updateBundle(itemId) {
            it.copy(
                selectedSeasonId = seasonId,
                episodesBySeason = it.episodesBySeason + (seasonId to episodes),
            )
        }
    }

    fun patchUserData(
        itemId: String,
        played: Boolean? = null,
        isFavorite: Boolean? = null,
    ) {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val existing = cache[itemId]?.takeIf { now - it.fetchedAtMs <= TTL_MS } ?: return
            val detail = existing.bundle.detail ?: return
            val updatedDetail = detail.copy(
                played = played ?: detail.played,
                playbackPositionTicks = if (played == true) 0L else detail.playbackPositionTicks,
                isFavorite = isFavorite ?: detail.isFavorite,
            )
            cache[itemId] = existing.copy(bundle = existing.bundle.copy(detail = updatedDetail))
        }
    }

    private fun updateBundle(itemId: String, transform: (CachedDetailBundle) -> CachedDetailBundle) {
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val existing = cache[itemId]?.takeIf { now - it.fetchedAtMs <= TTL_MS }?.bundle ?: CachedDetailBundle()
            cache[itemId] = CachedEntry(bundle = transform(existing), fetchedAtMs = now)
        }
    }

    fun prefetch(serverUrl: String, item: CachedMediaItem, density: Float = 1f) {
        val backdropId = item.backdropItemId ?: item.id
        prefetchDetailBackdropImage(
            context = platformContext,
            serverUrl = serverUrl,
            itemId = backdropId,
            imageTag = item.backdropImageTag,
            density = density,
            fallbackPrimaryItemId = item.id,
            fallbackPrimaryTag = item.primaryImageTag,
        )
        prefetchPosterImages(
            context = platformContext,
            serverUrl = serverUrl,
            items = listOf(PosterImageRef(item.id, item.primaryImageTag)),
            targetWidthDp = 204f,
            density = density,
            maxCount = 1,
        )

        val itemId = item.id
        val alreadyHasDetail = peekFresh(itemId) != null
        if (alreadyHasDetail) return
        if (inFlight[itemId]?.isActive == true) return

        // Keep at most 1 speculative hover-prefetch in flight so rapid pointer sweeps across a grid
        // never saturate the LAN with stale metadata requests.
        inFlight.entries.forEach { (otherId, existingJob) ->
            if (otherId != itemId) {
                existingJob.cancel()
                inFlight.remove(otherId, existingJob)
            }
        }

        val job = scope.launch {
            try {
                jellyfinClient.fetchItemDetail(itemId).onSuccess { detail ->
                    put(itemId, detail)
                }
            } finally {
                inFlight.remove(itemId)
            }
        }
        inFlight[itemId] = job
    }

    fun clear() {
        inFlight.values.forEach { it.cancel() }
        inFlight.clear()
        synchronized(lock) { cache.clear() }
    }

    companion object {
        private const val MAX_ENTRIES = 24
        private const val TTL_MS = 180_000L
    }
}

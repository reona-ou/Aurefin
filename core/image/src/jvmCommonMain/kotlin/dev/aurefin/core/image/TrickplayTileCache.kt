package dev.aurefin.core.image

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Bounded LRU cache for Jellyfin Trickplay sprite-sheet tiles with in-flight request deduplication
 * and generation-guarded [clear] so stale responses arriving after episode switch or player exit
 * never repopulate the cache.
 *
 * Uses the shared Coil [OkHttpClient] connection pool by default and decodes bytes via the
 * platform [decodeEncodedImageBitmap] (`expect/actual`).
 */
class TrickplayTileCache(
    maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val fetcher: suspend (url: String, authHeader: String?) -> ByteArray? = { url, auth ->
        fetchBytesWithOkHttp(AurefinImageLoaderFactory.sharedHttpClient, url, auth)
    },
    private val decoder: (ByteArray) -> ImageBitmap? = ::decodeEncodedImageBitmap,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val decodeDispatcher: CoroutineDispatcher = Dispatchers.Default,
) {
    private val capacity: Int = maxEntries.coerceIn(1, MAX_ALLOWED_ENTRIES)
    private val generation = AtomicLong(0L)
    private val cacheLock = Any()
    private val lruCache = object : LinkedHashMap<String, ImageBitmap>(capacity * 2, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean {
            return size > capacity
        }
    }
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<ImageBitmap?>>()

    val size: Int
        get() = synchronized(cacheLock) { lruCache.size }

    fun peek(key: String): ImageBitmap? = synchronized(cacheLock) { lruCache[key] }

    /**
     * Returns the cached sprite-sheet [ImageBitmap] for [key], or fetches and decodes it from [url].
     * Concurrent callers requesting the same [key] share a single in-flight request.
     */
    suspend fun getOrLoad(
        key: String,
        url: String,
        authHeader: String? = null,
    ): ImageBitmap? {
        if (key.isBlank() || url.isBlank()) return null
        peek(key)?.let { return it }

        val newDeferred = CompletableDeferred<ImageBitmap?>()
        val existing = inFlight.putIfAbsent(key, newDeferred)
        if (existing != null) {
            return runCatching { existing.await() }.getOrNull()
        }

        val requestGen = generation.get()
        return try {
            val bytes = withContext(ioDispatcher) {
                fetcher(url, authHeader)
            }
            val bitmap = if (bytes != null && bytes.isNotEmpty()) {
                withContext(decodeDispatcher) {
                    decoder(bytes)
                }
            } else {
                null
            }
            if (bitmap != null && generation.get() == requestGen) {
                synchronized(cacheLock) {
                    if (generation.get() == requestGen) {
                        lruCache[key] = bitmap
                    }
                }
            }
            newDeferred.complete(bitmap)
            if (generation.get() == requestGen) bitmap else null
        } catch (ce: CancellationException) {
            newDeferred.cancel(ce)
            throw ce
        } catch (_: Throwable) {
            newDeferred.complete(null)
            null
        } finally {
            inFlight.remove(key, newDeferred)
        }
    }

    /**
     * Immediately drops all cached bitmaps and cancels any in-flight fetches. Safe to call on
     * episode switch, media source change, or player exit.
     */
    fun clear() {
        generation.incrementAndGet()
        synchronized(cacheLock) {
            lruCache.clear()
        }
        val iterator = inFlight.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            entry.value.cancel()
            iterator.remove()
        }
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES: Int = 8
        const val MAX_ALLOWED_ENTRIES: Int = 8

        private suspend fun fetchBytesWithOkHttp(
            client: OkHttpClient,
            url: String,
            authHeader: String?,
        ): ByteArray? = suspendCancellableCoroutine { cont ->
            val requestBuilder = Request.Builder().url(url)
            if (!authHeader.isNullOrBlank()) {
                requestBuilder.header("Authorization", authHeader)
            }
            val call = client.newCall(requestBuilder.build())
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) cont.resumeWithException(e)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        response.use { res ->
                            if (!res.isSuccessful) {
                                if (cont.isActive) cont.resume(null)
                                return
                            }
                            val bytes = runCatching { res.body?.bytes() }.getOrNull()
                            if (cont.isActive) cont.resume(bytes)
                        }
                    }
                },
            )
        }
    }
}

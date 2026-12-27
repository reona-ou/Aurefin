package dev.aurefin.core.image

import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.score.Score
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import java.util.concurrent.ConcurrentHashMap

/**
 * Enforces Aurefin Performance Red Line #5 (DESIGN_M3E.md:17-20):
 * Fetches ONLY a 64px WebP thumbnail via the shared Coil OkHttp connection pool,
 * decodes it through the platform [decodeImageArgbPixels] (`expect/actual`: Skia on desktop,
 * BitmapFactory on Android), and runs Google Material Color Utilities HCT
 * QuantizerCelebi + Score on Dispatchers.Default with bounded LRU caching and in-flight dedup.
 */
class HctSeedColorExtractor(
    private val httpClient: OkHttpClient = AurefinImageLoaderFactory.sharedHttpClient,
    private val maxMemoryEntries: Int = MAX_MEMORY_CACHE_ENTRIES,
    // Platform seam: defaults to the `decodeImageArgbPixels` expect/actual (injectable for tests).
    private val pixelDecoder: EncodedImagePixelDecoder = EncodedImagePixelDecoder(::decodeImageArgbPixels),
) {
    private val cacheLock = Any()
    private val memoryCache = object : LinkedHashMap<String, Long>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean {
            return size > maxMemoryEntries
        }
    }
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<Long?>>()

    fun peekMemoryCache(itemId: String, imageTag: String?): Long? {
        if (imageTag.isNullOrBlank()) return null
        val key = "$itemId:$imageTag"
        return synchronized(cacheLock) { memoryCache[key] }
    }

    /**
     * Hydrates the in-memory LRU cache from SQLite at startup so previously opened items
     * render their exact HCT seed color on Frame 0 with zero mid-transition theme recomposition.
     */
    fun preloadMemoryCache(entries: Map<String, Long>) {
        if (entries.isEmpty()) return
        synchronized(cacheLock) {
            for ((key, argb) in entries) {
                memoryCache[key] = argb
            }
        }
    }

    private fun putMemoryCache(key: String, argb: Long) {
        synchronized(cacheLock) {
            memoryCache[key] = argb
        }
    }

    /**
     * Resolves a seed color ARGB (0xFFRRGGBB) with in-memory LRU -> SQLite cache lookup
     * and in-flight request deduplication. Cache hit returns in 0ms without network or CPU work.
     */
    suspend fun resolveSeedColorArgb(
        serverUrl: String,
        itemId: String,
        imageTag: String?,
        readCache: suspend (itemId: String, imageTag: String) -> Long?,
        writeCache: suspend (itemId: String, imageTag: String, seedArgb: Long) -> Unit,
    ): Long? {
        if (imageTag.isNullOrBlank()) return null
        val key = "$itemId:$imageTag"
        while (true) {
            synchronized(cacheLock) { memoryCache[key] }?.let { return it }

            val newDeferred = CompletableDeferred<Long?>()
            val existing = inFlight.putIfAbsent(key, newDeferred)
            if (existing != null) {
                try {
                    return existing.await()
                } catch (_: CancelledByLeaderException) {
                    continue
                }
            }

            return try {
                val cached = readCache(itemId, imageTag)
                if (cached != null) {
                    putMemoryCache(key, cached)
                    newDeferred.complete(cached)
                    return cached
                }

                val url = JellyfinImageUrlBuilder.colorSampleUrl(serverUrl, itemId, imageTag)
                val argb = if (url != null) {
                    fetchThumbnailBytes(url)?.let { bytes -> extractFromEncodedImage(bytes) }
                } else {
                    null
                }
                if (argb != null) {
                    putMemoryCache(key, argb)
                    writeCache(itemId, imageTag, argb)
                }
                newDeferred.complete(argb)
                argb
            } catch (e: CancellationException) {
                inFlight.remove(key, newDeferred)
                newDeferred.completeExceptionally(CancelledByLeaderException())
                throw e
            } catch (t: Throwable) {
                newDeferred.complete(null)
                throw t
            } finally {
                inFlight.remove(key, newDeferred)
            }
        }
    }

    private class CancelledByLeaderException : Exception()

    private suspend fun fetchThumbnailBytes(url: String): ByteArray? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).get().build()
        val call = httpClient.newCall(request)
        try {
            suspendCancellableCoroutine<ByteArray?> { cont ->
                cont.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) cont.resume(null)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        val bytes = response.use { resp ->
                            if (!resp.isSuccessful) null else resp.body?.bytes()
                        }
                        if (cont.isActive) cont.resume(bytes)
                    }
                })
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun extractFromEncodedImage(encodedBytes: ByteArray): Long? = withContext(Dispatchers.Default) {
        runCatching {
            val argbPixels = pixelDecoder.decodeArgbPixels(
                encodedBytes = encodedBytes,
                maxWidth = SAMPLE_MAX_WIDTH,
                maxHeight = SAMPLE_MAX_HEIGHT,
            ) ?: return@runCatching null
            extractFromArgbPixels(argbPixels)
        }.getOrNull()
    }

    companion object {
        const val DEFAULT_FALLBACK_ARGB: Long = 0xFF5B7CFAL
        const val MAX_MEMORY_CACHE_ENTRIES: Int = 256
        const val SAMPLE_MAX_WIDTH: Int = 64
        const val SAMPLE_MAX_HEIGHT: Int = 96

        fun extractFromArgbPixels(argbPixels: IntArray): Long {
            if (argbPixels.isEmpty()) return DEFAULT_FALLBACK_ARGB
            val quantized = QuantizerCelebi.quantize(argbPixels, 128)
            val expressiveCandidates = quantized.filterKeys { argb ->
                val hct = Hct.fromInt(argb)
                hct.chroma >= 20.0 && hct.tone in 18.0..88.0
            }
            val pool = if (expressiveCandidates.isNotEmpty()) expressiveCandidates else quantized
            val ranked = Score.score(
                colorsToPopulation = pool,
                desired = 1,
                fallbackColorArgb = DEFAULT_FALLBACK_ARGB.toInt(),
                filter = true,
            )
            val chosen = ranked.firstOrNull() ?: DEFAULT_FALLBACK_ARGB.toInt()
            return chosen.toLong() and 0xFFFFFFFFL
        }
    }
}

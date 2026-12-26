package dev.aurefin.core.image

import com.materialkolor.hct.Hct
import com.materialkolor.quantize.QuantizerCelebi
import com.materialkolor.score.Score
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorInfo
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import java.util.concurrent.ConcurrentHashMap

/**
 * Enforces Aurefin Performance Red Line #5 (DESIGN_M3E.md:17-20):
 * Fetches ONLY a 64px WebP thumbnail via the shared Coil OkHttp connection pool,
 * decodes via native Skia (WebP-capable on all platforms), and runs Google Material
 * Color Utilities HCT QuantizerCelebi + Score on Dispatchers.Default with bounded LRU caching
 * and in-flight deduplication.
 */
class HctSeedColorExtractor(
    private val httpClient: OkHttpClient = AurefinImageLoaderFactory.sharedHttpClient,
    private val maxMemoryEntries: Int = MAX_MEMORY_CACHE_ENTRIES,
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
        synchronized(cacheLock) { memoryCache[key] }?.let { return it }

        val newDeferred = CompletableDeferred<Long?>()
        val existing = inFlight.putIfAbsent(key, newDeferred)
        if (existing != null) {
            return existing.await()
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
        } catch (t: Throwable) {
            newDeferred.complete(null)
            throw t
        } finally {
            inFlight.remove(key, newDeferred)
        }
    }

    private suspend fun fetchThumbnailBytes(url: String): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(url).get().build()
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                resp.body?.bytes()
            }
        }.getOrNull()
    }

    suspend fun extractFromEncodedImage(encodedBytes: ByteArray): Long? = withContext(Dispatchers.Default) {
        runCatching {
            val skiaImage = Image.makeFromEncoded(encodedBytes)
            try {
                val width = skiaImage.width.coerceAtMost(64)
                val height = skiaImage.height.coerceAtMost(96)
                if (width <= 0 || height <= 0) return@runCatching null

                val info = ImageInfo(
                    colorInfo = ColorInfo(
                        colorType = ColorType.BGRA_8888,
                        alphaType = ColorAlphaType.UNPREMUL,
                        colorSpace = null,
                    ),
                    width = width,
                    height = height,
                )
                val bitmap = Bitmap()
                bitmap.allocPixels(info)
                try {
                    if (!skiaImage.readPixels(bitmap, 0, 0)) {
                        return@runCatching null
                    }
                    val rawBytes = bitmap.readPixels() ?: return@runCatching null
                    val pixelCount = rawBytes.size / 4
                    val argbPixels = IntArray(pixelCount)
                    var offset = 0
                    for (i in 0 until pixelCount) {
                        val b = rawBytes[offset].toInt() and 0xFF
                        val g = rawBytes[offset + 1].toInt() and 0xFF
                        val r = rawBytes[offset + 2].toInt() and 0xFF
                        val a = rawBytes[offset + 3].toInt() and 0xFF
                        argbPixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                        offset += 4
                    }
                    extractFromArgbPixels(argbPixels)
                } finally {
                    bitmap.close()
                }
            } finally {
                skiaImage.close()
            }
        }.getOrNull()
    }

    companion object {
        const val DEFAULT_FALLBACK_ARGB: Long = 0xFF5B7CFAL
        const val MAX_MEMORY_CACHE_ENTRIES: Int = 256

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

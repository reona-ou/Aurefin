package dev.aurefin.core.image

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okio.Path
import java.util.concurrent.TimeUnit

/**
 * Shared (JVM + Android) Coil 3 image pipeline configuration.
 *
 * Enforces Aurefin Coil 3 memory/disk cache budgets:
 * - MemoryCache: 96 MB default on desktop (strictly within 64–96 MB red line);
 *   Android 32-bit / TV builds pass a smaller [memoryCacheMaxBytes] (32–48 MB).
 * - DiskCache: 512 MB under each platform's cache directory.
 *
 * Platform source sets add convenience overloads:
 * - `desktopMain`: `create(context = PlatformContext.INSTANCE, diskCacheDir: java.nio.file.Path = defaultCacheDir())`
 *   plus `warmUp()` / `defaultCacheDir()` as extension functions on this object
 *   (consumers import `dev.aurefin.core.image.create` / `.warmUp` / `.defaultCacheDir`).
 * - `androidMain` (`app-android`): pass the Android `Context` as [PlatformContext] and a cache `okio.Path`.
 */
object AurefinImageLoaderFactory {
    const val MEMORY_CACHE_MAX_BYTES: Long = 40L * 1024L * 1024L
    const val DISK_CACHE_MAX_BYTES: Long = 512L * 1024L * 1024L

    /**
     * Optional active Jellyfin access token attached as `X-Emby-Token` to image requests so
     * servers or reverse proxies requiring authentication on `/Items/{id}/Images/Primary` succeed.
     */
    @Volatile
    var activeAccessToken: String? = null

    /**
     * Single shared OkHttpClient reused across Coil 3 image fetching, [HctSeedColorExtractor],
     * and Android Media3 HTTP streaming to avoid duplicate connection/thread pools.
     */
    val sharedHttpClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 32
            maxRequestsPerHost = 12
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(12, 2, TimeUnit.MINUTES))
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val req = chain.request()
                val token = activeAccessToken?.takeIf { it.isNotBlank() }
                val next = if (token != null && req.header("X-Emby-Token") == null) {
                    req.newBuilder()
                        .header("X-Emby-Token", token)
                        .build()
                } else {
                    req
                }
                chain.proceed(next)
            }
            .build()
    }

    /**
     * Builds a Coil 3 [ImageLoader] with explicit [context] and cache directories.
     * No `PlatformContext.INSTANCE` default here: that singleton only exists on desktop JVM.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun create(
        context: PlatformContext,
        diskCacheDir: Path,
        memoryCacheMaxBytes: Long = MEMORY_CACHE_MAX_BYTES,
        diskCacheMaxBytes: Long = DISK_CACHE_MAX_BYTES,
        decoderParallelism: Int = 4,
        fetcherParallelism: Int = 8,
        weakMemoryCacheEnabled: Boolean = false,
    ): ImageLoader = ImageLoader.Builder(context)
        .decoderCoroutineContext(Dispatchers.IO.limitedParallelism(decoderParallelism.coerceAtLeast(1)))
        .fetcherCoroutineContext(Dispatchers.IO.limitedParallelism(fetcherParallelism.coerceAtLeast(1)))
        .components {
            add(OkHttpNetworkFetcherFactory(callFactory = { sharedHttpClient }))
        }
        .memoryCache {
            MemoryCache.Builder()
                .maxSizeBytes(memoryCacheMaxBytes)
                .weakReferencesEnabled(weakMemoryCacheEnabled)
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(diskCacheDir)
                .maxSizeBytes(diskCacheMaxBytes)
                .build()
        }
        .crossfade(false)
        .build()
}

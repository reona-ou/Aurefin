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
import okio.Path.Companion.toOkioPath
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * Enforces Aurefin Coil 3 memory/disk cache budgets:
 * - MemoryCache: 96 MB (strictly within 64–96 MB red line, sized for 2x HiDPI posters/backdrops)
 * - DiskCache: 512 MB under %LOCALAPPDATA%\Aurefin\cache\images
 */
object AurefinImageLoaderFactory {
    const val MEMORY_CACHE_MAX_BYTES: Long = 96L * 1024L * 1024L
    const val DISK_CACHE_MAX_BYTES: Long = 512L * 1024L * 1024L

    /**
     * Single shared OkHttpClient (connection pool + higher per-host concurrency for LAN HTTP/1.1
     * Jellyfin servers) reused by both Coil 3 image fetching and [HctSeedColorExtractor].
     */
    internal val sharedHttpClient: OkHttpClient by lazy {
        val dispatcher = Dispatcher().apply {
            maxRequests = 64
            maxRequestsPerHost = 24
        }
        OkHttpClient.Builder()
            .dispatcher(dispatcher)
            .connectionPool(ConnectionPool(24, 5, TimeUnit.MINUTES))
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    fun warmUp() {
        sharedHttpClient
        defaultCacheDir()
    }

    fun defaultCacheDir(): Path {
        val localAppData = System.getenv("LOCALAPPDATA")
            ?: System.getProperty("user.home")
        val dir = Path.of(localAppData, "Aurefin", "cache", "images")
        Files.createDirectories(dir)
        return dir
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun create(
        context: PlatformContext = PlatformContext.INSTANCE,
        diskCacheDir: Path = defaultCacheDir(),
    ): ImageLoader {
        Files.createDirectories(diskCacheDir)
        return ImageLoader.Builder(context)
            .decoderCoroutineContext(Dispatchers.IO.limitedParallelism(8))
            .fetcherCoroutineContext(Dispatchers.IO.limitedParallelism(16))
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { sharedHttpClient }))
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizeBytes(MEMORY_CACHE_MAX_BYTES)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(diskCacheDir.toOkioPath())
                    .maxSizeBytes(DISK_CACHE_MAX_BYTES)
                    .build()
            }
            .crossfade(false)
            .build()
    }
}

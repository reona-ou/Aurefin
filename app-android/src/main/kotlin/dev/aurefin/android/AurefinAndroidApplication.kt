package dev.aurefin.android

import android.app.Application
import android.content.ComponentCallbacks2
import coil3.SingletonImageLoader
import dev.aurefin.core.image.AurefinImageLoaderFactory
import dev.aurefin.core.image.MemoryTrimLevel
import okio.Path.Companion.toPath
import java.io.File

class AurefinAndroidApplication : Application() {
    lateinit var container: AndroidAppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AndroidAppContainer(applicationContext)
        initImageLoader()
        container.warmUpAsync()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!::container.isInitialized) return
        val mapped = when {
            level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE ||
                level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL -> MemoryTrimLevel.CRITICAL
            level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN -> MemoryTrimLevel.BACKGROUND
            level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE -> MemoryTrimLevel.MODERATE
            else -> return
        }
        if (mapped == MemoryTrimLevel.BACKGROUND || mapped == MemoryTrimLevel.CRITICAL) {
            runCatching { SingletonImageLoader.get(applicationContext).memoryCache?.clear() }
        }
        container.dispatchMemoryTrim(mapped)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (!::container.isInitialized) return
        runCatching { SingletonImageLoader.get(applicationContext).memoryCache?.clear() }
        container.dispatchMemoryTrim(MemoryTrimLevel.CRITICAL)
    }

    /**
     * Process-wide Coil 3 singleton backed by the shared OkHttp client from [AurefinImageLoaderFactory]
     * with an ABI / RAM-aware memory budget (LOW = 32MB, STANDARD = 56MB).
     */
    private fun initImageLoader() {
        val diskCacheDir = File(cacheDir, "aurefin-images").apply { mkdirs() }
        // Cap concurrent image decode/fetch threads on Android so bursty prefetches do not
        // starve the UI thread on tablet/TV SoCs (e.g. MT8755 90Hz).
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        val decoderParallelism = (cores / 3).coerceIn(2, 3)
        val fetcherParallelism = (cores / 2).coerceIn(4, 6)
        SingletonImageLoader.setSafe { context ->
            AurefinImageLoaderFactory.create(
                context = context,
                diskCacheDir = diskCacheDir.absolutePath.toPath(),
                memoryCacheMaxBytes = container.imageMemoryCacheBudgetBytes(),
                diskCacheMaxBytes = AurefinImageLoaderFactory.DISK_CACHE_MAX_BYTES,
                decoderParallelism = decoderParallelism,
                fetcherParallelism = fetcherParallelism,
                weakMemoryCacheEnabled = container.memoryProfile.weakMemoryCacheEnabled,
            )
        }
    }
}

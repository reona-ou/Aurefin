package dev.aurefin.tv

import android.app.Application
import android.content.ComponentCallbacks2
import coil3.SingletonImageLoader
import dev.aurefin.core.image.AurefinImageLoaderFactory
import dev.aurefin.core.image.AurefinMemoryTier
import dev.aurefin.core.image.MemoryTrimLevel
import okio.Path.Companion.toPath
import java.io.File

class TvApplication : Application() {
    lateinit var container: TvAppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = TvAppContainer(applicationContext)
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
            container.clearImageMemoryCache()
        }
        container.dispatchMemoryTrim(mapped)
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (!::container.isInitialized) return
        container.clearImageMemoryCache()
        container.dispatchMemoryTrim(MemoryTrimLevel.CRITICAL)
    }

    private fun initImageLoader() {
        val diskCacheDir = File(cacheDir, "aurefin-tv-images").apply { mkdirs() }
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        val (decoderParallelism, fetcherParallelism) = when (container.memoryProfile.tier) {
            AurefinMemoryTier.ULTRA_LOW -> 1 to 2
            AurefinMemoryTier.LOW -> 2 to 3
            else -> (cores / 3).coerceIn(2, 3) to (cores / 2).coerceIn(4, 6)
        }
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

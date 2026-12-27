package dev.aurefin.android

import android.app.Application
import coil3.SingletonImageLoader
import dev.aurefin.core.image.AurefinImageLoaderFactory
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

    /**
     * Process-wide Coil 3 singleton backed by the shared OkHttp client from [AurefinImageLoaderFactory]
     * with an ABI / RAM-aware memory budget (32-bit TV = 40MB, low-RAM = 48MB, 64-bit tablet = 64MB).
     */
    private fun initImageLoader() {
        val diskCacheDir = File(cacheDir, "aurefin-images").apply { mkdirs() }
        SingletonImageLoader.setSafe { context ->
            AurefinImageLoaderFactory.create(
                context = context,
                diskCacheDir = diskCacheDir.absolutePath.toPath(),
                memoryCacheMaxBytes = container.imageMemoryCacheBudgetBytes(),
                diskCacheMaxBytes = AurefinImageLoaderFactory.DISK_CACHE_MAX_BYTES,
            )
        }
    }
}

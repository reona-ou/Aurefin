package dev.aurefin.core.image

import coil3.ImageLoader
import coil3.PlatformContext
import okio.Path.Companion.toOkioPath
import java.nio.file.Files
import java.nio.file.Path

/**
 * Desktop (JVM) convenience overloads preserving the original zero-argument / [Path] API:
 * - `AurefinImageLoaderFactory.create(context = PlatformContext.INSTANCE)` (defaults: LOCALAPPDATA cache, 96 MB)
 * - `AurefinImageLoaderFactory.warmUp()`
 * - `AurefinImageLoaderFactory.defaultCacheDir()`
 */
fun AurefinImageLoaderFactory.defaultCacheDir(): Path {
    val localAppData = System.getenv("LOCALAPPDATA")
        ?: System.getProperty("user.home")
    // Keep cache outside `%LOCALAPPDATA%\Aurefin` (the per-user MSI install directory).
    val dir = Path.of(localAppData, "AurefinCache", "images")
    Files.createDirectories(dir)
    return dir
}

fun AurefinImageLoaderFactory.warmUp() {
    AurefinImageLoaderFactory.sharedHttpClient
    defaultCacheDir()
}

fun AurefinImageLoaderFactory.create(
    context: PlatformContext = PlatformContext.INSTANCE,
    diskCacheDir: Path = defaultCacheDir(),
    memoryCacheMaxBytes: Long = AurefinImageLoaderFactory.MEMORY_CACHE_MAX_BYTES,
): ImageLoader = create(
    context = context,
    diskCacheDir = diskCacheDir.toOkioPath(),
    memoryCacheMaxBytes = memoryCacheMaxBytes,
)

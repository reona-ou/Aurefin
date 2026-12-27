package dev.aurefin.core.image

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision
import kotlin.math.roundToInt

/**
 * Speculatively enqueues a Detail hero backdrop (1280px WebP) into Coil 3's memory/disk cache
 * when the user hovers a card for >180ms so Detail opens with 0ms backdrop paint.
 *
 * [context] is explicit (no `PlatformContext.INSTANCE` default) so the same code runs on
 * Android; see the desktop convenience overload with the original signature in `desktopMain`.
 */
fun prefetchDetailBackdropImage(
    context: PlatformContext,
    serverUrl: String,
    itemId: String,
    imageTag: String?,
    density: Float = 1f,
    fallbackPrimaryItemId: String? = null,
    fallbackPrimaryTag: String? = null,
    memoryProfile: AurefinMemoryProfile = AurefinMemoryProfile.DESKTOP,
) {
    val maxBackdropPx = memoryProfile.maxBackdropWidthPx
    val url = JellyfinImageUrlBuilder.backdropOrFallbackUrl(
        serverUrl = serverUrl,
        itemId = itemId,
        backdropTag = imageTag,
        fallbackPrimaryItemId = fallbackPrimaryItemId,
        fallbackPrimaryTag = fallbackPrimaryTag,
        widthDp = maxBackdropPx.toFloat(),
        density = density,
        maxWidthPx = maxBackdropPx,
    ) ?: return
    val fillWidth = JellyfinImageUrlBuilder.computeFillWidth(maxBackdropPx.toFloat(), density, maxWidthPx = maxBackdropPx)
    val fillHeight = (fillWidth * 9f / 16f).roundToInt()
    val request = ImageRequest.Builder(context)
        .data(url)
        .size(fillWidth, fillHeight)
        .precision(Precision.INEXACT)
        .crossfade(false)
        .applyPlatformMemoryProfile(memoryProfile)
        .build()
    SingletonImageLoader.get(context).enqueue(request)
}

/**
 * High-performance Coil 3 AsyncImage (NO SubcomposeAsyncImage!).
 * Avoids SubcomposeLayout overhead in LazyVerticalGrid / LazyRow and decodes strictly
 * at the quantized pixel bounds to keep memory < 220MB and scrolling locked at 60/120fps.
 */
/** Reference for backdrop prefetching (allows parent backdrop id override like series -> episode backdrop). */
data class BackdropImageRef(
    val itemId: String,
    val imageTag: String?,
    val fallbackPrimaryItemId: String? = null,
    val fallbackPrimaryTag: String? = null,
)

/**
 * Pre-warms backdrop images into Coil cache using the EXACT request parameters of [AurefinBackdropImage].
 */
fun prefetchBackdropImages(
    context: PlatformContext,
    serverUrl: String,
    items: List<BackdropImageRef>,
    targetWidthDp: Float,
    density: Float,
    maxCount: Int = 60,
    memoryProfile: AurefinMemoryProfile = AurefinMemoryProfile.DESKTOP,
) {
    if (serverUrl.isBlank() || items.isEmpty() || density <= 0f || maxCount <= 0) return
    val maxBackdropPx = memoryProfile.maxBackdropWidthPx
    val fillWidth = JellyfinImageUrlBuilder.computeFillWidth(targetWidthDp, density, maxWidthPx = maxBackdropPx)
    val fillHeight = (fillWidth * 9f / 16f).roundToInt()
    val loader = SingletonImageLoader.get(context)
    items.asSequence()
        .mapNotNull { ref ->
            JellyfinImageUrlBuilder.backdropOrFallbackUrl(
                serverUrl = serverUrl,
                itemId = ref.itemId,
                backdropTag = ref.imageTag,
                fallbackPrimaryItemId = ref.fallbackPrimaryItemId,
                fallbackPrimaryTag = ref.fallbackPrimaryTag,
                widthDp = targetWidthDp,
                density = density,
                maxWidthPx = maxBackdropPx,
            )
        }
        .distinct()
        .take(maxCount)
        .forEach { url ->
            val request = ImageRequest.Builder(context)
                .data(url)
                .size(fillWidth, fillHeight)
                .precision(Precision.INEXACT)
                .crossfade(false)
                .applyPlatformMemoryProfile(memoryProfile)
                .build()
            loader.enqueue(request)
        }
}

/** Lightweight reference for batch poster prefetching into Coil memory/disk cache. */
data class PosterImageRef(
    val itemId: String,
    val imageTag: String?,
)

/**
 * Pre-warms poster images into Coil memory/disk cache using the EXACT same request parameters as
 * [AurefinPosterImage] (same URL, pixel size and Precision.INEXACT), so items scrolled into view
 * paint immediately from memory cache instead of showing placeholder boxes.
 * Bounded to [maxCount] per call; Coil deduplicates cached and in-flight requests.
 */
fun prefetchPosterImages(
    context: PlatformContext,
    serverUrl: String,
    items: List<PosterImageRef>,
    targetWidthDp: Float,
    density: Float,
    maxCount: Int = 300,
    memoryProfile: AurefinMemoryProfile = AurefinMemoryProfile.DESKTOP,
) {
    if (serverUrl.isBlank() || items.isEmpty() || density <= 0f || maxCount <= 0) return
    val fillWidth = JellyfinImageUrlBuilder.computeFillWidth(targetWidthDp, density)
    val fillHeight = (fillWidth * 1.5f).roundToInt()
    val loader = SingletonImageLoader.get(context)
    items.asSequence()
        .filter { !it.imageTag.isNullOrBlank() }
        .distinctBy { it.itemId to it.imageTag }
        .take(maxCount)
        .forEach { ref ->
            val url = JellyfinImageUrlBuilder.posterUrl(
                serverUrl = serverUrl,
                itemId = ref.itemId,
                imageTag = ref.imageTag,
                widthDp = targetWidthDp,
                density = density,
            ) ?: return@forEach
            val request = ImageRequest.Builder(context)
                .data(url)
                .size(fillWidth, fillHeight)
                .precision(Precision.INEXACT)
                .crossfade(false)
                .applyPlatformMemoryProfile(memoryProfile)
                .build()
            loader.enqueue(request)
        }
}

@Composable
fun AurefinPosterImage(
    serverUrl: String,
    itemId: String,
    imageTag: String?,
    targetWidth: Dp,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    placeholderColor: Color = Color.Unspecified,
) {
    val resolvedPlaceholder = if (placeholderColor == Color.Unspecified) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        placeholderColor
    }
    val density = LocalDensity.current.density
    val context = LocalPlatformContext.current
    val memoryProfile = LocalAurefinMemoryProfile.current
    val fillWidth = remember(targetWidth, density) {
        JellyfinImageUrlBuilder.computeFillWidth(targetWidth.value, density)
    }
    val fillHeight = (fillWidth * 1.5f).roundToInt()
    val url = remember(serverUrl, itemId, imageTag, fillWidth) {
        JellyfinImageUrlBuilder.posterUrl(
            serverUrl = serverUrl,
            itemId = itemId,
            imageTag = imageTag,
            widthDp = targetWidth.value,
            density = density,
        )
    }

    if (url == null) {
        Box(modifier = modifier.background(resolvedPlaceholder))
    } else {
        val request = remember(context, url, fillWidth, fillHeight, memoryProfile) {
            ImageRequest.Builder(context)
                .data(url)
                .size(fillWidth, fillHeight)
                .precision(Precision.INEXACT)
                .crossfade(false)
                .applyPlatformMemoryProfile(memoryProfile)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier.background(resolvedPlaceholder),
        )
    }
}

@Composable
fun AurefinBackdropImage(
    serverUrl: String,
    itemId: String,
    imageTag: String?,
    targetWidth: Dp,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    placeholderColor: Color = Color.Unspecified,
    crossfadeMillis: Int = 0,
    fallbackPrimaryItemId: String? = null,
    fallbackPrimaryTag: String? = null,
) {
    val resolvedPlaceholder = if (placeholderColor == Color.Unspecified) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        placeholderColor
    }
    val density = LocalDensity.current.density
    val context = LocalPlatformContext.current
    val memoryProfile = LocalAurefinMemoryProfile.current
    val maxBackdropPx = memoryProfile.maxBackdropWidthPx
    val fillWidth = remember(targetWidth, density, maxBackdropPx) {
        JellyfinImageUrlBuilder.computeFillWidth(targetWidth.value, density, maxWidthPx = maxBackdropPx)
    }
    val fillHeight = (fillWidth * 9f / 16f).roundToInt()
    val url = remember(serverUrl, itemId, imageTag, fallbackPrimaryItemId, fallbackPrimaryTag, fillWidth, maxBackdropPx) {
        JellyfinImageUrlBuilder.backdropOrFallbackUrl(
            serverUrl = serverUrl,
            itemId = itemId,
            backdropTag = imageTag,
            fallbackPrimaryItemId = fallbackPrimaryItemId,
            fallbackPrimaryTag = fallbackPrimaryTag,
            widthDp = targetWidth.value,
            density = density,
            maxWidthPx = maxBackdropPx,
        )
    }

    if (url == null) {
        Box(modifier = modifier.background(resolvedPlaceholder))
    } else {
        val request = remember(context, url, fillWidth, fillHeight, crossfadeMillis, memoryProfile) {
            ImageRequest.Builder(context)
                .data(url)
                .size(fillWidth, fillHeight)
                .precision(Precision.INEXACT)
                .apply {
                    if (crossfadeMillis > 0) crossfade(crossfadeMillis) else crossfade(false)
                }
                .applyPlatformMemoryProfile(memoryProfile)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier.background(resolvedPlaceholder),
        )
    }
}

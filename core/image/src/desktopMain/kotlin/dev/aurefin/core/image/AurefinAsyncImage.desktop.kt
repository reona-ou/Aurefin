package dev.aurefin.core.image

import coil3.PlatformContext

/**
 * Desktop (JVM) convenience overloads of the Coil prefetch helpers that implicitly use
 * `PlatformContext.INSTANCE` (desktop-only singleton). Android callers pass their `Context`.
 */
fun prefetchDetailBackdropImage(
    serverUrl: String,
    itemId: String,
    imageTag: String?,
    density: Float = 1f,
    fallbackPrimaryItemId: String? = null,
    fallbackPrimaryTag: String? = null,
) = prefetchDetailBackdropImage(
    context = PlatformContext.INSTANCE,
    serverUrl = serverUrl,
    itemId = itemId,
    imageTag = imageTag,
    density = density,
    fallbackPrimaryItemId = fallbackPrimaryItemId,
    fallbackPrimaryTag = fallbackPrimaryTag,
)

fun prefetchBackdropImages(
    serverUrl: String,
    items: List<BackdropImageRef>,
    targetWidthDp: Float,
    density: Float,
    maxCount: Int = 60,
) = prefetchBackdropImages(
    context = PlatformContext.INSTANCE,
    serverUrl = serverUrl,
    items = items,
    targetWidthDp = targetWidthDp,
    density = density,
    maxCount = maxCount,
)

fun prefetchPosterImages(
    serverUrl: String,
    items: List<PosterImageRef>,
    targetWidthDp: Float,
    density: Float,
    maxCount: Int = 300,
) = prefetchPosterImages(
    context = PlatformContext.INSTANCE,
    serverUrl = serverUrl,
    items = items,
    targetWidthDp = targetWidthDp,
    density = density,
    maxCount = maxCount,
)

package dev.aurefin.core.jellyfin

import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.ImageType

/**
 * Resolves poster, episode thumbnail, and backdrop image references with Fladder-equivalent
 * fallback chains so items without a direct `Primary` or `Backdrop` image never fall back to
 * a 404 or empty gray placeholder when a `Thumb`, `Backdrop`, or parent/series image exists.
 *
 * Plain Jellyfin image tags are preserved verbatim for default cases (own `Primary` for posters,
 * own/parent `Backdrop` for backdrops) so existing SQLite caches remain 100% compatible.
 * Non-default image types or parent item overrides use `"<Type>:<tag>"` or
 * `"<Type>@<itemId>:<tag>"`, which `JellyfinImageUrlBuilder` decodes back into the exact endpoint.
 */
object JellyfinImageFallbackResolver {
    data class BackdropResolution(
        val itemId: String?,
        val imageTag: String?,
    )

    fun resolvePosterTag(dto: BaseItemDto): String? = resolvePosterTag(
        itemId = dto.id.toString(),
        ownPrimaryTag = dto.imageTags?.get(ImageType.PRIMARY),
        ownThumbTag = dto.imageTags?.get(ImageType.THUMB),
        ownBackdropTag = dto.backdropImageTags?.firstOrNull(),
        seriesId = dto.seriesId?.toString(),
        seriesPrimaryTag = dto.seriesPrimaryImageTag,
        seriesThumbTag = dto.seriesThumbImageTag,
        parentId = dto.parentId?.toString(),
        parentPrimaryItemId = dto.parentPrimaryImageItemId?.toString(),
        parentPrimaryTag = dto.parentPrimaryImageTag,
        parentThumbItemId = dto.parentThumbItemId?.toString(),
        parentThumbTag = dto.parentThumbImageTag,
        parentBackdropItemId = dto.parentBackdropItemId?.toString(),
        parentBackdropTag = dto.parentBackdropImageTags?.firstOrNull(),
    )

    fun resolvePosterTag(
        itemId: String,
        ownPrimaryTag: String?,
        ownThumbTag: String?,
        ownBackdropTag: String?,
        seriesId: String? = null,
        seriesPrimaryTag: String? = null,
        seriesThumbTag: String? = null,
        parentId: String? = null,
        parentPrimaryItemId: String? = null,
        parentPrimaryTag: String? = null,
        parentThumbItemId: String? = null,
        parentThumbTag: String? = null,
        parentBackdropItemId: String? = null,
        parentBackdropTag: String? = null,
    ): String? {
        ownPrimaryTag.clean()?.let { return it }

        val sPrimary = seriesPrimaryTag.clean()
        val sId = seriesId.clean()
        if (sPrimary != null && sId != null) {
            return encode("Primary", sPrimary, sId.takeIf { it != itemId })
        }

        val pPrimary = parentPrimaryTag.clean()
        val pPrimaryId = (parentPrimaryItemId ?: parentId).clean()
        if (pPrimary != null && pPrimaryId != null) {
            return encode("Primary", pPrimary, pPrimaryId.takeIf { it != itemId })
        }

        ownThumbTag.clean()?.let { return encode("Thumb", it) }

        val pThumb = parentThumbTag.clean()
        val pThumbId = (parentThumbItemId ?: seriesId ?: parentId).clean()
        if (pThumb != null && pThumbId != null) {
            return encode("Thumb", pThumb, pThumbId.takeIf { it != itemId })
        }

        val sThumb = seriesThumbTag.clean()
        if (sThumb != null && sId != null) {
            return encode("Thumb", sThumb, sId.takeIf { it != itemId })
        }

        ownBackdropTag.clean()?.let { return encode("Backdrop", it) }

        val pBackdrop = parentBackdropTag.clean()
        val pBackdropId = (parentBackdropItemId ?: seriesId ?: parentId).clean()
        if (pBackdrop != null && pBackdropId != null) {
            return encode("Backdrop", pBackdrop, pBackdropId.takeIf { it != itemId })
        }

        return null
    }

    fun resolveEpisodeImageTag(dto: BaseItemDto, fallbackSeriesId: String? = null): String? =
        resolveEpisodeImageTag(
            itemId = dto.id.toString(),
            ownPrimaryTag = dto.imageTags?.get(ImageType.PRIMARY),
            ownThumbTag = dto.imageTags?.get(ImageType.THUMB),
            ownBackdropTag = dto.backdropImageTags?.firstOrNull(),
            seriesId = dto.seriesId?.toString() ?: fallbackSeriesId,
            seriesPrimaryTag = dto.seriesPrimaryImageTag,
            seriesThumbTag = dto.seriesThumbImageTag,
            parentId = dto.parentId?.toString(),
            parentThumbItemId = dto.parentThumbItemId?.toString(),
            parentThumbTag = dto.parentThumbImageTag,
            parentBackdropItemId = dto.parentBackdropItemId?.toString(),
            parentBackdropTag = dto.parentBackdropImageTags?.firstOrNull(),
        )

    fun resolveEpisodeImageTag(
        itemId: String,
        ownPrimaryTag: String?,
        ownThumbTag: String?,
        ownBackdropTag: String?,
        seriesId: String? = null,
        seriesPrimaryTag: String? = null,
        seriesThumbTag: String? = null,
        parentId: String? = null,
        parentThumbItemId: String? = null,
        parentThumbTag: String? = null,
        parentBackdropItemId: String? = null,
        parentBackdropTag: String? = null,
    ): String? {
        ownPrimaryTag.clean()?.let { return it }
        ownThumbTag.clean()?.let { return encode("Thumb", it) }
        ownBackdropTag.clean()?.let { return encode("Backdrop", it) }

        val sId = seriesId.clean()
        val pThumb = parentThumbTag.clean()
        val pThumbId = (parentThumbItemId ?: seriesId ?: parentId).clean()
        if (pThumb != null && pThumbId != null) {
            return encode("Thumb", pThumb, pThumbId.takeIf { it != itemId })
        }

        val sThumb = seriesThumbTag.clean()
        if (sThumb != null && sId != null) {
            return encode("Thumb", sThumb, sId.takeIf { it != itemId })
        }

        val pBackdrop = parentBackdropTag.clean()
        val pBackdropId = (parentBackdropItemId ?: seriesId ?: parentId).clean()
        if (pBackdrop != null && pBackdropId != null) {
            return encode("Backdrop", pBackdrop, pBackdropId.takeIf { it != itemId })
        }

        val sPrimary = seriesPrimaryTag.clean()
        if (sPrimary != null && sId != null) {
            return encode("Primary", sPrimary, sId.takeIf { it != itemId })
        }

        return null
    }

    fun resolveBackdrop(dto: BaseItemDto): BackdropResolution = resolveBackdrop(
        itemId = dto.id.toString(),
        ownBackdropTag = dto.backdropImageTags?.firstOrNull(),
        parentBackdropItemId = dto.parentBackdropItemId?.toString(),
        parentBackdropTag = dto.parentBackdropImageTags?.firstOrNull(),
        ownThumbTag = dto.imageTags?.get(ImageType.THUMB),
        parentThumbItemId = dto.parentThumbItemId?.toString(),
        parentThumbTag = dto.parentThumbImageTag,
        seriesThumbTag = dto.seriesThumbImageTag,
        ownPrimaryTag = dto.imageTags?.get(ImageType.PRIMARY),
        seriesId = dto.seriesId?.toString(),
        seriesPrimaryTag = dto.seriesPrimaryImageTag,
        parentId = dto.parentId?.toString(),
        parentPrimaryItemId = dto.parentPrimaryImageItemId?.toString(),
        parentPrimaryTag = dto.parentPrimaryImageTag,
    )

    fun resolveBackdrop(
        itemId: String,
        ownBackdropTag: String?,
        parentBackdropItemId: String? = null,
        parentBackdropTag: String? = null,
        ownThumbTag: String? = null,
        parentThumbItemId: String? = null,
        parentThumbTag: String? = null,
        seriesThumbTag: String? = null,
        ownPrimaryTag: String? = null,
        seriesId: String? = null,
        seriesPrimaryTag: String? = null,
        parentId: String? = null,
        parentPrimaryItemId: String? = null,
        parentPrimaryTag: String? = null,
    ): BackdropResolution {
        ownBackdropTag.clean()?.let { return BackdropResolution(itemId, it) }

        val pBackdrop = parentBackdropTag.clean()
        if (pBackdrop != null) {
            val target = (parentBackdropItemId ?: seriesId ?: parentId).clean()
            return BackdropResolution(target, pBackdrop)
        }

        ownThumbTag.clean()?.let { return BackdropResolution(itemId, encode("Thumb", it)) }

        val pThumb = parentThumbTag.clean()
        val pThumbId = (parentThumbItemId ?: seriesId ?: parentId).clean()
        if (pThumb != null && pThumbId != null) {
            return BackdropResolution(pThumbId, encode("Thumb", pThumb))
        }

        val sId = seriesId.clean()
        val sThumb = seriesThumbTag.clean()
        if (sThumb != null && sId != null) {
            return BackdropResolution(sId, encode("Thumb", sThumb))
        }

        ownPrimaryTag.clean()?.let { return BackdropResolution(itemId, encode("Primary", it)) }

        val sPrimary = seriesPrimaryTag.clean()
        if (sPrimary != null && sId != null) {
            return BackdropResolution(sId, encode("Primary", sPrimary))
        }

        val pPrimary = parentPrimaryTag.clean()
        val pPrimaryId = (parentPrimaryItemId ?: parentId).clean()
        if (pPrimary != null && pPrimaryId != null) {
            return BackdropResolution(pPrimaryId, encode("Primary", pPrimary))
        }

        return BackdropResolution(null, null)
    }

    private fun encode(imageType: String, tag: String, overrideItemId: String? = null): String =
        if (overrideItemId.isNullOrBlank()) "$imageType:$tag" else "$imageType@$overrideItemId:$tag"

    private fun String?.clean(): String? = this?.trim()?.takeIf { it.isNotEmpty() }
}

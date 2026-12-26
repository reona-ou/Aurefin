package dev.aurefin.core.jellyfin

import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemFields

/**
 * Enforces Aurefin Performance Red Line #3:
 * List endpoints MUST pass a strict minimal field set and NEVER pull Overview, People, MediaSources, or Chapters.
 */
object JellyfinSlimFields {
    val LIST_FIELDS: List<ItemFields> = listOf(
        ItemFields.PRIMARY_IMAGE_ASPECT_RATIO,
        ItemFields.DATE_CREATED,
        ItemFields.PRODUCTION_LOCATIONS,
    )

    val FORBIDDEN_LIST_FIELDS: Set<ItemFields> = setOf(
        ItemFields.OVERVIEW,
        ItemFields.PEOPLE,
        ItemFields.MEDIA_SOURCES,
        ItemFields.CHAPTERS,
    )

    val LIST_IMAGE_TYPES: List<ImageType> = listOf(
        ImageType.PRIMARY,
        ImageType.BACKDROP,
        ImageType.THUMB,
    )
}

package dev.aurefin.feature.person

import androidx.compose.runtime.Immutable
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.jellyfin.JellyfinPersonDetail
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** Kind of vital metadata shown in the person header. */
enum class PersonMetaKind {
    BIRTH_DATE,
    DEATH_DATE,
    BIRTH_PLACE,
}

data class PersonMetaEntry(
    val kind: PersonMetaKind,
    val value: String,
)

@Immutable
data class PersonUiState(
    val serverUrl: String = "",
    val personId: String,
    val initialName: String,
    val initialImageTag: String? = null,
    val initialRole: String? = null,
    val detail: JellyfinPersonDetail? = null,
    val works: ImmutableList<CachedMediaItem> = persistentListOf(),
    val isLoading: Boolean = true,
    val errorMessage: String? = null,
) {
    val displayName: String
        get() = detail?.name?.takeIf { it.isNotBlank() } ?: initialName

    val displayImageTag: String?
        get() = detail?.primaryImageTag ?: initialImageTag

    val displayRole: String?
        get() = initialRole?.takeIf { it.isNotBlank() }

    val hasFatalError: Boolean
        get() = errorMessage != null && detail == null && works.isEmpty()
}

/**
 * Builds the ordered metadata list (birth date, death date, birthplace) for a person,
 * skipping blank values. Pure function so it is directly unit-testable.
 */
fun buildPersonMetaEntries(
    birthDate: String?,
    deathDate: String?,
    birthPlace: String?,
): List<PersonMetaEntry> = buildList {
    birthDate?.takeIf { it.isNotBlank() }?.let { add(PersonMetaEntry(PersonMetaKind.BIRTH_DATE, it)) }
    deathDate?.takeIf { it.isNotBlank() }?.let { add(PersonMetaEntry(PersonMetaKind.DEATH_DATE, it)) }
    birthPlace?.takeIf { it.isNotBlank() }?.let { add(PersonMetaEntry(PersonMetaKind.BIRTH_PLACE, it)) }
}

/** Title/subtitle pair for a person's library work card (name + production year). */
fun personWorkCardText(item: CachedMediaItem): Pair<String, String?> =
    item.name to item.productionYear?.toString()

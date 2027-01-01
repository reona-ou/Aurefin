package dev.aurefin.feature.library

import dev.aurefin.core.designsystem.aurefinStrings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.aurefin.core.designsystem.AurefinExpressiveChip
import dev.aurefin.core.designsystem.AurefinExpressiveIconButton
import dev.aurefin.core.designsystem.AurefinMorphingLoadingIndicator
import dev.aurefin.core.designsystem.Text
import dev.aurefin.core.jellyfin.JellyfinLibraryFilters

/**
 * Multi-facet filter dialog for the library remote channel: watch state, content rating,
 * genres, years and tags, backed by [JellyfinLibraryFilters] facets from the server.
 */
@Composable
internal fun LibraryFilterDialog(
    filters: LibraryFilterState,
    available: JellyfinLibraryFilters?,
    isLoading: Boolean,
    onToggleUnplayed: () -> Unit,
    onToggleFavorites: () -> Unit,
    onToggleGenre: (String) -> Unit,
    onToggleYear: (Int) -> Unit,
    onToggleTag: (String) -> Unit,
    onToggleOfficialRating: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        LibraryFilterPanel(
            filters = filters,
            available = available,
            isLoading = isLoading,
            onToggleUnplayed = onToggleUnplayed,
            onToggleFavorites = onToggleFavorites,
            onToggleGenre = onToggleGenre,
            onToggleYear = onToggleYear,
            onToggleTag = onToggleTag,
            onToggleOfficialRating = onToggleOfficialRating,
            onClear = onClear,
            onDismiss = onDismiss,
        )
    }
}

/** Dialog body separated so headless render tests can compose it without a platform window. */
@Composable
internal fun LibraryFilterPanel(
    filters: LibraryFilterState,
    available: JellyfinLibraryFilters?,
    isLoading: Boolean,
    onToggleUnplayed: () -> Unit,
    onToggleFavorites: () -> Unit,
    onToggleGenre: (String) -> Unit,
    onToggleYear: (Int) -> Unit,
    onToggleTag: (String) -> Unit,
    onToggleOfficialRating: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = modifier.widthIn(max = 540.dp),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(20.dp),
            ) {
                val s = aurefinStrings()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = s.browse.filterTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    AurefinExpressiveIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = s.close,
                        onClick = onDismiss,
                    )
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    FilterSection(title = s.browse.filterWatchStatus) {
                        AurefinExpressiveChip(
                            label = s.browse.libraryUnplayedOnly,
                            selected = filters.unplayedOnly,
                            onClick = onToggleUnplayed,
                        )
                        AurefinExpressiveChip(
                            label = s.browse.libraryFavoritesOnly,
                            selected = filters.favoritesOnly,
                            onClick = onToggleFavorites,
                        )
                    }
                    if (available != null) {
                        if (available.officialRatings.isNotEmpty()) {
                            FilterSection(title = s.browse.filterOfficialRating) {
                                available.officialRatings.forEach { rating ->
                                    AurefinExpressiveChip(
                                        label = rating,
                                        selected = rating in filters.officialRatings,
                                        onClick = { onToggleOfficialRating(rating) },
                                    )
                                }
                            }
                        }
                        if (available.genres.isNotEmpty()) {
                            FilterSection(title = s.browse.filterGenres) {
                                available.genres.forEach { genre ->
                                    AurefinExpressiveChip(
                                        label = genre,
                                        selected = genre in filters.selectedGenres,
                                        onClick = { onToggleGenre(genre) },
                                    )
                                }
                            }
                        }
                        if (available.years.isNotEmpty()) {
                            FilterSection(title = s.browse.filterYears) {
                                available.years.forEach { year ->
                                    AurefinExpressiveChip(
                                        label = year.toString(),
                                        selected = year in filters.selectedYears,
                                        onClick = { onToggleYear(year) },
                                    )
                                }
                            }
                        }
                        if (available.tags.isNotEmpty()) {
                            FilterSection(title = s.browse.filterTags) {
                                available.tags.forEach { tag ->
                                    AurefinExpressiveChip(
                                        label = tag,
                                        selected = tag in filters.selectedTags,
                                        onClick = { onToggleTag(tag) },
                                    )
                                }
                            }
                        }
                        if (available.isEmpty) {
                            Text(
                                text = s.browse.filterNoneAvailable,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    } else if (isLoading) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp),
                        ) {
                            AurefinMorphingLoadingIndicator(size = 28.dp)
                        }
                    } else {
                        Text(
                            text = s.browse.filterUnavailableHint,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    FilledTonalButton(
                        onClick = onClear,
                        enabled = filters.isActive,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(s.browse.libraryClearFilters)
                    }
                    FilledTonalButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(s.browse.done)
                    }
                }
            }
        }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            content()
        }
    }
}

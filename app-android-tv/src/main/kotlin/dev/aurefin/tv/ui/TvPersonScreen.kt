package dev.aurefin.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.designsystem.aurefinStrings
import dev.aurefin.core.image.AurefinPosterImage
import dev.aurefin.feature.person.PersonController
import dev.aurefin.feature.person.PersonMetaKind
import dev.aurefin.feature.person.buildPersonMetaEntries

@Composable
fun TvPersonScreen(
    controller: PersonController,
    onBack: () -> Unit,
    onOpenDetail: (CachedMediaItem) -> Unit,
) {
    val state by controller.state.collectAsState()
    val colors = MaterialTheme.colorScheme
    val strings = aurefinStrings()
    val backRequester = remember { FocusRequester() }

    LaunchedEffect(state.personId) {
        controller.start()
        runCatching { backRequester.requestFocus() }
    }

    val metaEntries = remember(state.detail) {
        val d = state.detail
        buildPersonMetaEntries(
            birthDate = d?.birthDate,
            deathDate = d?.deathDate,
            birthPlace = d?.birthPlace,
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 48.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .focusGroup(),
    ) {
        item(key = "person_hero") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .width(172.dp)
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    if (state.displayImageTag != null) {
                        AurefinPosterImage(
                            serverUrl = state.serverUrl,
                            itemId = state.personId,
                            imageTag = state.displayImageTag,
                            targetWidth = 172.dp,
                            contentDescription = state.displayName,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(56.dp),
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = state.displayName,
                            style = MaterialTheme.typography.displaySmall,
                            color = colors.onBackground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (state.isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.dp,
                            )
                        }
                    }

                    state.displayRole?.let { role ->
                        Text(
                            text = role,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.primary,
                        )
                    }

                    if (metaEntries.isNotEmpty()) {
                        val metaLine = metaEntries.joinToString("  ·  ") { entry ->
                            val label = when (entry.kind) {
                                PersonMetaKind.BIRTH_DATE -> strings.personBirthLabel
                                PersonMetaKind.DEATH_DATE -> strings.personDeathLabel
                                PersonMetaKind.BIRTH_PLACE -> strings.personBirthPlaceLabel
                            }
                            "$label: ${entry.value}"
                        }
                        Text(
                            text = metaLine,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurfaceVariant,
                        )
                    }

                    state.detail?.overview?.takeIf { it.isNotBlank() }?.let { bio ->
                        Text(
                            text = bio,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurface.copy(alpha = 0.9f),
                            maxLines = 6,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    state.errorMessage?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.error,
                        )
                    }

                    Spacer(Modifier.height(6.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.focusGroup(),
                    ) {
                        TvButton(
                            label = strings.back,
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            primary = true,
                            onClick = onBack,
                            modifier = Modifier.focusRequester(backRequester),
                        )
                        if (state.hasFatalError) {
                            TvButton(
                                label = strings.retry,
                                icon = Icons.Rounded.Refresh,
                                onClick = { controller.retry() },
                            )
                        }
                    }
                }
            }
        }

        if (state.works.isNotEmpty()) {
            item(key = "person_works") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "${strings.personKnownFor} (${state.works.size})",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onBackground,
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusGroup()
                            .focusRestorer(),
                    ) {
                        items(state.works, key = { it.id }) { work ->
                            TvPosterCard(
                                serverUrl = state.serverUrl,
                                item = work,
                                onClick = { onOpenDetail(work) },
                            )
                        }
                    }
                }
            }
        }
    }
}

package dev.aurefin.feature.person

import dev.aurefin.core.designsystem.aurefinStrings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil3.compose.LocalPlatformContext
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.designsystem.AurefinExpressiveIconButton
import dev.aurefin.core.designsystem.AurefinMediaBadge
import dev.aurefin.core.designsystem.AurefinMorphingLoadingIndicator
import dev.aurefin.core.designsystem.AurefinMotion
import dev.aurefin.core.designsystem.AurefinMotionRuntime
import dev.aurefin.core.designsystem.AurefinPosterCard
import dev.aurefin.core.designsystem.AurefinVerticalScrollbar
import dev.aurefin.core.designsystem.Text
import dev.aurefin.core.designsystem.aurefinStrings
import dev.aurefin.core.designsystem.computeGridBottomReflowBuffer
import dev.aurefin.core.designsystem.hoverBleed
import dev.aurefin.core.designsystem.smoothDesktopVerticalScroll
import dev.aurefin.core.image.AurefinMemoryProfile
import dev.aurefin.core.image.AurefinPosterImage
import dev.aurefin.core.image.LocalAurefinMemoryProfile
import dev.aurefin.core.image.PosterImageRef
import dev.aurefin.core.image.prefetchPosterImages

/**
 * Person detail page: avatar, name, role badge, vital metadata, biography and a responsive
 * grid of in-library works (movies + series) that navigate to the Detail screen.
 */
@Composable
fun PersonScreen(
    controller: PersonController,
    onBack: () -> Unit,
    onOpenItem: (CachedMediaItem) -> Unit,
    onPrefetchItem: ((CachedMediaItem) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val strings = aurefinStrings()
    val state by controller.state.collectAsState()
    val gridState = rememberLazyGridState()
    val density = LocalDensity.current.density
    val platformContext = LocalPlatformContext.current

    LaunchedEffect(state.serverUrl, state.works, density) {
        prefetchPosterImages(
            context = platformContext,
            serverUrl = state.serverUrl,
            items = state.works.map { PosterImageRef(it.id, it.primaryImageTag) },
            targetWidthDp = 176f,
            density = density,
            maxCount = 48,
        )
    }

    val motionRevision = AurefinMotionRuntime.revision
    val reduceMotion = AurefinMotionRuntime.reduceMotion
    val placementSpec = remember(motionRevision, reduceMotion) {
        if (reduceMotion) null else AurefinMotion.spatialPlacementSpring()
    }
    val fadeInSpec = remember(motionRevision) { AurefinMotion.slowedTween<Float>(200) }
    val fadeOutSpec = remember(motionRevision) { AurefinMotion.slowedTween<Float>(140) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        val isCompact = maxWidth < 720.dp
        val hPad = if (isCompact) 16.dp else 30.dp
        val memoryProfile = LocalAurefinMemoryProfile.current
        val cellWidth = if (isCompact) 142.dp else 168.dp
        val bottomReflowBuffer = computeGridBottomReflowBuffer(
            viewportWidth = (maxWidth - hPad * 2).coerceAtLeast(cellWidth),
            viewportHeight = maxHeight,
            cellWidth = cellWidth,
            rowPitch = if (isCompact) 310.dp else 360.dp,
            maxExtraRows = if (memoryProfile == AurefinMemoryProfile.LOW) 1 else 2,
        )
        Box(modifier = Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.FixedSize(cellWidth),
                contentPadding = PaddingValues(
                    start = hPad,
                    end = hPad + 10.dp,
                    top = 16.dp,
                    bottom = 44.dp + bottomReflowBuffer,
                ),
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.Start),
                verticalArrangement = Arrangement.spacedBy(22.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .hoverBleed(
                        verticalBleed = 12.dp,
                        horizontalBleed = 8.dp,
                        bottomReflowBuffer = bottomReflowBuffer,
                    )
                    .smoothDesktopVerticalScroll(gridState),
            ) {
                item(
                    key = "person_header",
                    span = { GridItemSpan(maxLineSpan) },
                    contentType = "person_header",
                ) {
                    PersonHeader(
                        state = state,
                        isCompact = isCompact,
                        onBack = onBack,
                        birthLabel = strings.personBirthLabel,
                        deathLabel = strings.personDeathLabel,
                        birthPlaceLabel = strings.personBirthPlaceLabel,
                        biographyLabel = strings.personBiography,
                        noBiographyLabel = strings.personNoBiography,
                        knownForLabel = strings.personKnownFor,
                    )
                }

                when {
                    state.hasFatalError -> {
                        item(
                            key = "person_error",
                            span = { GridItemSpan(maxLineSpan) },
                            contentType = "person_status",
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp),
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Text(
                                        text = state.errorMessage.orEmpty(),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                    FilledTonalButton(onClick = controller::retry) {
                                        Text(strings.retry)
                                    }
                                }
                            }
                        }
                    }

                    state.works.isEmpty() && state.isLoading -> {
                        item(
                            key = "person_loading",
                            span = { GridItemSpan(maxLineSpan) },
                            contentType = "person_status",
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(180.dp),
                            ) {
                                AurefinMorphingLoadingIndicator(size = 40.dp)
                            }
                        }
                    }

                    state.works.isEmpty() -> {
                        item(
                            key = "person_empty",
                            span = { GridItemSpan(maxLineSpan) },
                            contentType = "person_status",
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 28.dp),
                            ) {
                                Text(
                                    text = strings.personNoWorks,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    else -> {
                        items(
                            items = state.works,
                            key = { it.id },
                            contentType = { it.itemType },
                        ) { item ->
                            val card = personWorkCardText(item)
                            AurefinPosterCard(
                                title = card.first,
                                subtitle = card.second,
                                progressFraction = item.progressFraction,
                                played = item.played,
                                onClick = { onOpenItem(item) },
                                onHoverIntent = onPrefetchItem?.let { prefetch -> { prefetch(item) } },
                                modifier = Modifier.animateItem(
                                    fadeInSpec = fadeInSpec,
                                    placementSpec = placementSpec,
                                    fadeOutSpec = fadeOutSpec,
                                ),
                            ) {
                                AurefinPosterImage(
                                    serverUrl = state.serverUrl,
                                    itemId = item.id,
                                    imageTag = item.primaryImageTag,
                                    targetWidth = 176.dp,
                                    contentDescription = item.name,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
            }

            AurefinVerticalScrollbar(
                gridState = gridState,
                extraBottomViewport = bottomReflowBuffer,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .padding(vertical = 4.dp, horizontal = 2.dp),
            )
        }
    }
}

@Composable
private fun PersonHeader(
    state: PersonUiState,
    isCompact: Boolean,
    onBack: () -> Unit,
    birthLabel: String,
    deathLabel: String,
    birthPlaceLabel: String,
    biographyLabel: String,
    noBiographyLabel: String,
    knownForLabel: String,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        AurefinExpressiveIconButton(
            icon = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = aurefinStrings().back,
            onClick = onBack,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(if (isCompact) 92.dp else 112.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            ) {
                val imageTag = state.displayImageTag
                if (imageTag != null) {
                    AurefinPosterImage(
                        serverUrl = state.serverUrl,
                        itemId = state.personId,
                        imageTag = imageTag,
                        targetWidth = if (isCompact) 92.dp else 112.dp,
                        contentDescription = state.displayName,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        text = state.displayName.take(1).uppercase(),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = state.displayName,
                    style = if (isCompact) {
                        MaterialTheme.typography.headlineMedium
                    } else {
                        MaterialTheme.typography.headlineLarge
                    },
                    color = MaterialTheme.colorScheme.onSurface,
                )
                state.displayRole?.let { role ->
                    AurefinMediaBadge(text = role, emphasized = true)
                }
                val detail = state.detail
                val meta = buildPersonMetaEntries(
                    birthDate = detail?.birthDate,
                    deathDate = detail?.deathDate,
                    birthPlace = detail?.birthPlace,
                )
                if (meta.isNotEmpty()) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.padding(top = 2.dp),
                    ) {
                        meta.forEach { entry ->
                            val label = when (entry.kind) {
                                PersonMetaKind.BIRTH_DATE -> birthLabel
                                PersonMetaKind.DEATH_DATE -> deathLabel
                                PersonMetaKind.BIRTH_PLACE -> birthPlaceLabel
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = entry.value,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = biographyLabel,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            val overview = state.detail?.overview?.takeIf { it.isNotBlank() }
            Text(
                text = overview ?: noBiographyLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = if (overview != null) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }

        Spacer(Modifier.height(2.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = knownForLabel,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (state.works.isNotEmpty()) {
                Text(
                    text = state.works.size.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

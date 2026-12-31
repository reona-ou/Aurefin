package dev.aurefin.shared

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.aurefin.core.database.CachedLibraryView
import dev.aurefin.core.designsystem.AurefinExpressiveIconButton
import dev.aurefin.core.designsystem.AurefinMotion
import dev.aurefin.core.designsystem.AurefinMotionRuntime
import dev.aurefin.core.designsystem.Text
import dev.aurefin.core.designsystem.aurefinStrings
import dev.aurefin.core.designsystem.expressivePointerHand
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.StateFlow

internal enum class LibraryPickerAnchor {
    BottomBar,
    SideRail,
}

internal fun libraryCollectionIcon(collectionType: String): ImageVector =
    when (collectionType.lowercase()) {
        "movies" -> Icons.Rounded.Movie
        "tvshows" -> Icons.Rounded.Tv
        else -> Icons.Rounded.VideoLibrary
    }

@Composable
internal fun LibraryPickerSheet(
    visible: Boolean,
    librariesFlow: StateFlow<ImmutableList<CachedLibraryView>>,
    selectedLibraryId: String?,
    anchor: LibraryPickerAnchor,
    bottomClearance: Dp = 0.dp,
    startClearance: Dp = 0.dp,
    onSelectLibrary: (CachedLibraryView) -> Unit,
    onDismiss: () -> Unit,
) {
    val motionRevision = AurefinMotionRuntime.revision
    val progress = remember { Animatable(if (visible) 1f else 0f) }
    LaunchedEffect(visible, motionRevision) {
        if (visible) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = AurefinMotion.slowedTween(
                    durationMillis = 190,
                    easing = AurefinMotion.Curves.EmphasizedDecelerate,
                ),
            )
        } else {
            progress.animateTo(
                targetValue = 0f,
                animationSpec = AurefinMotion.slowedTween(
                    durationMillis = 140,
                    easing = AurefinMotion.Curves.EmphasizedAccelerate,
                ),
            )
        }
    }

    if (!visible && progress.value <= 0.001f) return

    val strings = aurefinStrings()
    val libraries by librariesFlow.collectAsState()
    val scrimColor = MaterialTheme.colorScheme.scrim

    val contentAlignment = when (anchor) {
        LibraryPickerAnchor.BottomBar -> Alignment.BottomCenter
        LibraryPickerAnchor.SideRail -> Alignment.CenterStart
    }
    val containerModifier = when (anchor) {
        LibraryPickerAnchor.BottomBar -> Modifier.padding(
            start = 16.dp,
            end = 16.dp,
            top = 24.dp,
            bottom = bottomClearance + 12.dp,
        )
        LibraryPickerAnchor.SideRail -> Modifier.padding(
            start = startClearance + 12.dp,
            end = 24.dp,
            top = 16.dp,
            bottom = 16.dp,
        )
    }

    Box(
        contentAlignment = contentAlignment,
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                val p = progress.value.coerceIn(0f, 1f)
                if (p > 0.001f) {
                    drawRect(color = scrimColor.copy(alpha = 0.52f * p))
                }
            }
            .then(
                if (visible) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    )
                } else {
                    Modifier
                },
            )
            .then(containerModifier),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.42f),
            ),
            shadowElevation = 0.dp,
            modifier = Modifier
                .widthIn(max = if (anchor == LibraryPickerAnchor.SideRail) 340.dp else 420.dp)
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .graphicsLayer {
                    val p = progress.value.coerceIn(0f, 1f)
                    alpha = p
                    val s = 0.96f + 0.04f * p
                    scaleX = s
                    scaleY = s
                    val travelPx = 16.dp.toPx() * (1f - p)
                    when (anchor) {
                        LibraryPickerAnchor.BottomBar -> {
                            transformOrigin = TransformOrigin(0.5f, 1f)
                            translationY = travelPx
                            translationX = 0f
                        }
                        LibraryPickerAnchor.SideRail -> {
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            translationX = -travelPx
                            translationY = 0f
                        }
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {},
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(20.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VideoLibrary,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Text(
                            text = strings.libraryPickerTitle,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    AurefinExpressiveIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = strings.close,
                        onClick = onDismiss,
                        size = 34.dp,
                    )
                }

                if (libraries.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                    ) {
                        Text(
                            text = strings.libraryPickerEmpty,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        libraries.forEach { lib ->
                            val isSelected = lib.id == selectedLibraryId
                            val containerColor = if (isSelected) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            }
                            val contentColor = if (isSelected) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                            val iconBadgeColor = if (isSelected) {
                                MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.12f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(containerColor)
                                    .expressivePointerHand()
                                    .clickable { onSelectLibrary(lib) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(iconBadgeColor),
                                ) {
                                    Icon(
                                        imageVector = libraryCollectionIcon(lib.collectionType),
                                        contentDescription = null,
                                        tint = contentColor,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Text(
                                    text = lib.name,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    ),
                                    color = contentColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = contentColor,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

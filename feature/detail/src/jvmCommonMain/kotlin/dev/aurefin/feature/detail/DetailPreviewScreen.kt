package dev.aurefin.feature.detail

import dev.aurefin.core.designsystem.aurefinStrings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import dev.aurefin.core.designsystem.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.designsystem.AurefinMediaBadge
import dev.aurefin.core.designsystem.AurefinMorphingButton
import dev.aurefin.core.image.AurefinBackdropImage
import dev.aurefin.core.image.AurefinPosterImage

/**
 * Phase 1 Detail preview screen.
 * Phase 2 upgrades this to full DetailScreen with episode/season list and stream selector.
 */
@Composable
fun DetailPreviewScreen(
    serverUrl: String,
    item: CachedMediaItem,
    onBack: () -> Unit,
    onPlay: (CachedMediaItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val surfaceColor = MaterialTheme.colorScheme.surface
    val verticalScrim = remember(surfaceColor) {
        Brush.verticalGradient(
            0.0f to surfaceColor.copy(alpha = 0.25f),
            0.65f to surfaceColor.copy(alpha = 0.72f),
            1.0f to surfaceColor,
        )
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(surfaceColor),
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(340.dp)) {
            AurefinBackdropImage(
                serverUrl = serverUrl,
                itemId = item.backdropItemId ?: item.id,
                imageTag = item.backdropImageTag,
                fallbackPrimaryItemId = item.id,
                fallbackPrimaryTag = item.primaryImageTag,
                targetWidth = 1280.dp,
                contentDescription = item.name,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(verticalScrim),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(28.dp),
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)),
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = aurefinStrings().back)
            }

            Spacer(Modifier.height(110.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(28.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Box(
                    modifier = Modifier
                        .width(196.dp)
                        .height(294.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                ) {
                    AurefinPosterImage(
                        serverUrl = serverUrl,
                        itemId = item.id,
                        imageTag = item.primaryImageTag,
                        targetWidth = 196.dp,
                        contentDescription = item.name,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AurefinMediaBadge(text = item.itemType)
                        item.productionYear?.let { AurefinMediaBadge(text = it.toString()) }
                        item.officialRating?.let { AurefinMediaBadge(text = it) }
                        item.communityRating?.let {
                            AurefinMediaBadge(text = "★ ${String.format("%.1f", it)}", emphasized = true)
                        }
                    }

                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AurefinMorphingButton(
                            text = if (item.progressFraction > 0.01f) aurefinStrings().detailResume else aurefinStrings().detailPlay,
                            icon = Icons.Rounded.PlayArrow,
                            onClick = { onPlay(item) },
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Text(
                            text = aurefinStrings().detail.previewHint,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                }
            }
        }
    }
}

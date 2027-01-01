package dev.aurefin.feature.detail

import dev.aurefin.core.designsystem.aurefinStrings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.aurefin.core.designsystem.AurefinExpressiveIconButton
import dev.aurefin.core.designsystem.AurefinMorphingLoadingIndicator
import dev.aurefin.core.designsystem.Text
import dev.aurefin.core.designsystem.requestTouchKeyboardOnFocus

/**
 * Detail screen playlist dialog: create a new playlist containing the item, add it to an
 * existing playlist, or remove it from playlists it already belongs to.
 */
@Composable
internal fun PlaylistActionDialog(
    state: PlaylistActionUiState,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
    onCreate: (String) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        PlaylistActionPanel(
            state = state,
            onAdd = onAdd,
            onRemove = onRemove,
            onCreate = onCreate,
            onRetry = onRetry,
            onDismiss = onDismiss,
        )
    }
}

/** Dialog body separated so headless render tests can compose it without a platform window. */
@Composable
internal fun PlaylistActionPanel(
    state: PlaylistActionUiState,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
    onCreate: (String) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var newName by remember { mutableStateOf("") }
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = modifier.widthIn(max = 480.dp),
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
                    Text(
                        text = aurefinStrings().detail.playlistDialogTitle,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    AurefinExpressiveIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = aurefinStrings().close,
                        onClick = onDismiss,
                    )
                }

                state.message?.let { message ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
                if (state.errorMessage != null && state.playlists.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                    ) {
                        Text(
                            text = state.errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = { Text(aurefinStrings().detail.newPlaylistPlaceholder) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .requestTouchKeyboardOnFocus(),
                    )
                    FilledTonalButton(
                        onClick = {
                            val name = newName.trim()
                            if (name.isNotEmpty()) {
                                onCreate(name)
                                newName = ""
                            }
                        },
                        enabled = newName.isNotBlank() && !state.isCreating,
                    ) {
                        Text(if (state.isCreating) aurefinStrings().detail.creating else aurefinStrings().detail.createAndAdd)
                    }
                }

                when {
                    state.isLoading && state.playlists.isEmpty() -> {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                        ) {
                            AurefinMorphingLoadingIndicator(size = 32.dp)
                        }
                    }

                    state.playlists.isEmpty() && state.loaded -> {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 16.dp),
                        ) {
                            Text(
                                text = state.errorMessage ?: aurefinStrings().detail.noPlaylistsHint,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (state.errorMessage != null) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                            if (state.errorMessage != null) {
                                FilledTonalButton(onClick = onRetry) {
                                    Text(aurefinStrings().retry)
                                }
                            }
                        }
                    }

                    else -> {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.heightIn(max = 300.dp),
                        ) {
                            items(
                                items = state.playlists,
                                key = { it.id },
                            ) { playlist ->
                                val contains = state.contains(playlist.id)
                                val busy = state.busyPlaylistId == playlist.id
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = playlist.name,
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        playlist.itemCount?.let { count ->
                                            Text(
                                                text = aurefinStrings().detail.itemCountFormat.format(count),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    when {
                                        busy -> AurefinMorphingLoadingIndicator(size = 22.dp)
                                        contains -> FilledTonalButton(onClick = { onRemove(playlist.id) }) {
                                            Text(aurefinStrings().detail.remove)
                                        }
                                        else -> FilledTonalButton(onClick = { onAdd(playlist.id) }) {
                                            Text(aurefinStrings().detail.add)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
}

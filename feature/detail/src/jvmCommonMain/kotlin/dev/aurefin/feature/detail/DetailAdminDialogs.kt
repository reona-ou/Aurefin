package dev.aurefin.feature.detail

import dev.aurefin.core.designsystem.aurefinStrings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.aurefin.core.designsystem.Text
import dev.aurefin.core.jellyfin.JellyfinMetadataPatch
import dev.aurefin.core.jellyfin.JellyfinMetadataRefreshMode

@Composable
internal fun RefreshMetadataDialog(
    itemTitle: String,
    isBusy: Boolean,
    errorMessage: String?,
    onSelectMode: (JellyfinMetadataRefreshMode) -> Unit,
    onDismiss: () -> Unit,
) {
    AdminDialogShell(onDismiss = onDismiss) {
        Text(
            text = aurefinStrings().detail.refreshMetadataTitleFormat.format(itemTitle),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = aurefinStrings().detail.refreshMetadataSubtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            JellyfinMetadataRefreshMode.entries.forEach { mode ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(enabled = !isBusy) { onSelectMode(mode) },
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Text(
                            text = mode.displayLabel,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = mode.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        errorMessage?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.fillMaxWidth(),
        ) {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(text = aurefinStrings().cancel)
            }
        }
    }
}

@Composable
internal fun EditMetadataDialog(
    initialName: String,
    initialOriginalTitle: String,
    initialOverview: String,
    initialYear: Int?,
    initialOfficialRating: String,
    initialTags: List<String>,
    isBusy: Boolean,
    errorMessage: String?,
    onSave: (JellyfinMetadataPatch) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var originalTitle by remember(initialOriginalTitle) { mutableStateOf(initialOriginalTitle) }
    var overview by remember(initialOverview) { mutableStateOf(initialOverview) }
    var yearText by remember(initialYear) { mutableStateOf(initialYear?.toString().orEmpty()) }
    var officialRating by remember(initialOfficialRating) { mutableStateOf(initialOfficialRating) }
    var tagsText by remember(initialTags) { mutableStateOf(initialTags.joinToString(", ")) }

    AdminDialogShell(onDismiss = onDismiss) {
        Text(
            text = aurefinStrings().detail.editMetadataTitle,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = aurefinStrings().detail.editMetadataSubtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(text = aurefinStrings().detail.fieldTitle) },
                singleLine = true,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = originalTitle,
                onValueChange = { originalTitle = it },
                label = { Text(text = aurefinStrings().detail.fieldOriginalTitle) },
                singleLine = true,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = overview,
                onValueChange = { overview = it },
                label = { Text(text = aurefinStrings().detail.fieldOverview) },
                minLines = 3,
                maxLines = 5,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = yearText,
                    onValueChange = { raw ->
                        if (raw.length <= 4 && raw.all { it.isDigit() }) yearText = raw
                    },
                    label = { Text(text = aurefinStrings().detail.fieldYear) },
                    singleLine = true,
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = officialRating,
                    onValueChange = { officialRating = it },
                    label = { Text(text = aurefinStrings().detail.fieldOfficialRating) },
                    singleLine = true,
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f),
                )
            }
            OutlinedTextField(
                value = tagsText,
                onValueChange = { tagsText = it },
                label = { Text(text = aurefinStrings().detail.fieldTagsComma) },
                singleLine = true,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        errorMessage?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.fillMaxWidth(),
        ) {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(text = aurefinStrings().cancel)
            }
            Spacer(Modifier.padding(horizontal = 4.dp))
            Button(
                enabled = !isBusy && name.isNotBlank(),
                onClick = {
                    val parsedYear = yearText.toIntOrNull()
                    val parsedTags = tagsText.split(',', '，')
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    val patch = JellyfinMetadataPatch(
                        name = name.trim().takeIf { it != initialName },
                        originalTitle = originalTitle.trim().takeIf { it != initialOriginalTitle },
                        overview = overview.trim().takeIf { it != initialOverview },
                        productionYear = parsedYear.takeIf { it != initialYear },
                        officialRating = officialRating.trim().takeIf { it != initialOfficialRating },
                        tags = parsedTags.takeIf { it != initialTags },
                    )
                    onSave(patch)
                },
            ) {
                Text(text = if (isBusy) aurefinStrings().detail.saving else aurefinStrings().detail.save)
            }
        }
    }
}

@Composable
internal fun DeleteItemConfirmDialog(
    itemTitle: String,
    isBusy: Boolean,
    errorMessage: String?,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    AdminDialogShell(onDismiss = onDismiss) {
        Text(
            text = aurefinStrings().detail.deleteConfirmTitle,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.error,
        )
        Text(
            text = aurefinStrings().detail.deleteConfirmBodyFormat.format(itemTitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        errorMessage?.let { msg ->
            Text(
                text = msg,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Spacer(Modifier.weight(1f))
            OutlinedButton(onClick = onDismiss, enabled = !isBusy) {
                Text(text = aurefinStrings().cancel)
            }
            Button(
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                onClick = onConfirmDelete,
            ) {
                Text(text = if (isBusy) aurefinStrings().detail.deleting else aurefinStrings().detail.deleteConfirmButton)
            }
        }
    }
}

@Composable
private fun AdminDialogShell(
    onDismiss: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.56f))
            .clickable(onClick = onDismiss)
            .padding(24.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
            shadowElevation = 12.dp,
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .clickable(enabled = false) {},
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(24.dp),
            ) {
                content()
            }
        }
    }
}

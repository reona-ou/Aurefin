package dev.aurefin.feature.detail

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
            text = "刷新元数据 · $itemTitle",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "选择刷新策略，任务将在 Jellyfin 服务端后台执行。",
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
                Text(text = "取消")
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
            text = "编辑元数据",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "仅提交发生修改的字段，其余服务器字段保持原样。",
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
                label = { Text(text = "标题") },
                singleLine = true,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = originalTitle,
                onValueChange = { originalTitle = it },
                label = { Text(text = "原名") },
                singleLine = true,
                enabled = !isBusy,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = overview,
                onValueChange = { overview = it },
                label = { Text(text = "简介") },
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
                    label = { Text(text = "年份") },
                    singleLine = true,
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = officialRating,
                    onValueChange = { officialRating = it },
                    label = { Text(text = "分级") },
                    singleLine = true,
                    enabled = !isBusy,
                    modifier = Modifier.weight(1f),
                )
            }
            OutlinedTextField(
                value = tagsText,
                onValueChange = { tagsText = it },
                label = { Text(text = "标签（逗号分隔）") },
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
                Text(text = "取消")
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
                Text(text = if (isBusy) "保存中..." else "保存")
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
            text = "确认删除条目？",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.error,
        )
        Text(
            text = "即将从 Jellyfin 媒体库永久删除「$itemTitle」。此操作不可撤销，请再次确认。",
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
                Text(text = "取消")
            }
            Button(
                enabled = !isBusy,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                ),
                onClick = onConfirmDelete,
            ) {
                Text(text = if (isBusy) "删除中..." else "确认删除")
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

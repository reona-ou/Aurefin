package dev.aurefin.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.aurefin.core.database.CachedLibraryView
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.designsystem.AurefinStrings
import dev.aurefin.core.image.AurefinBackdropImage
import dev.aurefin.core.image.AurefinPosterImage
import java.util.Locale

/**
 * Pure D-Pad 10-foot button:
 * - Zero hover/drag `pointerInput` coroutines, zero `Modifier.blur()`.
 * - 2.5dp high-contrast focus border + subtle `graphicsLayer` scale.
 */
@Composable
fun TvButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = false,
    enabled: Boolean = true,
    compact: Boolean = false,
    dense: Boolean = false,
    contentDescription: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(14.dp)

    val containerColor = when {
        !enabled -> colors.surfaceContainerHigh.copy(alpha = 0.5f)
        primary && isFocused -> colors.primary
        primary -> colors.primaryContainer
        isFocused -> colors.secondaryContainer
        else -> colors.surfaceContainerHigh
    }
    val contentColor = when {
        !enabled -> colors.onSurface.copy(alpha = 0.38f)
        primary && isFocused -> colors.onPrimary
        primary -> colors.onPrimaryContainer
        isFocused -> colors.onSecondaryContainer
        else -> colors.onSurface
    }
    val border = if (isFocused) {
        BorderStroke(2.5.dp, if (primary) colors.onPrimary else colors.primary)
    } else {
        BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.35f))
    }

    Surface(
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        border = border,
        modifier = modifier
            .graphicsLayer {
                val scale = if (isFocused) 1.05f else 1f
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = when {
                    dense && label.isEmpty() -> 9.dp
                    dense -> 9.dp
                    compact -> 12.dp
                    else -> 20.dp
                },
                vertical = when {
                    dense -> 8.dp
                    compact -> 10.dp
                    else -> 12.dp
                },
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (dense) 4.dp else if (compact) 6.dp else 8.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = if (label.isEmpty()) contentDescription else null,
                    modifier = Modifier.size(if (dense) 16.dp else if (compact) 18.dp else 20.dp),
                )
            }
            if (label.isNotEmpty()) {
                Text(
                    text = label,
                    style = if (dense) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Pure D-Pad selectable chip for filters, sort orders, seasons, and settings choices.
 */
@Composable
fun TvChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)

    val containerColor = when {
        isFocused -> colors.primaryContainer
        selected -> colors.secondaryContainer
        else -> colors.surfaceContainerHigh
    }
    val contentColor = when {
        isFocused -> colors.onPrimaryContainer
        selected -> colors.onSecondaryContainer
        else -> colors.onSurfaceVariant
    }

    Surface(
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        border = if (isFocused) {
            BorderStroke(2.5.dp, colors.primary)
        } else if (selected) {
            BorderStroke(1.dp, colors.primary.copy(alpha = 0.55f))
        } else {
            BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.25f))
        },
        modifier = modifier
            .graphicsLayer {
                val scale = if (isFocused) 1.05f else 1f
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * TV-safe text input field that avoids automatic IME pop-up on D-Pad focus.
 *
 * At rest, this renders as a normal focusable card so D-Pad navigation moves across it freely.
 * Pressing DPAD_CENTER / ENTER switches into edit mode, focuses the inner [BasicTextField],
 * and opens the soft keyboard. Pressing Done or Back exits edit mode and returns focus to the card.
 */
@Composable
fun TvEditableField(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    isPassword: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    focusRequester: FocusRequester? = null,
    nextFocusUp: FocusRequester? = null,
    nextFocusDown: FocusRequester? = null,
    onDone: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    var isEditing by remember { mutableStateOf(false) }
    var wasEditing by remember { mutableStateOf(false) }
    var hasFocusedInput by remember { mutableStateOf(false) }
    val cardFocusRequester = focusRequester ?: remember { FocusRequester() }
    val inputFocusRequester = remember { FocusRequester() }
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val keyboardController = LocalSoftwareKeyboardController.current
    val shape = RoundedCornerShape(14.dp)
    val imeVisible = WindowInsets.isImeVisible
    var imeShownWhileEditing by remember { mutableStateOf(false) }

    fun exitEditMode() {
        isEditing = false
        hasFocusedInput = false
        keyboardController?.hide()
    }

    LaunchedEffect(isEditing, imeVisible) {
        if (isEditing) {
            if (imeVisible) {
                imeShownWhileEditing = true
            } else if (imeShownWhileEditing) {
                // 系统输入法（如电视端搜狗输入法）会先消费 BACK 键收起键盘，应用收不到 Back 事件；
                // 监听 IME 由可见变为隐藏并同步退出编辑态，避免后续 DPAD_DOWN 被编辑态吞掉。
                imeShownWhileEditing = false
                exitEditMode()
                runCatching { cardFocusRequester.requestFocus() }
            }
        } else {
            imeShownWhileEditing = false
        }
    }

    LaunchedEffect(isEditing) {
        if (isEditing) {
            wasEditing = true
            hasFocusedInput = false
            // BasicTextField attaches its focus node in a subsequent frame; requesting focus
            // before attachment leaves the content tree unfocused, so Android falls back to the
            // first rail item (HOME) and resets the current destination.
            for (attempt in 0..3) {
                withFrameNanos {}
                if (runCatching { inputFocusRequester.requestFocus() }.isSuccess) break
            }
            keyboardController?.show()
        } else {
            hasFocusedInput = false
            keyboardController?.hide()
            if (wasEditing) {
                wasEditing = false
                for (attempt in 0..3) {
                    withFrameNanos {}
                    if (runCatching { cardFocusRequester.requestFocus() }.isSuccess) break
                }
            }
        }
    }

    BackHandler(enabled = isEditing) {
        exitEditMode()
        runCatching { cardFocusRequester.requestFocus() }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = colors.onSurfaceVariant,
        )

        // Keep a single persistent focusable Surface across the rest/edit transition so focus
        // never drops to the root (which would land on the HOME rail and reset the destination).
        Surface(
            shape = shape,
            color = if (isFocused || isEditing) colors.surfaceContainerHighest else colors.surfaceContainerHigh,
            border = if (isFocused || isEditing) {
                BorderStroke(2.5.dp, colors.primary)
            } else {
                BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.4f))
            },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(cardFocusRequester)
                .focusProperties {
                    if (nextFocusUp != null) up = nextFocusUp
                    if (nextFocusDown != null) down = nextFocusDown
                }
                .clip(shape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = { if (!isEditing) isEditing = true },
                ),
        ) {
            if (isEditing) {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    visualTransformation = if (isPassword) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = keyboardType,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            exitEditMode()
                            runCatching { cardFocusRequester.requestFocus() }
                            onDone?.invoke()
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .focusRequester(inputFocusRequester)
                        .onFocusChanged { state ->
                            if (state.isFocused) {
                                hasFocusedInput = true
                            } else if (hasFocusedInput && isEditing) {
                                exitEditMode()
                            }
                        }
                        .onPreviewKeyEvent { keyEvent ->
                            when (keyEvent.key) {
                                Key.Back, Key.Escape -> {
                                    if (keyEvent.type == KeyEventType.KeyDown) {
                                        exitEditMode()
                                        runCatching { cardFocusRequester.requestFocus() }
                                    }
                                    true
                                }
                                Key.DirectionUp, Key.DirectionDown -> {
                                    // Consume unbound vertical D-Pad keys while editing so focus does not
                                    // leak to sibling fields or append stray characters while IME is active.
                                    true
                                }
                                else -> false
                            }
                        },
                )
            } else {
                val displayText = when {
                    value.isBlank() -> placeholder
                    isPassword -> "•".repeat(value.length.coerceAtMost(24))
                    else -> value
                }
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = displayText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (value.isBlank()) colors.onSurfaceVariant.copy(alpha = 0.65f) else colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(12.dp))
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        tint = if (isFocused) colors.primary else colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

/**
 * 2:3 vertical poster card for Home shelves, Library grids, and Similar items.
 */
@Composable
fun TvPosterCard(
    serverUrl: String,
    item: CachedMediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp = 148.dp,
    onFocused: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val posterShape = RoundedCornerShape(14.dp)

    Column(
        modifier = modifier
            .width(cardWidth)
            .graphicsLayer {
                val scale = if (isFocused) 1.05f else 1f
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { if (it.isFocused) onFocused?.invoke() }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(posterShape)
                .background(colors.surfaceContainerHigh)
                .then(
                    if (isFocused) {
                        Modifier.border(3.dp, colors.primary, posterShape)
                    } else {
                        Modifier.border(1.dp, colors.outlineVariant.copy(alpha = 0.2f), posterShape)
                    },
                ),
        ) {
            AurefinPosterImage(
                serverUrl = serverUrl,
                itemId = item.id,
                imageTag = item.primaryImageTag,
                targetWidth = cardWidth,
                contentDescription = item.name,
                modifier = Modifier.fillMaxSize(),
            )

            if (item.played) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(22.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(colors.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = colors.onPrimary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }

            if (item.progressFraction > 0.01f && !item.played) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Color.Black.copy(alpha = 0.55f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(item.progressFraction)
                            .background(colors.primary),
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.labelLarge,
                color = if (isFocused) colors.onBackground else colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = buildList {
                item.productionYear?.let { add(it.toString()) }
                item.communityRating?.let { add("★ ${String.format(Locale.US, "%.1f", it)}") }
            }.joinToString(" · ")
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * 16:9 landscape card for Continue Watching & Next Up rows.
 */
@Composable
fun TvLandscapeCard(
    serverUrl: String,
    item: CachedMediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp = 264.dp,
    onFocused: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val cardShape = RoundedCornerShape(14.dp)

    val title = item.seriesName?.takeIf { it.isNotBlank() } ?: item.name
    val epTag = formatTvEpisodeCode(item.seasonNumber, item.episodeNumber)
    val subtitle = when {
        item.seriesName != null && epTag.isNotEmpty() -> "$epTag · ${item.name}"
        item.seriesName != null -> item.name
        item.productionYear != null -> item.productionYear.toString()
        else -> ""
    }

    Column(
        modifier = modifier
            .width(cardWidth)
            .graphicsLayer {
                val scale = if (isFocused) 1.05f else 1f
                scaleX = scale
                scaleY = scale
            }
            .onFocusChanged { if (it.isFocused) onFocused?.invoke() }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .clip(cardShape)
                .background(colors.surfaceContainerHigh)
                .then(
                    if (isFocused) {
                        Modifier.border(3.dp, colors.primary, cardShape)
                    } else {
                        Modifier.border(1.dp, colors.outlineVariant.copy(alpha = 0.2f), cardShape)
                    },
                ),
        ) {
            AurefinBackdropImage(
                serverUrl = serverUrl,
                itemId = item.backdropItemId ?: item.id,
                imageTag = item.backdropImageTag,
                fallbackPrimaryItemId = item.id,
                fallbackPrimaryTag = item.primaryImageTag,
                targetWidth = cardWidth,
                contentDescription = title,
                modifier = Modifier.fillMaxSize(),
            )

            if (item.progressFraction > 0.01f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(Color.Black.copy(alpha = 0.6f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(item.progressFraction)
                            .background(colors.primary),
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (isFocused) colors.onBackground else colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * 16:9 entry card for Jellyfin user libraries on Home.
 */
@Composable
fun TvLibraryCard(
    serverUrl: String,
    library: CachedLibraryView,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp = 224.dp,
    onFocused: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val cardShape = RoundedCornerShape(16.dp)

    Box(
        modifier = modifier
            .width(cardWidth)
            .aspectRatio(16f / 9f)
            .graphicsLayer {
                val scale = if (isFocused) 1.05f else 1f
                scaleX = scale
                scaleY = scale
            }
            .clip(cardShape)
            .background(colors.surfaceContainerHigh)
            .then(
                if (isFocused) {
                    Modifier.border(3.dp, colors.primary, cardShape)
                } else {
                    Modifier.border(1.dp, colors.outlineVariant.copy(alpha = 0.25f), cardShape)
                },
            )
            .onFocusChanged { if (it.isFocused) onFocused?.invoke() }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        AurefinBackdropImage(
            serverUrl = serverUrl,
            itemId = library.id,
            imageTag = null,
            fallbackPrimaryItemId = library.id,
            fallbackPrimaryTag = library.imageTag,
            targetWidth = cardWidth,
            contentDescription = library.name,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                    ),
                ),
        )
        Text(
            text = library.name,
            style = MaterialTheme.typography.titleMedium,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(14.dp),
        )
    }
}

/**
 * Deterministic LEFT-key bridge from the leftmost content column/item back to the fixed left rail.
 * Combines `focusProperties { left = ... }` with an explicit KeyDown preview guard so
 * `LazyVerticalGrid` / `focusGroup` spatial search never misroutes LEFT to an upper filter row.
 */
fun Modifier.tvBridgeLeftToRail(railRequester: FocusRequester): Modifier = this
    .focusProperties { left = railRequester }
    .onPreviewKeyEvent { ev ->
        if (ev.type == KeyEventType.KeyDown && ev.key == Key.DirectionLeft) {
            runCatching { railRequester.requestFocus() }
            true
        } else {
            false
        }
    }

internal fun formatTvEpisodeCode(season: Int?, episode: Int?): String = when {
    season != null && episode != null -> "S${season.toString().padStart(2, '0')}E${episode.toString().padStart(2, '0')}"
    episode != null -> "E${episode.toString().padStart(2, '0')}"
    else -> ""
}

internal fun formatTvRuntime(runtimeTicks: Long): String? {
    if (runtimeTicks <= 0L) return null
    val totalMinutes = (runtimeTicks / 600_000_000L).toInt()
    if (totalMinutes <= 0) return null
    val hours = totalMinutes / 60
    val mins = totalMinutes % 60
    return if (hours > 0) "${hours}h ${mins}m" else "${mins}m"
}

private val TV_OVERVIEW_LINE_BREAK_REGEX = Regex("[\\r\\n]+")
private val TV_OVERVIEW_MULTI_SPACE_REGEX = Regex(" {2,}")

/**
 * Collapses server paragraph line breaks (`\r\n` / `\n\n`) into single spaces so `maxLines`
 * truncation never lands on an empty line and renders an orphaned `…` line.
 */
internal fun AurefinStrings.tvPick(zh: String, en: String, ja: String): String = when (close) {
    "Close" -> en
    "閉じる" -> ja
    else -> zh
}

internal fun normalizeTvOverview(raw: String): String =
    raw.replace(TV_OVERVIEW_LINE_BREAK_REGEX, " ")
        .replace(TV_OVERVIEW_MULTI_SPACE_REGEX, " ")
        .trim()

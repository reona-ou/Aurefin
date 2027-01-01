package dev.aurefin.feature.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.util.lerp
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.database.PlayerPreferences
import dev.aurefin.core.designsystem.AppLanguage
import dev.aurefin.core.designsystem.AppearanceMode
import dev.aurefin.core.designsystem.AurefinAnimatedSurface
import dev.aurefin.core.designsystem.AurefinStrings
import dev.aurefin.core.designsystem.aurefinStrings
import dev.aurefin.core.designsystem.localizedLabel
import dev.aurefin.core.designsystem.AurefinExpressiveChip
import dev.aurefin.core.designsystem.AurefinExpressiveIconButton
import dev.aurefin.core.designsystem.AurefinFloatingToolbar
import dev.aurefin.core.designsystem.AurefinFonts
import dev.aurefin.core.designsystem.AurefinJellyfishLogo
import dev.aurefin.core.designsystem.AurefinMediaBadge
import dev.aurefin.core.designsystem.AurefinMorphingButton
import dev.aurefin.core.designsystem.AurefinMotion
import dev.aurefin.core.designsystem.AurefinMotionRuntime
import dev.aurefin.core.designsystem.LocalInputMode
import dev.aurefin.core.designsystem.AurefinVerticalScrollbar
import dev.aurefin.core.designsystem.Text
import dev.aurefin.core.designsystem.TouchModePreference
import dev.aurefin.core.designsystem.drawInsetRoundedBorder
import dev.aurefin.core.designsystem.drawRoundedFill
import dev.aurefin.core.designsystem.expressiveInteractiveScale
import dev.aurefin.core.designsystem.expressivePointerHand
import dev.aurefin.core.designsystem.rememberMinDurationPressed
import dev.aurefin.core.designsystem.rememberMouseOnlyHoverState
import dev.aurefin.core.designsystem.requestTouchKeyboardOnFocus
import dev.aurefin.core.designsystem.smoothDesktopVerticalScroll
import dev.aurefin.core.jellyfin.AddressProbeResult
import dev.aurefin.core.jellyfin.ServerAddressEntry
import dev.aurefin.core.jellyfin.ServerAddressManager
import dev.aurefin.core.jellyfin.ServerConnectionState
import dev.aurefin.core.jellyfin.ServerConnectionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class SettingsSection(
    val label: String,
    val icon: ImageVector,
) {
    GENERAL("通用", Icons.Rounded.Tune),
    PLAYBACK("播放", Icons.Rounded.PlayArrow),
    SERVER("服务器", Icons.Rounded.Dns),
    ABOUT("关于", Icons.Rounded.Info);

    fun localizedLabel(s: AurefinStrings): String = when (this) {
        GENERAL -> s.settingsTabGeneral
        PLAYBACK -> s.settingsTabPlayback
        SERVER -> s.settingsTabServer
        ABOUT -> s.settingsTabAbout
    }
}

private val SettingsContentMaxWidth = 880.dp

/**
 * Full-page Material 3 Expressive Settings screen (General / Playback / About & Online Update),
 * aligned with [HomeScreen] and [LibraryScreen] layout, typography, toolbar, and scrollbars.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AurefinSettingsScreen(
    localStore: AurefinLocalStore,
    appearanceMode: AppearanceMode,
    onAppearanceModeChange: (AppearanceMode) -> Unit,
    updateChecker: AppUpdateController,
    railExpanded: Boolean = true,
    onRailExpandedChange: (Boolean) -> Unit = {},
    updateResult: UpdateCheckResult?,
    isChecking: Boolean,
    runtimeInfo: SettingsRuntimeInfo,
    onCheckNow: () -> Unit,
    modifier: Modifier = Modifier,
    onExitForUpdate: () -> Unit = {},
    appLanguage: AppLanguage = AppLanguage.ZH_CN,
    onAppLanguageChange: (AppLanguage) -> Unit = {},
    touchModePreference: TouchModePreference = TouchModePreference.SYSTEM,
    onTouchModePreferenceChange: (TouchModePreference) -> Unit = {},
    showTouchModeSetting: Boolean = true,
    serverAddressManager: ServerAddressManager? = null,
    isAdministrator: Boolean = false,
    onTriggerLibraryScan: (suspend () -> Result<Unit>)? = null,
    onSignOut: (() -> Unit)? = null,
    initialSection: SettingsSection = SettingsSection.GENERAL,
) {
    val scope = rememberCoroutineScope()
    val strings = aurefinStrings()
    var activeSection by remember { mutableStateOf(initialSection) }
    var isDownloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }
    var downloadedArtifact by remember { mutableStateOf<DownloadedUpdateArtifact?>(null) }
    var actionError by remember { mutableStateOf<String?>(null) }

    var playerPrefs by remember { mutableStateOf<PlayerPreferences?>(null) }
    LaunchedEffect(localStore) {
        playerPrefs = runCatching { localStore.loadPlayerPreferences() }.getOrDefault(PlayerPreferences())
    }
    val updatePlayerPrefs: (PlayerPreferences) -> Unit = { next ->
        playerPrefs = next
        scope.launch {
            runCatching { localStore.savePlayerPreferences(next) }
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        val isCompact = maxWidth < 680.dp
        val hPad = if (isCompact) 16.dp else 28.dp
        val toolbarScrollState = rememberScrollState()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = hPad, vertical = 20.dp),
        ) {
            // Header aligned with HomeScreen / LibraryScreen
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = strings.settingsTitle,
                            style = if (isCompact) {
                                MaterialTheme.typography.headlineMedium
                            } else {
                                MaterialTheme.typography.headlineLarge
                            },
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        AurefinMediaBadge(text = "v${runtimeInfo.appVersion}", emphasized = true)
                        AurefinMediaBadge(text = runtimeInfo.platformArch)
                    }
                    Text(
                        text = strings.settingsSubtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // Section switcher reusing LibraryScreen's floating pill toolbar + horizontal scroll on compact widths
            Box(
                modifier = if (isCompact) {
                    Modifier.fillMaxWidth().horizontalScroll(toolbarScrollState)
                } else {
                    Modifier
                },
            ) {
                AurefinFloatingToolbar {
                    SettingsSection.entries.forEach { section ->
                        AurefinExpressiveChip(
                            label = section.localizedLabel(strings),
                            icon = section.icon,
                            selected = activeSection == section,
                            onClick = { activeSection = section },
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                AnimatedContent(
                    targetState = activeSection,
                    transitionSpec = {
                        if (AurefinMotionRuntime.reduceMotion) {
                            return@AnimatedContent AurefinMotion.immersiveFadeTransition()
                        }
                        val forward = targetState.ordinal >= initialState.ordinal
                        (fadeIn(AurefinMotion.slowedTween(200)) +
                            slideInHorizontally(
                                initialOffsetX = { width -> if (forward) width / 14 else -width / 14 },
                                animationSpec = AurefinMotion.defaultSpatialSpring(),
                            ))
                            .togetherWith(
                                fadeOut(AurefinMotion.slowedTween(130)) +
                                    slideOutHorizontally(
                                        targetOffsetX = { width -> if (forward) -width / 16 else width / 16 },
                                        animationSpec = AurefinMotion.slowedTween(170),
                                    ),
                            )
                    },
                    contentAlignment = Alignment.TopStart,
                    label = "settingsSectionContent",
                    modifier = Modifier.fillMaxSize(),
                ) { section ->
                    when (section) {
                        SettingsSection.GENERAL -> GeneralSettingsContent(
                            appearanceMode = appearanceMode,
                            onAppearanceModeChange = onAppearanceModeChange,
                            appLanguage = appLanguage,
                            onAppLanguageChange = onAppLanguageChange,
                            touchModePreference = touchModePreference,
                            onTouchModePreferenceChange = onTouchModePreferenceChange,
                            showTouchModeSetting = showTouchModeSetting,
                            isCompact = isCompact,
                            onSignOut = onSignOut,
                        )

                        SettingsSection.PLAYBACK -> PlaybackSettingsContent(
                            prefs = playerPrefs ?: PlayerPreferences(),
                            isLoaded = playerPrefs != null,
                            showDesktopRenderSettings = runtimeInfo.platformArch.startsWith("win", ignoreCase = true),
                            onUpdatePrefs = updatePlayerPrefs,
                        )

                        SettingsSection.SERVER -> ServerSettingsContent(
                            manager = serverAddressManager,
                            isAdministrator = isAdministrator,
                            isCompact = isCompact,
                            onTriggerLibraryScan = onTriggerLibraryScan,
                        )

                        SettingsSection.ABOUT -> AboutAndUpdateContent(
                            updateChecker = updateChecker,
                            updateResult = updateResult,
                            isChecking = isChecking,
                            isDownloading = isDownloading,
                            downloadProgress = downloadProgress,
                            downloadedArtifact = downloadedArtifact,
                            actionError = actionError,
                            runtimeInfo = runtimeInfo,
                            onErrorChange = { actionError = it },
                            onDownloadingChange = { isDownloading = it },
                            onDownloadProgressChange = { downloadProgress = it },
                            onDownloadedArtifactChange = { downloadedArtifact = it },
                            onCheckNow = {
                                actionError = null
                                downloadedArtifact = null
                                downloadProgress = 0f
                                onCheckNow()
                            },
                            onExitForUpdate = onExitForUpdate,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GeneralSettingsContent(
    appearanceMode: AppearanceMode,
    onAppearanceModeChange: (AppearanceMode) -> Unit,
    appLanguage: AppLanguage,
    onAppLanguageChange: (AppLanguage) -> Unit,
    touchModePreference: TouchModePreference,
    onTouchModePreferenceChange: (TouchModePreference) -> Unit,
    showTouchModeSetting: Boolean = true,
    isCompact: Boolean = false,
    onSignOut: (() -> Unit)? = null,
) {
    val strings = aurefinStrings()
    val listState = rememberLazyListState()
    val showDesktopScrollbar = !LocalInputMode.current.isTouchLike

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp, end = if (showDesktopScrollbar) 14.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .smoothDesktopVerticalScroll(listState),
        ) {
            item(key = "appearance", contentType = "card") {
                Box(modifier = Modifier.widthIn(max = SettingsContentMaxWidth).fillMaxWidth()) {
                    SettingsCard(
                        title = strings.settingsAppearanceTitle,
                        subtitle = strings.settingsAppearanceSubtitle,
                        icon = Icons.Rounded.Contrast,
                    ) {
                        AppearanceModeSelector(
                            appearanceMode = appearanceMode,
                            isCompact = isCompact,
                            onSelect = onAppearanceModeChange,
                        )
                    }
                }
            }

            item(key = "language", contentType = "card") {
                Box(modifier = Modifier.widthIn(max = SettingsContentMaxWidth).fillMaxWidth()) {
                    SettingsCard(
                        title = strings.settingsLanguageTitle,
                        subtitle = strings.settingsLanguageSubtitle,
                        icon = Icons.Rounded.Translate,
                    ) {
                        LanguageSelector(
                            language = appLanguage,
                            isCompact = isCompact,
                            onSelect = onAppLanguageChange,
                        )
                    }
                }
            }

            if (showTouchModeSetting) {
                item(key = "touchMode", contentType = "card") {
                    Box(modifier = Modifier.widthIn(max = SettingsContentMaxWidth).fillMaxWidth()) {
                        SettingsCard(
                            title = strings.settingsTouchModeTitle,
                            subtitle = strings.settingsTouchModeSubtitle,
                            icon = Icons.Rounded.TouchApp,
                        ) {
                            TouchModeSelector(
                                preference = touchModePreference,
                                isCompact = isCompact,
                                onSelect = onTouchModePreferenceChange,
                            )
                        }
                    }
                }
            }


            if (onSignOut != null) {
                item(key = "signOut", contentType = "action") {
                    Box(modifier = Modifier.widthIn(max = SettingsContentMaxWidth).fillMaxWidth()) {
                        FilledTonalButton(
                            onClick = onSignOut,
                            modifier = Modifier.expressivePointerHand(),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(strings.signOut)
                        }
                    }
                }
            }
        }

        if (showDesktopScrollbar) {
            AurefinVerticalScrollbar(
                listState = listState,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .padding(vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun LanguageSelector(
    language: AppLanguage,
    isCompact: Boolean = false,
    onSelect: (AppLanguage) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(4.dp),
        ) {
            AppLanguage.entries.forEach { lang ->
                val selected = language == lang
                val interactionSource = remember(lang) { MutableInteractionSource() }
                val pressed by interactionSource.collectIsPressedAsState()
                val bg = animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    animationSpec = AurefinMotion.fastEffectsSpring(),
                    label = "languageBg_${lang.name}",
                )
                val fg by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = AurefinMotion.fastEffectsSpring(),
                    label = "languageFg_${lang.name}",
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .expressivePointerHand()
                        .expressiveInteractiveScale(hovered = false, pressed = pressed, pressScale = 0.97f)
                        .drawBehind {
                            drawRoundedFill(color = bg.value, cornerRadiusPx = 12.dp.toPx())
                        }
                        .clickable(interactionSource = interactionSource, indication = null) { onSelect(lang) }
                        .padding(vertical = 10.dp, horizontal = if (isCompact) 4.dp else 8.dp),
                ) {
                    Text(
                        text = lang.nativeLabel,
                        style = if (isCompact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = fg,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun TouchModeSelector(
    preference: TouchModePreference,
    isCompact: Boolean = false,
    onSelect: (TouchModePreference) -> Unit,
) {
    val strings = aurefinStrings()
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(4.dp),
        ) {
            TouchModePreference.entries.forEach { mode ->
                val selected = preference == mode
                val interactionSource = remember(mode) { MutableInteractionSource() }
                val pressed by interactionSource.collectIsPressedAsState()
                val bg = animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    animationSpec = AurefinMotion.fastEffectsSpring(),
                    label = "touchModeBg_${mode.name}",
                )
                val fg by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = AurefinMotion.fastEffectsSpring(),
                    label = "touchModeFg_${mode.name}",
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .expressivePointerHand()
                        .expressiveInteractiveScale(hovered = false, pressed = pressed, pressScale = 0.97f)
                        .drawBehind {
                            drawRoundedFill(color = bg.value, cornerRadiusPx = 12.dp.toPx())
                        }
                        .clickable(interactionSource = interactionSource, indication = null) { onSelect(mode) }
                        .padding(vertical = 10.dp, horizontal = if (isCompact) 4.dp else 8.dp),
                ) {
                    Text(
                        text = mode.localizedLabel(strings),
                        style = if (isCompact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = fg,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun AppearanceModeSelector(
    appearanceMode: AppearanceMode,
    isCompact: Boolean = false,
    onSelect: (AppearanceMode) -> Unit,
) {
    val strings = aurefinStrings()
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(4.dp),
        ) {
            listOf(
                AppearanceMode.SYSTEM to Icons.Rounded.Contrast,
                AppearanceMode.DARK to Icons.Rounded.DarkMode,
                AppearanceMode.LIGHT to Icons.Rounded.LightMode,
            ).forEach { (mode, icon) ->
                val selected = appearanceMode == mode
                val interactionSource = remember(mode) { MutableInteractionSource() }
                val pressed by interactionSource.collectIsPressedAsState()
                val bg = animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    animationSpec = AurefinMotion.fastEffectsSpring(),
                    label = "appearanceBg_${mode.name}",
                )
                val fg by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = AurefinMotion.fastEffectsSpring(),
                    label = "appearanceFg_${mode.name}",
                )
                val itemModifier = Modifier
                    .weight(1f)
                    .expressivePointerHand()
                    .expressiveInteractiveScale(hovered = false, pressed = pressed, pressScale = 0.97f)
                    .drawBehind {
                        drawRoundedFill(color = bg.value, cornerRadiusPx = 12.dp.toPx())
                    }
                    .clickable(interactionSource = interactionSource, indication = null) { onSelect(mode) }
                    .padding(vertical = if (isCompact) 8.dp else 10.dp, horizontal = if (isCompact) 4.dp else 8.dp)
                if (isCompact) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = itemModifier,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = fg,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = mode.localizedLabel(strings),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = fg,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                        modifier = itemModifier,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = fg,
                            modifier = Modifier.size(17.dp),
                        )
                        Text(
                            text = mode.localizedLabel(strings),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = fg,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaybackSettingsContent(
    prefs: PlayerPreferences,
    isLoaded: Boolean,
    showDesktopRenderSettings: Boolean = false,
    onUpdatePrefs: (PlayerPreferences) -> Unit,
) {
    val strings = aurefinStrings()
    val listState = rememberLazyListState()
    val showDesktopScrollbar = !LocalInputMode.current.isTouchLike

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp, end = if (showDesktopScrollbar) 14.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxSize()
                .smoothDesktopVerticalScroll(listState),
        ) {
            item(key = "playbackIntro", contentType = "caption") {
                Box(modifier = Modifier.widthIn(max = SettingsContentMaxWidth).fillMaxWidth()) {
                    Text(
                        text = strings.settingsPlaybackIntro,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item(key = "autoSkipIntro", contentType = "toggle") {
                Box(modifier = Modifier.widthIn(max = SettingsContentMaxWidth).fillMaxWidth()) {
                    SettingsToggleRow(
                        title = strings.settingsAutoSkipIntroTitle,
                        subtitle = strings.settingsAutoSkipIntroSubtitle,
                        checked = prefs.autoSkipIntro,
                        enabled = isLoaded,
                        onCheckedChange = { onUpdatePrefs(prefs.copy(autoSkipIntro = it)) },
                    )
                }
            }

            item(key = "autoSkipOutro", contentType = "toggle") {
                Box(modifier = Modifier.widthIn(max = SettingsContentMaxWidth).fillMaxWidth()) {
                    SettingsToggleRow(
                        title = strings.settingsAutoSkipOutroTitle,
                        subtitle = strings.settingsAutoSkipOutroSubtitle,
                        checked = prefs.autoSkipOutro,
                        enabled = isLoaded,
                        onCheckedChange = { onUpdatePrefs(prefs.copy(autoSkipOutro = it)) },
                    )
                }
            }

            item(key = "autoPlayNext", contentType = "toggle") {
                Box(modifier = Modifier.widthIn(max = SettingsContentMaxWidth).fillMaxWidth()) {
                    SettingsToggleRow(
                        title = strings.settingsAutoPlayNextTitle,
                        subtitle = strings.settingsAutoPlayNextSubtitle,
                        checked = prefs.autoPlayNextEpisode,
                        enabled = isLoaded,
                        onCheckedChange = { onUpdatePrefs(prefs.copy(autoPlayNextEpisode = it)) },
                    )
                }
            }

            if (showDesktopRenderSettings) {
                item(key = "desktopRenderQuality", contentType = "card") {
                    Box(modifier = Modifier.widthIn(max = SettingsContentMaxWidth).fillMaxWidth()) {
                        val normalizedQuality = when (prefs.renderQualityModeCode.trim().lowercase()) {
                            "balanced" -> "balanced"
                            "high_quality", "quality", "high" -> "high_quality"
                            else -> "fast"
                        }
                        SettingsCard(
                            title = strings.server.desktopRenderPresetTitle,
                            subtitle = strings.server.desktopRenderPresetSubtitle,
                            icon = Icons.Rounded.PlayArrow,
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilterChip(
                                    selected = normalizedQuality == "fast",
                                    enabled = isLoaded,
                                    onClick = {
                                        onUpdatePrefs(prefs.copy(renderQualityModeCode = "fast"))
                                    },
                                    label = { Text(strings.server.presetFastDefault) },
                                )
                                FilterChip(
                                    selected = normalizedQuality == "balanced",
                                    enabled = isLoaded,
                                    onClick = {
                                        onUpdatePrefs(prefs.copy(renderQualityModeCode = "balanced"))
                                    },
                                    label = { Text(strings.server.presetBalanced) },
                                )
                                FilterChip(
                                    selected = normalizedQuality == "high_quality",
                                    enabled = isLoaded,
                                    onClick = {
                                        onUpdatePrefs(prefs.copy(renderQualityModeCode = "high_quality"))
                                    },
                                    label = { Text(strings.server.presetQuality) },
                                )
                            }
                        }
                    }
                }

                item(key = "hdrComputePeak", contentType = "toggle") {
                    Box(modifier = Modifier.widthIn(max = SettingsContentMaxWidth).fillMaxWidth()) {
                        SettingsToggleRow(
                            title = strings.server.hdrComputePeakTitle,
                            subtitle = strings.server.hdrComputePeakSubtitle,
                            checked = prefs.hdrComputePeak,
                            enabled = isLoaded,
                            onCheckedChange = { onUpdatePrefs(prefs.copy(hdrComputePeak = it)) },
                        )
                    }
                }
            }
        }

        if (showDesktopScrollbar) {
            AurefinVerticalScrollbar(
                listState = listState,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .padding(vertical = 4.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServerSettingsContent(
    manager: ServerAddressManager?,
    isAdministrator: Boolean = false,
    isCompact: Boolean = false,
    onTriggerLibraryScan: (suspend () -> Result<Unit>)? = null,
) {
    val strings = aurefinStrings()
    if (manager == null) {
        Box(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .widthIn(max = SettingsContentMaxWidth)
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            ) {
                SettingsCard(
                    title = strings.server.emptyCardTitle,
                    subtitle = strings.server.emptyCardSubtitle,
                    icon = Icons.Rounded.Dns,
                ) {
                    Text(
                        text = strings.settingsServerEmptyHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        return
    }

    val serverState by manager.state.collectAsState()
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val showDesktopScrollbar = !LocalInputMode.current.isTouchLike

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp, end = if (showDesktopScrollbar) 14.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .smoothDesktopVerticalScroll(listState),
        ) {
            item(key = "serverStatus", contentType = "card") {
                ServerStatusCard(
                    state = serverState,
                    onProbeAll = {
                        scope.launch {
                            manager.selectBestFromPrimary(
                                reason = strings.server.manualProbeReason,
                                probeAll = true,
                            )
                        }
                    },
                )
            }

            item(key = "autoFailover", contentType = "toggle") {
                Box(modifier = Modifier.widthIn(max = SettingsContentMaxWidth).fillMaxWidth()) {
                    SettingsToggleRow(
                        title = strings.settingsServerAutoSwitchTitle,
                        subtitle = strings.settingsServerAutoSwitchSubtitle,
                        checked = serverState.autoSwitchEnabled,
                        onCheckedChange = { manager.setAutoSwitchEnabled(it) },
                    )
                }
            }

            if (isAdministrator && onTriggerLibraryScan != null) {
                item(key = "adminLibraryScan", contentType = "card") {
                    var scanning by remember { mutableStateOf(false) }
                    var scanFeedback by remember { mutableStateOf<String?>(null) }
                    var scanFailed by remember { mutableStateOf(false) }
                    Box(modifier = Modifier.widthIn(max = SettingsContentMaxWidth).fillMaxWidth()) {
                        SettingsCard(
                            title = strings.server.adminScanTitle,
                            subtitle = strings.server.adminScanSubtitle,
                            icon = Icons.Rounded.Refresh,
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                Button(
                                    enabled = !scanning,
                                    onClick = {
                                        scanning = true
                                        scanFeedback = null
                                        scanFailed = false
                                        scope.launch {
                                            val result = onTriggerLibraryScan()
                                            scanning = false
                                            if (result.isSuccess) {
                                                scanFeedback = strings.server.adminScanSubmitted
                                            } else {
                                                scanFailed = true
                                                scanFeedback = result.exceptionOrNull()?.message ?: strings.server.adminScanFailed
                                            }
                                        }
                                    },
                                ) {
                                    Text(text = if (scanning) strings.server.adminScanSubmitting else strings.server.adminScanButton)
                                }
                                scanFeedback?.let { msg ->
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (scanFailed) {
                                            MaterialTheme.colorScheme.error
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item(key = "addressListHeader", contentType = "header") {
                ServerAddressListHeader(count = serverState.addresses.size)
            }

            itemsIndexed(
                items = serverState.addresses,
                key = { _, entry -> entry.id },
                contentType = { _, _ -> "serverAddressRow" },
            ) { idx, entry ->
                val reduceMotion = AurefinMotionRuntime.reduceMotion
                Box(
                    modifier = Modifier
                        .widthIn(max = SettingsContentMaxWidth)
                        .fillMaxWidth()
                        .animateItem(
                            fadeInSpec = AurefinMotion.slowedTween(200),
                            placementSpec = if (reduceMotion) null else AurefinMotion.spatialPlacementSpring(),
                            fadeOutSpec = AurefinMotion.slowedTween(140),
                        ),
                ) {
                    ServerAddressRowItem(
                        entry = entry,
                        index = idx,
                        totalCount = serverState.addresses.size,
                        isActive = entry.url.equals(serverState.activeUrl, ignoreCase = true),
                        probe = serverState.probeResults[entry.url],
                        isCompact = isCompact,
                        onSelect = { manager.selectManualAddress(entry.id) },
                        onMoveUp = { manager.moveAddress(entry.id, -1) },
                        onMoveDown = { manager.moveAddress(entry.id, +1) },
                        onRemove = { manager.removeAddress(entry.id) },
                    )
                }
            }

            item(key = "addAddress", contentType = "card") {
                ServerAddAddressCard(manager = manager, isCompact = isCompact)
            }
        }

        if (showDesktopScrollbar) {
            AurefinVerticalScrollbar(
                listState = listState,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .padding(vertical = 4.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServerStatusCard(
    state: ServerConnectionState,
    onProbeAll: () -> Unit,
) {
    val strings = aurefinStrings()
    val isProbing = state.status == ServerConnectionStatus.PROBING

    Box(modifier = Modifier.widthIn(max = SettingsContentMaxWidth).fillMaxWidth()) {
        AurefinAnimatedSurface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(16.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Dns,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = strings.server.currentConnection,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AnimatedContent(
                            targetState = state.status,
                            transitionSpec = {
                                fadeIn(AurefinMotion.slowedTween(160)) togetherWith
                                    fadeOut(AurefinMotion.slowedTween(110))
                            },
                            label = "serverConnectionStatusBadge",
                        ) { status ->
                            ServerStatusBadge(status)
                        }
                        ServerTonalButton(
                            text = if (isProbing) strings.settingsServerProbing else strings.settingsServerProbeBest,
                            onClick = onProbeAll,
                            enabled = !isProbing,
                            icon = Icons.Rounded.Refresh,
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = state.serverName.ifBlank { strings.server.defaultServerName },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            state.activeLabel?.takeIf { it.isNotBlank() }?.let { label ->
                                AurefinMediaBadge(text = label)
                            }
                        }
                        AnimatedContent(
                            targetState = state.activeUrl.ifBlank { "-" },
                            transitionSpec = {
                                fadeIn(AurefinMotion.slowedTween(180)) togetherWith
                                    fadeOut(AurefinMotion.slowedTween(120))
                            },
                            label = "serverActiveUrl",
                        ) { urlText ->
                            Text(
                                text = urlText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = state.lastSwitchReason ?: strings.server.defaultSwitchReason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.outline,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = isProbing,
                    enter = fadeIn(AurefinMotion.slowedTween(160)),
                    exit = fadeOut(AurefinMotion.slowedTween(120)),
                ) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(50)),
                    )
                }
            }
        }
    }
}

@Composable
private fun ServerStatusBadge(status: ServerConnectionStatus) {
    val strings = aurefinStrings()
    val bg: Color
    val fg: Color
    val label: String
    when (status) {
        ServerConnectionStatus.CONNECTED -> {
            bg = MaterialTheme.colorScheme.primaryContainer
            fg = MaterialTheme.colorScheme.onPrimaryContainer
            label = strings.server.statusConnected
        }
        ServerConnectionStatus.PROBING -> {
            bg = MaterialTheme.colorScheme.secondaryContainer
            fg = MaterialTheme.colorScheme.onSecondaryContainer
            label = strings.server.statusProbing
        }
        ServerConnectionStatus.FAILED -> {
            bg = MaterialTheme.colorScheme.errorContainer
            fg = MaterialTheme.colorScheme.onErrorContainer
            label = strings.server.statusFailed
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .background(bg, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(fg),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            maxLines = 1,
        )
    }
}

@Composable
private fun ServerAddressListHeader(count: Int) {
    val strings = aurefinStrings()
    Box(modifier = Modifier.widthIn(max = SettingsContentMaxWidth).fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = strings.server.priorityTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                AurefinMediaBadge(text = strings.server.routeCountFormat.format(count))
            }
            Text(
                text = strings.settingsServerAddressListHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ServerAddressRowItem(
    entry: ServerAddressEntry,
    index: Int,
    totalCount: Int,
    isActive: Boolean,
    probe: AddressProbeResult?,
    isCompact: Boolean = false,
    onSelect: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    val strings = aurefinStrings()
    val interactionSource = remember { MutableInteractionSource() }
    val (hoveredState, mouseHoverModifier) = rememberMouseOnlyHoverState()
    val hovered = hoveredState.value
    val rawPressed by interactionSource.collectIsPressedAsState()
    val pressed = rememberMinDurationPressed(rawPressed)

    val bgColor by animateColorAsState(
        targetValue = when {
            pressed -> MaterialTheme.colorScheme.surfaceContainerHighest
            isActive -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
            hovered -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = AurefinMotion.effectsSpring(),
        label = "serverAddressRowBg",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            isActive -> MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
            hovered -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
        },
        animationSpec = AurefinMotion.fastEffectsSpring(),
        label = "serverAddressRowBorder",
    )

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = bgColor,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .then(mouseHoverModifier)
            .expressivePointerHand(),
    ) {
        val isTouch = LocalInputMode.current.isTouchLike
        val actionBtnSize = if (isTouch) 42.dp else 34.dp
        val actionIconSize = if (isTouch) 20.dp else 18.dp
        val selectModifier = Modifier
            .fillMaxWidth()
            .selectable(
                selected = isActive,
                interactionSource = interactionSource,
                indication = null,
                role = Role.RadioButton,
                onClick = onSelect,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp)

        if (isCompact) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = selectModifier,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.width(36.dp),
                    ) {
                        AurefinMediaBadge(
                            text = "#${index + 1}",
                            emphasized = index == 0,
                        )
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = entry.label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (isActive) {
                                AurefinMediaBadge(text = strings.server.activeBadge, emphasized = true)
                            }
                        }
                        Text(
                            text = entry.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isTouch) 4.dp else 2.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    AnimatedVisibility(
                        visible = probe != null,
                        enter = fadeIn(AurefinMotion.fastEffectsSpring()),
                        exit = fadeOut(AurefinMotion.fastEffectsSpring()),
                    ) {
                        if (probe != null) {
                            ServerLatencyBadge(probe)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    ServerRowIconButton(
                        icon = Icons.Rounded.ArrowUpward,
                        contentDescription = strings.settingsServerMoveUp,
                        enabled = index > 0,
                        size = actionBtnSize,
                        iconSize = actionIconSize,
                        onClick = onMoveUp,
                    )
                    ServerRowIconButton(
                        icon = Icons.Rounded.ArrowDownward,
                        contentDescription = strings.settingsServerMoveDown,
                        enabled = index < totalCount - 1,
                        size = actionBtnSize,
                        iconSize = actionIconSize,
                        onClick = onMoveDown,
                    )
                    ServerRowIconButton(
                        icon = Icons.Rounded.DeleteOutline,
                        contentDescription = strings.settingsServerDelete,
                        enabled = totalCount > 1,
                        size = actionBtnSize,
                        iconSize = actionIconSize,
                        onClick = onRemove,
                    )
                }
            }
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = selectModifier,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.width(36.dp),
                    ) {
                        AurefinMediaBadge(
                            text = "#${index + 1}",
                            emphasized = index == 0,
                        )
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = entry.label,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (isActive) {
                                AurefinMediaBadge(text = strings.server.activeBadge, emphasized = true)
                            }
                        }
                        Text(
                            text = entry.url,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (isTouch) 4.dp else 2.dp),
                ) {
                    AnimatedVisibility(
                        visible = probe != null,
                        enter = fadeIn(AurefinMotion.fastEffectsSpring()),
                        exit = fadeOut(AurefinMotion.fastEffectsSpring()),
                    ) {
                        if (probe != null) {
                            ServerLatencyBadge(probe)
                        }
                    }
                    Spacer(Modifier.width(4.dp))
                    ServerRowIconButton(
                        icon = Icons.Rounded.ArrowUpward,
                        contentDescription = strings.settingsServerMoveUp,
                        enabled = index > 0,
                        size = actionBtnSize,
                        iconSize = actionIconSize,
                        onClick = onMoveUp,
                    )
                    ServerRowIconButton(
                        icon = Icons.Rounded.ArrowDownward,
                        contentDescription = strings.settingsServerMoveDown,
                        enabled = index < totalCount - 1,
                        size = actionBtnSize,
                        iconSize = actionIconSize,
                        onClick = onMoveDown,
                    )
                    ServerRowIconButton(
                        icon = Icons.Rounded.DeleteOutline,
                        contentDescription = strings.settingsServerDelete,
                        enabled = totalCount > 1,
                        size = actionBtnSize,
                        iconSize = actionIconSize,
                        onClick = onRemove,
                    )
                }
            }
        }
    }
}

/**
 * Official Material 3 Expressive tonal button (`shapes` overload uses MaterialShapes polygon morph
 * driven by the theme's MotionScheme) for secondary header actions on the Server page.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ServerTonalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    FilledTonalButton(
        onClick = onClick,
        shapes = ButtonDefaults.shapes(),
        enabled = enabled,
        modifier = modifier.expressivePointerHand(enabled),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
    }
}

/**
 * Official Material 3 Expressive IconButton (`shapes` overload morphs MaterialShapes on press via
 * the theme MotionScheme). Transparent container means lingering touch points over moving rows
 * never produce a hover background fill flash on touch.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ServerRowIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 34.dp,
    iconSize: Dp = 18.dp,
) {
    IconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        modifier = modifier
            .size(size)
            .expressivePointerHand(enabled),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun ServerLatencyBadge(probe: AddressProbeResult) {
    val strings = aurefinStrings()
    if (probe.reachable) {
        AurefinMediaBadge(text = "${probe.latencyMs ?: 1} ms")
    } else {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.errorContainer,
        ) {
            Text(
                text = strings.server.unreachableBadge,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onErrorContainer,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun ServerAddAddressCard(
    manager: ServerAddressManager,
    isCompact: Boolean = false,
) {
    val strings = aurefinStrings()
    var newLabel by remember { mutableStateOf("") }
    var newUrl by remember { mutableStateOf("") }
    var formError by remember { mutableStateOf<String?>(null) }
    val urlFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current

    val submitAddress: () -> Unit = {
        val err = manager.addAddress(newLabel, newUrl)
        if (err != null) {
            formError = err
        } else {
            newLabel = ""
            newUrl = ""
            formError = null
            keyboardController?.hide()
        }
    }

    Box(modifier = Modifier.widthIn(max = SettingsContentMaxWidth).fillMaxWidth()) {
        SettingsCard(
            title = strings.server.addCardTitle,
            subtitle = strings.settingsServerAddSubtitle,
            icon = Icons.Rounded.Add,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (isCompact) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedTextField(
                            value = newLabel,
                            onValueChange = {
                                newLabel = it
                                formError = null
                            },
                            label = { Text(strings.server.labelOptional) },
                            placeholder = { Text(strings.settingsServerLabelPlaceholder) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(onNext = { urlFocusRequester.requestFocus() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .requestTouchKeyboardOnFocus(),
                        )
                        OutlinedTextField(
                            value = newUrl,
                            onValueChange = {
                                newUrl = it
                                formError = null
                            },
                            label = { Text(strings.settingsServerUrlField) },
                            placeholder = { Text(strings.server.urlPlaceholder) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submitAddress() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(urlFocusRequester)
                                .requestTouchKeyboardOnFocus(),
                        )
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        OutlinedTextField(
                            value = newLabel,
                            onValueChange = {
                                newLabel = it
                                formError = null
                            },
                            label = { Text(strings.server.labelOptional) },
                            placeholder = { Text(strings.settingsServerLabelPlaceholder) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(onNext = { urlFocusRequester.requestFocus() }),
                            modifier = Modifier
                                .weight(0.34f)
                                .requestTouchKeyboardOnFocus(),
                        )
                        OutlinedTextField(
                            value = newUrl,
                            onValueChange = {
                                newUrl = it
                                formError = null
                            },
                            label = { Text(strings.settingsServerUrlField) },
                            placeholder = { Text(strings.server.urlPlaceholder) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submitAddress() }),
                            modifier = Modifier
                                .weight(0.66f)
                                .focusRequester(urlFocusRequester)
                                .requestTouchKeyboardOnFocus(),
                        )
                    }
                }
                AnimatedVisibility(
                    visible = !formError.isNullOrBlank(),
                    enter = fadeIn(AurefinMotion.slowedTween(160)) +
                        expandVertically(AurefinMotion.fastSpatialSpring()),
                    exit = fadeOut(AurefinMotion.slowedTween(120)) +
                        shrinkVertically(AurefinMotion.fastSpatialSpring()),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.errorContainer)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = formError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = strings.server.addHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(12.dp))
                    AurefinMorphingButton(
                        text = strings.settingsServerAddButton,
                        icon = Icons.Rounded.Add,
                        onClick = submitAddress,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    content: @Composable () -> Unit,
) {
    AurefinAnimatedSurface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Column {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
) {
    val interactionSource = remember(title) { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val bg = animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = AurefinMotion.effectsSpring(),
        label = "toggleRowBg_$title",
    )
    val borderColor = animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
        },
        animationSpec = AurefinMotion.fastEffectsSpring(),
        label = "toggleRowBorder_$title",
    )
    val corner = animateDpAsState(
        targetValue = if (pressed) 14.dp else 20.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = if (AurefinMotionRuntime.reduceMotion) 1000f else 750f,
        ),
        label = "toggleRowCorner_$title",
    )
    val statusColor by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = AurefinMotion.fastEffectsSpring(),
        label = "toggleStatusColor_$title",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .expressivePointerHand(enabled)
            .drawBehind {
                val r = corner.value.toPx().coerceIn(0f, size.minDimension / 2f)
                drawRoundedFill(color = bg.value, cornerRadiusPx = r)
                drawInsetRoundedBorder(
                    color = borderColor.value,
                    widthPx = 1.dp.toPx(),
                    cornerRadiusPx = r,
                )
            }
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                interactionSource = interactionSource,
                indication = null,
                onValueChange = onCheckedChange,
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f).padding(end = 16.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AnimatedContent(
                    targetState = checked,
                    transitionSpec = {
                        fadeIn(AurefinMotion.slowedTween(160)) togetherWith fadeOut(AurefinMotion.slowedTween(110))
                    },
                    label = "toggleStatusText_$title",
                ) { on ->
                    val s = aurefinStrings()
                    Text(
                        text = if (on) s.server.stateEnabled else s.server.stateDisabled,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                    )
                }
            }
            AurefinSwitch(
                checked = checked,
                enabled = enabled,
                pressed = pressed && enabled,
            )
        }
    }
}

/**
 * Pure-Canvas M3 Expressive switch with critically-damped motion and zero outer halo
 * (zero overshoot, zero misalignment; row surface carries hover/press feedback).
 */
@Composable
private fun AurefinSwitch(
    checked: Boolean,
    enabled: Boolean,
    pressed: Boolean,
    modifier: Modifier = Modifier,
) {
    val spatialSpec: FiniteAnimationSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = if (AurefinMotionRuntime.reduceMotion) 1000f else 750f,
    )
    val thumbProgress = animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = spatialSpec,
        label = "aurefinSwitchProgress",
    )
    val pressProgress = animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = if (AurefinMotionRuntime.reduceMotion) 1000f else 900f,
        ),
        label = "aurefinSwitchPress",
    )

    val colorScheme = MaterialTheme.colorScheme
    val contentAlpha = if (enabled) 1f else 0.38f
    val uncheckedTrack = colorScheme.surfaceContainerHighest
    val checkedTrack = colorScheme.primary
    val uncheckedBorder = colorScheme.outline
    val uncheckedThumb = colorScheme.outline
    val checkedThumb = colorScheme.onPrimary

    Canvas(
        modifier = modifier.size(width = 52.dp, height = 32.dp),
    ) {
        val p = thumbProgress.value.coerceIn(0f, 1f)
        val pp = pressProgress.value.coerceIn(0f, 1f)
        val trackHeight = size.height
        val trackCorner = trackHeight / 2f
        val borderWidth = 2.dp.toPx()

        // Track fill
        val trackColor = lerp(uncheckedTrack, checkedTrack, p).let {
            it.copy(alpha = it.alpha * contentAlpha)
        }
        drawRoundRect(
            color = trackColor,
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = CornerRadius(trackCorner, trackCorner),
        )

        // Unchecked outline border (fades out cleanly as track fills)
        val borderAlpha = (1f - p) * contentAlpha
        if (borderAlpha > 0.005f) {
            val halfStroke = borderWidth / 2f
            drawRoundRect(
                color = uncheckedBorder.copy(alpha = uncheckedBorder.alpha * borderAlpha),
                topLeft = Offset(halfStroke, halfStroke),
                size = Size(size.width - borderWidth, size.height - borderWidth),
                cornerRadius = CornerRadius(trackCorner - halfStroke, trackCorner - halfStroke),
                style = Stroke(width = borderWidth),
            )
        }

        // Thumb center locked strictly to track midline (16dp unchecked -> 24dp checked, +1.5dp press swell)
        val centerY = trackHeight / 2f
        val thumbCenterX = lerp(16.dp.toPx(), size.width - 16.dp.toPx(), p)
        val idleRadius = lerp(8.dp.toPx(), 12.dp.toPx(), p)
        val thumbRadius = idleRadius + pp * 1.5.dp.toPx()
        val thumbColor = lerp(uncheckedThumb, checkedThumb, p).let {
            it.copy(alpha = it.alpha * contentAlpha)
        }
        drawCircle(
            color = thumbColor,
            radius = thumbRadius,
            center = Offset(thumbCenterX, centerY),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FontLicenseNoticeCard() {
    val strings = aurefinStrings()
    var expanded by remember { mutableStateOf(false) }
    var selectedFamily by remember { mutableStateOf("googleSans") }
    val licenseText by produceState(initialValue = "", selectedFamily, expanded) {
        if (expanded) {
            value = withContext(Dispatchers.IO) {
                AurefinFonts.readBundledLicenseText(selectedFamily)
            }
        }
    }
    AurefinAnimatedSurface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = strings.server.fontLicensesTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                FilledTonalButton(
                    onClick = { expanded = !expanded },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = if (expanded) strings.server.fontLicensesHide else strings.server.fontLicensesShow,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
            Text(
                text = "Google Sans — SIL Open Font License 1.1 · Copyright 2025 The Google Sans Project Authors",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Noto Sans SC / TC / JP — SIL Open Font License 1.1 · Copyright 2014-2021 Adobe (Reserved Font Name 'Source')",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = strings.server.fontLicensesHint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(AurefinMotion.slowedTween(180)) + expandVertically(AurefinMotion.slowedTween(180)),
                exit = fadeOut(AurefinMotion.slowedTween(120)) + shrinkVertically(AurefinMotion.slowedTween(140)),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("googleSans" to "Google Sans OFL", "noto" to "Noto Sans OFL").forEach { (key, label) ->
                            val active = selectedFamily == key
                            FilledTonalButton(
                                onClick = { selectedFamily = key },
                            ) {
                                Text(
                                    text = if (active) "✓ $label" else label,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = licenseText.ifBlank { strings.server.fontLicensesLoading },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 200.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(10.dp),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AboutAndUpdateContent(
    updateChecker: AppUpdateController,
    updateResult: UpdateCheckResult?,
    isChecking: Boolean,
    isDownloading: Boolean,
    downloadProgress: Float,
    downloadedArtifact: DownloadedUpdateArtifact?,
    actionError: String?,
    runtimeInfo: SettingsRuntimeInfo,
    onErrorChange: (String?) -> Unit,
    onDownloadingChange: (Boolean) -> Unit,
    onDownloadProgressChange: (Float) -> Unit,
    onDownloadedArtifactChange: (DownloadedUpdateArtifact?) -> Unit,
    onCheckNow: () -> Unit,
    onExitForUpdate: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val strings = aurefinStrings()
    val listState = rememberLazyListState()
    val showDesktopScrollbar = !LocalInputMode.current.isTouchLike

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp, end = if (showDesktopScrollbar) 14.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .smoothDesktopVerticalScroll(listState),
        ) {
            item(key = "brand", contentType = "card") {
                Box(modifier = Modifier.widthIn(max = SettingsContentMaxWidth).fillMaxWidth()) {
                    AurefinAnimatedSurface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.padding(16.dp),
                        ) {
                            AurefinJellyfishLogo(size = 46.dp, showBackdrop = false)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Aurefin",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    AurefinMediaBadge(text = "v${runtimeInfo.appVersion}", emphasized = true)
                                    AurefinMediaBadge(text = runtimeInfo.platformArch)
                                }
                            }
                        }
                    }
                }
            }

            item(key = "runtime", contentType = "card") {
                Box(modifier = Modifier.widthIn(max = SettingsContentMaxWidth).fillMaxWidth()) {
                    AurefinAnimatedSurface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(16.dp),
                        ) {
                            RuntimeRow(strings.settingsRuntimeLabel, runtimeInfo.runtimeLabel)
                            RuntimeRow(strings.settingsGraphicsLabel, runtimeInfo.graphicsLabel)
                            RuntimeRow(
                                strings.settingsHwDecodeLabel,
                                runtimeInfo.hardwareDecodeSummary.ifBlank { strings.settingsHwDecodePending },
                            )
                            val isWindowsHost = runtimeInfo.platformArch.startsWith("win", ignoreCase = true)
                            val mediaEngineDisplay = runtimeInfo.mediaEnginePath?.let { raw ->
                                if (isWindowsHost) {
                                    raw.substringAfterLast('\\').substringAfterLast('/')
                                } else {
                                    raw
                                }
                            } ?: strings.settingsMpvUnloaded
                            RuntimeRow(
                                runtimeInfo.mediaEngineLabel.ifBlank { strings.settingsMediaEngineLabel },
                                mediaEngineDisplay,
                            )
                        }
                    }
                }
            }

            if (runtimeInfo.supportsOnlineUpdate) {
            item(key = "update", contentType = "card") {
                Box(modifier = Modifier.widthIn(max = SettingsContentMaxWidth).fillMaxWidth()) {
                    AurefinAnimatedSurface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(16.dp),
                        ) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SystemUpdateAlt,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = strings.settingsOnlineUpdateTitle,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                FilledTonalButton(
                                    onClick = onCheckNow,
                                    enabled = !isChecking && !isDownloading,
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    AnimatedContent(
                                        targetState = isChecking,
                                        transitionSpec = {
                                            fadeIn(AurefinMotion.slowedTween(160)) togetherWith fadeOut(AurefinMotion.slowedTween(110))
                                        },
                                        label = "checkUpdateButtonLabel",
                                    ) { checking ->
                                        Text(if (checking) strings.settingsCheckingUpdate else strings.settingsCheckUpdate)
                                    }
                                }
                            }

                            AnimatedVisibility(
                                visible = isChecking,
                                enter = fadeIn(AurefinMotion.slowedTween(180)) + expandVertically(AurefinMotion.slowedTween(180)),
                                exit = fadeOut(AurefinMotion.slowedTween(120)) + shrinkVertically(AurefinMotion.slowedTween(140)),
                            ) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }

                            AnimatedContent(
                                targetState = updateResult,
                                transitionSpec = {
                                    (fadeIn(AurefinMotion.slowedTween(200)) +
                                        slideInVertically(initialOffsetY = { 12 }, animationSpec = AurefinMotion.slowedTween(200)))
                                        .togetherWith(fadeOut(AurefinMotion.slowedTween(120)))
                                },
                                contentAlignment = Alignment.TopStart,
                                label = "updateResultContent",
                            ) { result ->
                                when (result) {
                                    null -> {
                                        Text(
                                            text = strings.settingsUpdateIdleHint,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }

                                    UpdateCheckResult.NotConfigured -> {
                                        Text(
                                            text = strings.settingsUpdateNotConfigured,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }

                                    is UpdateCheckResult.UpToDate -> {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Text(
                                                text = strings.settingsUpdateUpToDate.format(result.currentVersion),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }
                                    }

                                    is UpdateCheckResult.Failed -> {
                                        Text(
                                            text = "${strings.settingsUpdateFailedPrefix}${result.message}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }

                                    is UpdateCheckResult.UpdateAvailable -> {
                                        val release = result.release
                                        Surface(
                                            shape = RoundedCornerShape(16.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Column(
                                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.padding(14.dp),
                                            ) {
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                                    itemVerticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Text(
                                                        text = "${strings.settingsUpdateAvailablePrefix}${release.version}",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.primary,
                                                    )
                                                    release.matchingAsset?.let { asset ->
                                                        AurefinMediaBadge(text = asset.fileName, emphasized = true)
                                                    }
                                                }
                                                if (release.releaseNotes.isNotBlank()) {
                                                    Text(
                                                        text = release.releaseNotes.take(400),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(72.dp)
                                                            .verticalScroll(rememberScrollState()),
                                                    )
                                                }
                                                AnimatedVisibility(
                                                    visible = isDownloading,
                                                    enter = fadeIn(AurefinMotion.slowedTween(160)),
                                                    exit = fadeOut(AurefinMotion.slowedTween(120)),
                                                ) {
                                                    LinearProgressIndicator(
                                                        progress = { downloadProgress },
                                                        modifier = Modifier.fillMaxWidth(),
                                                    )
                                                }
                                                FlowRow(
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    val asset = release.matchingAsset
                                                    if (asset != null) {
                                                        Button(
                                                            enabled = !isDownloading,
                                                            onClick = {
                                                                val existing = downloadedArtifact
                                                                if (existing != null && updateChecker.isDownloadedAvailable(existing)) {
                                                                    updateChecker.launchInstaller(existing)
                                                                        .onSuccess { shouldExit ->
                                                                            if (shouldExit) onExitForUpdate()
                                                                        }
                                                                        .onFailure { onErrorChange(it.message) }
                                                                    return@Button
                                                                }
                                                                onDownloadedArtifactChange(null)
                                                                onDownloadingChange(true)
                                                                onDownloadProgressChange(0f)
                                                                onErrorChange(null)
                                                                scope.launch {
                                                                    updateChecker.downloadAndVerifyAsset(asset) { p ->
                                                                        scope.launch { onDownloadProgressChange(p) }
                                                                    }.onSuccess { artifact ->
                                                                        onDownloadedArtifactChange(artifact)
                                                                        onDownloadingChange(false)
                                                                        updateChecker.launchInstaller(artifact)
                                                                            .onSuccess { shouldExit ->
                                                                                if (shouldExit) onExitForUpdate()
                                                                            }
                                                                            .onFailure { onErrorChange(it.message) }
                                                                    }.onFailure { err ->
                                                                        onDownloadingChange(false)
                                                                        onErrorChange(err.message ?: strings.server.downloadFailed)
                                                                    }
                                                                }
                                                            },
                                                        ) {
                                                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                                            Spacer(Modifier.width(6.dp))
                                                            Text(
                                                                when {
                                                                    isDownloading -> strings.settingsUpdateDownloading.format((downloadProgress * 100).toInt())
                                                                    downloadedArtifact != null -> strings.settingsUpdateLaunchInstaller
                                                                    else -> strings.settingsUpdateDownloadInstall
                                                                },
                                                            )
                                                        }
                                                    }
                                                    release.releasePageUrl?.let { pageUrl ->
                                                        FilledTonalButton(
                                                            onClick = {
                                                                updateChecker.openReleasePage(pageUrl)
                                                                    .onFailure { onErrorChange(it.message) }
                                                            },
                                                        ) {
                                                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                                                            Spacer(Modifier.width(6.dp))
                                                            Text(strings.settingsUpdateOpenReleasePage)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            AnimatedVisibility(
                                visible = actionError != null,
                                enter = fadeIn(AurefinMotion.slowedTween(160)) + expandVertically(AurefinMotion.slowedTween(180)),
                                exit = fadeOut(AurefinMotion.slowedTween(120)) + shrinkVertically(AurefinMotion.slowedTween(140)),
                            ) {
                                Text(
                                    text = actionError.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
            }

            if (!runtimeInfo.platformArch.startsWith("android", ignoreCase = true)) {
                item(key = "licenses", contentType = "card") {
                    Box(modifier = Modifier.widthIn(max = SettingsContentMaxWidth).fillMaxWidth()) {
                        FontLicenseNoticeCard()
                    }
                }
            }
        }

        if (showDesktopScrollbar) {
            AurefinVerticalScrollbar(
                listState = listState,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .padding(vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun RuntimeRow(label: String, value: String) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

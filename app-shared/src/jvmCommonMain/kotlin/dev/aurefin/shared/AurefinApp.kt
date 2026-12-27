package dev.aurefin.shared

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.MaterialTheme
import coil3.compose.LocalPlatformContext
import dev.aurefin.core.designsystem.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.database.CachedLibraryView
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.database.CachedSession
import androidx.compose.foundation.isSystemInDarkTheme
import dev.aurefin.core.designsystem.AurefinBottomNavigationBar
import dev.aurefin.core.designsystem.AurefinExpressiveIconButton
import dev.aurefin.core.designsystem.AppLanguage
import dev.aurefin.core.designsystem.AppearanceMode
import dev.aurefin.core.designsystem.aurefinStrings
import dev.aurefin.core.designsystem.AurefinJellyfishLogo
import dev.aurefin.core.designsystem.AurefinMotion
import dev.aurefin.core.designsystem.AurefinMotionRuntime
import dev.aurefin.core.designsystem.BottomNavBarHeight
import dev.aurefin.core.designsystem.InputMode
import dev.aurefin.core.designsystem.LocalInputMode
import dev.aurefin.core.designsystem.LocalItemTransitionSuspended
import dev.aurefin.core.designsystem.LocalTouchKeyboardRequester
import dev.aurefin.core.designsystem.AurefinNavigationRail
import dev.aurefin.core.designsystem.AurefinTheme
import dev.aurefin.core.designsystem.NavRailCollapsedWidth
import dev.aurefin.core.designsystem.NavRailDestination
import dev.aurefin.core.designsystem.NavRailExpandedWidth
import dev.aurefin.core.designsystem.NavRailMotionMath
import dev.aurefin.core.designsystem.PageTransitionMath
import dev.aurefin.core.designsystem.TouchModePreference
import dev.aurefin.core.designsystem.resolveEffectiveInputMode
import dev.aurefin.core.designsystem.expressivePointerHand
import dev.aurefin.core.designsystem.railCollapsibleHeight
import dev.aurefin.core.designsystem.railFixedExpandedContent
import dev.aurefin.core.jellyfin.JellyfinAuthSession
import dev.aurefin.core.jellyfin.JellyfinPersonSummary
import dev.aurefin.core.jellyfin.ServerAddressCodec
import dev.aurefin.feature.detail.DetailController
import dev.aurefin.feature.detail.DetailPrefetchCache
import dev.aurefin.feature.detail.DetailScreen
import dev.aurefin.feature.detail.PlaybackLaunchRequest
import dev.aurefin.feature.detail.SHUFFLE_QUEUE_LIMIT
import dev.aurefin.feature.detail.buildShuffleLaunchRequest
import dev.aurefin.feature.downloads.DownloadsScreen
import dev.aurefin.feature.downloads.OfflineDownloadManager
import dev.aurefin.feature.downloads.OfflineDownloadRequest
import dev.aurefin.feature.downloads.OfflineSyncReplayer
import dev.aurefin.feature.downloads.ResumableDownloadEngine
import dev.aurefin.feature.downloads.buildJellyfinDownloadUrl
import dev.aurefin.feature.favorites.FavoritesController
import dev.aurefin.feature.favorites.FavoritesScreen
import dev.aurefin.feature.home.HomeController
import dev.aurefin.feature.home.HomeScreen
import dev.aurefin.feature.library.LibraryController
import dev.aurefin.feature.library.LibraryScreen
import dev.aurefin.feature.login.LoginController
import dev.aurefin.feature.login.LoginScreen
import dev.aurefin.feature.person.PersonController
import dev.aurefin.feature.person.PersonScreen
import dev.aurefin.feature.search.SearchController
import dev.aurefin.feature.search.SearchPersonItem
import dev.aurefin.feature.search.SearchScreen
import dev.aurefin.feature.settings.AurefinSettingsScreen
import dev.aurefin.feature.settings.SettingsRuntimeInfo
import dev.aurefin.feature.settings.UpdateCheckResult
import dev.aurefin.feature.player.PlayerLaunchInput
import dev.aurefin.feature.player.PlayerOsdHostState
import dev.aurefin.feature.player.PlayerQueueEntry
import dev.aurefin.feature.player.PlayerSessionController
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Overlay entries pushed on top of the active base tab and dismissed one level at a time
 * (`Detail -> Person -> Detail -> ... -> back`). Each entry owns a unique [navId] used as the
 * animation/controller key so repeated visits to the same item stay distinct.
 */
@Immutable
sealed interface OverlayRoute : AppRoute {
    val navId: Long
}

@Immutable
sealed interface AppRoute {
    data object Home : AppRoute
    data object Search : AppRoute
    data object Favorites : AppRoute
    data object Downloads : AppRoute
    data class Library(val library: CachedLibraryView) : AppRoute
    data object Settings : AppRoute
    data class Detail(
        val item: CachedMediaItem,
        val previous: AppRoute,
        override val navId: Long = 0L,
    ) : OverlayRoute
    data class Person(
        val personId: String,
        val initialName: String,
        val initialImageTag: String? = null,
        val initialRole: String? = null,
        val previous: AppRoute = AppRoute.Home,
        override val navId: Long = 0L,
    ) : OverlayRoute
    data class Player(val request: PlaybackLaunchRequest, val previous: AppRoute) : AppRoute
}

fun baseTabKey(route: AppRoute): String = when (route) {
    AppRoute.Home -> "home"
    AppRoute.Search -> "search"
    AppRoute.Favorites -> "favorites"
    AppRoute.Downloads -> "downloads"
    is AppRoute.Library -> "lib:${route.library.id}"
    AppRoute.Settings -> "settings"
    else -> "home"
}

fun resolveTabDirection(
    currentKey: String,
    targetKey: String,
    orderedLibraryIds: List<String>,
): Int {
    fun orderOf(key: String): Int = when (key) {
        "home" -> 0
        "search" -> 1
        "favorites" -> 2
        "settings" -> Int.MAX_VALUE
        else -> {
            val libId = key.removePrefix("lib:")
            val idx = orderedLibraryIds.indexOf(libId)
            if (idx >= 0) idx + 3 else orderedLibraryIds.size + 3
        }
    }
    return if (orderOf(targetKey) >= orderOf(currentKey)) 1 else -1
}

fun computeRenderedOverlayStack(
    overlayStack: List<AppRoute>,
    closingOverlay: OverlayRoute?,
): List<OverlayRoute> {
    val activeOverlays = overlayStack.filterIsInstance<OverlayRoute>()
    if (closingOverlay == null || activeOverlays.any { it.navId == closingOverlay.navId }) {
        return activeOverlays
    }
    return activeOverlays + closingOverlay
}

/** Detail-only projection of [computeRenderedOverlayStack] used by callers/tests inspecting details. */
fun computeRenderedDetailStack(
    overlayStack: List<AppRoute>,
    closingDetail: AppRoute.Detail?,
): List<AppRoute.Detail> =
    computeRenderedOverlayStack(overlayStack, closingDetail).filterIsInstance<AppRoute.Detail>()

@Composable
fun AurefinApp(
    container: AurefinAppContainer,
    platformHost: AurefinPlatformHost,
    isFullscreen: Boolean,
    onSetFullscreen: (Boolean) -> Unit,
    searchFocusRequester: FocusRequester,
    onRegisterBackHandler: ((() -> Boolean) -> Unit),
    onRegisterKeyEventHandler: (((KeyEvent) -> Boolean)?) -> Unit,
    onExitApplication: () -> Unit = {},
    onRegisterGlobalSearchShortcut: ((() -> Unit)?) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    var appearanceMode by remember { mutableStateOf(AppearanceMode.SYSTEM) }
    var appLanguage by remember { mutableStateOf(AppLanguage.detectSystemDefault()) }
    var touchModePreference by remember { mutableStateOf(TouchModePreference.SYSTEM) }
    var activeSession by remember { mutableStateOf<CachedSession?>(null) }
    var isAddingAccount by remember { mutableStateOf(false) }
    var showAccountSwitcher by remember { mutableStateOf(false) }
    var pinConfigTarget by remember { mutableStateOf<CachedSession?>(null) }
    var unlockedSessionKey by remember { mutableStateOf<String?>(null) }
    val allSessions by remember(container) {
        container.localStore.observeAllSessions()
    }.collectAsState(initial = kotlinx.collections.immutable.persistentListOf())
    var sessionLoaded by remember { mutableStateOf(false) }

    val systemTabletMode by platformHost.isSystemTabletMode.collectAsState()
    val effectiveInputMode = resolveEffectiveInputMode(
        isTvDevice = platformHost.isTvDevice,
        preference = if (platformHost.supportsTouchModeToggle) touchModePreference else TouchModePreference.SYSTEM,
        systemTabletMode = systemTabletMode,
    )

    val changeAppearanceMode: (AppearanceMode) -> Unit = { next ->
        if (appearanceMode != next) {
            appearanceMode = next
            scope.launch {
                runCatching {
                    container.localStore.setPreference(AurefinLocalStore.PREF_APPEARANCE_MODE, next.storageValue)
                }
            }
        }
    }

    val changeAppLanguage: (AppLanguage) -> Unit = { next ->
        if (appLanguage != next) {
            appLanguage = next
            scope.launch {
                runCatching {
                    container.localStore.setPreference(AurefinLocalStore.PREF_APP_LANGUAGE, next.storageValue)
                }
            }
        }
    }

    val changeTouchModePreference: (TouchModePreference) -> Unit = { next ->
        if (touchModePreference != next) {
            touchModePreference = next
            scope.launch {
                runCatching {
                    container.localStore.setPreference(AurefinLocalStore.PREF_TOUCH_MODE, next.storageValue)
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        val savedAppearance = runCatching {
            container.localStore.getPreference(AurefinLocalStore.PREF_APPEARANCE_MODE)
        }.getOrNull()
        appearanceMode = AppearanceMode.fromStorage(savedAppearance)
        val savedLanguage = runCatching {
            container.localStore.getPreference(AurefinLocalStore.PREF_APP_LANGUAGE)
        }.getOrNull()
        appLanguage = AppLanguage.fromStorage(savedLanguage)
        val savedTouchMode = runCatching {
            container.localStore.getPreference(AurefinLocalStore.PREF_TOUCH_MODE)
        }.getOrNull()
        touchModePreference = TouchModePreference.fromStorage(savedTouchMode)
        val savedReduceMotion = runCatching {
            container.localStore.getPreference(AurefinLocalStore.PREF_REDUCE_MOTION)?.toBooleanStrictOrNull()
        }.getOrNull() ?: false
        AurefinMotionRuntime.updateReduceMotion(savedReduceMotion)
        val saved = container.localStore.getActiveSession()
        if (saved != null) {
            val savedAddresses = ServerAddressCodec.decode(
                runCatching {
                    container.localStore.getPreference(AurefinLocalStore.serverAddressesKey(saved.serverId))
                }.getOrNull(),
            )
            val autoSwitch = runCatching {
                container.localStore.getPreference(AurefinLocalStore.PREF_SERVER_AUTO_SWITCH)?.toBooleanStrictOrNull()
            }.getOrNull() ?: true
            container.jellyfinClient.restoreSession(
                JellyfinAuthSession(
                    serverId = saved.serverId,
                    serverName = saved.serverName,
                    serverUrl = saved.serverUrl,
                    userId = saved.userId,
                    username = saved.username,
                    accessToken = saved.accessToken,
                    deviceId = saved.deviceId,
                ),
            )
            container.serverAddressManager.configureSession(
                serverId = saved.serverId,
                serverName = saved.serverName,
                currentUrl = saved.serverUrl,
                savedAddresses = savedAddresses,
                autoSwitchEnabled = autoSwitch,
            )
            activeSession = saved
        }
        sessionLoaded = true
    }

    val systemDarkTheme = isSystemInDarkTheme()
    val darkTheme = when (appearanceMode) {
        AppearanceMode.SYSTEM -> systemDarkTheme
        AppearanceMode.DARK -> true
        AppearanceMode.LIGHT -> false
    }

    LaunchedEffect(darkTheme, platformHost) {
        platformHost.applyDarkTitleBar(darkTheme)
    }

    AurefinTheme(darkTheme = darkTheme, appLanguage = appLanguage) {
        CompositionLocalProvider(
            LocalInputMode provides effectiveInputMode,
            LocalTouchKeyboardRequester provides { platformHost.requestTouchKeyboard() },
        ) {
        val rootStateKey = when {
            !sessionLoaded -> "splash"
            activeSession == null || isAddingAccount -> "login"
            else -> "shell:${activeSession?.serverId}:${activeSession?.userId}"
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface),
        ) {
            AnimatedContent(
                targetState = rootStateKey,
                transitionSpec = { AurefinMotion.immersiveFadeTransition() },
                label = "rootShellTransition",
                modifier = Modifier.fillMaxSize(),
            ) { stateKey ->
                when (stateKey) {
                    "splash" -> {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                AurefinJellyfishLogo(size = 86.dp, animatePulse = true)
                                Text(
                                    text = "Aurefin",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }

                    "login" -> {
                        val loginController = remember(container) {
                            LoginController(
                                jellyfinClient = container.jellyfinClient,
                                localStore = container.localStore,
                                scope = scope,
                                onAuthenticated = { newSession ->
                                    scope.launch {
                                        val savedAddresses = ServerAddressCodec.decode(
                                            runCatching {
                                                container.localStore.getPreference(AurefinLocalStore.serverAddressesKey(newSession.serverId))
                                            }.getOrNull(),
                                        )
                                        val autoSwitch = runCatching {
                                            container.localStore.getPreference(AurefinLocalStore.PREF_SERVER_AUTO_SWITCH)?.toBooleanStrictOrNull()
                                        }.getOrNull() ?: true
                                        container.serverAddressManager.configureSession(
                                            serverId = newSession.serverId,
                                            serverName = newSession.serverName,
                                            currentUrl = newSession.serverUrl,
                                            savedAddresses = savedAddresses,
                                            autoSwitchEnabled = autoSwitch,
                                        )
                                        activeSession = newSession
                                        isAddingAccount = false
                                        unlockedSessionKey = "${newSession.serverId}:${newSession.userId}"
                                    }
                                },
                            )
                        }
                        DisposableEffect(loginController) {
                            onDispose { loginController.cancelBackgroundJobs() }
                        }
                        LoginScreen(
                            controller = loginController,
                            onCancel = if (activeSession != null && isAddingAccount) {
                                { isAddingAccount = false }
                            } else {
                                null
                            },
                        )
                    }

                    else -> {
                        val session = activeSession
                        if (session != null) {
                            AuthenticatedShell(
                                session = session,
                                container = container,
                                platformHost = platformHost,
                                isFullscreen = isFullscreen,
                                onSetFullscreen = onSetFullscreen,
                                darkTheme = darkTheme,
                                appearanceMode = appearanceMode,
                                onAppearanceModeChange = changeAppearanceMode,
                                appLanguage = appLanguage,
                                onAppLanguageChange = changeAppLanguage,
                                touchModePreference = touchModePreference,
                                onTouchModePreferenceChange = changeTouchModePreference,
                                searchFocusRequester = searchFocusRequester,
                                onRegisterBackHandler = onRegisterBackHandler,
                                onRegisterKeyEventHandler = onRegisterKeyEventHandler,
                                onExitApplication = onExitApplication,
                                onRegisterGlobalSearchShortcut = onRegisterGlobalSearchShortcut,
                                onOpenAccountSwitcher = { showAccountSwitcher = true },
                                onSignOut = {
                                    onSetFullscreen(false)
                                    scope.launch {
                                        container.serverAddressManager.clearSession()
                                        container.localStore.clearActiveSession()
                                        container.jellyfinClient.clearSession()
                                        activeSession = null
                                        unlockedSessionKey = null
                                        isAddingAccount = false
                                    }
                                },
                            )
                        }
                    }
                }
            }
            val currentSession = activeSession
            val currentKey = currentSession?.let { "${it.serverId}:${it.userId}" }
            val needsPinUnlock = sessionLoaded &&
                !isAddingAccount &&
                currentSession != null &&
                currentSession.hasPinLock &&
                unlockedSessionKey != currentKey

            if (needsPinUnlock && currentSession != null) {
                PinUnlockOverlay(
                    session = currentSession,
                    onUnlocked = { unlockedSessionKey = currentKey },
                    onSwitchAccount = { showAccountSwitcher = true },
                )
            }

            if (showAccountSwitcher && currentSession != null) {
                AccountSwitcherDialog(
                    sessions = allSessions,
                    activeSession = currentSession,
                    onSwitchSession = { target ->
                        showAccountSwitcher = false
                        scope.launch {
                            val switched = container.localStore.switchActiveSession(target.serverId, target.userId)
                            if (switched != null) {
                                container.jellyfinClient.restoreSession(
                                    JellyfinAuthSession(
                                        serverId = switched.serverId,
                                        serverName = switched.serverName,
                                        serverUrl = switched.serverUrl,
                                        userId = switched.userId,
                                        username = switched.username,
                                        accessToken = switched.accessToken,
                                        deviceId = switched.deviceId,
                                    ),
                                )
                                val savedAddresses = ServerAddressCodec.decode(
                                    runCatching {
                                        container.localStore.getPreference(AurefinLocalStore.serverAddressesKey(switched.serverId))
                                    }.getOrNull(),
                                )
                                val autoSwitch = runCatching {
                                    container.localStore.getPreference(AurefinLocalStore.PREF_SERVER_AUTO_SWITCH)?.toBooleanStrictOrNull()
                                }.getOrNull() ?: true
                                container.serverAddressManager.configureSession(
                                    serverId = switched.serverId,
                                    serverName = switched.serverName,
                                    currentUrl = switched.serverUrl,
                                    savedAddresses = savedAddresses,
                                    autoSwitchEnabled = autoSwitch,
                                )
                                val targetKey = "${switched.serverId}:${switched.userId}"
                                unlockedSessionKey = if (switched.hasPinLock) null else targetKey
                                activeSession = switched
                            }
                        }
                    },
                    onConfigurePin = { target ->
                        pinConfigTarget = target
                    },
                    onRemoveSession = { target ->
                        scope.launch {
                            container.localStore.removeSession(target.serverId, target.userId)
                            val remaining = container.localStore.getAllSessions()
                            if (target.serverId == currentSession.serverId && target.userId == currentSession.userId) {
                                showAccountSwitcher = false
                                val next = remaining.firstOrNull()
                                if (next != null) {
                                    val switched = container.localStore.switchActiveSession(next.serverId, next.userId)
                                    activeSession = switched
                                    unlockedSessionKey = switched?.takeUnless { it.hasPinLock }?.let { "${it.serverId}:${it.userId}" }
                                } else {
                                    container.serverAddressManager.clearSession()
                                    container.jellyfinClient.clearSession()
                                    activeSession = null
                                    unlockedSessionKey = null
                                }
                            }
                        }
                    },
                    onAddAccount = {
                        showAccountSwitcher = false
                        isAddingAccount = true
                    },
                    onDismiss = { showAccountSwitcher = false },
                )
            }

            val targetPinSession = pinConfigTarget
            if (targetPinSession != null) {
                PinSetupDialog(
                    session = targetPinSession,
                    onSavePin = { pinHash, timeoutMinutes ->
                        scope.launch {
                            container.localStore.updateSessionPin(
                                serverId = targetPinSession.serverId,
                                userId = targetPinSession.userId,
                                pinHash = pinHash,
                                timeoutMinutes = timeoutMinutes,
                            )
                            val refreshed = container.localStore.getAllSessions()
                                .firstOrNull { it.serverId == targetPinSession.serverId && it.userId == targetPinSession.userId }
                            if (refreshed != null &&
                                activeSession?.serverId == refreshed.serverId &&
                                activeSession?.userId == refreshed.userId
                            ) {
                                activeSession = refreshed
                                unlockedSessionKey = "${refreshed.serverId}:${refreshed.userId}"
                            }
                            pinConfigTarget = null
                        }
                    },
                    onDismiss = { pinConfigTarget = null },
                )
            }
        }
        }
    }
}

@Composable
private fun AuthenticatedShell(
    session: CachedSession,
    container: AurefinAppContainer,
    platformHost: AurefinPlatformHost,
    isFullscreen: Boolean,
    onSetFullscreen: (Boolean) -> Unit,
    darkTheme: Boolean,
    appearanceMode: AppearanceMode,
    onAppearanceModeChange: (AppearanceMode) -> Unit,
    appLanguage: AppLanguage,
    onAppLanguageChange: (AppLanguage) -> Unit,
    touchModePreference: TouchModePreference,
    onTouchModePreferenceChange: (TouchModePreference) -> Unit,
    searchFocusRequester: FocusRequester,
    onRegisterBackHandler: ((() -> Boolean) -> Unit),
    onRegisterKeyEventHandler: (((KeyEvent) -> Boolean)?) -> Unit,
    onExitApplication: () -> Unit = {},
    onRegisterGlobalSearchShortcut: ((() -> Unit)?) -> Unit = {},
    onOpenAccountSwitcher: () -> Unit = {},
    onSignOut: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val bgScope = remember(session.serverId, session.userId) {
        CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
    var baseTab by remember(session.serverId, session.userId) { mutableStateOf<AppRoute>(AppRoute.Home) }
    var lastContentBaseTab by remember(session.serverId, session.userId) { mutableStateOf<AppRoute>(AppRoute.Home) }
    var settingsVisited by remember(session.serverId, session.userId) { mutableStateOf(false) }
    var favoritesVisited by remember(session.serverId, session.userId) { mutableStateOf(false) }
    var searchVisited by remember(session.serverId, session.userId) { mutableStateOf(false) }
    var downloadsVisited by remember(session.serverId, session.userId) { mutableStateOf(false) }
    val downloadManager = remember(session.serverId, session.userId) {
        val baseDir = platformHost.offlineDownloadsDirPath
            ?.takeIf { it.isNotBlank() }
            ?.let { java.io.File(it) }
            ?: java.io.File(System.getProperty("user.home"), ".aurefin/downloads")
        OfflineDownloadManager(
            localStore = container.localStore,
            downloadDir = baseDir,
            engine = ResumableDownloadEngine(),
            scope = bgScope,
        )
    }
    val offlineSyncReplayer = remember(session.serverId, session.userId) {
        OfflineSyncReplayer(
            localStore = container.localStore,
            onReportProgress = { itemId, posTicks ->
                container.jellyfinClient.reportPlaybackProgress(
                    itemId = itemId,
                    mediaSourceId = itemId,
                    playSessionId = "offline-sync",
                    playMethod = dev.aurefin.core.jellyfin.JellyfinPlayMethod.DIRECT_PLAY,
                    positionTicks = posTicks,
                    audioStreamIndex = null,
                    subtitleStreamIndex = null,
                    isPaused = true,
                    isMuted = false,
                    volumeLevel = 100,
                )
            },
            onSetPlayed = { itemId, played ->
                container.jellyfinClient.setItemPlayed(itemId, played).map { }
            },
            onSetFavorite = { itemId, isFav ->
                container.jellyfinClient.setItemFavorite(itemId, isFav).map { }
            },
        )
    }
    val offlineDownloads by remember(session.serverId, session.userId) {
        downloadManager.observeDownloads(session.serverId, session.userId)
    }.collectAsState(initial = kotlinx.collections.immutable.persistentListOf())
    val pendingSyncCount by remember(session.serverId, session.userId) {
        container.localStore.observePendingSyncCount(session.serverId, session.userId)
    }.collectAsState(initial = 0L)
    var offlineStorageBytes by remember(session.serverId, session.userId) { mutableStateOf(0L) }
    LaunchedEffect(offlineDownloads) {
        offlineStorageBytes = container.localStore.totalOfflineStorageBytes(session.serverId, session.userId)
    }
    var isAdministrator by remember(session.serverId, session.userId) { mutableStateOf(false) }
    LaunchedEffect(session.serverId, session.userId) {
        isAdministrator = container.jellyfinClient.fetchCurrentUserIsAdministrator().getOrDefault(false)
    }
    val globalSearchFocusRequester = remember { FocusRequester() }
    var searchFocusRequestToken by remember(session.serverId) { mutableIntStateOf(0) }
    var warmLibraryIds by remember(session.serverId) { mutableStateOf<List<String>>(emptyList()) }
    var overlayStack by remember(session.serverId) { mutableStateOf<List<AppRoute>>(emptyList()) }
    var closingOverlay by remember(session.serverId) { mutableStateOf<OverlayRoute?>(null) }
    var nextDetailNavId by remember(session.serverId) { mutableLongStateOf(1L) }

    // Synchronous tab transition state (tabProgress starts at 0f on Frame 0 -> zero Frame-0 flash)
    var outgoingTabKey by remember(session.serverId) { mutableStateOf<String?>(null) }
    var tabTransitionDirection by remember(session.serverId) { mutableIntStateOf(1) }
    var tabTransitionId by remember(session.serverId) { mutableIntStateOf(0) }
    val tabProgress = remember(session.serverId, tabTransitionId) {
        Animatable(if (tabTransitionId == 0) 1f else 0f)
    }

    // Per-detail progress & settled state to support nested Detail -> Similar Detail -> Back stacks.
    // overlayProgressMap is a plain map (never read in composition): each Animatable exposes its own
    // snapshot state, so mutating the map during composition is not a snapshot write.
    val overlayProgressMap = remember(session.serverId) {
        HashMap<Long, Animatable<Float, AnimationVector1D>>()
    }
    val settledOverlayIds = remember(session.serverId) {
        mutableStateMapOf<Long, Boolean>()
    }

    var pendingPlayerLaunch by remember(session.serverId) { mutableStateOf<PlaybackLaunchRequest?>(null) }
    val playerVeilAlpha = remember(session.serverId) { Animatable(0f) }
    val postExitLift = remember(session.serverId) { Animatable(0f) }
    val playerOsdHostStateHolder = remember(session.serverId) { mutableStateOf<PlayerOsdHostState?>(null) }

    // Interruptible physical spring driving BOTH rail width and content pane left/width in lockstep
    var railExpanded by remember { mutableStateOf(true) }
    var railPrefLoaded by remember { mutableStateOf(false) }
    var railInitialized by remember { mutableStateOf(false) }
    val railProgress = remember { Animatable(1f) }

    fun updateRailExpanded(next: Boolean) {
        railExpanded = next
        scope.launch {
            runCatching {
                container.localStore.setPreference(AurefinLocalStore.PREF_NAV_RAIL_EXPANDED, next.toString())
            }
        }
    }

    // Restore persisted rail preference before first spring init so cold start never plays a spurious collapse
    LaunchedEffect(session.serverId) {
        val saved = runCatching {
            container.localStore.getPreference(AurefinLocalStore.PREF_NAV_RAIL_EXPANDED)?.toBooleanStrictOrNull()
        }.getOrNull()
        if (saved != null) railExpanded = saved
        railPrefLoaded = true
    }

    val motionRevision = AurefinMotionRuntime.revision

    LaunchedEffect(railExpanded, railPrefLoaded, motionRevision) {
        if (!railPrefLoaded) return@LaunchedEffect
        if (!railInitialized) {
            railInitialized = true
            railProgress.snapTo(if (railExpanded) 1f else 0f)
        } else {
            withFrameNanos { }
            railProgress.animateTo(
                targetValue = if (railExpanded) 1f else 0f,
                animationSpec = AurefinMotion.railExpandSpring(),
            )
        }
    }

    LaunchedEffect(session.serverId, tabTransitionId, motionRevision) {
        if (tabTransitionId > 0) {
            if (tabProgress.value != 0f) tabProgress.snapTo(0f)
            tabProgress.animateTo(
                targetValue = 1f,
                animationSpec = AurefinMotion.slowedTween(durationMillis = 260, easing = AurefinMotion.Curves.EmphasizedDecelerate),
            )
            outgoingTabKey = null
        }
    }

    val activeRoute = overlayStack.lastOrNull() ?: baseTab
    val perfDebug = remember { System.getProperty("aurefin.debug.perf") == "true" }

    if (perfDebug) {
        val routeLabel = when (activeRoute) {
            AppRoute.Home -> "Home"
            AppRoute.Search -> "Search"
            AppRoute.Favorites -> "Favorites"
            AppRoute.Downloads -> "Downloads"
            is AppRoute.Library -> "Library(${activeRoute.library.name})"
            AppRoute.Settings -> "Settings"
            is AppRoute.Detail -> "Detail(${activeRoute.item.name})"
            is AppRoute.Person -> "Person(${activeRoute.initialName})"
            is AppRoute.Player -> "Player(${activeRoute.request.title})"
        }
        LaunchedEffect(routeLabel) {
            println("[PERF][ROUTE] t=${System.currentTimeMillis() % 100000}ms active=$routeLabel")
            System.out.flush()
        }
        LaunchedEffect(Unit) {
            var lastFrameNs = withFrameNanos { it }
            var burstFrames = 0
            while (true) {
                val nowNs = withFrameNanos { it }
                val dtMs = (nowNs - lastFrameNs) / 1_000_000.0
                lastFrameNs = nowNs
                if (dtMs in 22.0..450.0) {
                    burstFrames++
                    println(
                        "[PERF][FRAME-JANK] t=${System.currentTimeMillis() % 100000}ms " +
                            "dt=${"%.1f".format(dtMs)}ms burst=#$burstFrames",
                    )
                    System.out.flush()
                } else if (dtMs > 450.0) {
                    burstFrames = 0
                }
            }
        }
    }

    LaunchedEffect(activeRoute, pendingPlayerLaunch) {
        if (activeRoute !is AppRoute.Player) {
            onSetFullscreen(false)
            if (pendingPlayerLaunch == null && playerVeilAlpha.value > 0.001f && !playerVeilAlpha.isRunning) {
                playerVeilAlpha.snapTo(0f)
            }
        }
    }

    val homeController = remember(session.serverId, session.userId) {
        HomeController(
            session = session,
            jellyfinClient = container.jellyfinClient,
            localStore = container.localStore,
            scope = bgScope,
        )
    }
    val libraryControllers = remember(session.serverId, session.userId) {
        LinkedHashMap<String, LibraryController>()
    }
    val platformContext = LocalPlatformContext.current
    val detailPrefetchCache = remember(session.serverId, session.userId, platformContext) {
        DetailPrefetchCache(
            jellyfinClient = container.jellyfinClient,
            localStore = container.localStore,
            colorExtractor = container.colorExtractor,
            scope = bgScope,
            platformContext = platformContext,
        )
    }

    LaunchedEffect(homeController) {
        homeController.start()
    }
    DisposableEffect(homeController, libraryControllers, detailPrefetchCache, bgScope) {
        onDispose {
            homeController.stop()
            libraryControllers.values.forEach { it.cancelJobs() }
            libraryControllers.clear()
            detailPrefetchCache.clear()
            bgScope.cancel()
        }
    }

    fun pruneStaleOverlayMaps(keepOverlay: List<AppRoute>, keepClosing: OverlayRoute?) {
        val keepIds = buildSet {
            keepOverlay.forEach { if (it is OverlayRoute) add(it.navId) }
            if (keepClosing != null) add(keepClosing.navId)
        }
        overlayProgressMap.keys.toList().forEach { id ->
            if (id !in keepIds) overlayProgressMap.remove(id)
        }
        settledOverlayIds.keys.toList().forEach { id ->
            if (id !in keepIds) settledOverlayIds.remove(id)
        }
    }

    val popOverlayAction by rememberUpdatedState {
        val currentTop = overlayStack.lastOrNull()
        val nextStack = overlayStack.dropLast(1)
        val nextClosing = if (currentTop is AppRoute.Detail) currentTop else null
        if (nextClosing != null) {
            settledOverlayIds.remove(nextClosing.navId)
        }
        closingOverlay = nextClosing
        overlayStack = nextStack
        pruneStaleOverlayMaps(nextStack, nextClosing)
    }
    val popOverlayCallback = remember { { popOverlayAction() } }

    val currentBaseTabKey = baseTabKey(baseTab)
    val selectedNavId = currentBaseTabKey

    val screenDensity = LocalDensity.current.density
    val prefetchItemCallback = remember(session.serverUrl, detailPrefetchCache, screenDensity) {
        { item: CachedMediaItem ->
            val currentUrl = container.jellyfinClient.activeServerUrl.value.ifBlank { session.serverUrl }
            detailPrefetchCache.prefetch(currentUrl, item, screenDensity)
        }
    }

    fun switchBaseTab(target: AppRoute) {
        val targetKey = baseTabKey(target)
        val currentKey = baseTabKey(baseTab)
        val topOverlay = overlayStack.lastOrNull { it is OverlayRoute } as? OverlayRoute

        if (target !is AppRoute.Settings) {
            lastContentBaseTab = target
        } else {
            settingsVisited = true
        }
        if (target is AppRoute.Favorites) {
            favoritesVisited = true
        }
        if (target is AppRoute.Search) {
            searchVisited = true
        }

        if (overlayStack.isNotEmpty()) {
            // Gracefully slide out the topmost Detail instead of snapping it out of existence
            if (topOverlay != null) {
                settledOverlayIds.remove(topOverlay.navId)
            }
            closingOverlay = topOverlay
            overlayStack = emptyList()
            pruneStaleOverlayMaps(emptyList(), topOverlay)
            outgoingTabKey = null
            baseTab = target
            return
        }

        if (targetKey == currentKey) return

        val orderedIds = homeController.libraries.value.map { it.id }
        outgoingTabKey = currentKey
        tabTransitionDirection = resolveTabDirection(currentKey, targetKey, orderedIds)
        tabTransitionId += 1
        baseTab = target
    }

    val openLibraryAction by rememberUpdatedState { lib: CachedLibraryView ->
        val ctrl = libraryControllers.getOrPut(lib.id) {
            LibraryController(
                session = session,
                jellyfinClient = container.jellyfinClient,
                localStore = container.localStore,
                scope = bgScope,
            )
        }
        ctrl.openLibrary(lib)

        val protectedLibId = baseTabKey(baseTab).takeIf { it.startsWith("lib:") }?.removePrefix("lib:")
        val nextWarm = (warmLibraryIds.filterNot { it == lib.id } + lib.id).takeLast(MAX_WARM_LIBRARIES)
        val finalWarm = if (protectedLibId != null && protectedLibId !in nextWarm && libraryControllers.containsKey(protectedLibId)) {
            listOf(protectedLibId) + nextWarm
        } else {
            nextWarm
        }
        val evicted = warmLibraryIds.filterNot { it in finalWarm }
        evicted.forEach { evictedId ->
            libraryControllers.remove(evictedId)?.cancelJobs()
        }
        warmLibraryIds = finalWarm
        switchBaseTab(AppRoute.Library(lib))
    }
    val openLibraryCallback = remember { { lib: CachedLibraryView -> openLibraryAction(lib) } }

    val openHomeAction by rememberUpdatedState { switchBaseTab(AppRoute.Home) }
    val openHomeCallback = remember { { openHomeAction() } }

    val openFavoritesAction by rememberUpdatedState { switchBaseTab(AppRoute.Favorites) }
    val openFavoritesCallback = remember { { openFavoritesAction() } }
    val openDownloadsAction by rememberUpdatedState {
        downloadsVisited = true
        switchBaseTab(AppRoute.Downloads)
    }
    val openDownloadsCallback = remember { { openDownloadsAction() } }

    val openSettingsAction by rememberUpdatedState { switchBaseTab(AppRoute.Settings) }
    val openSettingsCallback = remember { { openSettingsAction() } }

    val openSearchAction by rememberUpdatedState { switchBaseTab(AppRoute.Search) }
    val openSearchCallback = remember { { openSearchAction() } }

    // Desktop Ctrl+K / `/` from the window host jumps straight into global search and focuses its field.
    val requestGlobalSearchAction by rememberUpdatedState {
        if (overlayStack.lastOrNull() !is AppRoute.Player) {
            searchFocusRequestToken += 1
            switchBaseTab(AppRoute.Search)
        }
    }
    DisposableEffect(Unit) {
        onRegisterGlobalSearchShortcut { requestGlobalSearchAction() }
        onDispose { onRegisterGlobalSearchShortcut(null) }
    }

    val openPersonAction by rememberUpdatedState { person: JellyfinPersonSummary ->
        val navId = nextDetailNavId++
        val currentTop = overlayStack.lastOrNull() ?: baseTab
        val nextStack = overlayStack + AppRoute.Person(
            personId = person.id,
            initialName = person.name,
            initialImageTag = person.primaryImageTag,
            initialRole = person.role?.takeIf { it.isNotBlank() }
                ?: person.type.takeIf { it.isNotBlank() && !it.equals("Person", ignoreCase = true) },
            previous = currentTop,
            navId = navId,
        )
        closingOverlay = null
        overlayStack = nextStack
        pruneStaleOverlayMaps(nextStack, null)
    }
    val openPersonCallback = remember { { person: JellyfinPersonSummary -> openPersonAction(person) } }

    val openPersonFromSearchAction by rememberUpdatedState { person: SearchPersonItem ->
        val navId = nextDetailNavId++
        val currentTop = overlayStack.lastOrNull() ?: baseTab
        val nextStack = overlayStack + AppRoute.Person(
            personId = person.id,
            initialName = person.name,
            initialImageTag = person.primaryImageTag,
            initialRole = person.type?.takeIf { it.isNotBlank() && !it.equals("Person", ignoreCase = true) },
            previous = currentTop,
            navId = navId,
        )
        closingOverlay = null
        overlayStack = nextStack
        pruneStaleOverlayMaps(nextStack, null)
    }
    val openPersonFromSearchCallback = remember { { person: SearchPersonItem -> openPersonFromSearchAction(person) } }

    val openItemFromBaseTabAction by rememberUpdatedState { item: CachedMediaItem ->
        val navId = nextDetailNavId++
        val nextStack = overlayStack + AppRoute.Detail(
            item = item,
            previous = baseTab,
            navId = navId,
        )
        closingOverlay = null
        overlayStack = nextStack
        pruneStaleOverlayMaps(nextStack, null)
    }
    val openItemFromBaseTab = remember { { item: CachedMediaItem -> openItemFromBaseTabAction(item) } }

    val openPlayAction by rememberUpdatedState { launchRequest: PlaybackLaunchRequest ->
        if (pendingPlayerLaunch == null && overlayStack.lastOrNull() !is AppRoute.Player) {
            closingOverlay = null
            pendingPlayerLaunch = launchRequest
            val expectedStack = overlayStack
            val expectedBaseTab = baseTab
            scope.launch {
                playerVeilAlpha.animateTo(1f, AurefinMotion.slowedTween(durationMillis = 140, easing = AurefinMotion.Curves.DetailExit))
                if (pendingPlayerLaunch === launchRequest && overlayStack == expectedStack && baseTab == expectedBaseTab) {
                    val currentTop = overlayStack.lastOrNull() ?: baseTab
                    val nextStack = overlayStack + AppRoute.Player(request = launchRequest, previous = currentTop)
                    overlayStack = nextStack
                } else {
                    playerVeilAlpha.snapTo(0f)
                }
                if (pendingPlayerLaunch === launchRequest) {
                    pendingPlayerLaunch = null
                }
            }
        }
    }
    val openPlayCallback = remember { { req: PlaybackLaunchRequest -> openPlayAction(req) } }

    // Library Shuffle: `SortBy=Random` movies + episodes become a ready-to-play queue.
    val shuffleLibraryAction by rememberUpdatedState<(CachedLibraryView) -> Unit> { lib ->
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                container.jellyfinClient.fetchShuffleItems(
                    parentId = lib.id,
                    limit = SHUFFLE_QUEUE_LIMIT,
                )
            }
            val request = buildShuffleLaunchRequest(
                serverUrl = session.serverUrl,
                items = result.getOrNull().orEmpty(),
            )
            if (request != null) {
                openPlayAction(request)
            }
        }
    }
    val shuffleLibraryCallback = remember { { lib: CachedLibraryView -> shuffleLibraryAction(lib) } }

    val openSimilarAction by rememberUpdatedState { simItem: CachedMediaItem ->
        val navId = nextDetailNavId++
        val currentTop = overlayStack.lastOrNull() ?: baseTab
        val nextStack = overlayStack + AppRoute.Detail(
            item = simItem,
            previous = currentTop,
            navId = navId,
        )
        closingOverlay = null
        overlayStack = nextStack
        pruneStaleOverlayMaps(nextStack, null)
    }
    val openSimilarCallback = remember { { item: CachedMediaItem -> openSimilarAction(item) } }

    val toggleFullscreenCallback = remember(isFullscreen, onSetFullscreen) {
        { onSetFullscreen(!isFullscreen) }
    }

    val exitPlayerAction by rememberUpdatedState {
        if (overlayStack.lastOrNull() is AppRoute.Player) {
            onSetFullscreen(false)
            closingOverlay = null
            pendingPlayerLaunch = null
            scope.launch {
                playerVeilAlpha.snapTo(1f)
                postExitLift.snapTo(1f)
                overlayStack = overlayStack.dropLast(1)
                withFrameNanos { }
                launch {
                    postExitLift.animateTo(0f, AurefinMotion.slowedTween(durationMillis = 220, easing = AurefinMotion.Curves.EmphasizedDecelerate))
                }
                playerVeilAlpha.animateTo(0f, AurefinMotion.slowedTween(durationMillis = 200, easing = AurefinMotion.Curves.EmphasizedDecelerate))
            }
        }
    }
    val exitPlayerCallback = remember { { exitPlayerAction() } }

    val updateOsdHostCallback = remember(playerOsdHostStateHolder) {
        { next: PlayerOsdHostState? -> playerOsdHostStateHolder.value = next }
    }

    var isCheckingUpdates by remember { mutableStateOf(false) }
    var updateCheckResult by remember { mutableStateOf<UpdateCheckResult?>(null) }

    val triggerUpdateCheck: () -> Unit = remember(container, scope) {
        {
            if (!isCheckingUpdates) {
                isCheckingUpdates = true
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        container.updateChecker.checkForUpdates()
                    }
                    updateCheckResult = result
                    isCheckingUpdates = false
                }
            }
        }
    }

    // Opt-in silent background check (only fires when an update feed URL is configured)
    LaunchedEffect(platformHost) {
        if (platformHost.updateFeedUrl.isNotBlank()) {
            triggerUpdateCheck()
        }
    }

    // Resolve hardware/mpv info off the EDT once: reading them inline during composition could
    // block on the D3D11 probe or lazily load libmpv-2.dll on the UI thread.
    var hardwareSummary by remember { mutableStateOf("") }
    var mpvLibraryPath by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(container) {
        hardwareSummary = withContext(Dispatchers.Default) {
            runCatching {
                container.jellyfinClient.currentHardwareCapabilities().summaryLabel()
            }.getOrDefault("")
        }
        mpvLibraryPath = withContext(Dispatchers.IO) {
            runCatching { container.playerController.state.value.libraryPath }.getOrNull()
        }
    }

    val settingsRuntimeInfo = SettingsRuntimeInfo(
        appVersion = platformHost.appVersion,
        platformArch = platformHost.platformArch,
        runtimeLabel = platformHost.runtimeLabel,
        graphicsLabel = platformHost.graphicsLabel,
        hardwareDecodeSummary = hardwareSummary,
        mediaEnginePath = mpvLibraryPath,
    )

    val backHandlerAction by rememberUpdatedState {
        when {
            overlayStack.lastOrNull() is AppRoute.Player -> {
                exitPlayerCallback()
                true
            }
            overlayStack.isNotEmpty() -> {
                popOverlayCallback()
                true
            }
            baseTab is AppRoute.Settings -> {
                switchBaseTab(lastContentBaseTab)
                true
            }
            baseTab is AppRoute.Search -> {
                switchBaseTab(AppRoute.Home)
                true
            }
            baseTab is AppRoute.Favorites -> {
                switchBaseTab(AppRoute.Home)
                true
            }
            baseTab is AppRoute.Library -> {
                switchBaseTab(AppRoute.Home)
                true
            }
            else -> false
        }
    }
    LaunchedEffect(Unit) {
        onRegisterBackHandler { backHandlerAction() }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        val isCompactNav = maxWidth < 840.dp
        val compactNavProgress = remember { Animatable(if (isCompactNav) 1f else 0f) }
        var compactNavInitialized by remember { mutableStateOf(false) }
        LaunchedEffect(isCompactNav, motionRevision) {
            if (!compactNavInitialized) {
                compactNavInitialized = true
                compactNavProgress.snapTo(if (isCompactNav) 1f else 0f)
            } else {
                compactNavProgress.animateTo(
                    targetValue = if (isCompactNav) 1f else 0f,
                    animationSpec = AurefinMotion.railExpandSpring(),
                )
            }
        }
        val homeListState = rememberLazyListState()
        val topOverlay = overlayStack.lastOrNull()
        val activePlayer = topOverlay as? AppRoute.Player
        val renderedOverlays = remember(overlayStack, closingOverlay) {
            computeRenderedOverlayStack(overlayStack, closingOverlay)
        }

        // Ensure every rendered Detail has a synchronous Animatable starting at 0f on Frame 0
        // (plain map insertion during composition; Animatable state drives draw-phase reads only).
        renderedOverlays.forEach { detail ->
            overlayProgressMap.getOrPut(detail.navId) {
                Animatable(if (activePlayer != null) 1f else 0f)
            }
        }

        val baseTabCovered = activePlayer != null || renderedOverlays.any { d ->
            closingOverlay?.navId != d.navId && settledOverlayIds[d.navId] == true
        }

        val detailSharedShiftPx = with(LocalDensity.current) { 22.dp.toPx() }
        val tabSlidePx = with(LocalDensity.current) { 96.dp.toPx() }
        val exitLiftSlidePx = with(LocalDensity.current) { 16.dp.toPx() }

        val isPlayerActive = activeRoute is AppRoute.Player
        // Only suspend card item effects during base-tab crossfade. Do NOT read railProgress.isRunning
        // or tabProgress.value in composition here: railProgress.isRunning triggered whole-shell
        // recompositions on spring start/stop and suppressed card hover/press motion throughout rail
        // width animation; reading tabProgress.value recomposed the entire shell every crossfade frame.
        // outgoingTabKey is non-null for the whole crossfade and cleared when tabProgress.animateTo ends.
        val suspendItemEffects = outgoingTabKey != null

        // Single atomic Layout pass measures and places BOTH the navigation rail and the content
        // pane in lockstep (zero 1-frame desync, zero right-edge clipping, zero state churn).
        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                CompositionLocalProvider(LocalItemTransitionSuspended provides suspendItemEffects) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds(),
                ) {
                    // Base tabs layer (Home + warm Libraries)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .parked { baseTabCovered }
                            .graphicsLayer {
                                val lift = postExitLift.value
                                if (lift > 0.001f && renderedOverlays.isEmpty()) {
                                    translationY = lift * exitLiftSlidePx
                                }
                            },
                    ) {
                        // Both outgoing & incoming tabs stay placed & drawn during crossfade; unrelated tabs park.
                        // Avoid reading tabProgress.value here so .parked layout never invalidates at 60-120fps.
                        fun isBaseTabHidden(tabKey: String): Boolean {
                            val outgoing = outgoingTabKey ?: return tabKey != currentBaseTabKey
                            return tabKey != outgoing && tabKey != currentBaseTabKey
                        }

                        fun Modifier.applyTabCrossfade(tabKey: String): Modifier = this
                            .zIndex(if (outgoingTabKey != null && tabKey == currentBaseTabKey) 1f else 0f)
                            .graphicsLayer {
                            val outgoing = outgoingTabKey
                            val p = tabProgress.value
                            if (outgoing != null && p < 0.999f) {
                                val frame = PageTransitionMath.tabCrossfadeFrame(
                                    progress = p,
                                    direction = tabTransitionDirection,
                                    reduceMotion = AurefinMotionRuntime.reduceMotion,
                                )
                                if (tabKey == currentBaseTabKey) {
                                    alpha = frame.incomingAlpha
                                    translationY = frame.incomingOffsetFraction * tabSlidePx
                                } else if (tabKey == outgoing) {
                                    alpha = frame.outgoingAlpha
                                    translationY = frame.outgoingOffsetFraction * tabSlidePx
                                } else {
                                    alpha = 0f
                                }
                            } else {
                                alpha = 1f
                                translationY = 0f
                            }
                        }

                        val isHomeVisible = !baseTabCovered && baseTab is AppRoute.Home
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .parked { isBaseTabHidden("home") }
                                .applyTabCrossfade("home"),
                        ) {
                            HomeScreen(
                                controller = homeController,
                                listState = homeListState,
                                isActive = isHomeVisible,
                                onOpenLibrary = openLibraryCallback,
                                onOpenItem = openItemFromBaseTab,
                                onPrefetchItem = prefetchItemCallback,
                            )
                        }

                        if (downloadsVisited || baseTab is AppRoute.Downloads) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .parked { isBaseTabHidden("downloads") }
                                    .applyTabCrossfade("downloads"),
                            ) {
                                DownloadsScreen(
                                    downloads = offlineDownloads,
                                    pendingSyncCount = pendingSyncCount,
                                    storageUsedBytes = offlineStorageBytes,
                                    onPlayOffline = { record ->
                                        val localPath = record.localMediaPath
                                        if (!localPath.isNullOrBlank()) {
                                            openPlayCallback(
                                                PlaybackLaunchRequest(
                                                    itemId = record.itemId,
                                                    title = record.title,
                                                    subtitle = record.subtitle,
                                                ),
                                            )
                                        }
                                    },
                                    onPauseDownload = { record ->
                                        scope.launch {
                                            downloadManager.pause(record.serverId, record.userId, record.itemId)
                                        }
                                    },
                                    onRemoveDownload = { record ->
                                        scope.launch {
                                            downloadManager.remove(record.serverId, record.userId, record.itemId)
                                        }
                                    },
                                    onSyncNow = {
                                        offlineSyncReplayer.replayPending(session.serverId, session.userId)
                                    },
                                )
                            }
                        }

                        if (favoritesVisited || baseTab is AppRoute.Favorites) {
                            val favoritesController = remember(session.serverId, session.userId) {
                                FavoritesController(
                                    session = session,
                                    jellyfinClient = container.jellyfinClient,
                                    scope = bgScope,
                                )
                            }
                            LaunchedEffect(favoritesController) { favoritesController.start() }
                            DisposableEffect(favoritesController) {
                                onDispose { favoritesController.cancelJobs() }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .parked { isBaseTabHidden("favorites") }
                                    .applyTabCrossfade("favorites"),
                            ) {
                                FavoritesScreen(
                                    controller = favoritesController,
                                    onOpenItem = openItemFromBaseTab,
                                    onPrefetchItem = prefetchItemCallback,
                                )
                            }
                        }

                        if (searchVisited || baseTab is AppRoute.Search) {
                            val searchController = remember(session.serverId, session.userId) {
                                SearchController(
                                    session = session,
                                    jellyfinClient = container.jellyfinClient,
                                    scope = bgScope,
                                )
                            }
                            LaunchedEffect(searchController) { searchController.start() }
                            DisposableEffect(searchController) {
                                onDispose { searchController.cancelJobs() }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .parked { isBaseTabHidden("search") }
                                    .applyTabCrossfade("search"),
                            ) {
                                SearchScreen(
                                    controller = searchController,
                                    onOpenItem = openItemFromBaseTab,
                                    onOpenPerson = openPersonFromSearchCallback,
                                    focusRequester = globalSearchFocusRequester,
                                    focusRequestToken = searchFocusRequestToken,
                                    onPrefetchItem = prefetchItemCallback,
                                )
                            }
                        }

                        val activeLibraryId = (baseTab as? AppRoute.Library)?.library?.id
                        warmLibraryIds.forEach { libId ->
                            key(libId) {
                                val libCtrl = libraryControllers[libId]
                                if (libCtrl != null) {
                                    val tabKey = "lib:$libId"
                                    val isThisLibActive = activeLibraryId == libId
                                    val parkedFocusRequester = remember { FocusRequester() }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .parked { isBaseTabHidden(tabKey) }
                                            .applyTabCrossfade(tabKey),
                                    ) {
                                        LibraryScreen(
                                            controller = libCtrl,
                                            searchFocusRequester = if (isThisLibActive) searchFocusRequester else parkedFocusRequester,
                                            onOpenItem = openItemFromBaseTab,
                                            onShuffle = shuffleLibraryCallback,
                                            onPrefetchItem = prefetchItemCallback,
                                        )
                                    }
                                }
                            }
                        }

                        if (settingsVisited || baseTab is AppRoute.Settings) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .parked { isBaseTabHidden("settings") }
                                    .applyTabCrossfade("settings"),
                            ) {
                                AurefinSettingsScreen(
                                    localStore = container.localStore,
                                    appearanceMode = appearanceMode,
                                    onAppearanceModeChange = onAppearanceModeChange,
                                    appLanguage = appLanguage,
                                    onAppLanguageChange = onAppLanguageChange,
                                    touchModePreference = touchModePreference,
                                    onTouchModePreferenceChange = onTouchModePreferenceChange,
                                    showTouchModeSetting = platformHost.supportsTouchModeToggle,
                                    railExpanded = railExpanded,
                                    onRailExpandedChange = { next -> updateRailExpanded(next) },
                                    updateChecker = container.updateChecker,
                                    updateResult = updateCheckResult,
                                    isChecking = isCheckingUpdates,
                                    runtimeInfo = settingsRuntimeInfo,
                                    onCheckNow = triggerUpdateCheck,
                                    onExitForUpdate = onExitApplication,
                                    serverAddressManager = container.serverAddressManager,
                                    isAdministrator = isAdministrator,
                                    onTriggerLibraryScan = {
                                        container.jellyfinClient.triggerLibraryScan()
                                    },
                                    onSignOut = onSignOut,
                                )
                            }
                        }

                    }

                    // Multi-level Detail stack: smooth short-travel M3E container lift/settle (zero 1200px slab slide)
                    renderedOverlays.forEachIndexed { index, overlay ->
                        key(overlay.navId) {
                            val isClosing = closingOverlay?.navId == overlay.navId
                            val isTopmostDetail = index == renderedOverlays.lastIndex
                            val myProgress = overlayProgressMap.getOrPut(overlay.navId) {
                                Animatable(if (activePlayer != null) 1f else 0f)
                            }
                            val coveredByAboveDetail = renderedOverlays
                                .drop(index + 1)
                                .any { upper -> closingOverlay?.navId != upper.navId && settledOverlayIds[upper.navId] == true }
                            val isDetailParked = activePlayer != null || coveredByAboveDetail

                            LaunchedEffect(overlay.navId, isClosing, activePlayer != null, motionRevision) {
                                when {
                                    activePlayer != null -> {
                                        myProgress.snapTo(1f)
                                        if (!isClosing) {
                                            settledOverlayIds[overlay.navId] = true
                                        }
                                    }
                                    isClosing -> {
                                        settledOverlayIds.remove(overlay.navId)
                                        myProgress.animateTo(
                                            targetValue = 0f,
                                            animationSpec = AurefinMotion.detailExitSpec(),
                                        )
                                        if (closingOverlay?.navId == overlay.navId) {
                                            closingOverlay = null
                                        }
                                        overlayProgressMap.remove(overlay.navId)
                                    }
                                    else -> {
                                        if (myProgress.value < 0.999f) {
                                            withFrameNanos { }
                                            myProgress.animateTo(
                                                targetValue = 1f,
                                                animationSpec = AurefinMotion.detailEnterSpec(),
                                            )
                                        }
                                        settledOverlayIds[overlay.navId] = true
                                    }
                                }
                            }

                            // Continuous dimming scrim (no frame-0 pop when closing) + pointer barrier while active
                            if (!isDetailParked) {
                                val scrimInteraction = remember { MutableInteractionSource() }
                                Spacer(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .drawBehind {
                                            val scrimAlpha = PageTransitionMath.detailScrimAlpha(myProgress.value)
                                            if (scrimAlpha > 0.002f) {
                                                drawRect(color = Color.Black.copy(alpha = scrimAlpha))
                                            }
                                        }
                                        .then(
                                            if (!isClosing) {
                                                Modifier.clickable(
                                                    interactionSource = scrimInteraction,
                                                    indication = null,
                                                    onClick = {},
                                                )
                                            } else {
                                                Modifier
                                            },
                                        ),
                                )
                            }

                            val isTouchMode = LocalInputMode.current.isTouchLike
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .parked { isDetailParked }
                                    .then(
                                        if (isTouchMode && isTopmostDetail && !isClosing) {
                                            Modifier.pointerInput(overlay.navId) {
                                                var startX = 0f
                                                var dragAccum = 0f
                                                val minEdgePx = 12.dp.toPx()
                                                val maxEdgePx = 56.dp.toPx()
                                                val triggerPx = 72.dp.toPx()
                                                detectHorizontalDragGestures(
                                                    onDragStart = { offset ->
                                                        startX = offset.x
                                                        dragAccum = 0f
                                                    },
                                                    onHorizontalDrag = { _, dragAmount ->
                                                        if (startX in minEdgePx..maxEdgePx) {
                                                            dragAccum += dragAmount
                                                        }
                                                    },
                                                    onDragEnd = {
                                                        if (startX in minEdgePx..maxEdgePx && dragAccum > triggerPx) {
                                                            popOverlayCallback()
                                                        }
                                                    },
                                                )
                                            }
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .graphicsLayer {
                                        val p = myProgress.value
                                        if (p < 0.999f) {
                                            val frame = PageTransitionMath.detailTransitionFrame(
                                                progress = p,
                                                defaultLiftPx = detailSharedShiftPx,
                                                reduceMotion = AurefinMotionRuntime.reduceMotion,
                                            )
                                            alpha = frame.alpha
                                            translationY = frame.translationYPx
                                        }
                                        if (isTopmostDetail) {
                                            val lift = postExitLift.value
                                            if (lift > 0.001f) {
                                                translationY += lift * exitLiftSlidePx
                                            }
                                        }
                                    },
                            ) {
                                when (overlay) {
                                    is AppRoute.Detail -> {
                                        val detailController = remember(session.serverId, overlay.navId, overlay.item.id) {
                                            DetailController(
                                                session = session,
                                                seedItem = overlay.item,
                                                jellyfinClient = container.jellyfinClient,
                                                localStore = container.localStore,
                                                colorExtractor = container.colorExtractor,
                                                scope = bgScope,
                                                prefetchCache = detailPrefetchCache,
                                            )
                                        }
                                        LaunchedEffect(detailController) { detailController.start() }
                                        DisposableEffect(detailController) {
                                            onDispose { detailController.stop() }
                                        }
                                        DetailScreen(
                                            controller = detailController,
                                            onBack = popOverlayCallback,
                                            onPlay = openPlayCallback,
                                            onOpenSimilar = openSimilarCallback,
                                            onOpenPerson = openPersonCallback,
                                            onPrefetchItem = prefetchItemCallback,
                                            isAdministrator = isAdministrator,
                                            onDownloadItem = { id, title, subtitle ->
                                                scope.launch {
                                                    val url = buildJellyfinDownloadUrl(
                                                        serverUrl = session.serverUrl,
                                                        itemId = id,
                                                        accessToken = session.accessToken,
                                                    )
                                                    downloadManager.enqueue(
                                                        OfflineDownloadRequest(
                                                            serverId = session.serverId,
                                                            userId = session.userId,
                                                            itemId = id,
                                                            title = title,
                                                            subtitle = subtitle,
                                                            downloadUrl = url,
                                                        ),
                                                    )
                                                }
                                            },
                                            onRefreshMetadata = { id, mode ->
                                                container.jellyfinClient.refreshItemMetadata(id, mode)
                                            },
                                            onUpdateMetadata = { id, patch ->
                                                container.jellyfinClient.updateItemMetadata(id, patch)
                                            },
                                            onDeleteItem = { id ->
                                                container.jellyfinClient.deleteItem(id)
                                            },
                                        )
                                    }
                                    is AppRoute.Person -> {
                                        val personController = remember(session.serverId, overlay.navId, overlay.personId) {
                                            PersonController(
                                                session = session,
                                                personId = overlay.personId,
                                                initialName = overlay.initialName,
                                                initialImageTag = overlay.initialImageTag,
                                                initialRole = overlay.initialRole,
                                                jellyfinClient = container.jellyfinClient,
                                                scope = bgScope,
                                            )
                                        }
                                        LaunchedEffect(personController) { personController.start() }
                                        DisposableEffect(personController) {
                                            onDispose { personController.cancelJobs() }
                                        }
                                        PersonScreen(
                                            controller = personController,
                                            onBack = popOverlayCallback,
                                            onOpenItem = openSimilarCallback,
                                            onPrefetchItem = prefetchItemCallback,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (activePlayer != null) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            val req = activePlayer.request
                            val playerSessionController = remember(
                                session.serverId,
                                req.itemId,
                                req.mediaSourceId,
                                req.audioStreamIndex,
                                req.subtitleStreamIndex,
                                req.startPositionTicks,
                            ) {
                                PlayerSessionController(
                                    session = session,
                                    initialLaunch = PlayerLaunchInput(
                                        itemId = req.itemId,
                                        title = req.title,
                                        subtitle = req.subtitle,
                                        mediaSourceId = req.mediaSourceId,
                                        audioStreamIndex = req.audioStreamIndex,
                                        subtitleStreamIndex = req.subtitleStreamIndex,
                                        startPositionTicks = req.startPositionTicks,
                                        chapters = req.chapters,
                                        posterUrl = req.posterUrl,
                                        episodeQueue = req.episodeQueue.map { entry ->
                                            PlayerQueueEntry(
                                                itemId = entry.itemId,
                                                title = entry.title,
                                                subtitle = entry.subtitle,
                                                startPositionTicks = entry.startPositionTicks,
                                                posterUrl = entry.posterUrl,
                                            )
                                        }.toImmutableList(),
                                        currentQueueIndex = req.queueIndex,
                                    ),
                                    jellyfinClient = container.jellyfinClient,
                                    localStore = container.localStore,
                                    mpvController = container.playerController,
                                    scope = bgScope,
                                    systemMediaControls = container.systemMediaControls,
                                    onRequestExit = exitPlayerCallback,
                                )
                            }
                            platformHost.PlayerHost(
                                controller = playerSessionController,
                                isFullscreen = isFullscreen,
                                onToggleFullscreen = toggleFullscreenCallback,
                                onBack = exitPlayerCallback,
                                onRegisterKeyEventHandler = onRegisterKeyEventHandler,
                                onUpdateExternalOsdHost = updateOsdHostCallback,
                            )
                        }
                    }

                    IsolatedPlayerOsdHost(
                        platformHost = platformHost,
                        hostState = playerOsdHostStateHolder,
                    )
                }

                }

                if (!isPlayerActive) {
                    ShellNavigationRail(
                        librariesFlow = homeController.libraries,
                        selectedId = selectedNavId,
                        expanded = railExpanded,
                        expandProgress = { railProgress.value },
                        darkTheme = darkTheme,
                        onAppearanceModeChange = onAppearanceModeChange,
                        hasUpdateAvailable = updateCheckResult is UpdateCheckResult.UpdateAvailable,
                        onToggleExpanded = { updateRailExpanded(!railExpanded) },
                        onExpandedGesture = { next -> updateRailExpanded(next) },
                        onSelectHome = openHomeCallback,
                        onSelectSearch = openSearchCallback,
                        onSelectFavorites = openFavoritesCallback,
                        onSelectDownloads = openDownloadsCallback,
                        onSelectLibrary = openLibraryCallback,
                        onOpenSettings = openSettingsCallback,
                        onOpenAccountSwitcher = onOpenAccountSwitcher,
                        onSignOut = onSignOut,
                    )
                    ShellBottomNavigationBar(
                        librariesFlow = homeController.libraries,
                        selectedId = selectedNavId,
                        onSelectHome = openHomeCallback,
                        onSelectSearch = openSearchCallback,
                        onSelectFavorites = openFavoritesCallback,
                        onSelectLibrary = openLibraryCallback,
                        onOpenSettings = openSettingsCallback,
                    )
                }
            },
        ) { measurables, constraints ->
            val totalW = constraints.maxWidth
            val totalH = constraints.maxHeight
            val compactFrac = compactNavProgress.value.coerceIn(0f, 1f)
            val railMeasurable = measurables.getOrNull(1)
            val bottomBarMeasurable = measurables.getOrNull(2)

            val fullRailW = if (railMeasurable != null) {
                val collapsedPx = NavRailCollapsedWidth.toPx()
                val expandedPx = NavRailExpandedWidth.toPx()
                NavRailMotionMath.interpolateWidthPx(
                    collapsedPx,
                    expandedPx,
                    railProgress.value,
                ).roundToInt().coerceIn(0, totalW)
            } else {
                0
            }
            val visibleRailW = (fullRailW * (1f - compactFrac)).roundToInt().coerceIn(0, totalW)
            val railPlaceable = if (railMeasurable != null && visibleRailW > 0) {
                railMeasurable.measure(Constraints.fixed(fullRailW, totalH))
            } else {
                null
            }

            val fullBarH = BottomNavBarHeight.roundToPx().coerceAtMost(totalH)
            val visibleBarH = if (bottomBarMeasurable != null) {
                (fullBarH * compactFrac).roundToInt().coerceIn(0, totalH)
            } else {
                0
            }
            val barPlaceable = if (bottomBarMeasurable != null && visibleBarH > 0) {
                bottomBarMeasurable.measure(Constraints.fixed(totalW, fullBarH))
            } else {
                null
            }

            val contentW = (totalW - visibleRailW).coerceAtLeast(0)
            val contentH = (totalH - visibleBarH).coerceAtLeast(0)
            val contentPlaceable = measurables[0].measure(Constraints.fixed(contentW, contentH))
            layout(totalW, totalH) {
                contentPlaceable.placeRelative(visibleRailW, 0)
                railPlaceable?.placeRelative(visibleRailW - fullRailW, 0)
                barPlaceable?.placeRelative(0, totalH - visibleBarH)
            }
        }

        // Draw-phase-only full-window cinema curtain: 0 root recompositions during Player transitions
        Spacer(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    if (!isPlayerActive) {
                        val a = playerVeilAlpha.value
                        if (a > 0.005f) {
                            drawRect(color = Color.Black.copy(alpha = a))
                        }
                    }
                },
        )

    }
}

@Composable
private fun ShellNavigationRail(
    librariesFlow: StateFlow<ImmutableList<CachedLibraryView>>,
    selectedId: String,
    expanded: Boolean,
    expandProgress: () -> Float,
    darkTheme: Boolean,
    onAppearanceModeChange: (AppearanceMode) -> Unit,
    hasUpdateAvailable: Boolean,
    onToggleExpanded: () -> Unit,
    onExpandedGesture: ((Boolean) -> Unit)? = null,
    onSelectHome: () -> Unit,
    onSelectSearch: () -> Unit,
    onSelectFavorites: () -> Unit,
    onSelectDownloads: () -> Unit = {},
    onSelectLibrary: (CachedLibraryView) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAccountSwitcher: () -> Unit = {},
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = aurefinStrings()
    val libraries by librariesFlow.collectAsState()
    val destinations = remember(libraries, strings.navHome, strings.navSearch, strings.navFavorites) {
        buildList {
            add(NavRailDestination(id = "home", label = strings.navHome, icon = Icons.Rounded.Home))
            add(NavRailDestination(id = "search", label = strings.navSearch, icon = Icons.Rounded.Search))
            add(NavRailDestination(id = "favorites", label = strings.navFavorites, icon = Icons.Rounded.Favorite))
            add(NavRailDestination(id = "downloads", label = "离线下载", icon = Icons.Rounded.DownloadForOffline))
            libraries.forEach { lib ->
                val icon = when (lib.collectionType.lowercase()) {
                    "movies" -> Icons.Rounded.Movie
                    "tvshows" -> Icons.Rounded.Tv
                    else -> Icons.Rounded.VideoLibrary
                }
                add(NavRailDestination(id = "lib:${lib.id}", label = lib.name, icon = icon))
            }
        }.toImmutableList()
    }

    AurefinNavigationRail(
        destinations = destinations,
        selectedId = selectedId,
        expanded = expanded,
        expandProgress = expandProgress,
        onExpandedGesture = onExpandedGesture,
        modifier = modifier,
        onSelect = { destId ->
            if (destId == "home") {
                onSelectHome()
            } else if (destId == "search") {
                onSelectSearch()
            } else if (destId == "favorites") {
                onSelectFavorites()
            } else if (destId == "downloads") {
                onSelectDownloads()
            } else if (destId.startsWith("lib:")) {
                val libId = destId.removePrefix("lib:")
                libraries.firstOrNull { it.id == libId }?.let(onSelectLibrary)
            }
        },
        header = {
            // Constant expanded measurement width + 10dp start padding keeps the 40dp Menu button
            // centered in the 60dp collapsed slot while the brand title glides cleanly with zero squish.
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .railFixedExpandedContent()
                    .padding(start = 10.dp),
            ) {
                AurefinExpressiveIconButton(
                    icon = Icons.Rounded.Menu,
                    contentDescription = "切换导航栏",
                    onClick = onToggleExpanded,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.graphicsLayer {
                        val a = NavRailMotionMath.contentAlpha(expandProgress(), revealStart = 0.25f)
                        alpha = a
                        translationX = NavRailMotionMath.contentTranslationXPx(a, 8.dp.toPx())
                    },
                ) {
                    AurefinJellyfishLogo(size = 32.dp, showBackdrop = false)
                    Text(
                        text = "Aurefin",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
        },
        footer = {
            Column(
                horizontalAlignment = Alignment.Start,
                modifier = Modifier.fillMaxWidth(),
            ) {
                AurefinExpressiveIconButton(
                    icon = if (darkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = if (darkTheme) "切换到浅色模式" else "切换到深色模式",
                    onClick = { onAppearanceModeChange(if (darkTheme) AppearanceMode.LIGHT else AppearanceMode.DARK) },
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 10.dp, bottom = 6.dp),
                )
                val settingsSelected = selectedId == "settings"
                AurefinExpressiveIconButton(
                    icon = Icons.Rounded.Settings,
                    contentDescription = if (hasUpdateAvailable) strings.navSettingsWithUpdate else strings.navSettings,
                    selected = settingsSelected,
                    onClick = onOpenSettings,
                    contentColor = if (hasUpdateAvailable) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(start = 10.dp, bottom = 6.dp),
                )
                AurefinExpressiveIconButton(
                    icon = Icons.Rounded.AccountCircle,
                    contentDescription = "切换账号 / 服务器",
                    onClick = onOpenAccountSwitcher,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 10.dp, bottom = 6.dp),
                )
                AurefinExpressiveIconButton(
                    icon = Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = strings.signOut,
                    onClick = onSignOut,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 10.dp),
                )
            }
        },
    )
}

@Composable
private fun ShellBottomNavigationBar(
    librariesFlow: StateFlow<ImmutableList<CachedLibraryView>>,
    selectedId: String,
    onSelectHome: () -> Unit,
    onSelectSearch: () -> Unit,
    onSelectFavorites: () -> Unit,
    onSelectLibrary: (CachedLibraryView) -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = aurefinStrings()
    val libraries by librariesFlow.collectAsState()
    val destinations = remember(libraries, strings.navHome, strings.navSearch, strings.navFavorites, strings.navSettings) {
        buildList {
            add(NavRailDestination(id = "home", label = strings.navHome, icon = Icons.Rounded.Home))
            add(NavRailDestination(id = "search", label = strings.navSearch, icon = Icons.Rounded.Search))
            add(NavRailDestination(id = "favorites", label = strings.navFavorites, icon = Icons.Rounded.Favorite))
            // Keep the compact bottom bar at <= 5 destinations: home, search, favorites, 1 library, settings.
            libraries.take(1).forEach { lib ->
                val icon = when (lib.collectionType.lowercase()) {
                    "movies" -> Icons.Rounded.Movie
                    "tvshows" -> Icons.Rounded.Tv
                    else -> Icons.Rounded.VideoLibrary
                }
                add(NavRailDestination(id = "lib:${lib.id}", label = lib.name, icon = icon))
            }
            add(NavRailDestination(id = "settings", label = strings.navSettings, icon = Icons.Rounded.Settings))
        }.toImmutableList()
    }

    AurefinBottomNavigationBar(
        destinations = destinations,
        selectedId = selectedId,
        onSelect = { destId ->
            when {
                destId == "home" -> onSelectHome()
                destId == "search" -> onSelectSearch()
                destId == "favorites" -> onSelectFavorites()
                destId == "settings" -> onOpenSettings()
                destId.startsWith("lib:") -> {
                    val libId = destId.removePrefix("lib:")
                    libraries.firstOrNull { it.id == libId }?.let(onSelectLibrary)
                }
            }
        },
        modifier = modifier,
    )
}

private const val MAX_WARM_LIBRARIES = 3


/**
 * Parks an inactive tab/layer with zero draw and zero pointer hit-testing.
 * While hidden, it reuses its last visible [Constraints] so outer container width animations
 * (e.g. Navigation Rail expand/collapse) trigger O(1) measure-cache hits with ZERO subtree relayout.
 */
@Composable
private fun Modifier.parked(isHidden: () -> Boolean): Modifier {
    val lastVisibleConstraints = remember { arrayOfNulls<Constraints>(1) }
    return this.layout { measurable, constraints ->
        val hidden = isHidden()
        val measureConstraints = if (hidden) {
            lastVisibleConstraints[0] ?: constraints
        } else {
            lastVisibleConstraints[0] = constraints
            constraints
        }
        val placeable = measurable.measure(measureConstraints)
        layout(placeable.width, placeable.height) {
            if (!hidden) {
                placeable.placeRelative(0, 0)
            }
        }
    }
}

@Composable
private fun IsolatedPlayerOsdHost(
    platformHost: AurefinPlatformHost,
    hostState: androidx.compose.runtime.State<PlayerOsdHostState?>,
) {
    platformHost.OsdHost(hostState.value)
}

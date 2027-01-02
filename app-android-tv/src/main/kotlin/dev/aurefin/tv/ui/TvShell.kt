package dev.aurefin.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.designsystem.AppLanguage
import dev.aurefin.core.designsystem.AppearanceMode
import dev.aurefin.core.designsystem.AurefinJellyfishLogo
import dev.aurefin.core.designsystem.AurefinStrings
import dev.aurefin.core.designsystem.AurefinTheme
import dev.aurefin.core.designsystem.aurefinStrings
import dev.aurefin.core.image.AurefinImageLoaderFactory
import dev.aurefin.core.image.LocalAurefinMemoryProfile
import dev.aurefin.core.image.MemoryTrimLevel
import dev.aurefin.core.jellyfin.JellyfinAuthSession
import dev.aurefin.core.jellyfin.ServerAddressCodec
import dev.aurefin.feature.detail.DetailController
import dev.aurefin.feature.detail.PlaybackLaunchRequest
import dev.aurefin.feature.favorites.FavoritesController
import dev.aurefin.feature.home.HomeController
import dev.aurefin.feature.library.LibraryController
import dev.aurefin.feature.login.LoginController
import dev.aurefin.feature.person.PersonController
import dev.aurefin.feature.player.PlayerLaunchInput
import dev.aurefin.feature.player.PlayerQueueEntry
import dev.aurefin.feature.search.SearchController
import dev.aurefin.feature.settings.UpdateCheckResult
import dev.aurefin.tv.TvAppContainer
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class TvNavDestination(
    val icon: ImageVector,
) {
    HOME(Icons.Rounded.Home),
    LIBRARY(Icons.Rounded.VideoLibrary),
    FAVORITES(Icons.Rounded.Favorite),
    SEARCH(Icons.Rounded.Search),
    SETTINGS(Icons.Rounded.Settings);

    fun localizedLabel(strings: AurefinStrings): String = when (this) {
        HOME -> strings.navHome
        LIBRARY -> strings.navLibraries
        FAVORITES -> strings.navFavorites
        SEARCH -> strings.navSearch
        SETTINGS -> strings.navSettings
    }
}

data class TvPersonRoute(
    val personId: String,
    val name: String,
    val imageTag: String?,
    val role: String?,
)

/**
 * M3 10-foot Android TV shell:
 * - Fixed-width non-overlapping left rail (`96.dp`), single active route (zero `.parked()` pages).
 * - 100% reuses `:feature:*` controllers (`Login`, `Home`, `Library`, `Favorites`, `Search`, `Detail`, `Person`, `PlayerSession`).
 * - Preserves scroll offset and restores poster focus cleanly when returning from Detail.
 */
@Composable
fun TvShell(
    container: TvAppContainer,
    onKeepScreenOn: (Boolean) -> Unit,
    onExitApplication: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var bootstrapDone by remember { mutableStateOf(false) }
    var activeSession by remember { mutableStateOf<CachedSession?>(null) }
    var sessionExpiredNotice by remember { mutableStateOf<String?>(null) }
    var appLanguage by remember { mutableStateOf(AppLanguage.detectSystemDefault()) }
    var appearanceMode by remember { mutableStateOf(AppearanceMode.DARK) }
    var resolutionCap by remember { mutableStateOf(TvDirectPlayResolutionCap.AUTO) }

    suspend fun activateSession(target: CachedSession) {
        AurefinImageLoaderFactory.activeAccessToken = target.accessToken
        container.jellyfinClient.restoreSession(target.toAuthSession())
        val savedAddresses = ServerAddressCodec.decode(
            runCatching {
                container.localStore.getPreference(AurefinLocalStore.serverAddressesKey(target.serverId))
            }.getOrNull(),
        )
        val autoSwitch = runCatching {
            container.localStore.getPreference(AurefinLocalStore.PREF_SERVER_AUTO_SWITCH)?.toBooleanStrictOrNull()
        }.getOrNull() ?: true
        container.serverAddressManager.configureSession(
            serverId = target.serverId,
            serverName = target.serverName,
            currentUrl = target.serverUrl,
            savedAddresses = savedAddresses,
            autoSwitchEnabled = autoSwitch,
        )
        activeSession = target
    }

    LaunchedEffect(container) {
        container.memoryTrimEvents.collect { level ->
            if (level == MemoryTrimLevel.CRITICAL) {
                container.clearImageMemoryCache()
            }
        }
    }

    LaunchedEffect(container) {
        container.jellyfinClient.sessionExpiredEvents.collect { _ ->
            val expired = activeSession ?: return@collect
            onKeepScreenOn(false)
            runCatching {
                container.localStore.setPreference(AurefinLocalStore.PREF_LAST_SERVER_URL, expired.serverUrl)
            }
            runCatching { container.localStore.clearActiveSession() }
            container.serverAddressManager.clearSession()
            container.jellyfinClient.clearSession()
            AurefinImageLoaderFactory.activeAccessToken = null
            container.clearImageMemoryCache()
            sessionExpiredNotice = appLanguage.strings.sessionExpiredNotice
            activeSession = null
        }
    }

    LaunchedEffect(Unit) {
        onKeepScreenOn(false)
        val snapshot = runCatching { container.localStore.loadStartupSnapshot() }.getOrNull()
        val savedSession = snapshot?.activeSession
        val savedLang = snapshot?.preferences?.get(AurefinLocalStore.PREF_APP_LANGUAGE)
        val savedAppearance = snapshot?.preferences?.get(AurefinLocalStore.PREF_APPEARANCE_MODE)
        val savedCap = snapshot?.preferences?.get(PREF_MAX_DIRECT_PLAY_RESOLUTION)

        appLanguage = AppLanguage.fromStorage(savedLang)
        appearanceMode = if (savedAppearance.isNullOrBlank()) {
            AppearanceMode.DARK
        } else {
            AppearanceMode.fromStorage(savedAppearance)
        }
        resolutionCap = TvDirectPlayResolutionCap.fromStorage(savedCap)
        container.setMaxDirectPlayHeight(if (resolutionCap == TvDirectPlayResolutionCap.P1080) 1080 else null)
        if (savedSession != null) {
            activateSession(savedSession)
        } else {
            activeSession = null
        }
        bootstrapDone = true
    }

    val darkTheme = when (appearanceMode) {
        AppearanceMode.DARK -> true
        AppearanceMode.LIGHT -> false
        AppearanceMode.SYSTEM -> isSystemInDarkTheme()
    }

    dev.aurefin.core.jellyfin.JellyfinI18n.languageCode = appLanguage.storageValue
    dev.aurefin.core.player.PlayerI18n.languageCode = appLanguage.storageValue
    AurefinTheme(darkTheme = darkTheme, appLanguage = appLanguage) {
        CompositionLocalProvider(LocalAurefinMemoryProfile provides container.memoryProfile) {
            val currentSession = activeSession
            when {
                !bootstrapDone -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }

                currentSession == null -> {
                    val loginController = remember(container, sessionExpiredNotice) {
                        LoginController(
                            jellyfinClient = container.jellyfinClient,
                            localStore = container.localStore,
                            scope = scope,
                            initialErrorMessage = sessionExpiredNotice,
                            onAuthenticated = { cached ->
                                scope.launch {
                                    sessionExpiredNotice = null
                                    activateSession(cached)
                                }
                            },
                        )
                    }
                    DisposableEffect(loginController) {
                        onDispose { loginController.cancelBackgroundJobs() }
                    }
                    BackHandler { onExitApplication() }
                    TvLoginScreen(controller = loginController)
                }

                else -> {
                    TvAuthenticatedShell(
                        container = container,
                        session = currentSession,
                        appLanguage = appLanguage,
                        appearanceMode = appearanceMode,
                        resolutionCap = resolutionCap,
                        onSelectLanguage = { lang ->
                            appLanguage = lang
                            scope.launch {
                                runCatching {
                                    container.localStore.setPreference(AurefinLocalStore.PREF_APP_LANGUAGE, lang.storageValue)
                                }
                            }
                        },
                        onSelectAppearance = { mode ->
                            appearanceMode = mode
                            scope.launch {
                                runCatching {
                                    container.localStore.setPreference(AurefinLocalStore.PREF_APPEARANCE_MODE, mode.storageValue)
                                }
                            }
                        },
                        onSelectResolutionCap = { cap ->
                            resolutionCap = cap
                            container.setMaxDirectPlayHeight(if (cap == TvDirectPlayResolutionCap.P1080) 1080 else null)
                            scope.launch {
                                runCatching {
                                    container.localStore.setPreference(PREF_MAX_DIRECT_PLAY_RESOLUTION, cap.storageValue)
                                }
                            }
                        },
                        onKeepScreenOn = onKeepScreenOn,
                        onSignOut = {
                            scope.launch {
                                runCatching {
                                    container.localStore.setPreference(AurefinLocalStore.PREF_LAST_SERVER_URL, currentSession.serverUrl)
                                }
                                container.jellyfinClient.logoutSession()
                                runCatching { container.localStore.clearActiveSession() }
                                container.serverAddressManager.clearSession()
                                AurefinImageLoaderFactory.activeAccessToken = null
                                container.clearImageMemoryCache()
                                sessionExpiredNotice = null
                                activeSession = null
                            }
                        },
                        onExitApplication = onExitApplication,
                    )
                }
            }
        }
    }
}

@Composable
private fun TvAuthenticatedShell(
    container: TvAppContainer,
    session: CachedSession,
    appLanguage: AppLanguage,
    appearanceMode: AppearanceMode,
    resolutionCap: TvDirectPlayResolutionCap,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectAppearance: (AppearanceMode) -> Unit,
    onSelectResolutionCap: (TvDirectPlayResolutionCap) -> Unit,
    onKeepScreenOn: (Boolean) -> Unit,
    onSignOut: () -> Unit,
    onExitApplication: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var activeDestination by remember { mutableStateOf(TvNavDestination.HOME) }
    var railHasFocus by remember { mutableStateOf(true) }
    var selectedLibraryId by remember { mutableStateOf<String?>(null) }
    var detailStack by remember { mutableStateOf<List<CachedMediaItem>>(emptyList()) }
    var personStack by remember { mutableStateOf<List<TvPersonRoute>>(emptyList()) }
    var activePlayerLaunch by remember { mutableStateOf<PlayerLaunchInput?>(null) }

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
    LaunchedEffect(container) {
        triggerUpdateCheck()
    }

    var lastHomeFocusKey by remember { mutableStateOf<String?>(null) }
    var pendingHomeRestoreKey by remember { mutableStateOf<String?>(null) }
    var lastLibraryFocusItemId by remember { mutableStateOf<String?>(null) }
    var pendingLibraryRestoreId by remember { mutableStateOf<String?>(null) }
    var lastFavoritesFocusItemId by remember { mutableStateOf<String?>(null) }
    var pendingFavoritesRestoreId by remember { mutableStateOf<String?>(null) }
    var pendingSearchRestorePersonId by remember { mutableStateOf<String?>(null) }

    val homeListState = rememberLazyListState()
    val libraryGridState = rememberLazyGridState()
    val favoritesGridState = rememberLazyGridState()

    val railRequesters = remember {
        TvNavDestination.entries.associateWith { FocusRequester() }
    }
    val contentEntryRequester = remember { FocusRequester() }

    val homeController = remember(session.serverId, session.userId) {
        HomeController(
            session = session,
            jellyfinClient = container.jellyfinClient,
            localStore = container.localStore,
            scope = scope,
        )
    }
    val libraryController = remember(session.serverId, session.userId) {
        LibraryController(
            session = session,
            jellyfinClient = container.jellyfinClient,
            localStore = container.localStore,
            scope = scope,
        )
    }
    val favoritesController = remember(session.serverId, session.userId) {
        FavoritesController(
            session = session,
            jellyfinClient = container.jellyfinClient,
            scope = scope,
        )
    }
    val searchController = remember(session.serverId, session.userId) {
        SearchController(
            session = session,
            jellyfinClient = container.jellyfinClient,
            scope = scope,
        )
    }

    DisposableEffect(homeController, libraryController, favoritesController, searchController) {
        homeController.start()
        onDispose {
            homeController.stop()
            libraryController.cancelJobs()
            favoritesController.cancelJobs()
            searchController.cancelJobs()
        }
    }

    val libraries by homeController.libraries.collectAsState()

    LaunchedEffect(Unit) {
        runCatching { railRequesters.getValue(TvNavDestination.HOME).requestFocus() }
    }

    val activeDetailItem = detailStack.lastOrNull()
    val activePersonRoute = personStack.lastOrNull()

    fun schedulePendingRestoreIfRoot() {
        when (activeDestination) {
            TvNavDestination.HOME -> pendingHomeRestoreKey = lastHomeFocusKey
            TvNavDestination.LIBRARY -> pendingLibraryRestoreId = lastLibraryFocusItemId
            TvNavDestination.FAVORITES -> pendingFavoritesRestoreId = lastFavoritesFocusItemId
            else -> Unit
        }
    }

    BackHandler(enabled = activePlayerLaunch == null) {
        when {
            personStack.isNotEmpty() -> {
                val nextStack = personStack.dropLast(1)
                personStack = nextStack
                pendingSearchRestorePersonId = nextStack.lastOrNull()?.personId ?: pendingSearchRestorePersonId
            }
            detailStack.isNotEmpty() -> {
                val nextStack = detailStack.dropLast(1)
                detailStack = nextStack
                if (nextStack.isEmpty()) {
                    schedulePendingRestoreIfRoot()
                }
            }
            !railHasFocus -> {
                runCatching { railRequesters.getValue(activeDestination).requestFocus() }
            }
            activeDestination != TvNavDestination.HOME -> {
                activeDestination = TvNavDestination.HOME
                runCatching { railRequesters.getValue(TvNavDestination.HOME).requestFocus() }
            }
            else -> onExitApplication()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        val playerLaunch = activePlayerLaunch
        when {
            playerLaunch != null -> {
                TvPlayerScreen(
                    container = container,
                    session = session,
                    launch = playerLaunch,
                    onKeepScreenOn = onKeepScreenOn,
                    onExit = {
                        activePlayerLaunch = null
                        onKeepScreenOn(false)
                    },
                )
            }

            activePersonRoute != null -> {
                val personController = remember(session.serverId, activePersonRoute.personId) {
                    PersonController(
                        session = session,
                        personId = activePersonRoute.personId,
                        initialName = activePersonRoute.name,
                        initialImageTag = activePersonRoute.imageTag,
                        initialRole = activePersonRoute.role,
                        jellyfinClient = container.jellyfinClient,
                        scope = scope,
                    )
                }
                DisposableEffect(personController) {
                    onDispose { personController.cancelJobs() }
                }
                TvPersonScreen(
                    controller = personController,
                    onBack = {
                        val nextStack = personStack.dropLast(1)
                        personStack = nextStack
                        pendingSearchRestorePersonId = nextStack.lastOrNull()?.personId ?: pendingSearchRestorePersonId
                    },
                    onOpenDetail = { item ->
                        personStack = emptyList()
                        detailStack = listOf(item)
                    },
                )
            }

            activeDetailItem != null -> {
                val detailController = remember(session.serverId, activeDetailItem.id) {
                    DetailController(
                        session = session,
                        seedItem = activeDetailItem,
                        jellyfinClient = container.jellyfinClient,
                        localStore = container.localStore,
                        colorExtractor = container.colorExtractor,
                        scope = scope,
                    )
                }
                DisposableEffect(detailController) {
                    detailController.start()
                    onDispose { detailController.stop() }
                }
                TvDetailScreen(
                    controller = detailController,
                    onBack = {
                        val nextStack = detailStack.dropLast(1)
                        detailStack = nextStack
                        if (nextStack.isEmpty()) {
                            schedulePendingRestoreIfRoot()
                        }
                    },
                    onOpenDetail = { nextItem ->
                        detailStack = detailStack + nextItem
                    },
                    onPlayRequest = { request ->
                        activePlayerLaunch = request.toPlayerLaunchInput()
                    },
                )
            }

            else -> {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .windowInsetsPadding(WindowInsets.displayCutout),
                ) {
                    TvLeftNavigationRail(
                        activeDestination = activeDestination,
                        railRequesters = railRequesters,
                        hasUpdateAvailable = updateCheckResult is UpdateCheckResult.UpdateAvailable,
                        onSelectDestination = { activeDestination = it },
                        onFocusChanged = { railHasFocus = it },
                    )

                    val activeRailRequester = railRequesters.getValue(activeDestination)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .focusGroup(),
                    ) {
                        when (activeDestination) {
                            TvNavDestination.HOME -> {
                                TvHomeScreen(
                                    controller = homeController,
                                    listState = homeListState,
                                    contentEntryRequester = contentEntryRequester,
                                    activeRailRequester = activeRailRequester,
                                    restoreFocusKey = pendingHomeRestoreKey,
                                    onClearRestoreFocusKey = { pendingHomeRestoreKey = null },
                                    onRememberFocusKey = { lastHomeFocusKey = it },
                                    onOpenDetail = { item -> detailStack = listOf(item) },
                                    onOpenLibrary = { lib ->
                                        selectedLibraryId = lib.id
                                        activeDestination = TvNavDestination.LIBRARY
                                        runCatching { railRequesters.getValue(TvNavDestination.LIBRARY).requestFocus() }
                                    },
                                )
                            }

                            TvNavDestination.LIBRARY -> {
                                TvLibraryScreen(
                                    libraries = libraries,
                                    selectedLibraryId = selectedLibraryId,
                                    onSelectLibrary = { selectedLibraryId = it.id },
                                    controller = libraryController,
                                    gridState = libraryGridState,
                                    contentEntryRequester = contentEntryRequester,
                                    activeRailRequester = activeRailRequester,
                                    restoreFocusItemId = pendingLibraryRestoreId,
                                    onClearRestoreFocusItemId = { pendingLibraryRestoreId = null },
                                    onRememberFocusItemId = { lastLibraryFocusItemId = it },
                                    onOpenDetail = { item -> detailStack = listOf(item) },
                                )
                            }

                            TvNavDestination.FAVORITES -> {
                                TvFavoritesScreen(
                                    controller = favoritesController,
                                    gridState = favoritesGridState,
                                    activeRailRequester = activeRailRequester,
                                    restoreFocusItemId = pendingFavoritesRestoreId,
                                    onClearRestoreFocusItemId = { pendingFavoritesRestoreId = null },
                                    onRememberFocusItemId = { lastFavoritesFocusItemId = it },
                                    onOpenDetail = { item -> detailStack = listOf(item) },
                                )
                            }

                            TvNavDestination.SEARCH -> {
                                TvSearchScreen(
                                    controller = searchController,
                                    activeRailRequester = activeRailRequester,
                                    restorePersonId = pendingSearchRestorePersonId,
                                    onClearRestorePersonId = { pendingSearchRestorePersonId = null },
                                    onOpenDetail = { item -> detailStack = listOf(item) },
                                    onOpenPerson = { personId, name, imageTag, role ->
                                        pendingSearchRestorePersonId = personId
                                        personStack = listOf(
                                            TvPersonRoute(
                                                personId = personId,
                                                name = name,
                                                imageTag = imageTag,
                                                role = role,
                                            ),
                                        )
                                    },
                                )
                            }

                            TvNavDestination.SETTINGS -> {
                                TvSettingsScreen(
                                    container = container,
                                    session = session,
                                    appLanguage = appLanguage,
                                    appearanceMode = appearanceMode,
                                    resolutionCap = resolutionCap,
                                    updateResult = updateCheckResult,
                                    isCheckingUpdates = isCheckingUpdates,
                                    onCheckForUpdates = triggerUpdateCheck,
                                    contentEntryRequester = contentEntryRequester,
                                    activeRailRequester = activeRailRequester,
                                    onSelectLanguage = onSelectLanguage,
                                    onSelectAppearance = onSelectAppearance,
                                    onSelectResolutionCap = onSelectResolutionCap,
                                    onSignOut = onSignOut,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TvLeftNavigationRail(
    activeDestination: TvNavDestination,
    railRequesters: Map<TvNavDestination, FocusRequester>,
    hasUpdateAvailable: Boolean = false,
    onSelectDestination: (TvNavDestination) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(
        modifier = Modifier
            .width(96.dp)
            .fillMaxHeight()
            .background(colors.surfaceContainerLow),
    ) {
        val compactHeight = maxHeight < 500.dp
        val vPad = if (compactHeight) 12.dp else 28.dp
        val itemGap = if (compactHeight) 6.dp else 12.dp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(vertical = vPad, horizontal = 12.dp)
                .onFocusChanged { onFocusChanged(it.hasFocus) }
                .focusGroup(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(itemGap),
        ) {
            AurefinJellyfishLogo(
                size = if (compactHeight) 30.dp else 38.dp,
                showBackdrop = false,
                modifier = Modifier.padding(bottom = if (compactHeight) 4.dp else 12.dp),
            )

            TvNavDestination.entries.forEach { destination ->
                val requester = railRequesters.getValue(destination)
                TvRailItem(
                    destination = destination,
                    selected = destination == activeDestination,
                    showBadge = destination == TvNavDestination.SETTINGS && hasUpdateAvailable,
                    compact = compactHeight,
                    modifier = Modifier.focusRequester(requester),
                    onClick = { onSelectDestination(destination) },
                    onFocused = { onSelectDestination(destination) },
                )
            }
        }
    }
}

@Composable
private fun TvRailItem(
    destination: TvNavDestination,
    selected: Boolean,
    showBadge: Boolean = false,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onFocused: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val strings = aurefinStrings()
    val label = destination.localizedLabel(strings)
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(16.dp)

    val containerColor = when {
        isFocused -> colors.primaryContainer
        selected -> colors.secondaryContainer.copy(alpha = 0.72f)
        else -> Color.Transparent
    }
    val contentColor = when {
        isFocused -> colors.onPrimaryContainer
        selected -> colors.onSecondaryContainer
        else -> colors.onSurfaceVariant
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                val scale = if (isFocused) 1.06f else 1f
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(containerColor)
            .then(
                if (isFocused) {
                    Modifier.border(2.5.dp, colors.primary, shape)
                } else {
                    Modifier
                },
            )
            .onFocusChanged { state ->
                if (state.isFocused) onFocused()
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = if (compact) 6.dp else 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp),
    ) {
        Box {
            Icon(
                imageVector = destination.icon,
                contentDescription = if (showBadge) strings.navSettingsWithUpdate else label,
                tint = contentColor,
                modifier = Modifier.size(if (compact) 20.dp else 24.dp),
            )
            if (showBadge) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .align(Alignment.TopEnd)
                        .clip(CircleShape)
                        .background(colors.primary),
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun PlaybackLaunchRequest.toPlayerLaunchInput(): PlayerLaunchInput = PlayerLaunchInput(
    itemId = itemId,
    title = title,
    subtitle = subtitle,
    mediaSourceId = mediaSourceId,
    audioStreamIndex = audioStreamIndex,
    subtitleStreamIndex = subtitleStreamIndex,
    startPositionTicks = startPositionTicks,
    chapters = chapters,
    posterUrl = posterUrl,
    episodeQueue = episodeQueue.map { entry ->
        PlayerQueueEntry(
            itemId = entry.itemId,
            title = entry.title,
            subtitle = entry.subtitle,
            startPositionTicks = entry.startPositionTicks,
            posterUrl = entry.posterUrl,
        )
    }.toImmutableList(),
    currentQueueIndex = queueIndex,
)

private fun CachedSession.toAuthSession(): JellyfinAuthSession = JellyfinAuthSession(
    serverId = serverId,
    serverName = serverName,
    serverUrl = serverUrl,
    userId = userId,
    username = username,
    accessToken = accessToken,
    deviceId = deviceId,
)

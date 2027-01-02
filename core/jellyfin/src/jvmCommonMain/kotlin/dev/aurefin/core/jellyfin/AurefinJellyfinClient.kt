package dev.aurefin.core.jellyfin

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.serialization.json.Json
import org.jellyfin.sdk.Jellyfin
import org.jellyfin.sdk.JellyfinOptions
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.authenticationApi
import org.jellyfin.sdk.api.client.extensions.filterApi
import org.jellyfin.sdk.api.client.extensions.itemUpdateApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.playlistApi
import org.jellyfin.sdk.api.client.extensions.mediaInfoApi
import org.jellyfin.sdk.api.client.extensions.personApi
import org.jellyfin.sdk.api.client.extensions.sessionApi
import org.jellyfin.sdk.api.client.extensions.showApi
import org.jellyfin.sdk.api.client.extensions.systemApi
import org.jellyfin.sdk.api.client.extensions.userApi
import org.jellyfin.sdk.api.client.extensions.userDataApi
import org.jellyfin.sdk.api.client.extensions.userViewApi
import org.jellyfin.sdk.api.operations.MediaSegmentApi
import org.jellyfin.sdk.createJellyfin
import org.jellyfin.sdk.discovery.RecommendedServerIssue
import org.jellyfin.sdk.model.ClientInfo
import org.jellyfin.sdk.model.DeviceInfo
import org.jellyfin.sdk.model.api.AuthenticateUserByName
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.CreatePlaylistDto
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.MediaSegmentType
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.PlayMethod
import org.jellyfin.sdk.model.api.PlaybackInfoDto
import org.jellyfin.sdk.model.api.PlaybackOrder
import org.jellyfin.sdk.model.api.PlaybackProgressInfo
import org.jellyfin.sdk.model.api.PlaybackStartInfo
import org.jellyfin.sdk.model.api.PlaybackStopInfo
import org.jellyfin.sdk.model.api.QuickConnectDto
import org.jellyfin.sdk.model.api.RepeatMode
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.SubtitleDeliveryMethod
import java.util.UUID

class AurefinJellyfinClient(
    private val clientVersion: String = "0.4.3",
    private val hostName: String = defaultHostName(),
    private val clientName: String = "Aurefin",
    configureJellyfin: JellyfinOptions.Builder.() -> Unit = {},
) {
    // Lazy so constructing AurefinJellyfinClient never parses JVM cacerts / initializes OkHttpClient on EDT.
    private val sdk: Jellyfin by lazy {
        createJellyfin {
            clientInfo = ClientInfo(name = clientName, version = clientVersion)
            deviceInfo = DeviceInfo(id = generateOrDefaultDeviceId(), name = "$clientName on $hostName")
            configureJellyfin()
        }
    }

    @Volatile
    private var activeApi: ApiClient? = null

    @Volatile
    private var activeUserId: UUID? = null

    @Volatile
    private var activeDeviceId: String = generateOrDefaultDeviceId()

    @Volatile
    private var activeAccessToken: String? = null

    @Volatile
    private var preferMpegTsHls: Boolean = false

    fun setPreferMpegTsHls(enabled: Boolean) {
        preferMpegTsHls = enabled
    }

    @Volatile
    private var failoverHandler: (suspend (failedUrl: String) -> String?)? = null

    private val _activeServerUrl = MutableStateFlow("")
    val activeServerUrl: StateFlow<String> = _activeServerUrl.asStateFlow()

    private val _sessionExpiredEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val sessionExpiredEvents: SharedFlow<Unit> = _sessionExpiredEvents.asSharedFlow()

    private val sessionExpiredEmitted = AtomicBoolean(false)

    fun setFailoverHandler(handler: (suspend (failedUrl: String) -> String?)?) {
        failoverHandler = handler
    }

    private fun buildDeviceInfo(deviceId: String): DeviceInfo =
        DeviceInfo(id = deviceId, name = "$clientName on $hostName")

    /**
     * Atomically switches the active Jellyfin SDK base URL while keeping the authenticated
     * access token and device identity intact (zero re-login, immediate failover/recovery).
     */
    fun switchBaseUrl(newUrl: String) {
        val normalized = ServerAddressCodec.normalizeUrl(newUrl)
        if (normalized.isBlank()) return
        val token = activeAccessToken
        val deviceInfo = buildDeviceInfo(activeDeviceId)
        if (token != null) {
            activeApi = sdk.createApi(
                baseUrl = normalized,
                accessToken = token,
                deviceInfo = deviceInfo,
            )
        }
        if (_activeServerUrl.value != normalized) {
            _activeServerUrl.value = normalized
        }
    }

    @Volatile
    private var hardwareCapabilities: ClientHardwareDecodeCapabilities = ClientHardwareDecodeCapabilities()

    @Volatile
    private var hardwareCapabilitiesProvider: (() -> ClientHardwareDecodeCapabilities)? = null

    fun setHardwareCapabilitiesProvider(provider: () -> ClientHardwareDecodeCapabilities) {
        hardwareCapabilitiesProvider = provider
    }

    fun updateHardwareCapabilities(capabilities: ClientHardwareDecodeCapabilities) {
        hardwareCapabilities = capabilities
    }

    fun currentHardwareCapabilities(): ClientHardwareDecodeCapabilities {
        val current = hardwareCapabilities
        if (current.probedByHardwareApi) return current
        val probed = runCatching { hardwareCapabilitiesProvider?.invoke() }.getOrNull()
        if (probed != null) {
            hardwareCapabilities = probed
            return probed
        }
        return current
    }

    fun discoverLocalServers(): Flow<DiscoveredServer> = flow {
        sdk.discovery.discoverLocalServers().collect { info ->
            emit(
                DiscoveredServer(
                    id = info.id,
                    name = info.name,
                    url = info.address.trimEnd('/'),
                ),
            )
        }
    }.flowOn(Dispatchers.IO)

    private inline fun <T> runSuspendCatching(block: () -> T): Result<T> {
        return try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun probeServer(rawUrl: String): Result<DiscoveredServer> = withContext(Dispatchers.IO) {
        runSuspendCatching {
            val trimmedRaw = rawUrl.trim()
            val hasExplicitScheme = trimmedRaw.startsWith("http://", ignoreCase = true) ||
                trimmedRaw.startsWith("https://", ignoreCase = true)
            val normalized = normalizeServerUrl(rawUrl)
            var bestUrl = normalized
            var bestName = normalized
            var bestId = normalized
            var bestVersion: String? = null

            // When the caller specifies an explicit http(s):// URL, probe it directly first so
            // plaintext HTTP endpoints don't stall waiting for SDK discovery's HTTPS TLS timeout.
            val directInfo = if (hasExplicitScheme) {
                runSuspendCatching {
                    sdk.createApi(baseUrl = normalized).systemApi.getPublicSystemInfo().content
                }.getOrNull()
            } else {
                null
            }

            if (directInfo != null) {
                bestUrl = normalized
                bestName = directInfo.serverName ?: normalized
                bestId = directInfo.id ?: normalized
                bestVersion = directInfo.version
            } else {
                val candidates = sdk.discovery.getAddressCandidates(normalized)
                val recommended = sdk.discovery.getRecommendedServers(candidates)
                val collected = recommended.mapNotNull { result ->
                    val info = result.systemInfo.getOrNull()
                    if (info != null && result.issues.none { it is RecommendedServerIssue.InvalidProductName }) {
                        result.address.trimEnd('/') to info
                    } else {
                        null
                    }
                }

                if (collected.isNotEmpty()) {
                    val (url, info) = collected.first()
                    bestUrl = url
                    bestName = info.serverName ?: url
                    bestId = info.id ?: url
                    bestVersion = info.version
                } else {
                    val directApi = sdk.createApi(baseUrl = normalized)
                    val info = directApi.systemApi.getPublicSystemInfo().content
                    bestUrl = normalized
                    bestName = info.serverName ?: normalized
                    bestId = info.id ?: normalized
                    bestVersion = info.version
                }
            }

            val qcEnabled = runSuspendCatching {
                sdk.createApi(baseUrl = bestUrl).authenticationApi.getQuickConnectEnabled().content
            }.getOrDefault(false)

            DiscoveredServer(
                id = bestId,
                name = bestName,
                url = bestUrl,
                version = bestVersion,
                quickConnectEnabled = qcEnabled,
            )
        }
    }

    suspend fun authenticateByPassword(
        server: DiscoveredServer,
        username: String,
        password: String,
        deviceId: String = UUID.randomUUID().toString(),
    ): Result<JellyfinAuthSession> = withContext(Dispatchers.IO) {
        runSuspendCatching {
            val deviceInfo = buildDeviceInfo(deviceId)
            val api = sdk.createApi(baseUrl = server.url, deviceInfo = deviceInfo)
            val auth = api.authenticationApi.authenticateUserByName(
                AuthenticateUserByName(username = username.trim(), pw = password),
            ).content
            val token = requireNotNull(auth.accessToken) { "Server returned empty access token" }
            val user = requireNotNull(auth.user) { "Server returned empty user profile" }

            api.update(accessToken = token)
            activeApi = api
            activeUserId = user.id
            activeDeviceId = deviceId
            activeAccessToken = token
            sessionExpiredEmitted.set(false)
            _activeServerUrl.value = server.url.trimEnd('/')

            JellyfinAuthSession(
                serverId = auth.serverId ?: server.id,
                serverName = server.name,
                serverUrl = server.url,
                userId = user.id.toString(),
                username = user.name ?: username.trim(),
                accessToken = token,
                deviceId = deviceId,
            )
        }
    }

    suspend fun initiateQuickConnect(
        serverUrl: String,
        deviceId: String = UUID.randomUUID().toString(),
    ): Result<QuickConnectChallenge> = withContext(Dispatchers.IO) {
        runSuspendCatching {
            val api = sdk.createApi(
                baseUrl = serverUrl.trimEnd('/'),
                deviceInfo = buildDeviceInfo(deviceId),
            )
            activeDeviceId = deviceId
            val state = api.authenticationApi.initiateQuickConnect().content
            QuickConnectChallenge(
                secret = state.secret,
                code = state.code,
                authenticated = state.authenticated,
            )
        }
    }

    suspend fun pollQuickConnect(
        server: DiscoveredServer,
        secret: String,
    ): Result<JellyfinAuthSession?> = withContext(Dispatchers.IO) {
        runSuspendCatching {
            val deviceInfo = buildDeviceInfo(activeDeviceId)
            val api = sdk.createApi(baseUrl = server.url, deviceInfo = deviceInfo)
            val state = api.authenticationApi.getQuickConnectState(secret = secret).content
            if (!state.authenticated) {
                return@runSuspendCatching null
            }
            val auth = api.authenticationApi.authenticateWithQuickConnect(QuickConnectDto(secret = secret)).content
            val token = requireNotNull(auth.accessToken) { "Quick Connect returned empty access token" }
            val user = requireNotNull(auth.user) { "Quick Connect returned empty user" }
            api.update(accessToken = token)
            activeApi = api
            activeUserId = user.id
            activeAccessToken = token
            sessionExpiredEmitted.set(false)
            _activeServerUrl.value = server.url.trimEnd('/')

            JellyfinAuthSession(
                serverId = auth.serverId ?: server.id,
                serverName = server.name,
                serverUrl = server.url,
                userId = user.id.toString(),
                username = user.name ?: "User",
                accessToken = token,
                deviceId = activeDeviceId,
            )
        }
    }

    private val adminGateCache = JellyfinAdminGateCache()

    fun restoreSession(session: JellyfinAuthSession) {
        val deviceInfo = buildDeviceInfo(session.deviceId)
        val normalized = session.serverUrl.trimEnd('/')
        if (activeUserId?.toString() != session.userId || _activeServerUrl.value != normalized) {
            adminGateCache.clear()
        }
        activeDeviceId = session.deviceId
        activeUserId = UUID.fromString(session.userId)
        activeAccessToken = session.accessToken
        sessionExpiredEmitted.set(false)
        _activeServerUrl.value = normalized
        activeApi = sdk.createApi(
            baseUrl = normalized,
            accessToken = session.accessToken,
            deviceInfo = deviceInfo,
        )
    }

    /**
     * Pure in-memory classloading warmup for JDK 25 AOT training runs (`aurefin.aot.trainingMode=true`).
     * Exercises Jellyfin SDK, OkHttp factory, API endpoint descriptors, and `kotlinx.serialization`
     * (`BaseItemDto`) without opening any network socket.
     */
    fun warmUpForAotTraining() {
        val api = activeApi ?: sdk.createApi(
            baseUrl = "http://127.0.0.1:1",
            accessToken = "aot-offline-token",
            deviceInfo = buildDeviceInfo(activeDeviceId),
        )
        runCatching {
            api.userViewApi
            api.libraryApi
            api.showApi
            api.userApi
            api.userDataApi
        }
        runCatching {
            val json = Json {
                ignoreUnknownKeys = true
                isLenient = true
            }
            json.decodeFromString(
                BaseItemDto.serializer(),
                """{"Id":"00000000-0000-4000-8000-000000000001","Type":"Movie","Name":"AOT"}""",
            )
        }
    }

    /**
     * Best-effort server-side session revocation (`POST /Sessions/Logout`) with bounded timeout,
     * followed unconditionally by [clearSession] so local sign-out never blocks on network failures.
     */
    suspend fun logoutSession(timeoutMs: Long = 3_000L) {
        val api = activeApi
        if (api != null) {
            withContext(Dispatchers.IO) {
                withTimeoutOrNull(timeoutMs) {
                    runSuspendCatching {
                        api.sessionApi.reportSessionEnded()
                    }
                }
            }
        }
        clearSession()
    }

    fun clearSession() {
        adminGateCache.clear()
        activeApi = null
        activeUserId = null
        activeAccessToken = null
        sessionExpiredEmitted.set(false)
        _activeServerUrl.value = ""
    }

    /**
     * Checks `user.policy.isAdministrator` and caches the result per `(serverUrl, userId)` session.
     */
    suspend fun fetchCurrentUserIsAdministrator(): Result<Boolean> = executeWithFailover { api ->
        val serverKey = api.baseUrl?.trimEnd('/').orEmpty()
        val userKey = activeUserId?.toString().orEmpty()
        adminGateCache.get(serverKey, userKey)?.let { return@executeWithFailover it }

        val user = api.userApi.getCurrentUser().content
        val isAdmin = user.policy?.isAdministrator == true
        adminGateCache.put(serverKey, userKey, isAdmin)
        isAdmin
    }

    suspend fun refreshItemMetadata(
        itemId: String,
        mode: JellyfinMetadataRefreshMode,
    ): Result<Unit> = executeWithFailover { api ->
        api.libraryApi.refreshItem(
            itemId = UUID.fromString(itemId),
            metadataRefreshMode = mode.sdkMode,
            imageRefreshMode = if (mode.replaceAllImages) {
                org.jellyfin.sdk.model.api.MetadataRefreshMode.FULL_REFRESH
            } else {
                org.jellyfin.sdk.model.api.MetadataRefreshMode.DEFAULT
            },
            replaceAllMetadata = mode.replaceAllMetadata,
            replaceAllImages = mode.replaceAllImages,
        )
        Unit
    }

    suspend fun triggerLibraryScan(): Result<Unit> = executeWithFailover { api ->
        api.libraryApi.refreshLibrary()
        Unit
    }

    /**
     * Safe partial metadata update: ALWAYS fetches the full [org.jellyfin.sdk.model.api.BaseItemDto]
     * first and applies only non-null fields from [patch] via `copy(...)` before calling `updateItem`.
     */
    suspend fun updateItemMetadata(
        itemId: String,
        patch: JellyfinMetadataPatch,
    ): Result<Unit> = executeWithFailover { api ->
        val uuid = UUID.fromString(itemId)
        val userId = requireUserId()
        val existing = api.libraryApi.getItem(itemId = uuid, userId = userId).content
        val merged = patch.applyTo(existing)
        api.itemUpdateApi.updateItem(itemId = uuid, data = merged)
        Unit
    }

    suspend fun deleteItem(itemId: String): Result<Unit> = executeWithFailover { api ->
        api.libraryApi.deleteItem(itemId = UUID.fromString(itemId))
        Unit
    }

    private fun notifyIfSessionExpired(error: Throwable?) {
        if (error != null && activeAccessToken != null && JellyfinErrorMapper.isUnauthorizedError(error)) {
            if (sessionExpiredEmitted.compareAndSet(false, true)) {
                _sessionExpiredEvents.tryEmit(Unit)
            }
        }
    }

    private suspend fun <T> executeWithFailover(
        block: suspend (ApiClient) -> T,
    ): Result<T> = withContext(Dispatchers.IO) {
        val firstApi = runSuspendCatching { requireApi() }.getOrElse { return@withContext Result.failure(it) }
        val firstResult = runSuspendCatching { block(firstApi) }
        if (firstResult.isSuccess) return@withContext firstResult

        val err = firstResult.exceptionOrNull()
        notifyIfSessionExpired(err)
        val failedUrl = firstApi.baseUrl?.trimEnd('/').orEmpty()
        val handler = failoverHandler
        if (err != null && handler != null && failedUrl.isNotBlank() && isFailoverEligible(err)) {
            val switchedUrl = runSuspendCatching { handler(failedUrl) }.getOrNull()
            if (!switchedUrl.isNullOrBlank()) {
                switchBaseUrl(switchedUrl)
                val retryApi = runSuspendCatching { requireApi() }.getOrNull()
                if (retryApi != null) {
                    val retryResult = runSuspendCatching { block(retryApi) }
                    if (retryResult.isFailure) {
                        notifyIfSessionExpired(retryResult.exceptionOrNull())
                    }
                    return@withContext retryResult
                }
            }
        }
        firstResult
    }

    private fun isFailoverEligible(error: Throwable): Boolean {
        var cur: Throwable? = error
        while (cur != null) {
            val name = cur.javaClass.simpleName
            val msg = cur.message.orEmpty()
            if (msg.contains("401") || msg.contains("403") || msg.contains("404")) return false
            if (cur is java.io.IOException ||
                name.contains("Timeout", ignoreCase = true) ||
                name.contains("Connect", ignoreCase = true) ||
                name.contains("Unresolved", ignoreCase = true) ||
                name.contains("Socket", ignoreCase = true) ||
                name.contains("NoRoute", ignoreCase = true) ||
                name.contains("Network", ignoreCase = true)
            ) {
                return true
            }
            cur = cur.cause
        }
        return false
    }

    suspend fun fetchUserLibraries(): Result<ImmutableList<JellyfinLibrarySummary>> = executeWithFailover { api ->
        val userId = requireUserId()
        val response = api.userViewApi.getUserViews(userId = userId).content
        response.items
            .filter { dto ->
                val type = dto.collectionType?.serialName?.lowercase() ?: ""
                type in ALLOWED_LIBRARY_TYPES
            }
            .map { dto ->
                JellyfinLibrarySummary(
                    id = dto.id.toString(),
                    name = dto.name ?: "Library",
                    collectionType = dto.collectionType?.serialName ?: "unknown",
                    imageTag = JellyfinImageFallbackResolver.resolvePosterTag(dto),
                )
            }
            .toImmutableList()
    }

    suspend fun fetchResumeItems(limit: Int = 20): Result<ImmutableList<JellyfinMediaSummary>> = executeWithFailover { api ->
        val userId = requireUserId()
        val response = api.libraryApi.getResumeItems(
            userId = userId,
            limit = limit,
            fields = JellyfinSlimFields.LIST_FIELDS,
            enableImageTypes = JellyfinSlimFields.LIST_IMAGE_TYPES,
            mediaTypes = listOf(org.jellyfin.sdk.model.api.MediaType.VIDEO),
        ).content
        response.items.map { it.toSummary(parentFallback = null) }.toImmutableList()
    }

    suspend fun fetchLatestItems(
        parentId: String? = null,
        limit: Int = 24,
    ): Result<ImmutableList<JellyfinMediaSummary>> = executeWithFailover { api ->
        val userId = requireUserId()
        val parentUuid = parentId?.let(UUID::fromString)
        val filtered = api.libraryApi.getLatestMedia(
            userId = userId,
            parentId = parentUuid,
            limit = limit,
            fields = JellyfinSlimFields.LIST_FIELDS,
            enableImageTypes = JellyfinSlimFields.LIST_IMAGE_TYPES,
            includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES),
        ).content.map { it.toSummary(parentFallback = parentId) }
        if (filtered.isNotEmpty()) return@executeWithFailover filtered.toImmutableList()

        // Some servers (observed on Jellyfin 12.x) return an empty list whenever `includeItemTypes`
        // is present on /Items/Latest. Retry without the server-side filter and narrow to
        // movies/series locally so the home "latest" rail still fills in.
        val unfiltered = api.libraryApi.getLatestMedia(
            userId = userId,
            parentId = parentUuid,
            limit = limit,
            fields = JellyfinSlimFields.LIST_FIELDS,
            enableImageTypes = JellyfinSlimFields.LIST_IMAGE_TYPES,
        ).content.map { it.toSummary(parentFallback = parentId) }
        unfiltered
            .filter {
                it.itemType == BaseItemKind.MOVIE.serialName || it.itemType == BaseItemKind.SERIES.serialName
            }
            .toImmutableList()
    }

    /**
     * "Next Up" rail: the next unwatched episode per in-progress series (`/Shows/NextUp`).
     * Only slim list fields are requested (Red Line #3).
     */
    suspend fun fetchNextUp(limit: Int = 20): Result<ImmutableList<JellyfinMediaSummary>> = executeWithFailover { api ->
        val userId = requireUserId()
        val response = api.showApi.getNextUp(
            userId = userId,
            limit = limit,
            fields = JellyfinSlimFields.LIST_FIELDS,
            enableImageTypes = JellyfinSlimFields.LIST_IMAGE_TYPES,
        ).content
        response.items.map { it.toSummary(parentFallback = null) }.toImmutableList()
    }

    /**
     * Server-side favorites filtered by item family (Movies / Series / Episodes), paged by
     * [startIndex]/[limit] for the Favorites aggregation page.
     */
    suspend fun fetchFavoriteItems(
        itemTypes: List<JellyfinFavoriteItemType>,
        startIndex: Int = 0,
        limit: Int = 60,
    ): Result<JellyfinPageResult> = executeWithFailover { api ->
        val userId = requireUserId()
        val kinds = itemTypes.map { type ->
            when (type) {
                JellyfinFavoriteItemType.MOVIE -> BaseItemKind.MOVIE
                JellyfinFavoriteItemType.SERIES -> BaseItemKind.SERIES
                JellyfinFavoriteItemType.EPISODE -> BaseItemKind.EPISODE
            }
        }
        val result = api.libraryApi.getItems(
            userId = userId,
            includeItemTypes = kinds,
            isFavorite = true,
            recursive = true,
            sortBy = listOf(ItemSortBy.SORT_NAME),
            sortOrder = listOf(SortOrder.ASCENDING),
            startIndex = startIndex,
            limit = limit,
            fields = JellyfinSlimFields.LIST_FIELDS,
            enableImageTypes = JellyfinSlimFields.LIST_IMAGE_TYPES,
        ).content
        JellyfinPageResult(
            items = result.items.map { it.toSummary(parentFallback = null) }.toImmutableList(),
            totalRecordCount = result.totalRecordCount,
        )
    }

    /**
     * Global cross-library search: concurrently queries media items
     * (Movies / Series / Episodes / BoxSets) and `/Persons`, then groups the result.
     * Uses slim list fields only (Red Line #3).
     */
    suspend fun searchGlobal(
        query: String,
        limit: Int = 20,
    ): Result<JellyfinGlobalSearchResult> = executeWithFailover { api ->
        val term = query.trim()
        if (term.isEmpty()) return@executeWithFailover JellyfinGlobalSearchResult()
        val userId = requireUserId()
        coroutineScope {
            val mediaDeferred = async {
                api.libraryApi.getItems(
                    userId = userId,
                    includeItemTypes = listOf(
                        BaseItemKind.MOVIE,
                        BaseItemKind.SERIES,
                        BaseItemKind.EPISODE,
                        BaseItemKind.BOX_SET,
                        BaseItemKind.PLAYLIST,
                    ),
                    recursive = true,
                    searchTerm = term,
                    limit = limit,
                    fields = JellyfinSlimFields.LIST_FIELDS,
                    enableImageTypes = JellyfinSlimFields.LIST_IMAGE_TYPES,
                ).content.items.map { it.toSummary(parentFallback = null) }
            }
            val peopleDeferred = async {
                // Person index is optional on some servers: degrade gracefully to media-only results.
                runCatching {
                    api.personApi.getPersons(
                        userId = userId,
                        searchTerm = term,
                        limit = limit,
                        enableImageTypes = listOf(ImageType.PRIMARY),
                    ).content.items.map { dto ->
                        val kind = dto.type.serialName
                        JellyfinPersonSearchResult(
                            id = dto.id.toString(),
                            name = dto.name ?: "Unknown",
                            type = kind.takeIf { !it.equals("Person", ignoreCase = true) },
                            primaryImageTag = dto.imageTags?.get(ImageType.PRIMARY),
                        )
                    }
                }.getOrElse { emptyList() }
            }
            JellyfinGlobalSearchResult.groupItems(
                items = mediaDeferred.await(),
                people = peopleDeferred.await(),
            )
        }
    }

    /** Person profile for the Person screen (resolved by item id via `/Users/{userId}/Items/{itemId}`). */
    suspend fun fetchPersonDetail(personId: String): Result<JellyfinPersonDetail> = executeWithFailover { api ->
        val userId = requireUserId()
        val dto = api.libraryApi.getItem(
            itemId = UUID.fromString(personId),
            userId = userId,
        ).content
        JellyfinPersonDetail(
            id = dto.id.toString(),
            name = dto.name ?: "Unknown",
            overview = dto.overview?.takeIf { it.isNotBlank() },
            birthDate = dto.premiereDate?.toLocalDate()?.toString(),
            deathDate = dto.endDate?.toLocalDate()?.toString(),
            birthPlace = dto.productionLocations?.firstOrNull()?.takeIf { it.isNotBlank() },
            primaryImageTag = dto.imageTags?.get(ImageType.PRIMARY),
        )
    }

    /**
     * Library works featuring a person (as cast or crew): movies + series, slim fields only.
     */
    suspend fun fetchItemsByPerson(
        personId: String,
        limit: Int = 60,
    ): Result<ImmutableList<JellyfinMediaSummary>> = executeWithFailover { api ->
        val userId = requireUserId()
        val result = api.libraryApi.getItems(
            userId = userId,
            personIds = listOf(UUID.fromString(personId)),
            recursive = true,
            includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES),
            limit = limit,
            fields = JellyfinSlimFields.LIST_FIELDS,
            enableImageTypes = JellyfinSlimFields.LIST_IMAGE_TYPES,
        ).content
        result.items.map { it.toSummary(parentFallback = null) }.toImmutableList()
    }

    suspend fun fetchLibraryItems(
        parentId: String,
        startIndex: Int = 0,
        limit: Int = 120,
        sortMode: JellyfinSortMode = JellyfinSortMode.NAME_ASC,
        searchTerm: String? = null,
        unplayedOnly: Boolean = false,
        favoritesOnly: Boolean = false,
        genres: List<String> = emptyList(),
        years: List<Int> = emptyList(),
        tags: List<String> = emptyList(),
        officialRatings: List<String> = emptyList(),
    ): Result<JellyfinPageResult> = executeWithFailover { api ->
        val userId = requireUserId()
        val (sortBy, sortOrder) = when (sortMode) {
            JellyfinSortMode.NAME_ASC -> listOf(ItemSortBy.SORT_NAME) to listOf(SortOrder.ASCENDING)
            JellyfinSortMode.NAME_DESC -> listOf(ItemSortBy.SORT_NAME) to listOf(SortOrder.DESCENDING)
            JellyfinSortMode.DATE_ADDED_DESC -> listOf(ItemSortBy.DATE_CREATED) to listOf(SortOrder.DESCENDING)
            JellyfinSortMode.DATE_PLAYED_DESC -> listOf(ItemSortBy.DATE_PLAYED, ItemSortBy.SORT_NAME) to listOf(SortOrder.DESCENDING, SortOrder.ASCENDING)
            JellyfinSortMode.PREMIERE_YEAR_DESC -> listOf(ItemSortBy.PRODUCTION_YEAR, ItemSortBy.SORT_NAME) to listOf(SortOrder.DESCENDING, SortOrder.ASCENDING)
            JellyfinSortMode.PREMIERE_YEAR_ASC -> listOf(ItemSortBy.PRODUCTION_YEAR, ItemSortBy.SORT_NAME) to listOf(SortOrder.ASCENDING, SortOrder.ASCENDING)
            JellyfinSortMode.COMMUNITY_RATING_DESC -> listOf(ItemSortBy.COMMUNITY_RATING, ItemSortBy.SORT_NAME) to listOf(SortOrder.DESCENDING, SortOrder.ASCENDING)
            JellyfinSortMode.RANDOM -> listOf(ItemSortBy.RANDOM) to listOf(SortOrder.ASCENDING)
        }
        val result = api.libraryApi.getItems(
            userId = userId,
            parentId = UUID.fromString(parentId),
            recursive = true,
            includeItemTypes = listOf(
                BaseItemKind.MOVIE,
                BaseItemKind.SERIES,
                BaseItemKind.BOX_SET,
                BaseItemKind.PLAYLIST,
                BaseItemKind.VIDEO,
            ),
            sortBy = sortBy,
            sortOrder = sortOrder,
            startIndex = startIndex,
            limit = limit,
            searchTerm = searchTerm?.takeIf { it.isNotBlank() },
            isPlayed = if (unplayedOnly) false else null,
            isFavorite = if (favoritesOnly) true else null,
            genres = genres.takeIf { it.isNotEmpty() },
            years = years.takeIf { it.isNotEmpty() },
            tags = tags.takeIf { it.isNotEmpty() },
            officialRatings = officialRatings.takeIf { it.isNotEmpty() },
            fields = JellyfinSlimFields.LIST_FIELDS,
            enableImageTypes = JellyfinSlimFields.LIST_IMAGE_TYPES,
        ).content

        JellyfinPageResult(
            items = result.items.map { it.toSummary(parentFallback = parentId) }.toImmutableList(),
            totalRecordCount = result.totalRecordCount,
        )
    }

    /** Server-side filter facets (genres / years / tags / official ratings) for a library. */
    suspend fun fetchLibraryFilters(parentId: String): Result<JellyfinLibraryFilters> = executeWithFailover { api ->
        val userId = requireUserId()
        val result = api.filterApi.getQueryFiltersLegacy(
            userId = userId,
            parentId = UUID.fromString(parentId),
            includeItemTypes = listOf(
                BaseItemKind.MOVIE,
                BaseItemKind.SERIES,
                BaseItemKind.EPISODE,
                BaseItemKind.BOX_SET,
            ),
            mediaTypes = listOf(MediaType.VIDEO),
        ).content
        JellyfinLibraryFilters(
            genres = result.genres.orEmpty().sortedBy { it.lowercase() }.toImmutableList(),
            years = result.years.orEmpty().sortedDescending().toImmutableList(),
            tags = result.tags.orEmpty().sortedBy { it.lowercase() }.toImmutableList(),
            officialRatings = result.officialRatings.orEmpty()
                .sortedWith(compareBy<String> { it.length }.thenBy { it.lowercase() })
                .toImmutableList(),
        )
    }

    /** Direct children of a collection / BoxSet (movies, series, episodes or videos). */
    suspend fun fetchBoxSetItems(
        boxSetId: String,
        startIndex: Int = 0,
        limit: Int = 200,
    ): Result<JellyfinPageResult> = executeWithFailover { api ->
        val userId = requireUserId()
        val result = api.libraryApi.getItems(
            userId = userId,
            parentId = UUID.fromString(boxSetId),
            recursive = false,
            includeItemTypes = listOf(
                BaseItemKind.MOVIE,
                BaseItemKind.SERIES,
                BaseItemKind.EPISODE,
                BaseItemKind.VIDEO,
            ),
            startIndex = startIndex,
            limit = limit,
            fields = JellyfinSlimFields.LIST_FIELDS,
            enableImageTypes = JellyfinSlimFields.LIST_IMAGE_TYPES,
        ).content
        JellyfinPageResult(
            items = result.items.map { it.toSummary(parentFallback = boxSetId) }.toImmutableList(),
            totalRecordCount = result.totalRecordCount,
        )
    }

    /** Ordered entries of a playlist (`/Playlists/{playlistId}/Items`), including entry ids. */
    suspend fun fetchPlaylistItems(
        playlistId: String,
        startIndex: Int = 0,
        limit: Int = 200,
    ): Result<JellyfinPageResult> = executeWithFailover { api ->
        val userId = requireUserId()
        val result = api.playlistApi.getPlaylistItems(
            playlistId = UUID.fromString(playlistId),
            userId = userId,
            startIndex = startIndex,
            limit = limit,
            fields = JellyfinSlimFields.LIST_FIELDS,
            enableImageTypes = JellyfinSlimFields.LIST_IMAGE_TYPES,
        ).content
        JellyfinPageResult(
            items = result.items.map { it.toSummary(parentFallback = playlistId) }.toImmutableList(),
            totalRecordCount = result.totalRecordCount,
        )
    }

    /**
     * Random playable queue for Shuffle: movies + episodes under [parentId]
     * (library, series, box set or season), `SortBy=Random`, slim fields only.
     */
    suspend fun fetchShuffleItems(
        parentId: String,
        limit: Int = 50,
    ): Result<ImmutableList<JellyfinMediaSummary>> = executeWithFailover { api ->
        val userId = requireUserId()
        val result = api.libraryApi.getItems(
            userId = userId,
            parentId = UUID.fromString(parentId),
            recursive = true,
            includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.EPISODE, BaseItemKind.VIDEO),
            sortBy = listOf(ItemSortBy.RANDOM),
            sortOrder = listOf(SortOrder.ASCENDING),
            limit = limit,
            fields = JellyfinSlimFields.LIST_FIELDS,
            enableImageTypes = JellyfinSlimFields.LIST_IMAGE_TYPES,
        ).content
        result.items.map { it.toSummary(parentFallback = parentId) }.toImmutableList()
    }

    /** All playlists visible to the current user (`/Items?IncludeItemTypes=Playlist`). */
    suspend fun fetchUserPlaylists(): Result<ImmutableList<JellyfinPlaylistSummary>> = executeWithFailover { api ->
        val userId = requireUserId()
        val result = api.libraryApi.getItems(
            userId = userId,
            includeItemTypes = listOf(BaseItemKind.PLAYLIST),
            recursive = true,
            sortBy = listOf(ItemSortBy.SORT_NAME),
            sortOrder = listOf(SortOrder.ASCENDING),
            fields = JellyfinSlimFields.LIST_FIELDS,
            enableImageTypes = JellyfinSlimFields.LIST_IMAGE_TYPES,
        ).content
        result.items.map { dto ->
            JellyfinPlaylistSummary(
                id = dto.id.toString(),
                name = dto.name ?: "Playlist",
                itemCount = dto.childCount,
                primaryImageTag = JellyfinImageFallbackResolver.resolvePosterTag(dto),
            )
        }.toImmutableList()
    }

    /** Creates a new video playlist (optionally seeded with [itemIds]); returns its id. */
    suspend fun createPlaylist(
        name: String,
        itemIds: List<String> = emptyList(),
    ): Result<String> = executeWithFailover { api ->
        val userId = requireUserId()
        val result = api.playlistApi.createPlaylist(
            CreatePlaylistDto(
                name = name,
                ids = itemIds.map(UUID::fromString),
                userId = userId,
                mediaType = MediaType.VIDEO,
                users = emptyList(),
                isPublic = false,
            ),
        ).content
        result.id.toString()
    }

    /** Appends items to the end of a playlist. */
    suspend fun addItemToPlaylist(
        playlistId: String,
        itemIds: List<String>,
    ): Result<Unit> = executeWithFailover { api ->
        val userId = requireUserId()
        api.playlistApi.addItemToPlaylist(
            playlistId = UUID.fromString(playlistId),
            ids = itemIds.map(UUID::fromString),
            userId = userId,
        )
        Unit
    }

    /**
     * Removes entries from a playlist. [entryIds] are playlist entry ids
     * (`BaseItemDto.playlistItemId` returned by [fetchPlaylistItems]), not media item ids.
     */
    suspend fun removeItemFromPlaylist(
        playlistId: String,
        entryIds: List<String>,
    ): Result<Unit> = executeWithFailover { api ->
        api.playlistApi.removeItemFromPlaylist(
            playlistId = playlistId,
            entryIds = entryIds,
        )
        Unit
    }

    /**
     * Full detail fetch is ONLY triggered when opening the Detail screen (Red Line #3).
     */
    suspend fun fetchItemDetail(itemId: String): Result<JellyfinItemDetail> = executeWithFailover { api ->
        val userId = requireUserId()
        val dto = api.libraryApi.getItem(
            itemId = UUID.fromString(itemId),
            userId = userId,
        ).content
        dto.toDetail()
    }

    suspend fun fetchSeasons(seriesId: String): Result<ImmutableList<JellyfinSeasonSummary>> = executeWithFailover { api ->
        val userId = requireUserId()
        val response = api.showApi.getSeasons(
            seriesId = UUID.fromString(seriesId),
            userId = userId,
            enableImageTypes = JellyfinSlimFields.LIST_IMAGE_TYPES,
        ).content
        response.items.map { dto ->
            JellyfinSeasonSummary(
                id = dto.id.toString(),
                name = dto.name ?: "Season ${dto.indexNumber ?: 1}",
                seasonNumber = dto.indexNumber,
                episodeCount = dto.childCount,
                primaryImageTag = JellyfinImageFallbackResolver.resolvePosterTag(dto),
            )
        }.toImmutableList()
    }

    suspend fun fetchEpisodes(
        seriesId: String,
        seasonId: String? = null,
    ): Result<ImmutableList<JellyfinEpisodeSummary>> = executeWithFailover { api ->
        val userId = requireUserId()
        val response = api.showApi.getEpisodes(
            seriesId = UUID.fromString(seriesId),
            userId = userId,
            seasonId = seasonId?.let(UUID::fromString),
            fields = listOf(ItemFields.OVERVIEW, ItemFields.PRIMARY_IMAGE_ASPECT_RATIO),
            enableImageTypes = JellyfinSlimFields.LIST_IMAGE_TYPES,
        ).content
        response.items.map { dto ->
            JellyfinEpisodeSummary(
                id = dto.id.toString(),
                seriesId = dto.seriesId?.toString() ?: seriesId,
                seasonId = dto.seasonId?.toString() ?: seasonId,
                seasonNumber = dto.parentIndexNumber,
                episodeNumber = dto.indexNumber,
                name = dto.name ?: "Episode ${dto.indexNumber ?: ""}".trim(),
                overview = dto.overview,
                runtimeTicks = dto.runTimeTicks ?: 0L,
                playbackPositionTicks = dto.userData?.playbackPositionTicks ?: 0L,
                played = dto.userData?.played == true,
                primaryImageTag = JellyfinImageFallbackResolver.resolveEpisodeImageTag(dto, fallbackSeriesId = seriesId),
            )
        }.toImmutableList()
    }

    suspend fun fetchSimilarItems(
        itemId: String,
        limit: Int = 12,
    ): Result<ImmutableList<JellyfinMediaSummary>> = executeWithFailover { api ->
        val userId = requireUserId()
        val response = api.libraryApi.getSimilarItems(
            itemId = UUID.fromString(itemId),
            userId = userId,
            limit = limit,
            fields = JellyfinSlimFields.LIST_FIELDS,
        ).content
        response.items.map { it.toSummary(parentFallback = null) }.toImmutableList()
    }

    suspend fun setItemPlayed(itemId: String, played: Boolean): Result<Boolean> = executeWithFailover { api ->
        val userId = requireUserId()
        val uuid = UUID.fromString(itemId)
        val data = if (played) {
            api.userDataApi.markPlayedItem(itemId = uuid, userId = userId).content
        } else {
            api.userDataApi.markUnplayedItem(itemId = uuid, userId = userId).content
        }
        data.played
    }

    suspend fun setItemFavorite(itemId: String, favorite: Boolean): Result<Boolean> = executeWithFailover { api ->
        val userId = requireUserId()
        val uuid = UUID.fromString(itemId)
        val data = if (favorite) {
            api.userDataApi.markFavoriteItem(itemId = uuid, userId = userId).content
        } else {
            api.userDataApi.unmarkFavoriteItem(itemId = uuid, userId = userId).content
        }
        data.isFavorite
    }

    /**
     * Negotiates PlaybackInfo with Jellyfin using Aurefin's dynamically probed libmpv DeviceProfile:
     * - Hardware-decodable formats negotiate Direct Play with zero server transcoding.
     * - Unsupported codecs/bit depths (e.g., H.264 10-bit Hi10P, AV1 without HW decode) or bitrate/height
     *   caps automatically negotiate HLS transcoding while keeping ASS subtitles external (zero burn-in).
     */
    suspend fun resolvePlaybackPlan(
        itemId: String,
        mediaSourceId: String? = null,
        audioStreamIndex: Int? = null,
        subtitleStreamIndex: Int? = null,
        startPositionTicks: Long = 0L,
        qualityPreset: PlaybackQualityPreset = PlaybackQualityPreset.AUTO_HARDWARE,
        codecPreference: PlaybackCodecPreference = PlaybackCodecPreference.fromPreset(qualityPreset),
        bitrateLimit: PlaybackBitrateLimit = PlaybackBitrateLimit.fromPreset(qualityPreset),
    ): Result<JellyfinPlaybackPlan> = executeWithFailover { api ->
        val userId = requireUserId()
        val uuid = UUID.fromString(itemId)
        val serverBase = requireNotNull(api.baseUrl) { "Jellyfin baseUrl is missing" }.trimEnd('/')
        val token = api.accessToken
        val hwCaps = currentHardwareCapabilities()
        val effectiveMaxBitrateBps = if (codecPreference == PlaybackCodecPreference.FORCE_DIRECT) {
            PlaybackBitrateLimit.AUTO.maxBitrateBps
        } else {
            bitrateLimit.maxBitrateBps
        }

            val dto = PlaybackInfoDto(
                userId = userId,
                maxStreamingBitrate = effectiveMaxBitrateBps,
                startTimeTicks = startPositionTicks.takeIf { it > 0L },
                audioStreamIndex = audioStreamIndex,
                subtitleStreamIndex = subtitleStreamIndex,
                mediaSourceId = mediaSourceId,
                deviceProfile = AurefinDeviceProfileFactory.createForLibMpv(
                    capabilities = hwCaps,
                    qualityPreset = qualityPreset,
                    maxBitrateBps = effectiveMaxBitrateBps,
                    preferMpegTsHls = preferMpegTsHls,
                    codecPreference = codecPreference,
                    bitrateLimit = bitrateLimit,
                ),
                enableDirectPlay = true,
                enableDirectStream = true,
                enableTranscoding = true,
                allowVideoStreamCopy = true,
                allowAudioStreamCopy = true,
                autoOpenLiveStream = false,
            )

            val response = api.mediaInfoApi.getPostedPlaybackInfo(
                itemId = uuid,
                data = dto,
            ).content

            val sources = response.mediaSources
            val chosen = mediaSourceId?.let { targetId ->
                sources.firstOrNull { it.id == targetId }
            } ?: sources.firstOrNull()
                ?: error(JellyfinI18n.pick("Jellyfin 未返回可用的媒体源（MediaSource）", "Jellyfin returned no playable MediaSource", "Jellyfin から再生可能な MediaSource が返されませんでした"))

            val resolvedSourceId = chosen.id ?: itemId
            val playSessionId = response.playSessionId ?: UUID.randomUUID().toString()
            val option = chosen.toOption(sources.indexOf(chosen).coerceAtLeast(0))
            val transcodeReasons = JellyfinPlaybackUrlBuilder
                .extractTranscodeReasons(chosen.transcodingUrl)
                .toImmutableList()

            val (playMethod, streamUrl) = when {
                chosen.supportsDirectPlay && chosen.transcodingUrl.isNullOrBlank() -> {
                    JellyfinPlayMethod.DIRECT_PLAY to JellyfinPlaybackUrlBuilder.buildDirectPlayVideoUrl(
                        serverUrl = serverBase,
                        itemId = itemId,
                        mediaSourceId = resolvedSourceId,
                        accessToken = token,
                        playSessionId = playSessionId,
                    )
                }

                !chosen.transcodingUrl.isNullOrBlank() -> {
                    val method = if (chosen.supportsDirectStream && transcodeReasons.isEmpty()) {
                        JellyfinPlayMethod.DIRECT_STREAM
                    } else {
                        JellyfinPlayMethod.TRANSCODE
                    }
                    method to JellyfinPlaybackUrlBuilder.resolveServerRelativeUrl(
                        serverUrl = serverBase,
                        relativeOrAbsoluteUrl = chosen.transcodingUrl.orEmpty(),
                        accessToken = token,
                    )
                }

                else -> {
                    JellyfinPlayMethod.DIRECT_PLAY to JellyfinPlaybackUrlBuilder.buildDirectPlayVideoUrl(
                        serverUrl = serverBase,
                        itemId = itemId,
                        mediaSourceId = resolvedSourceId,
                        accessToken = token,
                        playSessionId = playSessionId,
                    )
                }
            }

            val externalSubtitles = chosen.mediaStreams.orEmpty()
                .filter { s ->
                    s.type == MediaStreamType.SUBTITLE &&
                        (s.isExternal || s.deliveryMethod == SubtitleDeliveryMethod.EXTERNAL)
                }
                .map { s ->
                    val label = s.displayTitle?.takeIf { it.isNotBlank() }
                        ?: listOfNotNull(s.language?.uppercase(), s.codec?.uppercase(), JellyfinI18n.pick("外挂", "External", "外部"))
                            .joinToString(" · ")
                            .ifBlank { JellyfinI18n.pick("字幕 #${s.index}", "Subtitle #${s.index}", "字幕 #${s.index}") }
                    JellyfinExternalSubtitle(
                        streamIndex = s.index,
                        title = label,
                        language = s.language,
                        codec = s.codec,
                        deliveryUrl = JellyfinPlaybackUrlBuilder.buildExternalSubtitleUrl(
                            serverUrl = serverBase,
                            itemId = itemId,
                            mediaSourceId = resolvedSourceId,
                            streamIndex = s.index,
                            codec = s.codec,
                            deliveryUrl = s.deliveryUrl,
                            accessToken = token,
                        ),
                        isDefault = s.index == subtitleStreamIndex || (subtitleStreamIndex == null && s.isDefault),
                        isForced = s.isForced,
                    )
                }
                .toImmutableList()

            val fontAttachments = chosen.mediaAttachments.orEmpty()
                .filter { att ->
                    val name = att.fileName.orEmpty().lowercase()
                    val mime = att.mimeType.orEmpty().lowercase()
                    val codec = att.codec.orEmpty().lowercase()
                    name.endsWith(".ttf") || name.endsWith(".otf") || name.endsWith(".ttc") ||
                        name.endsWith(".woff") || name.endsWith(".woff2") ||
                        mime.contains("font") || mime.contains("truetype") || mime.contains("opentype") ||
                        codec.contains("ttf") || codec.contains("otf")
                }
                .mapNotNull { att ->
                    val fileName = att.fileName?.takeIf { it.isNotBlank() } ?: "font_${att.index}.ttf"
                    val rawPath = att.deliveryUrl?.takeIf { it.isNotBlank() }
                        ?: "/Videos/$itemId/$resolvedSourceId/Attachments/${att.index}"
                    val url = JellyfinPlaybackUrlBuilder.resolveServerRelativeUrl(
                        serverUrl = serverBase,
                        relativeOrAbsoluteUrl = rawPath,
                        accessToken = token,
                    )
                    if (url.isBlank()) null else JellyfinFontAttachment(
                        fileName = fileName,
                        mimeType = att.mimeType,
                        deliveryUrl = url,
                    )
                }
                .toImmutableList()

            val authHeader = token?.takeIf { it.isNotBlank() }?.let { t ->
                """MediaBrowser Client="$clientName", Device="$clientName on $hostName", DeviceId="$activeDeviceId", Version="$clientVersion", Token="$t""""
            }

            val trickplayInfo = runCatching {
                val itemDto = api.libraryApi.getItem(itemId = uuid, userId = userId).content
                JellyfinTrickplayResolver.resolve(itemDto.trickplay, resolvedSourceId)
            }.getOrNull()

            val sourceVideoBitrateBps = chosen.mediaStreams.orEmpty()
                .firstOrNull { it.type == MediaStreamType.VIDEO }
                ?.bitRate
                ?.takeIf { it > 0 }
                ?.toLong()
            val streamContainer = JellyfinPlaybackUrlBuilder.resolveStreamContainer(
                playMethod = playMethod,
                sourceContainer = option.container,
                streamUrl = streamUrl,
            )

            JellyfinPlaybackPlan(
                itemId = itemId,
                playSessionId = playSessionId,
                mediaSourceId = resolvedSourceId,
                streamUrl = streamUrl,
                authHeader = authHeader,
                playMethod = playMethod,
                container = option.container,
                streamContainer = streamContainer,
                videoResolution = option.videoResolution,
                videoRange = option.videoRange,
                videoCodec = option.videoCodec,
                runtimeTicks = chosen.runTimeTicks ?: 0L,
                sourceVideoBitrateBps = sourceVideoBitrateBps,
                audioTracks = option.audioTracks,
                subtitleTracks = option.subtitleTracks,
                externalSubtitles = externalSubtitles,
                fontAttachments = fontAttachments,
                selectedAudioStreamIndex = audioStreamIndex ?: option.defaultAudioIndex,
                selectedSubtitleStreamIndex = subtitleStreamIndex ?: option.defaultSubtitleIndex,
            transcodeReasons = transcodeReasons,
            qualityPreset = qualityPreset,
            codecPreference = codecPreference,
            bitrateLimit = bitrateLimit,
            trickplay = trickplayInfo,
            serverBaseUrl = serverBase,
        )
    }

    suspend fun fetchItemChapters(itemId: String): Result<ImmutableList<JellyfinChapterMarker>> =
        executeWithFailover { api ->
            val userId = requireUserId()
            val dto = api.libraryApi.getItem(
                itemId = UUID.fromString(itemId),
                userId = userId,
            ).content
            dto.chapters.orEmpty()
                .mapIndexed { idx, ch ->
                    JellyfinChapterMarker(
                        name = ch.name?.takeIf { it.isNotBlank() } ?: JellyfinI18n.pick("章节 ${idx + 1}", "Chapter ${idx + 1}", "チャプター ${idx + 1}"),
                        startSeconds = ch.startPositionTicks / 10_000_000.0,
                    )
                }
                .sortedBy { it.startSeconds }
                .toImmutableList()
        }

    /**
     * Queries Jellyfin 10.10+ native MediaSegments API (`GET /MediaSegments/{itemId}`) for
     * Intro / Outro / Recap / Preview / Commercial timestamps. Gracefully returns an empty list
     * on older Jellyfin servers or when no segment provider plugin is configured.
     */
    suspend fun fetchMediaSegments(itemId: String): Result<ImmutableList<JellyfinMediaSegment>> =
        executeWithFailover { api ->
            val segmentApi = MediaSegmentApi(api)
            val response = segmentApi.getItemSegments(
                itemId = UUID.fromString(itemId),
                includeSegmentTypes = listOf(
                    MediaSegmentType.INTRO,
                    MediaSegmentType.OUTRO,
                    MediaSegmentType.RECAP,
                    MediaSegmentType.PREVIEW,
                    MediaSegmentType.COMMERCIAL,
                ),
            ).content
            response.items.orEmpty()
                .mapNotNull { seg ->
                    val mappedType = when (seg.type) {
                        MediaSegmentType.INTRO -> JellyfinMediaSegmentType.INTRO
                        MediaSegmentType.OUTRO -> JellyfinMediaSegmentType.OUTRO
                        MediaSegmentType.RECAP -> JellyfinMediaSegmentType.RECAP
                        MediaSegmentType.PREVIEW -> JellyfinMediaSegmentType.PREVIEW
                        MediaSegmentType.COMMERCIAL -> JellyfinMediaSegmentType.COMMERCIAL
                        else -> null
                    } ?: return@mapNotNull null
                    val startSec = (seg.startTicks / 10_000_000.0).coerceAtLeast(0.0)
                    val endSec = (seg.endTicks / 10_000_000.0).coerceAtLeast(startSec)
                    if (endSec <= startSec + 0.5) return@mapNotNull null
                    JellyfinMediaSegment(
                        id = seg.id.toString(),
                        type = mappedType,
                        startSeconds = startSec,
                        endSeconds = endSec,
                    )
                }
                .sortedBy { it.startSeconds }
                .toImmutableList()
        }

    suspend fun reportPlaybackStart(
        itemId: String,
        mediaSourceId: String,
        playSessionId: String,
        playMethod: JellyfinPlayMethod,
        positionTicks: Long,
        audioStreamIndex: Int? = null,
        subtitleStreamIndex: Int? = null,
        isPaused: Boolean = false,
        isMuted: Boolean = false,
        volumeLevel: Int = 100,
    ): Result<Unit> = executeWithFailover { api ->
        api.sessionApi.reportPlaybackStart(
            data = PlaybackStartInfo(
                canSeek = true,
                itemId = UUID.fromString(itemId),
                mediaSourceId = mediaSourceId,
                audioStreamIndex = audioStreamIndex,
                subtitleStreamIndex = subtitleStreamIndex,
                isPaused = isPaused,
                isMuted = isMuted,
                positionTicks = positionTicks.coerceAtLeast(0L),
                volumeLevel = volumeLevel.coerceIn(0, 100),
                playMethod = playMethod.sdkMethod,
                playSessionId = playSessionId,
                repeatMode = RepeatMode.REPEAT_NONE,
                playbackOrder = PlaybackOrder.DEFAULT,
            ),
        )
        Unit
    }

    suspend fun reportPlaybackProgress(
        itemId: String,
        mediaSourceId: String,
        playSessionId: String,
        playMethod: JellyfinPlayMethod,
        positionTicks: Long,
        audioStreamIndex: Int? = null,
        subtitleStreamIndex: Int? = null,
        isPaused: Boolean = false,
        isMuted: Boolean = false,
        volumeLevel: Int = 100,
    ): Result<Unit> = executeWithFailover { api ->
        api.sessionApi.reportPlaybackProgress(
            data = PlaybackProgressInfo(
                canSeek = true,
                itemId = UUID.fromString(itemId),
                mediaSourceId = mediaSourceId,
                audioStreamIndex = audioStreamIndex,
                subtitleStreamIndex = subtitleStreamIndex,
                isPaused = isPaused,
                isMuted = isMuted,
                positionTicks = positionTicks.coerceAtLeast(0L),
                volumeLevel = volumeLevel.coerceIn(0, 100),
                playMethod = playMethod.sdkMethod,
                playSessionId = playSessionId,
                repeatMode = RepeatMode.REPEAT_NONE,
                playbackOrder = PlaybackOrder.DEFAULT,
            ),
        )
        Unit
    }

    suspend fun reportPlaybackStopped(
        itemId: String,
        mediaSourceId: String,
        playSessionId: String,
        positionTicks: Long,
    ): Result<Unit> = executeWithFailover { api ->
        api.sessionApi.reportPlaybackStopped(
            data = PlaybackStopInfo(
                itemId = UUID.fromString(itemId),
                mediaSourceId = mediaSourceId,
                positionTicks = positionTicks.coerceAtLeast(0L),
                playSessionId = playSessionId,
                failed = false,
            ),
        )
        Unit
    }

    private fun BaseItemDto.toDetail(): JellyfinItemDetail {
        val resolvedBackdrop = JellyfinImageFallbackResolver.resolveBackdrop(this)
        val resolvedBackdropTag = resolvedBackdrop.imageTag
        val resolvedBackdropItemId = resolvedBackdrop.itemId
        val peopleList = people.orEmpty()
            .take(18)
            .map { p ->
                JellyfinPersonSummary(
                    id = p.id.toString(),
                    name = p.name ?: "Unknown",
                    role = p.role,
                    type = p.type.serialName,
                    primaryImageTag = p.primaryImageTag,
                )
            }
            .toImmutableList()

        val sourceOptions = mediaSources.orEmpty()
            .mapIndexed { idx, src -> src.toOption(idx) }
            .toImmutableList()

        val chapterMarkers = chapters.orEmpty()
            .mapIndexed { idx, ch ->
                JellyfinChapterMarker(
                    name = ch.name?.takeIf { it.isNotBlank() } ?: "章节 ${idx + 1}",
                    startSeconds = ch.startPositionTicks / 10_000_000.0,
                )
            }
            .sortedBy { it.startSeconds }
            .toImmutableList()

        return JellyfinItemDetail(
            id = id.toString(),
            itemType = type.serialName,
            name = name ?: "Untitled",
            originalTitle = originalTitle,
            seriesId = seriesId?.toString(),
            seriesName = seriesName,
            seasonId = seasonId?.toString(),
            seasonNumber = parentIndexNumber,
            episodeNumber = indexNumber,
            tagline = taglines?.firstOrNull(),
            overview = overview,
            productionYear = productionYear,
            communityRating = communityRating?.toDouble(),
            criticRating = criticRating?.toInt(),
            officialRating = officialRating,
            runtimeTicks = runTimeTicks ?: 0L,
            playbackPositionTicks = userData?.playbackPositionTicks ?: 0L,
            played = userData?.played == true,
            isFavorite = userData?.isFavorite == true,
            primaryImageTag = JellyfinImageFallbackResolver.resolvePosterTag(this),
            backdropImageTag = resolvedBackdropTag,
            backdropItemId = resolvedBackdropItemId,
            genres = genres.orEmpty().toImmutableList(),
            people = peopleList,
            mediaSources = sourceOptions,
            chapters = chapterMarkers,
        )
    }

    private fun MediaSourceInfo.toOption(index: Int): JellyfinMediaSourceOption {
        val streams = mediaStreams.orEmpty()
        val videoStream = streams.firstOrNull { it.type == MediaStreamType.VIDEO }
        val resolution = videoStream?.height?.let { h ->
            when {
                h >= 2000 || (videoStream.width ?: 0) >= 3800 -> "4K"
                h >= 1000 -> "1080p"
                h >= 700 -> "720p"
                else -> "${h}p"
            }
        }
        val range = videoStream?.videoRangeType?.serialName?.uppercase()?.let { raw ->
            when {
                raw.contains("DOVI") || raw.contains("DOLBY") -> "DV"
                raw.contains("HDR10PLUS") -> "HDR10+"
                raw.contains("HDR10") -> "HDR10"
                raw.contains("HLG") -> "HLG"
                raw == "SDR" -> null
                else -> raw
            }
        }
        val vCodec = videoStream?.codec?.uppercase()?.let {
            if (it == "H265") "HEVC" else it
        }

        val audioTracks = streams
            .filter { it.type == MediaStreamType.AUDIO }
            .map { s ->
                val ch = s.channelLayout ?: s.channels?.let { "${it}ch" }
                val label = s.displayTitle?.takeIf { it.isNotBlank() }
                    ?: listOfNotNull(s.language?.uppercase(), s.codec?.uppercase(), ch).joinToString(" · ").ifBlank {
                        JellyfinI18n.pick("音轨 #${s.index}", "Audio #${s.index}", "音声 #${s.index}")
                    }
                JellyfinStreamTrack(
                    index = s.index,
                    title = label,
                    language = s.language,
                    codec = s.codec?.uppercase(),
                    channels = ch,
                    isDefault = s.isDefault,
                    isForced = s.isForced,
                    isExternal = s.isExternal,
                    bitRateBps = s.bitRate?.takeIf { it > 0 }?.toLong(),
                )
            }
            .toImmutableList()

        val subtitleTracks = streams
            .filter { it.type == MediaStreamType.SUBTITLE }
            .map { s ->
                val codecUpper = s.codec?.uppercase()
                val label = s.displayTitle?.takeIf { it.isNotBlank() }
                    ?: listOfNotNull(
                        s.language?.uppercase(),
                        codecUpper,
                        if (s.isExternal) JellyfinI18n.pick("外挂", "External", "外部") else null,
                    ).joinToString(" · ").ifBlank {
                        JellyfinI18n.pick("字幕 #${s.index}", "Subtitle #${s.index}", "字幕 #${s.index}")
                    }
                JellyfinStreamTrack(
                    index = s.index,
                    title = label,
                    language = s.language,
                    codec = codecUpper,
                    channels = null,
                    isDefault = s.isDefault,
                    isForced = s.isForced,
                    isExternal = s.isExternal,
                )
            }
            .toImmutableList()

        val hasAss = subtitleTracks.any { it.codec == "ASS" || it.codec == "SSA" }
        val defaultAudio = defaultAudioStreamIndex ?: audioTracks.firstOrNull { it.isDefault }?.index ?: audioTracks.firstOrNull()?.index
        val defaultSub = defaultSubtitleStreamIndex ?: subtitleTracks.firstOrNull { it.isDefault }?.index
        val audioBadge = audioTracks.firstOrNull { it.index == defaultAudio }?.channels
            ?: audioTracks.firstOrNull()?.channels

        val displayName = name?.takeIf { it.isNotBlank() }
            ?: listOfNotNull(resolution, vCodec, range, container?.uppercase()).joinToString(" · ").ifBlank {
                JellyfinI18n.pick("版本 ${index + 1}", "Version ${index + 1}", "バージョン ${index + 1}")
            }

        return JellyfinMediaSourceOption(
            id = id ?: "source-$index",
            name = displayName,
            container = container?.uppercase(),
            bitrateMbps = bitrate?.let { it / 1_000_000.0 },
            videoResolution = resolution,
            videoRange = range,
            videoCodec = vCodec,
            audioSummary = audioBadge,
            hasAssSubtitle = hasAss,
            audioTracks = audioTracks,
            subtitleTracks = subtitleTracks,
            defaultAudioIndex = defaultAudio,
            defaultSubtitleIndex = defaultSub,
        )
    }

    private fun requireApi(): ApiClient =
        requireNotNull(activeApi) { "Jellyfin session is not initialized" }

    private fun requireUserId(): UUID =
        requireNotNull(activeUserId) { "Jellyfin userId is not initialized" }

    private fun BaseItemDto.toSummary(parentFallback: String?): JellyfinMediaSummary {
        val resolvedBackdrop = JellyfinImageFallbackResolver.resolveBackdrop(this)
        return JellyfinMediaSummary(
            id = id.toString(),
            parentId = parentFallback ?: parentId?.toString(),
            itemType = type.serialName,
            name = name ?: "Untitled",
            seriesName = seriesName,
            seriesId = seriesId?.toString(),
            seasonNumber = parentIndexNumber,
            episodeNumber = indexNumber,
            productionYear = productionYear,
            communityRating = communityRating?.toDouble(),
            officialRating = officialRating,
            runtimeTicks = runTimeTicks ?: 0L,
            playbackPositionTicks = userData?.playbackPositionTicks ?: 0L,
            played = userData?.played == true,
            primaryImageTag = JellyfinImageFallbackResolver.resolvePosterTag(this),
            backdropImageTag = resolvedBackdrop.imageTag,
            backdropItemId = resolvedBackdrop.itemId,
            playlistItemId = playlistItemId?.toString(),
        )
    }

    companion object {
        private val ALLOWED_LIBRARY_TYPES = setOf("movies", "tvshows", "boxsets", "homevideos", "musicvideos", "playlists", "")

        fun normalizeServerUrl(raw: String): String = ServerAddressCodec.normalizeUrl(raw)

        private fun defaultHostName(): String = System.getenv("COMPUTERNAME")
            ?.takeIf { it.isNotBlank() }
            ?: System.getenv("HOSTNAME")?.takeIf { it.isNotBlank() }
            ?: "Windows-Desktop"

        private fun generateOrDefaultDeviceId(): String =
            "aurefin-${System.getProperty("os.arch")}-${System.getProperty("user.name").hashCode().toUInt()}"
    }
}

package dev.aurefin.feature.login

import dev.aurefin.core.designsystem.AurefinStringsRuntime

import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.DiscoveredServer
import dev.aurefin.core.jellyfin.JellyfinAuthSession
import dev.aurefin.core.jellyfin.JellyfinErrorContext
import dev.aurefin.core.jellyfin.JellyfinErrorMapper
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class LoginController(
    private val jellyfinClient: AurefinJellyfinClient,
    private val localStore: AurefinLocalStore,
    private val scope: CoroutineScope,
    private val onAuthenticated: (CachedSession) -> Unit,
    initialErrorMessage: String? = null,
    initialLastServerUrl: String? = null,
) {
    private val _state = MutableStateFlow(
        LoginUiState(
            serverUrlInput = initialLastServerUrl?.trim().orEmpty(),
            errorMessage = initialErrorMessage,
        ),
    )
    val state: StateFlow<LoginUiState> = _state.asStateFlow()

    private var discoveryJob: Job? = null
    private var quickConnectPollJob: Job? = null

    init {
        if (initialLastServerUrl == null) {
            scope.launch {
                val lastUrl = runCatching {
                    localStore.getPreference(AurefinLocalStore.PREF_LAST_SERVER_URL)
                }.getOrNull()?.trim().orEmpty()
                if (lastUrl.isNotBlank()) {
                    _state.update { current ->
                        if (current.serverUrlInput.isBlank()) current.copy(serverUrlInput = lastUrl) else current
                    }
                }
            }
        }
    }

    fun onServerUrlChange(value: String) {
        _state.update { it.copy(serverUrlInput = value, errorMessage = null) }
    }

    fun onUsernameChange(value: String) {
        _state.update { it.copy(usernameInput = value, errorMessage = null) }
    }

    fun onPasswordChange(value: String) {
        _state.update { it.copy(passwordInput = value, errorMessage = null) }
    }

    fun startLanDiscovery() {
        if (System.getProperty("aurefin.aot.trainingMode") == "true") return
        discoveryJob?.cancel()
        _state.update { it.copy(isDiscovering = true, errorMessage = null) }
        discoveryJob = scope.launch {
            val found = linkedMapOf<String, DiscoveredServer>()
            runCatching {
                jellyfinClient.discoverLocalServers().collect { server ->
                    found[server.id] = server
                    _state.update { it.copy(discoveredServers = found.values.toImmutableList()) }
                }
            }
            _state.update { it.copy(isDiscovering = false) }
        }
    }

    fun selectDiscoveredServer(server: DiscoveredServer) {
        _state.update { it.copy(serverUrlInput = server.url, errorMessage = null) }
        connectServer(server.url)
    }

    fun connectServer(rawUrl: String = _state.value.serverUrlInput) {
        if (rawUrl.isBlank()) {
            _state.update { it.copy(errorMessage = AurefinStringsRuntime.current.browse.loginEnterUrl) }
            return
        }
        cancelBackgroundJobs()
        _state.update { it.copy(isBusy = true, errorMessage = null) }
        scope.launch {
            jellyfinClient.probeServer(rawUrl)
                .onSuccess { server ->
                    runCatching {
                        localStore.setPreference(AurefinLocalStore.PREF_LAST_SERVER_URL, server.url)
                    }
                    _state.update {
                        it.copy(
                            isBusy = false,
                            connectedServer = server,
                            serverUrlInput = server.url,
                            mode = LoginMode.PASSWORD,
                            errorMessage = null,
                        )
                    }
                }
                .onFailure { err ->
                    val reason = JellyfinErrorMapper.toUserMessage(err, JellyfinErrorContext.SERVER_CONNECT)
                    _state.update {
                        it.copy(
                            isBusy = false,
                            errorMessage = "${AurefinStringsRuntime.current.browse.loginConnectFailedPrefix}$reason",
                        )
                    }
                }
        }
    }

    fun switchToServerSelection() {
        cancelBackgroundJobs()
        _state.update {
            it.copy(
                mode = LoginMode.SERVER_CONNECT,
                connectedServer = null,
                quickConnect = null,
                errorMessage = null,
            )
        }
    }

    fun switchToPasswordMode() {
        quickConnectPollJob?.cancel()
        _state.update {
            it.copy(
                mode = LoginMode.PASSWORD,
                quickConnect = null,
                errorMessage = null,
            )
        }
    }

    fun submitPasswordLogin() {
        val current = _state.value
        val server = current.connectedServer ?: return
        if (current.usernameInput.isBlank()) {
            _state.update { it.copy(errorMessage = AurefinStringsRuntime.current.browse.loginEnterUsername) }
            return
        }
        _state.update { it.copy(isBusy = true, errorMessage = null) }
        scope.launch {
            jellyfinClient.authenticateByPassword(
                server = server,
                username = current.usernameInput,
                password = current.passwordInput,
            ).onSuccess { session ->
                persistAndFinish(session)
            }.onFailure { err ->
                val reason = JellyfinErrorMapper.toUserMessage(err, JellyfinErrorContext.LOGIN)
                _state.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = "${AurefinStringsRuntime.current.browse.loginSignInFailedPrefix}$reason",
                    )
                }
            }
        }
    }

    fun startQuickConnect() {
        val server = _state.value.connectedServer ?: return
        quickConnectPollJob?.cancel()
        _state.update { it.copy(mode = LoginMode.QUICK_CONNECT, isBusy = true, errorMessage = null, quickConnect = null) }
        quickConnectPollJob = scope.launch {
            val challenge = jellyfinClient.initiateQuickConnect(server.url).getOrElse { err ->
                val reason = JellyfinErrorMapper.toUserMessage(err, JellyfinErrorContext.QUICK_CONNECT)
                _state.update {
                    it.copy(
                        isBusy = false,
                        errorMessage = "${AurefinStringsRuntime.current.browse.loginQcFailedPrefix}$reason",
                    )
                }
                return@launch
            }
            _state.update { it.copy(isBusy = false, quickConnect = challenge) }

            while (isActive) {
                delay(3000)
                val poll = jellyfinClient.pollQuickConnect(server, challenge.secret)
                val session = poll.getOrNull()
                if (session != null) {
                    persistAndFinish(session)
                    break
                }
            }
        }
    }

    private suspend fun persistAndFinish(session: JellyfinAuthSession) {
        val cached = CachedSession(
            serverId = session.serverId,
            serverName = session.serverName,
            serverUrl = session.serverUrl,
            userId = session.userId,
            username = session.username,
            accessToken = session.accessToken,
            deviceId = session.deviceId,
            isActive = true,
            updatedAt = System.currentTimeMillis(),
        )
        localStore.saveActiveSession(cached)
        runCatching {
            localStore.setPreference(AurefinLocalStore.PREF_LAST_SERVER_URL, session.serverUrl)
        }
        cancelBackgroundJobs()
        _state.update { it.copy(isBusy = false, passwordInput = "", errorMessage = null) }
        onAuthenticated(cached)
    }

    fun cancelBackgroundJobs() {
        discoveryJob?.cancel()
        quickConnectPollJob?.cancel()
    }
}

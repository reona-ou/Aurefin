package dev.aurefin.feature.login

import androidx.compose.runtime.Immutable
import dev.aurefin.core.jellyfin.DiscoveredServer
import dev.aurefin.core.jellyfin.QuickConnectChallenge
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

enum class LoginMode {
    SERVER_CONNECT,
    PASSWORD,
    QUICK_CONNECT,
}

@Immutable
data class LoginUiState(
    val mode: LoginMode = LoginMode.SERVER_CONNECT,
    val serverUrlInput: String = "",
    val usernameInput: String = "",
    val passwordInput: String = "",
    val discoveredServers: ImmutableList<DiscoveredServer> = persistentListOf(),
    val connectedServer: DiscoveredServer? = null,
    val quickConnect: QuickConnectChallenge? = null,
    val isDiscovering: Boolean = false,
    val isBusy: Boolean = false,
    val errorMessage: String? = null,
)

package dev.aurefin.core.jellyfin

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.NetworkInterface
import java.net.URI
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

@Serializable
data class ServerAddressEntry(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val url: String,
)

enum class ServerConnectionStatus {
    CONNECTED,
    PROBING,
    FAILED,
}

data class AddressProbeResult(
    val reachable: Boolean,
    val latencyMs: Long? = null,
    val error: String? = null,
)

data class ServerConnectionState(
    val serverId: String = "",
    val serverName: String = "",
    val addresses: ImmutableList<ServerAddressEntry> = persistentListOf(),
    val activeUrl: String = "",
    val activeLabel: String? = null,
    val autoSwitchEnabled: Boolean = true,
    val status: ServerConnectionStatus = ServerConnectionStatus.CONNECTED,
    val lastSwitchReason: String? = null,
    val probeResults: ImmutableMap<String, AddressProbeResult> = persistentMapOf(),
)

/**
 * Pure serializer & URL helper for multi-endpoint server configurations.
 */
object ServerAddressCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(entries: List<ServerAddressEntry>): String = json.encodeToString(entries)

    fun decode(raw: String?): List<ServerAddressEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<ServerAddressEntry>>(raw) }
            .getOrDefault(emptyList())
            .filter { it.url.isNotBlank() }
    }

    fun normalizeUrl(raw: String): String {
        val halfWidth = buildString(raw.length) {
            for (ch in raw) {
                when (ch) {
                    in '\uFF01'..'\uFF5E' -> append((ch.code - 0xFEE0).toChar())
                    '\u3000' -> append(' ')
                    '\u3002' -> append('.')
                    else -> append(ch)
                }
            }
        }
        val trimmed = halfWidth.trim().trimEnd('/')
        if (trimmed.isBlank()) return ""
        return when {
            trimmed.startsWith("http://", ignoreCase = true) -> "http://${trimmed.substring(7)}"
            trimmed.startsWith("https://", ignoreCase = true) -> "https://${trimmed.substring(8)}"
            else -> "http://$trimmed"
        }
    }

    fun suggestLabel(url: String): String {
        val host = runCatching { URI(normalizeUrl(url)).host.orEmpty().lowercase() }.getOrDefault("")
        return when {
            host.startsWith("100.") -> "VPN"
            host.startsWith("192.168.") || host.startsWith("10.") || isRfc1918Private172(host) || host.endsWith(".local") ->
                JellyfinI18n.pick("局域网", "LAN", "LAN")
            host.isNotBlank() -> JellyfinI18n.pick("外网", "WAN", "外部")
            else -> JellyfinI18n.pick("备用线路", "Backup", "予備回線")
        }
    }

    private fun isRfc1918Private172(host: String): Boolean {
        if (!host.startsWith("172.")) return false
        val secondOctet = host.substringAfter("172.").substringBefore('.').toIntOrNull() ?: return false
        return secondOctet in 16..31
    }
}

/**
 * Computes a zero-packet, local-only fingerprint of active non-loopback OS network interfaces & IPs.
 * Changes whenever Wi-Fi/Ethernet switches or VPN/mesh routes change.
 */
object NetworkEnvironmentFingerprint {
    fun current(): String = runCatching {
        val parts = mutableListOf<String>()
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return ""
        while (interfaces.hasMoreElements()) {
            val nif = interfaces.nextElement()
            if (!nif.isUp || nif.isLoopback) continue
            val addrs = nif.inetAddresses
            while (addrs.hasMoreElements()) {
                val addr = addrs.nextElement()
                if (!addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                    parts += "${nif.name}:${addr.hostAddress}"
                }
            }
        }
        parts.sorted().joinToString("|")
    }.getOrDefault("")
}

/**
 * Multi-address Jellyfin endpoint router (inspired by Android Jellyfin / Findroid / Streamyfin):
 * - Maintains an ordered priority list of server URLs (e.g. #1 LAN -> #2 VPN -> #3 Public).
 * - Automatically fails over to the next reachable endpoint when the active one is unreachable.
 * - Watches local OS network-interface changes and automatically re-probes from #1 (primary)
 *   whenever the network environment changes (e.g. returning home to LAN).
 */
class ServerAddressManager(
    private val scope: CoroutineScope,
    private val probeEndpoint: suspend (url: String, timeoutMs: Int) -> AddressProbeResult = ::defaultHttpProbe,
    private val networkFingerprintProvider: () -> String = NetworkEnvironmentFingerprint::current,
    private val onActiveUrlChanged: (newUrl: String) -> Unit = {},
    private val onPersistConfig: suspend (serverId: String, entries: List<ServerAddressEntry>, autoSwitch: Boolean) -> Unit = { _, _, _ -> },
    private val watcherDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _state = MutableStateFlow(ServerConnectionState())
    val state: StateFlow<ServerConnectionState> = _state.asStateFlow()

    private val probeMutex = Mutex()
    private val sessionGeneration = AtomicLong(0L)
    private var networkWatchJob: Job? = null
    private var lastNetworkFingerprint: String = ""

    @Volatile
    private var lastFailoverMs: Long = 0L

    fun configureSession(
        serverId: String,
        serverName: String,
        currentUrl: String,
        savedAddresses: List<ServerAddressEntry>,
        autoSwitchEnabled: Boolean,
    ) {
        sessionGeneration.incrementAndGet()
        val normalizedCurrent = ServerAddressCodec.normalizeUrl(currentUrl)
        val merged = buildList {
            val seen = HashSet<String>()
            savedAddresses.forEach { entry ->
                val norm = ServerAddressCodec.normalizeUrl(entry.url)
                if (norm.isNotBlank() && seen.add(norm.lowercase())) {
                    add(entry.copy(url = norm, label = entry.label.ifBlank { ServerAddressCodec.suggestLabel(norm) }))
                }
            }
            if (normalizedCurrent.isNotBlank() && seen.add(normalizedCurrent.lowercase())) {
                add(
                    ServerAddressEntry(
                        label = ServerAddressCodec.suggestLabel(normalizedCurrent),
                        url = normalizedCurrent,
                    ),
                )
            }
        }

        val activeEntry = merged.firstOrNull { it.url.equals(normalizedCurrent, ignoreCase = true) } ?: merged.firstOrNull()
        val resolvedUrl = activeEntry?.url ?: normalizedCurrent

        _state.value = ServerConnectionState(
            serverId = serverId,
            serverName = serverName,
            addresses = merged.toImmutableList(),
            activeUrl = resolvedUrl,
            activeLabel = activeEntry?.label,
            autoSwitchEnabled = autoSwitchEnabled,
            status = ServerConnectionStatus.CONNECTED,
        )

        if (savedAddresses.isEmpty() && merged.isNotEmpty()) {
            persistCurrentAsync()
        }

        syncNetworkWatcher()

        if (autoSwitchEnabled && merged.size > 1) {
            scope.launch {
                selectBestFromPrimary(
                    reason = JellyfinI18n.pick("启动时按优先级检测线路", "Startup endpoint probe", "起動時の回線優先度チェック"),
                    probeAll = false,
                )
            }
        }
    }

    fun clearSession() {
        sessionGeneration.incrementAndGet()
        networkWatchJob?.cancel()
        networkWatchJob = null
        _state.value = ServerConnectionState()
    }

    fun addAddress(label: String, rawUrl: String): String? {
        val normalized = ServerAddressCodec.normalizeUrl(rawUrl)
        if (normalized.isBlank()) {
            return JellyfinI18n.pick("请输入有效的服务器地址", "Please enter a valid server URL", "有効なサーバー URL を入力してください")
        }
        val current = _state.value
        if (current.addresses.any { it.url.equals(normalized, ignoreCase = true) }) {
            return JellyfinI18n.pick("该地址已在线路列表中", "This URL is already in the list", "この URL はすでに登録されています")
        }
        val cleanLabel = label.trim().ifBlank { ServerAddressCodec.suggestLabel(normalized) }
        val updated = (current.addresses + ServerAddressEntry(label = cleanLabel, url = normalized)).toImmutableList()
        _state.update { it.copy(addresses = updated) }
        persistCurrentAsync()
        syncNetworkWatcher()
        val gen = sessionGeneration.get()
        scope.launch {
            val res = probeEndpoint(normalized, PROBE_TIMEOUT_MS)
            if (sessionGeneration.get() != gen) return@launch
            _state.update { st ->
                val nextMap = st.probeResults.toMutableMap().apply { put(normalized, res) }.toImmutableMap()
                st.copy(probeResults = nextMap)
            }
        }
        return null
    }

    fun removeAddress(id: String) {
        val current = _state.value
        if (current.addresses.size <= 1) return
        val removed = current.addresses.firstOrNull { it.id == id } ?: return
        val updated = current.addresses.filterNot { it.id == id }.toImmutableList()
        _state.update { it.copy(addresses = updated) }
        persistCurrentAsync()
        syncNetworkWatcher()

        if (removed.url.equals(current.activeUrl, ignoreCase = true)) {
            val fallback = updated.first()
            applyActiveEntry(
                fallback,
                reason = JellyfinI18n.pick(
                    "已移除当前线路，切换至 ${fallback.label}",
                    "Active endpoint removed, switched to ${fallback.label}",
                    "現在の回線を削除したため ${fallback.label} に切り替えました",
                ),
            )
        }
    }

    fun moveAddress(id: String, delta: Int) {
        val list = _state.value.addresses.toMutableList()
        val idx = list.indexOfFirst { it.id == id }
        if (idx < 0) return
        val targetIdx = (idx + delta).coerceIn(0, list.lastIndex)
        if (targetIdx == idx) return
        val item = list.removeAt(idx)
        list.add(targetIdx, item)
        _state.update { it.copy(addresses = list.toImmutableList()) }
        persistCurrentAsync()
    }

    fun setAutoSwitchEnabled(enabled: Boolean) {
        _state.update { it.copy(autoSwitchEnabled = enabled) }
        persistCurrentAsync()
        syncNetworkWatcher()
        if (enabled && _state.value.addresses.size > 1) {
            scope.launch {
                selectBestFromPrimary(
                    reason = JellyfinI18n.pick("已开启自动切换，优先检测首选线路", "Auto-switch enabled, probing primary endpoint", "自動切替を有効化、優先回線を確認中"),
                    probeAll = false,
                )
            }
        }
    }

    fun selectManualAddress(id: String) {
        val entry = _state.value.addresses.firstOrNull { it.id == id } ?: return
        applyActiveEntry(
            entry,
            reason = JellyfinI18n.pick(
                "手动切换至 ${entry.label}",
                "Switched manually to ${entry.label}",
                "${entry.label} に手動切替しました",
            ),
        )
        val gen = sessionGeneration.get()
        scope.launch {
            val res = probeEndpoint(entry.url, PROBE_TIMEOUT_MS)
            if (sessionGeneration.get() != gen) return@launch
            _state.update { st ->
                val nextMap = st.probeResults.toMutableMap().apply { put(entry.url, res) }.toImmutableMap()
                val nextStatus = if (st.activeUrl.equals(entry.url, ignoreCase = true)) {
                    if (res.reachable) ServerConnectionStatus.CONNECTED else ServerConnectionStatus.FAILED
                } else {
                    st.status
                }
                st.copy(
                    status = nextStatus,
                    probeResults = nextMap,
                )
            }
        }
    }

    /**
     * Probes endpoints strictly in priority order (#1 -> #2 -> #3 ...).
     * Switches to the first reachable address. When [probeAll] is true (user clicked "Test All"),
     * continues measuring latency for remaining entries too.
     */
    suspend fun selectBestFromPrimary(
        reason: String,
        probeAll: Boolean = true,
    ): Boolean = probeMutex.withLock {
        val gen = sessionGeneration.get()
        val current = _state.value
        val entries = current.addresses
        if (entries.isEmpty()) return false

        _state.update { it.copy(status = ServerConnectionStatus.PROBING) }
        val results = current.probeResults.toMutableMap()
        var chosen: ServerAddressEntry? = null

        for (entry in entries) {
            val res = probeEndpoint(entry.url, PROBE_TIMEOUT_MS)
            if (sessionGeneration.get() != gen) return@withLock false
            results[entry.url] = res
            if (chosen == null && res.reachable) {
                chosen = entry
                if (!probeAll) break
            }
        }

        if (sessionGeneration.get() != gen) return@withLock false
        val immutableResults = results.toImmutableMap()
        if (chosen != null) {
            val changed = !chosen.url.equals(_state.value.activeUrl, ignoreCase = true)
            _state.update {
                it.copy(
                    activeUrl = chosen.url,
                    activeLabel = chosen.label,
                    status = ServerConnectionStatus.CONNECTED,
                    lastSwitchReason = if (changed) "$reason → ${chosen.label}" else it.lastSwitchReason,
                    probeResults = immutableResults,
                )
            }
            if (changed) {
                onActiveUrlChanged(chosen.url)
            }
            true
        } else {
            _state.update {
                it.copy(
                    status = ServerConnectionStatus.FAILED,
                    lastSwitchReason = JellyfinI18n.pick(
                        "$reason：所有已配置线路均无法连接",
                        "$reason: all configured endpoints are unreachable",
                        "$reason: 登録済みのすべての回線に接続できません",
                    ),
                    probeResults = immutableResults,
                )
            }
            false
        }
    }

    /**
     * Called automatically by [AurefinJellyfinClient] when an active API request fails with a
     * connectivity/timeout error. Attempts to fail over to another reachable endpoint in priority order.
     *
     * @return new active URL if failover succeeded, or null if no alternative is reachable.
     */
    suspend fun tryFailoverFrom(failedUrl: String): String? {
        val st = _state.value
        if (!st.autoSwitchEnabled || st.addresses.size <= 1) return null
        val now = System.currentTimeMillis()
        if (now - lastFailoverMs < FAILOVER_COOLDOWN_MS) {
            val active = _state.value.activeUrl
            return if (!active.equals(failedUrl, ignoreCase = true) && active.isNotBlank()) active else null
        }

        return probeMutex.withLock {
            val gen = sessionGeneration.get()
            val latest = _state.value
            if (!latest.activeUrl.equals(failedUrl, ignoreCase = true) && latest.activeUrl.isNotBlank()) {
                return@withLock latest.activeUrl
            }
            lastFailoverMs = System.currentTimeMillis()
            _state.update { it.copy(status = ServerConnectionStatus.PROBING) }

            val results = latest.probeResults.toMutableMap()
            results[failedUrl] = AddressProbeResult(
                reachable = false,
                error = JellyfinI18n.pick("连接失败", "Connection failed", "接続失敗"),
            )

            val candidates = latest.addresses.filterNot { it.url.equals(failedUrl, ignoreCase = true) }
            for (candidate in candidates) {
                val res = probeEndpoint(candidate.url, PROBE_TIMEOUT_MS)
                if (sessionGeneration.get() != gen) return@withLock null
                results[candidate.url] = res
                if (res.reachable) {
                    _state.update {
                        it.copy(
                            activeUrl = candidate.url,
                            activeLabel = candidate.label,
                            status = ServerConnectionStatus.CONNECTED,
                            lastSwitchReason = JellyfinI18n.pick(
                                "主线路不可达，已自动切换至 ${candidate.label}",
                                "Primary endpoint unreachable, failed over to ${candidate.label}",
                                "優先回線に接続できないため ${candidate.label} に自動切替しました",
                            ),
                            probeResults = results.toImmutableMap(),
                        )
                    }
                    onActiveUrlChanged(candidate.url)
                    return@withLock candidate.url
                }
            }

            if (sessionGeneration.get() != gen) return@withLock null
            _state.update {
                it.copy(
                    status = ServerConnectionStatus.FAILED,
                    probeResults = results.toImmutableMap(),
                )
            }
            null
        }
    }

    private fun applyActiveEntry(entry: ServerAddressEntry, reason: String) {
        val changed = !entry.url.equals(_state.value.activeUrl, ignoreCase = true)
        _state.update {
            it.copy(
                activeUrl = entry.url,
                activeLabel = entry.label,
                status = ServerConnectionStatus.CONNECTED,
                lastSwitchReason = reason,
            )
        }
        if (changed) {
            onActiveUrlChanged(entry.url)
        }
    }

    private fun syncNetworkWatcher() {
        val current = _state.value
        val shouldWatch = current.serverId.isNotBlank() && current.autoSwitchEnabled && current.addresses.size > 1
        if (!shouldWatch) {
            networkWatchJob?.cancel()
            networkWatchJob = null
            return
        }
        if (networkWatchJob?.isActive == true) return
        lastNetworkFingerprint = networkFingerprintProvider()
        networkWatchJob = scope.launch(watcherDispatcher) {
            while (isActive) {
                delay(NETWORK_POLL_INTERVAL_MS)
                val nextFp = networkFingerprintProvider()
                if (nextFp.isNotBlank() && nextFp != lastNetworkFingerprint) {
                    lastNetworkFingerprint = nextFp
                    val latest = _state.value
                    if (latest.autoSwitchEnabled && latest.addresses.size > 1) {
                        selectBestFromPrimary(
                            reason = JellyfinI18n.pick(
                                "检测到网络环境变化，已从首选线路重新匹配",
                                "Network changed, re-probing from primary endpoint",
                                "ネットワーク変更を検出、優先回線から再接続中",
                            ),
                            probeAll = false,
                        )
                    }
                }
            }
        }
    }

    private fun persistCurrentAsync() {
        val st = _state.value
        if (st.serverId.isBlank()) return
        scope.launch {
            runCatching { onPersistConfig(st.serverId, st.addresses, st.autoSwitchEnabled) }
        }
    }

    companion object {
        private const val PROBE_TIMEOUT_MS = 2_200
        private const val FAILOVER_COOLDOWN_MS = 4_000L
        private const val NETWORK_POLL_INTERVAL_MS = 3_000L

        suspend fun defaultHttpProbe(url: String, timeoutMs: Int): AddressProbeResult = withContext(Dispatchers.IO) {
            val startNs = System.nanoTime()
            runCatching {
                val probeUrl = URI("${url.trimEnd('/')}/System/Info/Public").toURL()
                val conn = (probeUrl.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = timeoutMs
                    readTimeout = timeoutMs
                    useCaches = false
                    setRequestProperty("Accept", "application/json")
                }
                try {
                    val code = conn.responseCode
                    val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    if (code in 200..299) {
                        AddressProbeResult(reachable = true, latencyMs = latencyMs)
                    } else {
                        AddressProbeResult(reachable = false, latencyMs = latencyMs, error = "HTTP $code")
                    }
                } finally {
                    conn.disconnect()
                }
            }.getOrElse { err ->
                AddressProbeResult(
                    reachable = false,
                    error = err.message?.take(64) ?: err.javaClass.simpleName,
                )
            }
        }
    }
}

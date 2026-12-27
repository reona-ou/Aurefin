package dev.aurefin.core.jellyfin

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class ServerAddressManagerTest {

    @Test
    fun failsOverToBackupWhenPrimaryUnreachableAndRecoversOnNetworkChange() = runTest {
        val lanUrl = "http://192.168.1.10:8096"
        val vpnUrl = "http://100.64.0.10:8096"
        var lanReachable = false
        var vpnReachable = true
        var networkFp = "wlan0:10.0.0.5"
        val switchedUrls = mutableListOf<String>()

        val manager = ServerAddressManager(
            scope = backgroundScope,
            probeEndpoint = { url, _ ->
                when (url) {
                    lanUrl -> AddressProbeResult(reachable = lanReachable, latencyMs = if (lanReachable) 3L else null)
                    vpnUrl -> AddressProbeResult(reachable = vpnReachable, latencyMs = if (vpnReachable) 28L else null)
                    else -> AddressProbeResult(reachable = false)
                }
            },
            networkFingerprintProvider = { networkFp },
            onActiveUrlChanged = { switchedUrls += it },
            watcherDispatcher = StandardTestDispatcher(testScheduler),
        )

        manager.configureSession(
            serverId = "srv-1",
            serverName = "Home Jellyfin",
            currentUrl = lanUrl,
            savedAddresses = listOf(
                ServerAddressEntry(id = "a", label = "局域网", url = lanUrl),
                ServerAddressEntry(id = "b", label = "VPN", url = vpnUrl),
            ),
            autoSwitchEnabled = true,
        )
        runCurrent()

        // Startup probe sees LAN unreachable -> automatically switches to VPN
        assertEquals(vpnUrl, manager.state.value.activeUrl)
        assertEquals(listOf(vpnUrl), switchedUrls)

        // Simulate returning home: LAN becomes reachable and OS network interface fingerprint changes
        lanReachable = true
        networkFp = "wlan0:192.168.1.50"
        advanceTimeBy(3_500L)
        runCurrent()

        // Network watcher re-probes from #1 (LAN) and automatically switches back to LAN
        assertEquals(lanUrl, manager.state.value.activeUrl)
        assertEquals(listOf(vpnUrl, lanUrl), switchedUrls)

        // Simulate LAN dropping mid-session -> tryFailoverFrom switches back to VPN
        lanReachable = false
        val failoverTarget = manager.tryFailoverFrom(lanUrl)
        assertEquals(vpnUrl, failoverTarget)
        assertEquals(vpnUrl, manager.state.value.activeUrl)

        manager.clearSession()
    }

    @Test
    fun codecNormalizesSuggestsLabelsAndPriorityReordersCleanly() = runTest {
        assertEquals("http://192.168.1.10:8096", ServerAddressCodec.normalizeUrl("192.168.1.10:8096/"))
        assertEquals("局域网", ServerAddressCodec.suggestLabel("http://192.168.1.10:8096"))
        assertEquals("VPN", ServerAddressCodec.suggestLabel("http://100.64.0.10:8096"))
        assertEquals("外网", ServerAddressCodec.suggestLabel("https://media.example.com"))

        val manager = ServerAddressManager(
            scope = backgroundScope,
            probeEndpoint = { _, _ -> AddressProbeResult(reachable = true, latencyMs = 5L) },
        )
        manager.configureSession(
            serverId = "srv-2",
            serverName = "Test",
            currentUrl = "http://192.168.1.10:8096",
            savedAddresses = emptyList(),
            autoSwitchEnabled = false,
        )
        assertNull(manager.addAddress("", "100.64.1.2:8096"))
        assertEquals(2, manager.state.value.addresses.size)
        assertEquals("VPN", manager.state.value.addresses[1].label)

        val secondId = manager.state.value.addresses[1].id
        manager.moveAddress(secondId, -1)
        assertEquals("http://100.64.1.2:8096", manager.state.value.addresses[0].url)

        manager.clearSession()
    }

    @Test
    fun normalizeUrlConvertsFullWidthPunctuationAndScheme() {
        assertEquals(
            "http://192.168.2.140:8096",
            ServerAddressCodec.normalizeUrl("192.168.2.140：8096"),
        )
        assertEquals(
            "http://192.168.2.140:8096",
            ServerAddressCodec.normalizeUrl("HTTP：／／192.168.2.140：8096／"),
        )
        assertEquals(
            "http://192.168.2.140:8096",
            ServerAddressCodec.normalizeUrl("　192。168。2。140：8096　"),
        )
        assertEquals(
            "https://jellyfin.example.com",
            ServerAddressCodec.normalizeUrl("https://jellyfin.example.com/"),
        )
    }
}

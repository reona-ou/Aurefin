package dev.aurefin.feature.login

import com.sun.net.httpserver.HttpServer
import dev.aurefin.core.database.AurefinDatabaseFactory
import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull

class LoginControllerTest {

    @Test
    fun connectServerFallsBackToPasswordModeWhenQuickConnectIsDisabled() = runBlocking {
        val publicInfoJson = """
            {
              "LocalAddress": "http://127.0.0.1",
              "ServerName": "Test Jellyfin",
              "Version": "10.10.7",
              "ProductName": "Jellyfin Server",
              "OperatingSystem": "Linux",
              "Id": "srv-qc-disabled",
              "StartupWizardCompleted": true
            }
        """.trimIndent().toByteArray(Charsets.UTF_8)
        val qcDisabledJson = "false".toByteArray(Charsets.UTF_8)

        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/System/Info/Public") { exchange ->
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, publicInfoJson.size.toLong())
            exchange.responseBody.use { it.write(publicInfoJson) }
        }
        server.createContext("/QuickConnect/Enabled") { exchange ->
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, qcDisabledJson.size.toLong())
            exchange.responseBody.use { it.write(qcDisabledJson) }
        }
        server.start()

        val db = AurefinDatabaseFactory.create(path = null)
        try {
            val store = AurefinLocalStore(db)
            val client = AurefinJellyfinClient(clientVersion = "0.2.2", hostName = "TestHost")
            val controller = LoginController(
                jellyfinClient = client,
                localStore = store,
                scope = this,
                onAuthenticated = {},
            )

            val baseUrl = "http://127.0.0.1:${server.address.port}"
            controller.connectServer(baseUrl)

            var waitedMs = 0L
            while (controller.state.value.connectedServer == null &&
                controller.state.value.errorMessage == null &&
                waitedMs < 5_000L
            ) {
                delay(25L)
                waitedMs += 25L
            }

            val connected = controller.state.value.connectedServer
            assertNotNull(connected, "Expected server probe to succeed, error=${controller.state.value.errorMessage}")
            assertEquals("srv-qc-disabled", connected.id)
            assertFalse(connected.quickConnectEnabled)
            assertEquals(LoginMode.PASSWORD, controller.state.value.mode)
            assertEquals(baseUrl, store.getPreference(AurefinLocalStore.PREF_LAST_SERVER_URL))

            // A new LoginController should prefill the saved last_server_url and preserve initialErrorMessage
            val reloginController = LoginController(
                jellyfinClient = client,
                localStore = store,
                scope = this,
                onAuthenticated = {},
                initialErrorMessage = "登录状态已过期，请重新登录",
            )
            var prefillWaitMs = 0L
            while (reloginController.state.value.serverUrlInput.isBlank() && prefillWaitMs < 2_000L) {
                delay(20L)
                prefillWaitMs += 20L
            }
            assertEquals(baseUrl, reloginController.state.value.serverUrlInput)
            assertEquals("登录状态已过期，请重新登录", reloginController.state.value.errorMessage)

            reloginController.cancelBackgroundJobs()
            controller.cancelBackgroundJobs()
        } finally {
            server.stop(0)
        }
    }
}

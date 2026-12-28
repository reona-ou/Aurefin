package dev.aurefin.core.jellyfin

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AurefinJellyfinClientTest {

    private fun testSession(baseUrl: String) = JellyfinAuthSession(
        serverId = "srv-test",
        serverName = "Test Server",
        serverUrl = baseUrl,
        userId = UUID.randomUUID().toString(),
        username = "tester",
        accessToken = "test-access-token",
        deviceId = "dev-test",
    )

    @Test
    fun logoutSessionCallsServerEndpointAndClearsSession() = runBlocking {
        val logoutHits = AtomicInteger(0)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/Sessions/Logout") { exchange ->
            logoutHits.incrementAndGet()
            exchange.sendResponseHeaders(204, -1)
            exchange.close()
        }
        server.start()

        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val client = AurefinJellyfinClient(clientVersion = "0.2.2", hostName = "TestHost")
            client.restoreSession(testSession(baseUrl))
            assertEquals(baseUrl, client.activeServerUrl.value)

            client.logoutSession(timeoutMs = 2_000L)

            assertEquals(1, logoutHits.get(), "Expected POST /Sessions/Logout to be invoked once")
            assertEquals("", client.activeServerUrl.value, "Expected local session to be cleared")
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun logoutSessionClearsSessionEvenWhenServerTimesOut() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/Sessions/Logout") { exchange ->
            Thread.sleep(1_500L)
            exchange.sendResponseHeaders(204, -1)
            exchange.close()
        }
        server.start()

        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val client = AurefinJellyfinClient(clientVersion = "0.2.2", hostName = "TestHost")
            client.restoreSession(testSession(baseUrl))

            val startMs = System.currentTimeMillis()
            client.logoutSession(timeoutMs = 200L)
            val elapsedMs = System.currentTimeMillis() - startMs

            assertTrue(elapsedMs < 1_200L, "Expected logoutSession to respect timeout, took ${elapsedMs}ms")
            assertEquals("", client.activeServerUrl.value, "Expected local session to be cleared after timeout")
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun unauthorizedResponseEmitsSessionExpiredOnceAcrossConcurrentRequests() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            exchange.sendResponseHeaders(401, -1)
            exchange.close()
        }
        server.start()

        try {
            val baseUrl = "http://127.0.0.1:${server.address.port}"
            val client = AurefinJellyfinClient(clientVersion = "0.2.2", hostName = "TestHost")
            client.restoreSession(testSession(baseUrl))

            val expiredCount = AtomicInteger(0)
            val collector = launch {
                client.sessionExpiredEvents.take(1).collect {
                    expiredCount.incrementAndGet()
                }
            }

            val results = (1..4).map {
                async { client.fetchUserLibraries() }
            }.awaitAll()

            val collected = withTimeoutOrNull(5_000L) {
                collector.join()
                true
            } ?: false
            if (!collected) collector.cancel()

            assertTrue(results.all { it.isFailure }, "Expected all 401 requests to fail")
            assertTrue(collected, "Expected sessionExpiredEvents to emit within 5s")
            assertEquals(1, expiredCount.get(), "Expected sessionExpiredEvents to emit exactly once for concurrent 401s")
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun errorMapperTranslatesHttpAndNetworkErrorsToChinese() {
        val err401 = InvalidStatusException(401)
        assertEquals("用户名或密码错误", JellyfinErrorMapper.toUserMessage(err401, JellyfinErrorContext.LOGIN))
        assertEquals("登录状态已过期，请重新登录", JellyfinErrorMapper.toUserMessage(err401, JellyfinErrorContext.GENERAL))
        assertTrue(JellyfinErrorMapper.isUnauthorizedError(err401))

        val err403 = InvalidStatusException(403)
        assertTrue(JellyfinErrorMapper.toUserMessage(err403, JellyfinErrorContext.LOGIN).contains("上限"))

        val err404 = InvalidStatusException(404)
        assertTrue(JellyfinErrorMapper.toUserMessage(err404, JellyfinErrorContext.SERVER_CONNECT).contains("路径异常"))

        val timeoutErr = SocketTimeoutException("Read timed out")
        assertTrue(JellyfinErrorMapper.toUserMessage(timeoutErr, JellyfinErrorContext.SERVER_CONNECT).contains("超时"))

        val connectErr = ConnectException("Connection refused")
        assertTrue(JellyfinErrorMapper.toUserMessage(connectErr, JellyfinErrorContext.SERVER_CONNECT).contains("无法连接到服务器"))
    }
}

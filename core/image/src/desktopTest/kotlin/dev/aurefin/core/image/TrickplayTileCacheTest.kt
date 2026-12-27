package dev.aurefin.core.image

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

class TrickplayTileCacheTest {

    private class FakeImageBitmap(
        override val width: Int = 1,
        override val height: Int = 1,
    ) : ImageBitmap {
        override val colorSpace: ColorSpace = ColorSpaces.Srgb
        override val config: ImageBitmapConfig = ImageBitmapConfig.Argb8888
        override val hasAlpha: Boolean = true
        override fun readPixels(
            buffer: IntArray,
            startX: Int,
            startY: Int,
            width: Int,
            height: Int,
            bufferOffset: Int,
            stride: Int,
        ) = Unit
        override fun prepareToDraw() = Unit
    }

    @Test
    fun lruEvictsLeastRecentlyUsedEntryBeyondCapacity() = runTest {
        val cache = TrickplayTileCache(
            maxEntries = 3,
            fetcher = { url, _ -> url.encodeToByteArray() },
            decoder = { FakeImageBitmap() },
            ioDispatcher = Dispatchers.Unconfined,
            decodeDispatcher = Dispatchers.Unconfined,
        )

        val t0 = cache.getOrLoad("k0", "http://test/0.jpg")
        val t1 = cache.getOrLoad("k1", "http://test/1.jpg")
        val t2 = cache.getOrLoad("k2", "http://test/2.jpg")
        assertNotNull(t0)
        assertNotNull(t1)
        assertNotNull(t2)
        assertEquals(3, cache.size)

        // Touch k0 so k1 becomes the oldest untouched entry.
        assertSame(t0, cache.peek("k0"))

        val t3 = cache.getOrLoad("k3", "http://test/3.jpg")
        assertNotNull(t3)
        assertEquals(3, cache.size)
        assertNotNull(cache.peek("k0"))
        assertNull(cache.peek("k1"))
        assertNotNull(cache.peek("k2"))
        assertNotNull(cache.peek("k3"))
    }

    @Test
    fun concurrentRequestsForSameKeyDeduplicateFetch() = runTest {
        val fetchCount = AtomicInteger(0)
        val gate = CompletableDeferred<ByteArray?>()
        val cache = TrickplayTileCache(
            maxEntries = 6,
            fetcher = { _, _ ->
                fetchCount.incrementAndGet()
                gate.await()
            },
            decoder = { FakeImageBitmap(2, 2) },
            ioDispatcher = Dispatchers.Unconfined,
            decodeDispatcher = Dispatchers.Unconfined,
        )

        val jobs = List(5) {
            async(start = CoroutineStart.UNDISPATCHED) {
                cache.getOrLoad("tile-0", "http://test/tile-0.jpg")
            }
        }
        assertEquals(1, fetchCount.get())
        gate.complete(byteArrayOf(1, 2, 3))
        val results = jobs.awaitAll()

        assertEquals(1, fetchCount.get())
        assertEquals(1, cache.size)
        val first = results.first()
        assertNotNull(first)
        results.forEach { assertSame(first, it) }
    }

    @Test
    fun clearDropsCachedEntriesAndIgnoresStaleInFlightResult() = runTest {
        val gate = CompletableDeferred<ByteArray?>()
        val cache = TrickplayTileCache(
            maxEntries = 6,
            fetcher = { url, _ ->
                if (url.endsWith("slow.jpg")) gate.await() else byteArrayOf(9)
            },
            decoder = { FakeImageBitmap() },
            ioDispatcher = Dispatchers.Unconfined,
            decodeDispatcher = Dispatchers.Unconfined,
        )

        assertNotNull(cache.getOrLoad("cached", "http://test/cached.jpg"))
        assertEquals(1, cache.size)

        val slowJob = async(start = CoroutineStart.UNDISPATCHED) {
            cache.getOrLoad("slow", "http://test/slow.jpg")
        }
        cache.clear()
        assertEquals(0, cache.size)
        assertNull(cache.peek("cached"))

        gate.complete(byteArrayOf(1))
        assertNull(slowJob.await())
        assertEquals(0, cache.size)
        assertNull(cache.peek("slow"))
    }
}

package dev.aurefin.core.image

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JellyfinImageUrlBuilderTest {
    @Test
    fun `computeFillWidth rounds up to 120px buckets across DPI scales`() {
        assertEquals(240, JellyfinImageUrlBuilder.computeFillWidth(widthDp = 168f, density = 1.0f))
        assertEquals(240, JellyfinImageUrlBuilder.computeFillWidth(widthDp = 168f, density = 1.25f))
        assertEquals(360, JellyfinImageUrlBuilder.computeFillWidth(widthDp = 168f, density = 1.5f))
        assertEquals(360, JellyfinImageUrlBuilder.computeFillWidth(widthDp = 168f, density = 2.0f))
        assertEquals(120, JellyfinImageUrlBuilder.computeFillWidth(widthDp = 40f, density = 1.0f))
    }

    @Test
    fun `posterUrl enforces webp and quality 85 and never returns raw original`() {
        val url = JellyfinImageUrlBuilder.posterUrl(
            serverUrl = "http://192.168.1.10:8096/",
            itemId = "item-123",
            imageTag = "tag-abc",
            widthDp = 176f,
            density = 1.5f,
        )
        assertNotNull(url)
        assertEquals(
            "http://192.168.1.10:8096/Items/item-123/Images/Primary?fillWidth=360&quality=85&format=webp&tag=tag-abc",
            url,
        )
    }

    @Test
    fun `backdropUrl caps fillWidth at 1280`() {
        val url = JellyfinImageUrlBuilder.backdropUrl(
            serverUrl = "https://jf.local",
            itemId = "movie-1",
            imageTag = "bd-9",
            widthDp = 1600f,
            density = 2.0f,
        )
        assertNotNull(url)
        assertTrue(url.contains("fillWidth=1280"))
        assertTrue(url.contains("format=webp"))
    }

    @Test
    fun `colorSampleUrl always requests 64px thumbnail`() {
        val url = JellyfinImageUrlBuilder.colorSampleUrl("https://jf.local", "m1", "t1")
        assertNotNull(url)
        assertTrue(url.contains("fillWidth=64"))
        assertNull(JellyfinImageUrlBuilder.colorSampleUrl("https://jf.local", "m1", null))
    }

    @Test
    fun `backdropOrFallbackUrl routes missing backdrop to Primary endpoint instead of Backdrop`() {
        val base = "http" + "://192.168.1.10:8096"
        val url = JellyfinImageUrlBuilder.backdropOrFallbackUrl(
            serverUrl = "$base/",
            itemId = "ep-1",
            backdropTag = null,
            fallbackPrimaryItemId = "ep-1",
            fallbackPrimaryTag = "prim-tag",
            widthDp = 300f,
            density = 1.0f,
        )
        assertEquals(
            "$base/Items/ep-1/Images/Primary?fillWidth=360&quality=85&format=webp&tag=prim-tag",
            url,
        )
    }

    @Test
    fun `posterUrl decodes Thumb, Backdrop, and parent item fallback refs`() {
        val base = "https" + "://jf.local"
        val thumbUrl = JellyfinImageUrlBuilder.posterUrl(
            serverUrl = base,
            itemId = "movie-1",
            imageTag = JellyfinImageUrlBuilder.encodeImageRef("Thumb", "th-1"),
            widthDp = 160f,
            density = 1.0f,
        )
        assertEquals(
            "$base/Items/movie-1/Images/Thumb?fillWidth=240&quality=85&format=webp&tag=th-1",
            thumbUrl,
        )

        val parentPrimaryUrl = JellyfinImageUrlBuilder.posterUrl(
            serverUrl = base,
            itemId = "season-1",
            imageTag = JellyfinImageUrlBuilder.encodeImageRef("Primary", "sp-9", itemId = "series-42"),
            widthDp = 160f,
            density = 1.0f,
        )
        assertEquals(
            "$base/Items/series-42/Images/Primary?fillWidth=240&quality=85&format=webp&tag=sp-9",
            parentPrimaryUrl,
        )
    }

    @Test
    fun `colorSampleUrl and smtcThumbnailUrl respect encoded image type and parent item id`() {
        val base = "https" + "://jf.local"
        val encoded = JellyfinImageUrlBuilder.encodeImageRef("Backdrop", "bd-7", itemId = "series-1")
        assertEquals(
            "$base/Items/series-1/Images/Backdrop?fillWidth=64&quality=80&format=webp&tag=bd-7",
            JellyfinImageUrlBuilder.colorSampleUrl(base, "ep-1", encoded),
        )
        assertEquals(
            "$base/Items/series-1/Images/Backdrop?fillWidth=360&quality=85&format=jpg&tag=bd-7",
            JellyfinImageUrlBuilder.smtcThumbnailUrl(base, "ep-1", encoded),
        )
    }
}

package dev.aurefin.core.player.android

import dev.aurefin.core.player.VideoAspectMode
import dev.aurefin.core.player.computeFittedVideoBounds
import kotlin.test.Test
import kotlin.test.assertEquals

class FittedVideoBoundsTest {

    @Test
    fun letterboxes16x9On16x10TabletAnd9x16Portrait() {
        val tablet = computeFittedVideoBounds(1280f, 800f, 1920, 1080, VideoAspectMode.FIT)
        assertEquals(0f, tablet.leftInset, 0.01f)
        assertEquals(1280f, tablet.renderedWidth, 0.01f)
        assertEquals(720f, tablet.renderedHeight, 0.01f)
        assertEquals(40f, tablet.topInset, 0.01f)
        assertEquals(40f, tablet.bottomInset, 0.01f)

        val portrait = computeFittedVideoBounds(360f, 640f, 1920, 1080, VideoAspectMode.FIT)
        assertEquals(202.5f, portrait.renderedHeight, 0.1f)
        assertEquals(218.75f, portrait.bottomInset, 0.1f)
    }

    @Test
    fun pillarboxes4x3On16x9TvAnd16x9On21x9Phone() {
        val tv = computeFittedVideoBounds(1920f, 1080f, 1440, 1080, VideoAspectMode.FIT)
        assertEquals(0f, tv.topInset, 0.01f)
        assertEquals(1440f, tv.renderedWidth, 0.01f)
        assertEquals(240f, tv.leftInset, 0.01f)
        assertEquals(240f, tv.rightInset, 0.01f)

        val phone = computeFittedVideoBounds(2520f, 1080f, 1920, 1080, VideoAspectMode.FIT)
        assertEquals(1920f, phone.renderedWidth, 0.01f)
        assertEquals(300f, phone.leftInset, 0.01f)
    }

    @Test
    fun cinemaScopeAndFillModes() {
        val scope = computeFittedVideoBounds(1920f, 1080f, 2580, 1080, VideoAspectMode.FIT)
        assertEquals(803.7f, scope.renderedHeight, 0.5f)
        assertEquals(138.15f, scope.bottomInset, 0.5f)

        val fill = computeFittedVideoBounds(1280f, 800f, 1920, 1080, VideoAspectMode.FILL)
        assertEquals(0f, fill.bottomInset, 0.01f)
        assertEquals(800f, fill.renderedHeight, 0.01f)
    }
}

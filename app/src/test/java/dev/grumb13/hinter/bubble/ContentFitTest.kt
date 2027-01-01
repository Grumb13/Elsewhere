package dev.grumb13.hinter.bubble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ContentFitTest {

    private fun assertMaps(
        rect: ContentRect, content: Pair<Int, Int>, at: Pair<Float, Float>, expected: Pair<Float, Float>
    ) {
        val (x, y) = at
        val (ex, ey) = expected
        val (dx, dy) = ContentFit.toDisplay(x, y, rect, content.first, content.second)
        assertEquals("x for ($x,$y)", ex, dx, 0.01f)
        assertEquals("y for ($x,$y)", ey, dy, 0.01f)
    }

    @Test
    fun sameAspect_fillsArea_noBars() {
        val r = ContentFit.fit(ContentRect(0, 0, 1080, 1920), 540, 960)
        assertEquals(ContentRect(0, 0, 1080, 1920), r)
        assertMaps(r, 540 to 960, 0f to 0f, 0f to 0f)
        assertMaps(r, 540 to 960, 1080f to 1920f, 540f to 960f)
    }

    @Test
    fun narrowContent_pillarbox_offsetRemovedBeforeScaling() {
        // 500x1000 picture in a 1000x1000 area: 250 px bars left and right.
        val r = ContentFit.fit(ContentRect(0, 0, 1000, 1000), 500, 1000)
        assertEquals(ContentRect(250, 0, 500, 1000), r)
        assertMaps(r, 500 to 1000, 250f to 0f, 0f to 0f)          // top-left of picture
        assertMaps(r, 500 to 1000, 750f to 1000f, 500f to 1000f)  // bottom-right of picture
        assertMaps(r, 500 to 1000, 500f to 500f, 250f to 500f)    // centre
        assertFalse(r.contains(100f, 500f))                  // left bar
        assertFalse(r.contains(900f, 500f))                  // right bar
        assertTrue(r.contains(300f, 500f))
    }

    @Test
    fun wideContent_letterbox_offsetAndScale() {
        // Landscape 1600x900 display in a portrait 1000x2000 bubble.
        val r = ContentFit.fit(ContentRect(0, 0, 1000, 2000), 1600, 900)
        assertEquals(1000, r.width)
        assertEquals(563, r.height)                  // 562.5 rounded
        assertEquals((2000 - 563) / 2, r.top)        // centred vertically
        assertMaps(r, 1600 to 900, 0f to r.top.toFloat(), 0f to 0f)
        assertMaps(r, 1600 to 900, 1000f to r.bottom.toFloat(), 1600f to 900f)
        assertFalse(r.contains(500f, 10f))           // top bar
    }

    @Test
    fun areaOrigin_isPartOfTheOffset() {
        // Window insets move the usable area; the offset must include them.
        val r = ContentFit.fit(ContentRect(10, 20, 1000, 1000), 500, 1000)
        assertEquals(ContentRect(260, 20, 500, 1000), r)
        assertMaps(r, 500 to 1000, 260f to 20f, 0f to 0f)
    }

    @Test
    fun aspectRatioKept_withinOnePixel_forManySizes() {
        val areas = listOf(380 to 681, 1080 to 2040, 771 to 276, 1 to 1, 999 to 1001)
        val contents = listOf(1080 to 1920, 1920 to 1080, 607 to 1080, 3 to 7, 1000 to 1000)
        for ((aw, ah) in areas) for ((cw, ch) in contents) {
            val r = ContentFit.fit(ContentRect(0, 0, aw, ah), cw, ch)
            assertTrue("fits width $aw/$ah $cw/$ch", r.width <= aw && r.left >= 0 && r.right <= aw)
            assertTrue("fits height $aw/$ah $cw/$ch", r.height <= ah && r.top >= 0 && r.bottom <= ah)
            assertTrue("touches an edge", r.width == aw || r.height == ah)
            // Stretch check: drawn size vs exact aspect, at most half a pixel each way.
            val exactH = r.width.toDouble() * ch / cw
            val exactW = r.height.toDouble() * cw / ch
            assertTrue(
                "aspect $aw/$ah $cw/$ch -> ${r.width}x${r.height}",
                abs(r.height - exactH) <= 1.0 || abs(r.width - exactW) <= 1.0
            )
        }
    }

    @Test
    fun emptyArea_givesEmptyRect_thatContainsNothing() {
        val r = ContentFit.fit(ContentRect(0, 0, 0, 500), 100, 100)
        assertEquals(0, r.width)
        assertFalse(r.contains(0f, 0f))
    }

    @Test
    fun extremeAspectRatio_clampsToAtLeastOnePixel() {
        val wide = ContentFit.fit(ContentRect(0, 0, 100, 100), 10000, 1)
        assertTrue("wide rect must be non-empty: $wide", wide.width >= 1 && wide.height >= 1)
        val (wx, wy) = ContentFit.toDisplay(50f, wide.top.toFloat(), wide, 10000, 1)
        assertFalse(wx.isNaN() || wy.isNaN())

        val tall = ContentFit.fit(ContentRect(0, 0, 100, 100), 1, 10000)
        assertTrue("tall rect must be non-empty: $tall", tall.width >= 1 && tall.height >= 1)
        val (tx, ty) = ContentFit.toDisplay(tall.left.toFloat(), 50f, tall, 1, 10000)
        assertFalse(tx.isNaN() || ty.isNaN())
    }
}

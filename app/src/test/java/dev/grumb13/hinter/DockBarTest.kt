package dev.grumb13.hinter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DockBarTest {
    private val names = listOf(97, 192, 210, 140, 132)

    @Test
    fun everyNameGetsTheSameAirAndTheRowIsFilled() {
        val widths = DockBar.itemWidths(names, 1221)
        assertEquals(1221, widths.sum())
        val air = widths.zip(names) { w, n -> w - n }
        assertTrue("$air", air.max() - air.min() <= 1)
    }

    @Test
    fun tooNarrowScreenStillFillsTheRow() {
        assertEquals(700, DockBar.itemWidths(names, 700).sum())
    }
}

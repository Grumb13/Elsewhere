package dev.grumb13.hinter.bubble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleRowTest {

    @Test
    fun plusIsHiddenAtTheActualThreeAppLimit() {
        assertTrue(BubbleRow.plusVisible(0))
        assertTrue(BubbleRow.plusVisible(2))
        assertFalse(BubbleRow.plusVisible(SessionRegistry.MAX))
        assertFalse(BubbleRow.plusVisible(SessionRegistry.MAX + 1))
        assertEquals(3, SessionRegistry.MAX)
    }

    @Test
    fun draggedAppTakesTheNearestSlot() {
        val apps = listOf("a", "b", "c")
        val h = mapOf("a" to 60, "b" to 60, "c" to 60)
        fun slot(centre: Float, now: Int) = BubbleRow.slotFor(h, apps, "a", centre, 4, now)
        // Slots are at 0, 64 and 128: middles 30, 94 and 158, so the lines are 62 and 126.
        assertEquals(0, slot(61f, 0))
        assertEquals(1, slot(63f, 0))
        assertEquals(2, slot(400f, 0))
        assertEquals(0, slot(-200f, 2))
        assertEquals("a tie keeps the place", 0, slot(62f, 0))
        assertEquals("a tie keeps the place", 1, slot(62f, 1))
    }

    @Test
    fun plusStaysOnTopOfADraggedApp() {
        val h = mapOf(BubbleRow.PLUS to 48, "a" to 60, "b" to 60)
        assertEquals(0, BubbleRow.slotFor(h, listOf("a", "b"), "b", -100f, 4, 1))
        assertEquals(listOf(BubbleRow.PLUS, "b", "a"), BubbleRow.order(BubbleRow.moved(listOf("a", "b"), "b", 0)))
        assertEquals(listOf("a", "b"), BubbleRow.moved(listOf("a", "b"), "gone", 0))
    }

    @Test
    fun orderPutsPlusFirstOnlyWhileThereIsRoom() {
        assertEquals(
            listOf(BubbleRow.PLUS, "newest", "middle"),
            BubbleRow.order(listOf("newest", "middle"))
        )
        assertEquals(
            listOf("newest", "middle", "oldest"),
            BubbleRow.order(listOf("newest", "middle", "oldest"))
        )
    }

    @Test
    fun spacingIsStableWhenPlusLeavesAndItemsChangeHeight() {
        val gap = 4
        val withPlus = BubbleRow.order(listOf("a", "b"))
        val withoutPlus = BubbleRow.order(listOf("a", "b", "c"))
        val heights = mapOf(BubbleRow.PLUS to 48, "a" to 58, "b" to 60, "c" to 60)

        val topsWithPlus = BubbleRow.tops(heights, withPlus, gap)
        assertEquals(0, topsWithPlus[BubbleRow.PLUS])
        assertEquals(48 + 2 * gap, topsWithPlus["a"])
        assertEquals(48 + 2 * gap + 58 + gap, topsWithPlus["b"])

        val topsWithoutPlus = BubbleRow.tops(heights, withoutPlus, gap)
        assertEquals(0, topsWithoutPlus["a"])
        assertEquals(58 + gap, topsWithoutPlus["b"])
        assertEquals(58 + gap + 60 + gap, topsWithoutPlus["c"])
    }

    @Test
    fun dynamicItemHeightsOnlyMoveLaterItemsByTheirOwnHeight() {
        val order = BubbleRow.order(listOf("a", "b"))
        val gap = 4
        val normal = BubbleRow.tops(mapOf(BubbleRow.PLUS to 48, "a" to 58, "b" to 60), order, gap)
        val tallerLabel = BubbleRow.tops(mapOf(BubbleRow.PLUS to 48, "a" to 72, "b" to 60), order, gap)
        assertEquals(normal["b"]!! - normal["a"]!! - 58, tallerLabel["b"]!! - tallerLabel["a"]!! - 72)
        assertEquals(normal["a"], tallerLabel["a"])
    }

    @Test
    fun regroupDeltaSlidesFromOldToNewTop() {
        assertEquals(-24, BubbleRow.regroupDelta(oldTop = 100, newTop = 124))
        assertEquals(16, BubbleRow.regroupDelta(oldTop = 100, newTop = 84))
        assertEquals(0, BubbleRow.regroupDelta(oldTop = 100, newTop = 100))
    }

    @Test
    fun plusReentersOnlyWhenItWasAbsentAndIsBack() {
        assertTrue(BubbleRow.plusReenters(hadPlus = false, hasPlus = true))
        assertFalse(BubbleRow.plusReenters(hadPlus = true, hasPlus = true))
        assertFalse(BubbleRow.plusReenters(hadPlus = true, hasPlus = false))
        assertFalse(BubbleRow.plusReenters(hadPlus = false, hasPlus = false))
    }
}

package dev.grumb13.hinter.bubble

import org.junit.Assert.assertEquals
import org.junit.Test

class AppSettleTest {
    private val spec = DisplaySpec(864, 1923, 312)
    private val settle = AppSettle(fullMs = 120L, backMs = 40L)

    private fun wait(session: Long? = 1L, display: Int? = 7, s: DisplaySpec? = spec, black: Int = 0) =
        settle.waitMs("game", session, display, s, black)

    @Test
    fun firstTimeWaitsInFull_comingBackIsShort() {
        assertEquals(120L, wait())
        settle.shown("game", 1L, 7, spec)
        assertEquals(40L, wait())
        assertEquals(120L, settle.waitMs("other", 1L, 7, spec, 0))
    }

    @Test
    fun anythingNewWaitsInFull() {
        settle.shown("game", 1L, 7, spec)
        assertEquals("added again", 120L, wait(session = 2L))
        assertEquals("moved to a new display", 120L, wait(display = 8))
        assertEquals("turned", 120L, wait(s = DisplaySpec(1923, 864, 312)))
        assertEquals("woke up black", 120L, wait(black = 1))
    }

    @Test
    fun unknownWaitsInFull() {
        settle.shown("game", 1L, 7, spec)
        assertEquals(120L, wait(session = null))
        assertEquals(120L, wait(display = null))
        assertEquals(120L, wait(s = null))
        settle.shown("game", 1L, null, spec)
        assertEquals(120L, wait())
    }

    @Test
    fun turnedAwayAndBack_waitsInFullEachTime() {
        val turned = DisplaySpec(1923, 864, 312)
        settle.shown("game", 1L, 7, spec)
        settle.shown("game", 1L, 7, turned)
        assertEquals(120L, wait())
        assertEquals(40L, wait(s = turned))
    }
}

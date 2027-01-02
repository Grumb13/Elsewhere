package dev.grumb13.hinter.bubble

import dev.grumb13.hinter.lib.publishPending
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Date
import java.util.TimeZone

class ScreenshotSaverTest {
    @Test fun allocationFailureRemovesPendingEntry() {
        var removed = false
        val error = OutOfMemoryError()
        val result = runCatching { publishPending({ removed = true }) { throw error } }
        assertEquals(error, result.exceptionOrNull())
        assertEquals(true, removed)
    }

    private val utc = TimeZone.getTimeZone("UTC")

    @Test
    fun fileName_isSafeAndStamped() {
        assertEquals("Elsewhere_Souls_19700101_000000.png", ScreenshotSaver.fileName("Souls", Date(0), utc))
        assertEquals("Elsewhere_My_Game_2_19700101_000000.png", ScreenshotSaver.fileName("My Game: 2!", Date(0), utc))
        assertEquals("Elsewhere_app_19700101_000000.png", ScreenshotSaver.fileName("???", Date(0), utc))
    }

    @Test
    fun fileName_usesTheGivenZoneWithoutTouchingTheDefault() {
        val before = TimeZone.getDefault()
        assertEquals(
            "Elsewhere_app_19700101_010000.png",
            ScreenshotSaver.fileName("app", Date(0), TimeZone.getTimeZone("GMT+01:00"))
        )
        assertEquals(before, TimeZone.getDefault())
    }
}

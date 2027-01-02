package dev.grumb13.hinter.lib

import dev.grumb13.hinter.LogDays
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LogDaysTest {
    @Test fun zeroOnlyMeansClearAll() {
        val days = LogDays()
        assertEquals(7, days.read("7"))
        assertEquals(0, days.action("0"))
        assertEquals(7, days.lastValid)
        assertNull(days.export("0"))
        assertEquals(3, days.export("3"))
    }

    @Test fun invalidInputNeverReusesClearAll() {
        val days = LogDays()
        assertEquals(0, days.read("0"))
        for (text in listOf("", "-1", "abc", "999999999999")) assertNull(days.action(text))
        assertEquals(7, days.action("7"))
    }
}

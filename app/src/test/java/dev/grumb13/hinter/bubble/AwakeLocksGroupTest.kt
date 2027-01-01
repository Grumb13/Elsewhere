package dev.grumb13.hinter.bubble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AwakeLocksGroupTest {
    @Test
    fun leftoverReleaseChecksEachReplyAndSkipsLiveDisplays() {
        val calls = mutableListOf<String>()
        val failed = AwakeLocks.releaseLeftovers(listOf(3, 4, 5, 6), setOf(3)) { cmd ->
            calls += cmd
            when (cmd) {
                AwakeLocks.release(4) -> "WakeLock{held=false}"
                AwakeLocks.release(5) -> "Error: wakelock permission denied"
                else -> null
            }
        }
        assertTrue(calls == listOf(4, 5, 6).map(AwakeLocks::release))
        assertTrue(failed == listOf(5, 6))
    }

    @Test
    fun anErrorIsNotAnEmptyList() {
        assertFalse(AwakeLocks.listed(null))
        assertFalse(AwakeLocks.listed("Error: timeout"))
        assertFalse(AwakeLocks.listed("java.lang.SecurityException: denied"))
        assertTrue(AwakeLocks.listed(""))
    }

    @Test
    fun recordRoundTripsBootAndBubbleDisplays() {
        val raw = AwakeLocks.record("boot-1", listOf(9, 4, 9, 0, -1))
        assertEquals("boot-1|4,9", raw)
        assertEquals(AwakeLocks.Record("boot-1", setOf(4, 9)), AwakeLocks.parseRecord(raw))
        assertEquals(null, AwakeLocks.parseRecord(null))
        assertEquals(null, AwakeLocks.parseRecord(""))
        assertEquals(null, AwakeLocks.parseRecord("boot-1"))
        assertEquals(null, AwakeLocks.parseRecord("boot-1|4,x"))
        assertEquals(null, AwakeLocks.parseRecord("boot-1|0"))
        assertEquals(null, AwakeLocks.parseRecord("|4"))
        assertEquals("boot-1|", AwakeLocks.record("boot-1", emptyList()))
        assertEquals(AwakeLocks.Record("boot-1", emptySet()), AwakeLocks.parseRecord("boot-1|"))
    }

    @Test
    fun leftoversOnlyIncludeOurRecordedLockOnTheSameBoot() {
        val rec = AwakeLocks.Record("boot-1", setOf(4, 5, 6))
        assertEquals(listOf(4, 5), AwakeLocks.leftovers(rec, "boot-1", listOf(3, 4, 5, 6, 7), setOf(3, 6)))
        assertEquals(emptyList<Int>(), AwakeLocks.leftovers(rec, "boot-2", listOf(4, 5), emptySet()))
        assertEquals(emptyList<Int>(), AwakeLocks.leftovers(null, "boot-1", listOf(4, 5), emptySet()))
        assertEquals(emptyList<Int>(), AwakeLocks.leftovers(rec, null, listOf(4, 5), emptySet()))
    }

    @Test
    fun `only the phone's own group counts as shared`() {
        assertTrue(AwakeLocks.sharesPhoneGroup(0))
        assertFalse(AwakeLocks.sharesPhoneGroup(1))
        assertFalse(AwakeLocks.sharesPhoneGroup(null))
    }

    @Test
    fun `a wake lock is only safe on a group of its own`() {
        assertFalse(AwakeLocks.safeGroup(0))
        assertFalse(AwakeLocks.safeGroup(null))
        assertTrue(AwakeLocks.safeGroup(1))
    }
}

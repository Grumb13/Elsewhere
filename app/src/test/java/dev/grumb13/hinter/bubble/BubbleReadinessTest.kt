package dev.grumb13.hinter.bubble

import org.junit.Assert.*
import org.junit.Test

class BubbleReadinessTest {
    @Test fun homeWaitsForStopButCanTurnOffWithoutPermission() {
        assertFalse(canSwitchBubble(true, false, true))
        assertTrue(canSwitchBubble(false, true, false))
        assertFalse(canSwitchBubble(false, false, false))
    }

    @Test fun requiresWorkingOverlayButAllowsIntentionallyHiddenHandle() {
        val ready = BubbleReadiness(true, true, true, false, false)
        assertTrue(ready.canAdd)
        assertFalse(ready.copy(overlay = false).canAdd)
        assertFalse(ready.copy(handle = false).canAdd)
        assertTrue(ready.copy(handle = false, expanded = true).canAdd)
        assertFalse(ready.copy(connected = false).canAdd)
        assertFalse(ready.copy(full = true).canAdd)
    }
}

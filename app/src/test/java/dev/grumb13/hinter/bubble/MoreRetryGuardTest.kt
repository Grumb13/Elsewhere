package dev.grumb13.hinter.bubble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MoreRetryGuardTest {

    @Test
    fun staticAppWithoutNewerPictureNeverTrips() {
        val guard = MoreRetryGuard(limit = 5)
        repeat(10_000) {
            assertFalse("more=0 is not a wait", guard.observe(more = false, acquired = false))
        }
    }

    @Test
    fun normalShortWaitResetsWhenTheWaitEnds() {
        val guard = MoreRetryGuard(limit = 5)
        repeat(4) { assertFalse(guard.observe(more = true, acquired = false)) }
        assertFalse(guard.observe(more = false, acquired = false))
        // Same guard keeps working after an ordinary wait, without accumulating old retries.
        repeat(4) { assertFalse(guard.observe(more = true, acquired = false)) }
        assertFalse(guard.observe(more = false, acquired = false))
        assertFalse(guard.tripped)
    }

    @Test
    fun acquiringAPictureIsProgressEvenWhileMoreWaits() {
        val guard = MoreRetryGuard(limit = 3)
        repeat(2) { assertFalse(guard.observe(more = true, acquired = false)) }
        // A slot freed and a picture was taken: not stuck, so the streak starts over.
        assertFalse(guard.observe(more = true, acquired = true))
        repeat(2) { assertFalse(guard.observe(more = true, acquired = false)) }
        assertTrue(guard.observe(more = true, acquired = false))
    }

    @Test
    fun unendingRetriesWithoutProgressTripAtTheLimit() {
        val guard = MoreRetryGuard(limit = 4)
        repeat(3) { assertFalse(guard.observe(more = true, acquired = false)) }
        assertTrue("fourth fruitless look reaches the limit", guard.observe(more = true, acquired = false))
        assertTrue(guard.tripped)
        // Staying tripped keeps the fallback from being scheduled again.
        assertTrue(guard.observe(more = true, acquired = false))
    }

    @Test
    fun lifecycleResetStartsAFreshWaitBudget() {
        val guard = MoreRetryGuard(limit = 3)
        repeat(2) { assertFalse(guard.observe(more = true, acquired = false)) }
        guard.reset()
        repeat(2) { assertFalse(guard.observe(more = true, acquired = false)) }
        assertTrue(guard.observe(more = true, acquired = false))
        guard.reset()
        assertFalse(guard.tripped)
        repeat(2) { assertFalse(guard.observe(more = true, acquired = false)) }
        assertTrue(guard.observe(more = true, acquired = false))
    }

    @Test
    fun defaultLimitWaitsAboutTwoSecondsOfEightMillisecondRetries() {
        assertEquals(250, MoreRetryGuard.LIMIT)
        val guard = MoreRetryGuard()
        repeat(MoreRetryGuard.LIMIT - 1) {
            assertFalse(guard.observe(more = true, acquired = false))
        }
        assertTrue(guard.observe(more = true, acquired = false))
    }
}

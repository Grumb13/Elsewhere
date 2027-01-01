package dev.grumb13.hinter.bubble

import org.junit.Assert.assertEquals
import org.junit.Test

class AnimationPaceTest {

    @Test
    fun countsStepsSlowGapsAndTheWorst() {
        val pace = AnimationPace("open", 0L)
        longArrayOf(8, 16, 24, 74, 82).forEach { pace.step(it * 1_000_000L) }
        assertEquals(
            "animation open: 5 steps in 74 ms, 1 gaps > 20 ms, worst 50.0 ms at step 4, first step after 8.0 ms",
            pace.summary()
        )
    }

    @Test
    fun aLateFirstStepIsNotAGapInTheMotion() {
        val pace = AnimationPace("open", 0L)
        longArrayOf(67, 75, 83).forEach { pace.step(it * 1_000_000L) }
        assertEquals(
            "animation open: 3 steps in 16 ms, 0 gaps > 20 ms, worst 8.0 ms at step 2, first step after 67.0 ms",
            pace.summary()
        )
    }

    @Test
    fun withoutSteps() {
        assertEquals(
            "animation close: 0 steps in 0 ms, 0 gaps > 20 ms, worst 0.0 ms at step 0, first step after 0.0 ms",
            AnimationPace("close", 5L).summary()
        )
    }
}

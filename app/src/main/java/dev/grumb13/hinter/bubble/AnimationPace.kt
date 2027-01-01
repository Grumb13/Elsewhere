package dev.grumb13.hinter.bubble

import java.util.Locale

private const val NS_PER_MS = 1_000_000L
private const val NS_PER_MS_EXACT = 1e6

/**
 * Lab: how evenly one card animation ran, from the time between its steps on the UI thread.
 * The time before the first step is kept apart: nothing moves yet, so the card starts later, but
 * does not stutter (the first drawing of the app picker lies there).
 */
internal class AnimationPace(private val name: String, private val startNs: Long) {
    private var firstNs = startNs
    private var lastNs = startNs
    private var steps = 0
    private var slow = 0
    private var worstNs = 0L
    private var worstStep = 0

    fun step(nowNs: Long) {
        val gap = nowNs - lastNs
        lastNs = nowNs
        steps++
        if (steps == 1) {
            firstNs = nowNs
            return
        }
        if (gap > SLOW_NS) slow++
        if (gap > worstNs) {
            worstNs = gap
            worstStep = steps
        }
    }

    fun summary(): String = String.format(
        Locale.ROOT,
        "animation %s: %d steps in %d ms, %d gaps > %d ms, worst %.1f ms at step %d, first step after %.1f ms",
        name, steps, (lastNs - firstNs) / NS_PER_MS, slow, SLOW_NS / NS_PER_MS, worstNs / NS_PER_MS_EXACT, worstStep,
        (firstNs - startNs) / NS_PER_MS_EXACT
    )

    companion object {
        /** A step missed even on a 60 Hz screen. */
        const val SLOW_NS = 20_000_000L
    }
}

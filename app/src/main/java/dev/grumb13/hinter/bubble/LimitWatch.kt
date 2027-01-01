package dev.grumb13.hinter.bubble

private const val TOLERANCE = 1.15

/** One observation of an app's frame rate over the last window, and its limit at that time. */
data class LimitSample(
    val pkg: String,
    val fps: Double?,
    val windowMs: Long,
    val limit: Int?,
    val now: Long
)

/**
 * 1.7.0: tells when a hidden app draws clearly above the frame-rate limit Hinter set
 * on it, so the limit can be checked ([HiddenFpsLimiter.verify]). On a Galaxy S25
 * Ultra (log 18/12) Samsung's game service switched the game mode by itself, which
 * drops the custom mode and its limit: the game drew 37-48 fps against 30.
 *
 * Fed from the existing 10 s ring look (no timer of its own). One look over the
 * limit can still hold frames from before the limit, so it takes [needed] looks in
 * a row, and one check per app per [RECHECK_MS] at most. Pure, so it is unit-tested.
 */
class LimitWatch(private val needed: Int = 2) {
    private val over = HashMap<String, Int>()
    private val lastCheck = HashMap<String, Long>()
    private class Window(val limit: Int, var ms: Long = 0, var weighted: Double = 0.0)
    private val windows = HashMap<String, Window>()

    /**
     * One look at a sample: the app drew [LimitSample.fps] over the last
     * [LimitSample.windowMs] while its limit is [LimitSample.limit] (null = none
     * known). True when the limit should be checked now.
     */
    fun onSample(sample: LimitSample, report: (Double) -> Unit = {}): Boolean {
        val pkg = sample.pkg
        val fps = sample.fps
        val windowMs = sample.windowMs
        val limit = sample.limit
        val now = sample.now
        val invalidRate = fps == null || !fps.isFinite()
        val noLimit = limit == null || windowMs <= 0
        if (invalidRate || noLimit) {
            windows.remove(pkg)
            over.remove(pkg)
            if (limit == null) lastCheck.remove(pkg)
            return false
        }
        val rate = fps!!
        val window = windowFor(pkg, limit!!)
        window.weighted += rate * windowMs
        window.ms += windowMs
        return processWindow(pkg, window, limit, now, report)
    }

    private fun windowFor(pkg: String, limit: Int): Window {
        val window = windows[pkg]?.takeIf { it.limit == limit } ?: Window(limit).also {
            windows[pkg] = it
            over.remove(pkg)
            // A new limit (or a fresh observation window) is a new thing to check.
            lastCheck.remove(pkg)
        }
        return window
    }

    private fun processWindow(
        pkg: String, window: Window, limit: Int, now: Long, report: (Double) -> Unit
    ): Boolean {
        if (window.ms < MIN_WINDOW_MS) return false
        val average = window.weighted / window.ms
        window.ms = 0
        window.weighted = 0.0
        val qualifies = isOver(average, limit)
        if (!qualifies) over.remove(pkg)
        return qualifies && countOver(pkg, average, now, report)
    }

    private fun countOver(pkg: String, average: Double, now: Long, report: (Double) -> Unit): Boolean {
        val n = (over[pkg] ?: 0) + 1
        over[pkg] = n
        val fire = if (n < needed) {
            false
        } else {
            val last = lastCheck[pkg]
            last == null || now - last >= RECHECK_MS
        }
        if (fire) {
            lastCheck[pkg] = now
            report(average)
            over.remove(pkg)
        }
        return fire
    }

    /**
     * [pkg] is not hidden on a lit display right now (shown in the panel, or its
     * display is off): its half-filled window and over-count no longer describe it.
     */
    fun pause(pkg: String) {
        windows.remove(pkg)
        over.remove(pkg)
        lastCheck.remove(pkg)
    }

    /** Only the apps in [pkgs] are kept (the others left the bubble). */
    fun retain(pkgs: Set<String>) {
        windows.keys.retainAll(pkgs)
        over.keys.retainAll(pkgs)
        lastCheck.keys.retainAll(pkgs)
    }

    companion object {
        /** Shorter looks (the panel was just closed) say too little. */
        const val MIN_WINDOW_MS = 8_000L

        /** At most one check per app per minute. */
        const val RECHECK_MS = 60_000L

        /** Clearly above [limit]: 15 % plus one frame (30 -> over 35.5; Pixel stayed at 17-30). */
        fun isOver(fps: Double, limit: Int): Boolean = fps > limit * TOLERANCE + 1
    }
}

package dev.grumb13.hinter.bubble

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val NS_PER_MS = 1_000_000L
private const val LONG_GAP_MS = 50
private const val P50 = 50
private const val TOP_FIELDS = 3
private const val AT_TYPICAL = 3
private const val AT_P95 = 4
private const val P95 = 95
private const val AT_P99 = 5
private const val P99 = 99
private const val AT_HITCH_LIMIT = 6
private const val AT_HITCHES = 7
private const val AT_LONG_GAPS = 8
private const val AT_WORST = 9
private const val AT_MADE_GAPS = 10
private const val AT_MADE_LONG_GAPS = 11
private const val AT_MADE_WORST = 12
private const val AT_DELAYS = 13
private const val AT_DELAY_P50 = 14
private const val AT_DELAY_P95 = 15
private const val AT_DELAY_WORST = 16
private const val AT_TOP_COUNT = 17
private const val ROUND_UP = 99
private const val PERCENT = 100
private const val NS_PER_SECOND = 1e9
private const val TRAILING_SILENCE_MS = 50L

/**
 * Frame pacing of the panel while one app is shown: the moments frames reached
 * the panel, summed up as ONE log line when the panel closes, so nothing is
 * written to disk while playing.
 *
 * A hitch is a gap of more than twice the typical (median) gap, so a game that
 * runs steadily at 30 or 60 fps shows no hitches. Gaps also include moments
 * where the game drew nothing new (a still menu), so read hitches together
 * with what was on screen.
 *
 * 1.7.1: the report separates three measurements instead of mixing them:
 * - "callback gaps": time between SurfaceTexture callback arrivals (what the
 *   panel's main thread saw, including delivery');
 * - "composed timestamp gaps": time between the composed frame timestamps the
 *   game/compositor stamped on the frames (game or compositor production);
 * - "delivery (callback - composed)": how long after composing the callback ran
 *   (compositor or Hinter's main thread was busy).
 * "longest gaps" lists the five callback gaps over 50 ms with their time and
 * composed timestamp gap, so a hitch can be matched to what happened. The
 * timestamp is only trusted for the delivery figure when it lies within
 * [MAX_DELAY_MS] before the callback (same clock).
 */
class FrameStats {
    // Histogram of gaps in whole ms; the last bucket holds MAX_BUCKET ms or more.
    private val gapsMs = IntArray(MAX_BUCKET + 1)
    private var firstNs = 0L
    private var lastNs = 0L
    private var frames = 0
    private var worstMs = 0L

    // Game side: gaps between the times the frames were made.
    private var lastMadeNs = 0L
    private var madeGaps = 0
    private var madeOver50 = 0
    private var madeWorstMs = 0L

    // Delivery delay (arrival - made) in whole ms, for frames whose times share a clock.
    private val delayMs = IntArray(MAX_BUCKET + 1)
    private var delays = 0
    private var delayWorstMs = 0L

    // The longest arrival gaps over 50 ms, longest first: gap, arrival time, game-side gap (-1 unknown).
    private val topGapMs = LongArray(TOP_GAPS)
    private val topEndNs = LongArray(TOP_GAPS)
    private val topMadeMs = LongArray(TOP_GAPS)
    private var topCount = 0

    /**
     * A frame reached the panel at [nowNs] (System.nanoTime). [madeNs] is when the
     * game made it (SurfaceTexture.getTimestamp), or 0 when unknown.
     */
    fun onFrame(nowNs: Long, madeNs: Long = 0L) {
        var madeGap = -1L
        if (madeNs > 0L) {
            if (lastMadeNs > 0L && madeNs > lastMadeNs) {
                madeGap = (madeNs - lastMadeNs) / NS_PER_MS
                madeGaps++
                if (madeGap > LONG_GAP_MS) madeOver50++
                if (madeGap > madeWorstMs) madeWorstMs = madeGap
            }
            lastMadeNs = madeNs
            val delay = nowNs - madeNs
            if (delay >= 0L && delay <= MAX_DELAY_MS * NS_PER_MS) {
                val d = delay / NS_PER_MS
                delayMs[d.coerceAtMost(MAX_BUCKET.toLong()).toInt()]++
                delays++
                if (d > delayWorstMs) delayWorstMs = d
            }
        }
        if (frames > 0) {
            val gap = (nowNs - lastNs) / NS_PER_MS
            if (gap < 0) return
            gapsMs[gap.coerceAtMost(MAX_BUCKET.toLong()).toInt()]++
            if (gap > worstMs) worstMs = gap
            if (gap > LONG_GAP_MS) noteLongGap(gap, nowNs, madeGap)
        } else {
            firstNs = nowNs
        }
        lastNs = nowNs
        frames++
    }

    /** Keeps the [TOP_GAPS] longest gaps, longest first. */
    private fun noteLongGap(gap: Long, endNs: Long, madeGap: Long) {
        if (topCount == TOP_GAPS && gap <= topGapMs[TOP_GAPS - 1]) return
        var i = if (topCount < TOP_GAPS) topCount++ else TOP_GAPS - 1
        while (i > 0 && topGapMs[i - 1] < gap) {
            topGapMs[i] = topGapMs[i - 1]
            topEndNs[i] = topEndNs[i - 1]
            topMadeMs[i] = topMadeMs[i - 1]
            i--
        }
        topGapMs[i] = gap
        topEndNs[i] = endNs
        topMadeMs[i] = madeGap
    }

    /**
     * One line, or null when too few frames arrived to say anything (unless a
     * trailing silence of at least [MIN_TRAILING_FREEZE_MS] occurred after at
     * least one frame, so a freeze right after launch/reparent is still logged).
     * With [wallNowMs] (System.currentTimeMillis at [nowNs]) each long gap also
     * names its time of day.
     */
    fun summary(wallNowMs: Long? = null, nowNs: Long = lastNs): String? = describe(snapshot(), wallNowMs, nowNs)

    /**
     * The numbers behind [summary], in the order the Rust reader (native/frames.rs) also uses:
     * 0 frames, 1 first ns, 2 last ns, 3 typical, 4 p95, 5 p99, 6 hitch limit, 7 hitches,
     * 8 gaps > 50 ms, 9 worst, 10 composed gaps, 11 of them > 50 ms, 12 composed worst,
     * 13 delays, 14 delay p50, 15 delay p95, 16 delay worst, 17 long gaps listed,
     * then [TOP_GAPS] times gap ms, arrival ns, composed gap ms.
     */
    fun snapshot(): LongArray {
        val gaps = maxOf(frames - 1, 0)
        val typical = percentile(gapsMs, gaps, P50)
        // p95/p99 show slow stretches the median hides; a screen switching
        // between 120 and 60 Hz makes 17 ms gaps "hitches" against an 8 ms
        // median, so read hitches together with these and the > 50 ms count.
        val hitchOver = maxOf(typical * 2, MIN_HITCH_MS)
        var hitches = 0
        var over50 = 0
        for (ms in gapsMs.indices) {
            if (ms > hitchOver) hitches += gapsMs[ms]
            if (ms > LONG_GAP_MS) over50 += gapsMs[ms]
        }
        val out = LongArray(TOP_AT + TOP_FIELDS * TOP_GAPS)
        out[0] = frames.toLong()
        out[1] = firstNs
        out[2] = lastNs
        out[AT_TYPICAL] = typical.toLong()
        out[AT_P95] = percentile(gapsMs, gaps, P95).toLong()
        out[AT_P99] = percentile(gapsMs, gaps, P99).toLong()
        out[AT_HITCH_LIMIT] = hitchOver.toLong()
        out[AT_HITCHES] = hitches.toLong()
        out[AT_LONG_GAPS] = over50.toLong()
        out[AT_WORST] = worstMs
        out[AT_MADE_GAPS] = madeGaps.toLong()
        out[AT_MADE_LONG_GAPS] = madeOver50.toLong()
        out[AT_MADE_WORST] = madeWorstMs
        out[AT_DELAYS] = delays.toLong()
        out[AT_DELAY_P50] = percentile(delayMs, delays, P50).toLong()
        out[AT_DELAY_P95] = percentile(delayMs, delays, P95).toLong()
        out[AT_DELAY_WORST] = delayWorstMs
        out[AT_TOP_COUNT] = topCount.toLong()
        for (i in 0 until topCount) {
            out[TOP_AT + TOP_FIELDS * i] = topGapMs[i]
            out[TOP_AT + TOP_FIELDS * i + 1] = topEndNs[i]
            out[TOP_AT + TOP_FIELDS * i + 2] = topMadeMs[i]
        }
        return out
    }

    fun reset() {
        gapsMs.fill(0)
        firstNs = 0L
        lastNs = 0L
        frames = 0
        worstMs = 0L
        lastMadeNs = 0L
        madeGaps = 0
        madeOver50 = 0
        madeWorstMs = 0L
        delayMs.fill(0)
        delays = 0
        delayWorstMs = 0L
        topCount = 0
    }

    private fun percentile(hist: IntArray, total: Int, p: Int): Int {
        val target = (total.toLong() * p + ROUND_UP) / PERCENT
        var acc = 0L
        for (ms in hist.indices) {
            acc += hist[ms]
            if (acc >= target) return ms
        }
        return MAX_BUCKET
    }

    companion object {
        private const val TOP_AT = 18

        /** The log line for a [snapshot]; see [summary]. */
        fun describe(s: LongArray, wallNowMs: Long?, nowNs: Long): String? {
            val frames = s[0]
            val lastNs = s[2]
            val trailingMs = if (frames > 0 && nowNs > lastNs) (nowNs - lastNs) / NS_PER_MS else 0L
            if (frames < MIN_FRAMES) {
                val froze = frames > 0 && trailingMs >= MIN_TRAILING_FREEZE_MS
                return if (froze) "$frames frames before trailing silence $trailingMs ms" else null
            }
            val line = StringBuilder(describeCallbacks(s))
            if (s[AT_MADE_GAPS] > 0) appendComposed(line, s)
            if (s[AT_TOP_COUNT] > 0) appendLongestGaps(line, s, wallNowMs, nowNs)
            if (trailingMs > TRAILING_SILENCE_MS) {
                line.append("; trailing silence ").append(trailingMs).append(" ms")
            }
            return line.toString()
        }

        private fun describeCallbacks(s: LongArray): String {
            val frames = s[0]
            val gaps = frames - 1
            val secs = (s[2] - s[1]) / NS_PER_SECOND
            val fps = if (secs > 0) gaps / secs else 0.0
            return String.format(
                Locale.ROOT,
                "%d frames in %.1f s (%.1f fps), callback gaps: typical %d ms, p95 %d ms, p99 %d ms, hitches " +
                    "(gap > %d ms) %d, gaps > 50 ms %d, worst %d ms",
                frames, secs, fps, s[AT_TYPICAL], s[AT_P95], s[AT_P99], s[AT_HITCH_LIMIT],
                s[AT_HITCHES], s[AT_LONG_GAPS], s[AT_WORST]
            )
        }

        private fun appendComposed(line: StringBuilder, s: LongArray) {
            line.append("; composed timestamp gaps: > 50 ms ").append(s[AT_MADE_LONG_GAPS])
                .append(", worst ").append(s[AT_MADE_WORST]).append(" ms")
            if (s[AT_DELAYS] > 0) {
                line.append("; delivery (callback - composed): p50 ").append(s[AT_DELAY_P50])
                    .append(" ms, p95 ").append(s[AT_DELAY_P95])
                    .append(" ms, max ").append(s[AT_DELAY_WORST]).append(" ms")
            } else {
                line.append("; delivery (callback - composed): n/a")
            }
        }

        private fun appendLongestGaps(line: StringBuilder, s: LongArray, wallNowMs: Long?, nowNs: Long) {
            val clock = wallNowMs?.let { SimpleDateFormat("HH:mm:ss", Locale.ROOT) }
            line.append("; longest gaps: ")
            for (i in 0 until s[AT_TOP_COUNT].toInt()) {
                val at = TOP_AT + TOP_FIELDS * i
                val gapNs = s[at + 1]
                val composedMs = s[at + 2]
                if (i > 0) line.append(", ")
                line.append(s[at]).append(" ms at ")
                if (clock != null) {
                    val wall = wallNowMs - (nowNs - gapNs) / NS_PER_MS
                    line.append(clock.format(Date(wall))).append(' ')
                }
                line.append(String.format(Locale.ROOT, "+%.1f s", (gapNs - s[1]) / NS_PER_SECOND))
                if (composedMs >= 0) line.append(" (composed ").append(composedMs).append(" ms)")
            }
        }

        const val MAX_BUCKET = 1000
        const val MIN_FRAMES = 30
        const val MIN_HITCH_MS = 4
        /** How many of the longest gaps the line lists. */
        const val TOP_GAPS = 5
        /**
         * A made-to-arrival delay longer than this (or negative) means the two times use
         * different clocks. Generous on purpose: a real stall of several seconds must count.
         */
        const val MAX_DELAY_MS = 60_000L
        /** Trailing silence after < MIN_FRAMES that is still reported as a likely freeze. */
        const val MIN_TRAILING_FREEZE_MS = 500L
    }
}

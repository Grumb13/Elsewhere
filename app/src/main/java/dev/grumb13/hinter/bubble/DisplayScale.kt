package dev.grumb13.hinter.bubble

import kotlin.math.abs
import kotlin.math.roundToInt

private const val FULL_PERCENT = 100
private const val LARGE_PERCENT = 80
private const val SMALL_PERCENT = 75
private const val PERCENT = 100.0
private const val BASELINE_DPI = 160f

/**
 * A lower resolution for games in the bubble (Settings → Performance →
 * Resolution in the bubble). The bubble display gets fewer pixels AND a lower
 * density in the same ratio, so the game sees the same screen size in dp - only
 * the density differs from the phone's screen.
 *
 * Why that matters: when the game moves to full screen (display 0, 100 %) and
 * back, only the density changes. Android 17 does not relaunch a GAME for a
 * density change after a display move ("display compat mode",
 * AppCompatDisplayCompatPolicy.java:68-69, :216-240; category GAME only, :229),
 * which the emulator confirmed (same window, same process). A change in the dp
 * size would be a screen-size change, and that does relaunch most games.
 */
object DisplayScale {
    val CHOICES = intArrayOf(FULL_PERCENT, LARGE_PERCENT, SMALL_PERCENT)
    const val DEFAULT = 100

    /** The switch's values while on (off = 100), and the one it starts at. */
    val ON_CHOICES = intArrayOf(LARGE_PERCENT, SMALL_PERCENT)
    const val FIRST_ON = 80

    fun sanitize(stored: Int): Int = if (stored in CHOICES) stored else DEFAULT

    /**
     * [spec] at [percent] % with the same width/height in dp, or null when no
     * density close to [percent] keeps both dp values exactly (then the caller
     * keeps full resolution). 100 % returns [spec] itself.
     */
    fun scaled(spec: DisplaySpec, percent: Int): DisplaySpec? = when {
        percent >= FULL_PERCENT -> spec
        percent <= 0 -> null
        else -> scaledForDensity(spec, percent)
    }

    private fun scaledForDensity(spec: DisplaySpec, percent: Int): DisplaySpec? {
        val wDp = dp(spec.width, spec.densityDpi)
        val hDp = dp(spec.height, spec.densityDpi)
        val target = (spec.densityDpi * percent / PERCENT).roundToInt()
        // Nearest densities first: target, target-1, target+1, ...
        val densities = (0..MAX_STEP).asSequence()
            .flatMap { step -> if (step == 0) sequenceOf(target) else sequenceOf(target - step, target + step) }
            .filter { it > 0 }
        return densities.map { atDensity(spec, it) }.firstOrNull { c ->
            c.width > 0 && c.height > 0 &&
                dp(c.width, c.densityDpi) == wDp && dp(c.height, c.densityDpi) == hDp &&
                abs(c.width * PERCENT / spec.width - percent) < 2.0
        }
    }

    private fun atDensity(spec: DisplaySpec, dpi: Int) = DisplaySpec(
        (spec.width.toDouble() * dpi / spec.densityDpi).roundToInt(),
        (spec.height.toDouble() * dpi / spec.densityDpi).roundToInt(),
        dpi
    )

    /** Android's screen size in dp: pixels / (dpi / 160), rounded down. */
    fun dp(px: Int, dpi: Int): Int = (px / (dpi / BASELINE_DPI)).toInt()

    private const val MAX_STEP = 8
}

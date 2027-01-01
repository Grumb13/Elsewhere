package dev.grumb13.hinter.bubble

import android.view.Display

private const val FALLBACK_HZ = 60f

/** Lab 8: what the ring around an app in the sidebar shows. */
enum class RingKind {
    /** In the panel right now. */
    SHOWN,

    /** Hidden, drawing at full speed (or speed unknown). */
    LIVE,

    /** Hidden with the 30 fps limit. */
    CAPPED,

    /** Its display is off: Android put the bubble displays to sleep. */
    ASLEEP,

    /** Lab 8d: a game that hardly draws with its display on - it hangs. */
    STALLED
}

/** [fill] 0..1 of the ring; [fps] null when unknown; [awake] = anti-sleep is on for the app. */
data class RingState(val kind: RingKind, val fill: Float, val fps: Int?, val awake: Boolean)

/** Inputs of a ring look: [displayState] null = unknown, [fps] null = unknown, [hz] the display's refresh rate. */
data class RingSpec(
    val shown: Boolean,
    val displayState: Int?,
    val fps: Double?,
    val capped: Boolean,
    val hz: Float,
    val awake: Boolean
)

object SidebarRing {
    /** The smallest visible part of a ring (an app drawing almost nothing still shows). */
    const val MIN_FILL = 0.06f

    /**
     * What the ring shows for one app: [RingSpec.displayState] (null = unknown),
     * [RingSpec.fps] frames per second, [RingSpec.hz] refresh rate.
     */
    fun of(spec: RingSpec, stalled: Boolean = false): RingState {
        val shown = spec.shown
        val displayState = spec.displayState
        val fps = spec.fps
        val capped = spec.capped
        val hz = spec.hz
        val awake = spec.awake
        val asleep = displayState == Display.STATE_OFF || displayState == Display.STATE_DOZE ||
            displayState == Display.STATE_DOZE_SUSPEND
        return when {
            asleep -> RingState(RingKind.ASLEEP, 1f, null, awake)
            // Lab 8d: stuck shows even in the panel (that is where it is restarted).
            stalled -> RingState(RingKind.STALLED, 1f, null, awake)
            shown -> RingState(RingKind.SHOWN, 1f, null, awake)
            else -> {
                val rate = if (hz > 1f) hz else FALLBACK_HZ
                val fill = fps?.let { (it / rate).toFloat().coerceIn(MIN_FILL, 1f) } ?: 1f
                RingState(
                    if (capped) RingKind.CAPPED else RingKind.LIVE, fill, fps?.let { Math.round(it).toInt() }, awake
                )
            }
        }
    }
}

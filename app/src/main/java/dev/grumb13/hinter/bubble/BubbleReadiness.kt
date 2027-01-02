package dev.grumb13.hinter.bubble

internal fun canSwitchBubble(allowed: Boolean, on: Boolean, stopping: Boolean) = !stopping && (allowed || on)

internal data class BubbleReadiness(
    val connected: Boolean, val overlay: Boolean, val handle: Boolean, val expanded: Boolean, val full: Boolean
) {
    val usable get() = connected && overlay && (handle || expanded)
    val canAdd get() = usable && !full
}

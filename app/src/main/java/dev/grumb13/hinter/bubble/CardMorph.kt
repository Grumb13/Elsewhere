package dev.grumb13.hinter.bubble

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

private const val EASE_OUT_SCALE = 2f

private const val UNFURL_OVERHANG = 0.06f
private const val UNFURL_SCALE_X = 0.86f
private const val UNFURL_SCALE_Y = 0.80f
private const val UNFURL_EDGE_OFFSET = 18f
private const val CUBIC = 3
private const val EASE_MIDDLE = 0.5f
private const val EASE_IN_FACTOR = 4f
private const val OPEN_WIDTH_SPAN = 0.84f
private const val OPEN_WIDTH_OVERSHOOT = 0.42f
private const val OPEN_HEIGHT_FROM = 0.10f
private const val OPEN_HEIGHT_SPAN = 0.90f
private const val OPEN_HEIGHT_OVERSHOOT = 0.34f
private const val OPEN_X_SPAN = 0.88f
private const val OPEN_Y_FROM = 0.08f
private const val OPEN_Y_SPAN = 0.92f
private const val OPEN_RADIUS_FROM = 0.18f
private const val OPEN_RADIUS_SPAN = 0.72f
private const val OPEN_SHELL_SPAN = 0.16f
private const val OPEN_CONTENT_FROM = 0.22f
private const val OPEN_CONTENT_SPAN = 0.45f
private const val OPEN_BRIDGE_FROM = 0.06f
private const val OPEN_BRIDGE_END = 0.56f
private const val OPEN_BRIDGE_PEAK = 0.24f
private const val OPEN_BRIDGE_RISE = 0.18f
private const val OPEN_BRIDGE_FALL = 0.32f
private const val CLOSE_HEIGHT_SPAN = 0.82f
private const val CLOSE_WIDTH_FROM = 0.14f
private const val CLOSE_WIDTH_SPAN = 0.86f
private const val CLOSE_X_FROM = 0.10f
private const val CLOSE_X_SPAN = 0.90f
private const val CLOSE_Y_SPAN = 0.80f
private const val CLOSE_RADIUS_SPAN = 0.78f
private const val CLOSE_CONTENT_SPAN = 0.55f
private const val CLOSE_SHELL_FROM = 0.82f
private const val CLOSE_SHELL_SPAN = 0.18f
private const val CLOSE_BRIDGE_FROM = 0.24f
private const val CLOSE_BRIDGE_END = 0.80f
private const val CLOSE_BRIDGE_PEAK = 0.52f
private const val CLOSE_BRIDGE_RISE = 0.28f
private const val CLOSE_BRIDGE_FALL = 0.28f

/** A rectangle in pixels: plain Kotlin, so the transition maths can be unit-tested. */
data class Box(val left: Float, val top: Float, val width: Float, val height: Float) {
    fun offset(dx: Float, dy: Float) = Box(left + dx, top + dy, width, height)
}

/** Scale and translation of a view whose pivot is its top-left corner. */
data class CardTransform(
    val scaleX: Float,
    val scaleY: Float,
    val translationX: Float,
    val translationY: Float
) {
    companion object {
        val IDENTITY = CardTransform(1f, 1f, 0f, 0f)
    }
}

/**
 * The geometry of the bubble's transitions (Lab). The card is always laid out
 * at its real place; a transition only moves and scales how it is drawn, from
 * another rectangle (the bubble, a row icon, the whole screen) to its place or
 * back. Android's own switch happens hidden underneath.
 */
object CardMorph {

    /** Part of an opening during which the card fades in (it starts as a tiny, empty card). */
    private const val OPEN_FADE = 0.2f

    /** Part at the end of a closing during which the card fades into the bubble. */
    private const val CLOSE_FADE = 0.3f

    /** The transform that draws a card laid out at [card] exactly over [target]. */
    fun toBox(card: Box, target: Box): CardTransform = CardTransform(
        target.width / card.width,
        target.height / card.height,
        target.left - card.left,
        target.top - card.top
    )

    /** The ring's actual transition target, centred in its sidebar row item. */
    fun ringInRow(item: Box, ringSize: Float): Box =
        Box(item.left + (item.width - ringSize) / 2f, item.top, ringSize, ringSize)

    /** Blend from [a] (t = 0) to [b] (t = 1); a spring may take t past 1. */
    fun lerp(a: CardTransform, b: CardTransform, t: Float) = CardTransform(
        a.scaleX + (b.scaleX - a.scaleX) * t,
        a.scaleY + (b.scaleY - a.scaleY) * t,
        a.translationX + (b.translationX - a.translationX) * t,
        a.translationY + (b.translationY - a.translationY) * t
    )

    /**
     * Where the card must be drawn so that its picture ([content], relative to
     * the card) covers [screen] exactly - the panel then looks like the app in
     * full screen. The bar under the picture ends up below the screen.
     */
    fun contentFill(card: Box, content: Box, screen: Box): Box {
        val sx = screen.width / content.width
        val sy = screen.height / content.height
        return Box(screen.left - content.left * sx, screen.top - content.top * sy, card.width * sx, card.height * sy)
    }

    /** [card] at [scale], anchored at its top corner on the [right] or left side. */
    fun nearCorner(card: Box, scale: Float, right: Boolean): Box {
        val w = card.width * scale
        val h = card.height * scale
        return Box(if (right) card.left + card.width - w else card.left, card.top, w, h)
    }

    /**
     * Smooth cohesive unfurl origin: starts slightly tucked toward the sidebar edge
     * around [anchor]'s vertical centre, so opening glides fluidly into place instead
     * of squashing the whole app window down to a tiny square.
     */
    fun anchoredUnfurl(
        card: Box,
        anchor: Box?,
        right: Boolean,
        edgeOffsetPx: Float = UNFURL_EDGE_OFFSET
    ): Box {
        val w = card.width * UNFURL_SCALE_X
        val h = card.height * UNFURL_SCALE_Y
        val left = if (right) card.left + card.width - w + edgeOffsetPx else card.left - edgeOffsetPx
        val anchorCy = if (anchor != null) anchor.top + anchor.height / 2f else card.top + card.height / 2f
        val rawTop = anchorCy - h / 2f
        val minTop = card.top - card.height * UNFURL_OVERHANG
        val maxTop = card.top + card.height - h + card.height * UNFURL_OVERHANG
        val top = rawTop.coerceIn(minOf(minTop, maxTop), maxOf(minTop, maxTop))
        return Box(left, top, w, h)
    }

    /** [card] at [scale] around its own centre (closing an app, the next app fading in). */
    fun centred(card: Box, scale: Float): Box {
        val w = card.width * scale
        val h = card.height * scale
        return Box(card.left + (card.width - w) / 2f, card.top + (card.height - h) / 2f, w, h)
    }

    /**
     * True when a w1 x h1 picture has the shape of the w2 x h2 screen (within
     * [tolerance]); only then can the panel pass for the app in full screen.
     */
    fun sameShape(w1: Int, h1: Int, w2: Int, h2: Int, tolerance: Float = 0.02f): Boolean {
        if (minOf(w1, h1, w2, h2) <= 0) return false
        val a = w1.toFloat() / h1
        val b = w2.toFloat() / h2
        return abs(a - b) / b <= tolerance
    }

    /** The card's opacity at step [t] of an opening. */
    fun openAlpha(t: Float): Float = (t / OPEN_FADE).coerceIn(0f, 1f)

    /** The card's opacity at step [t] of a closing into the bubble. */
    fun closeAlpha(t: Float): Float = ((1f - t) / CLOSE_FADE).coerceIn(0f, 1f)

    /** Corner radius to set on a card of [w] x [h] drawn at scale ([sx], [sy])
     * so that it shows [visual] px on screen; at most half its shorter side.
     */
    fun cornerRadius(visual: Float, sx: Float, sy: Float, w: Float, h: Float): Float {
        val s = min(sx, sy)
        val cap = min(w, h) / 2f
        if (s <= 0f) return cap
        return (visual / s).coerceAtMost(cap)
    }

    /** One evaluated step of the Liquid Drop open/close transition. */
    data class LiquidFrame(
        val transform: CardTransform,
        val box: Box,
        val visualRadius: Float,
        val shellAlpha: Float,
        val contentAlpha: Float,
        val bridgeStrength: Float
    )

    private fun easeOutBack(t: Float, s: Float = 0.42f): Float {
        val p = t.coerceIn(0f, 1f) - 1f
        return 1f + (s + 1f) * p * p * p + s * p * p
    }

    private fun easeOutCubic(t: Float): Float = 1f - (1f - t.coerceIn(0f, 1f)).pow(CUBIC)

    private fun easeInOutCubic(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return if (x < EASE_MIDDLE) EASE_IN_FACTOR * x * x * x else 1f - (-EASE_OUT_SCALE * x + 2f).pow(CUBIC) / 2f
    }

    private fun mix(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    /**
     * Liquid Drop opening: starts as a circle directly over [anchor], stretches horizontally
     * out from the bubble first while a liquid bridge connects them, then blooms vertically
     * into [card] while [contentAlpha] fades cleanly in without squashing the app image.
     */
    fun liquidOpen(card: Box, anchor: Box, pRaw: Float, cardRadius: Float): LiquidFrame {
        val p = pRaw.coerceIn(0f, 1f)
        val px = easeOutBack((p / OPEN_WIDTH_SPAN).coerceIn(0f, 1f), OPEN_WIDTH_OVERSHOOT)
        val py = easeOutBack(((p - OPEN_HEIGHT_FROM) / OPEN_HEIGHT_SPAN).coerceIn(0f, 1f), OPEN_HEIGHT_OVERSHOOT)
        val pPosX = easeOutCubic((p / OPEN_X_SPAN).coerceIn(0f, 1f))
        val pPosY = easeOutCubic(((p - OPEN_Y_FROM) / OPEN_Y_SPAN).coerceIn(0f, 1f))

        val startW = anchor.width.coerceAtLeast(1f)
        val startH = anchor.height.coerceAtLeast(1f)
        val w = mix(startW, card.width, px).coerceAtLeast(1f)
        val h = mix(startH, card.height, py).coerceAtLeast(1f)
        val cx = mix(anchor.left + startW / 2f, card.left + card.width / 2f, pPosX)
        val cy = mix(anchor.top + startH / 2f, card.top + card.height / 2f, pPosY)
        val cur = Box(cx - w / 2f, cy - h / 2f, w, h)

        val circleR = min(w, h) / 2f
        val visualR =
            mix(circleR, cardRadius, easeOutCubic(((p - OPEN_RADIUS_FROM) / OPEN_RADIUS_SPAN).coerceIn(0f, 1f)))
        val shellAlpha = (p / OPEN_SHELL_SPAN).coerceIn(0f, 1f)
        val contentAlpha = ((p - OPEN_CONTENT_FROM) / OPEN_CONTENT_SPAN).coerceIn(0f, 1f)
        val bridge = when {
            p <= OPEN_BRIDGE_FROM || p >= OPEN_BRIDGE_END -> 0f
            p < OPEN_BRIDGE_PEAK -> (p - OPEN_BRIDGE_FROM) / OPEN_BRIDGE_RISE
            else -> 1f - (p - OPEN_BRIDGE_PEAK) / OPEN_BRIDGE_FALL
        }.coerceIn(0f, 1f)

        return LiquidFrame(
            transform = toBox(card, cur),
            box = cur,
            visualRadius = visualR,
            shellAlpha = shellAlpha,
            contentAlpha = contentAlpha,
            bridgeStrength = bridge
        )
    }

    /**
     * Liquid Drop closing: true mirror of [liquidOpen] — gathers vertically toward [anchor]'s
     * Y-height into a plump liquid droplet first, reaches a bridge to the bubble icon, and
     * glides directly into [anchor] before fading out in the final moments.
     */
    fun liquidClose(card: Box, anchor: Box, pRaw: Float, cardRadius: Float): LiquidFrame {
        val p = pRaw.coerceIn(0f, 1f)
        val py = easeInOutCubic((p / CLOSE_HEIGHT_SPAN).coerceIn(0f, 1f))
        val px = easeInOutCubic(((p - CLOSE_WIDTH_FROM) / CLOSE_WIDTH_SPAN).coerceIn(0f, 1f))
        val pPosX = easeInOutCubic(((p - CLOSE_X_FROM) / CLOSE_X_SPAN).coerceIn(0f, 1f))
        val pPosY = easeInOutCubic((p / CLOSE_Y_SPAN).coerceIn(0f, 1f))

        val endW = anchor.width.coerceAtLeast(1f)
        val endH = anchor.height.coerceAtLeast(1f)
        val w = mix(card.width, endW, px).coerceAtLeast(1f)
        val h = mix(card.height, endH, py).coerceAtLeast(1f)
        val cx = mix(card.left + card.width / 2f, anchor.left + endW / 2f, pPosX)
        val cy = mix(card.top + card.height / 2f, anchor.top + endH / 2f, pPosY)
        val cur = Box(cx - w / 2f, cy - h / 2f, w, h)

        val circleR = min(w, h) / 2f
        val visualR = mix(cardRadius, circleR, easeInOutCubic((p / CLOSE_RADIUS_SPAN).coerceIn(0f, 1f)))
        val contentAlpha = (1f - p / CLOSE_CONTENT_SPAN).coerceIn(0f, 1f)
        val shellAlpha = (1f - (p - CLOSE_SHELL_FROM) / CLOSE_SHELL_SPAN).coerceIn(0f, 1f)
        val bridge = when {
            p <= CLOSE_BRIDGE_FROM || p >= CLOSE_BRIDGE_END -> 0f
            p < CLOSE_BRIDGE_PEAK -> (p - CLOSE_BRIDGE_FROM) / CLOSE_BRIDGE_RISE
            else -> 1f - (p - CLOSE_BRIDGE_PEAK) / CLOSE_BRIDGE_FALL
        }.coerceIn(0f, 1f)

        return LiquidFrame(
            transform = toBox(card, cur),
            box = cur,
            visualRadius = visualR,
            shellAlpha = shellAlpha,
            contentAlpha = contentAlpha,
            bridgeStrength = bridge
        )
    }

    /** Radius from ([cx], [cy]) needed for a circular Iris Reveal to cover every corner of [w] x [h]. */
    fun irisMaxRadius(w: Float, h: Float, cx: Float, cy: Float): Float {
        if (w <= 0f || h <= 0f) return 0f
        val dx = max(abs(cx), abs(w - cx))
        val dy = max(abs(cy), abs(h - cy))
        return hypot(dx, dy)
    }
}

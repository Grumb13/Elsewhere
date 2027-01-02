package dev.grumb13.hinter.bubble

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import androidx.core.view.isGone
import kotlin.math.min
import kotlin.math.roundToInt

private const val STROKE_WIDTH_DP = 1.5f
private const val FADE_RAMP_DP = 18f
private const val MIN_PINCH_DP = 2.5f
private const val MIN_STRENGTH = 0.01f
private const val CARD_HALF_BASE_SCALE = 0.95f
private const val CARD_HALF_GROW_SCALE = 0.75f
private const val CARD_HALF_MAX_HEIGHT_FRACTION = 0.34f
private const val BUBBLE_HALF_BASE_SCALE = 0.52f
private const val BUBBLE_HALF_GROW_SCALE = 0.32f
private const val MIDPOINT_FRACTION = 0.5f
private const val PINCH_BASE_FRACTION = 0.28f
private const val PINCH_GROW_FRACTION = 0.42f
private const val EDGE_PAD_RADIUS_FRACTION = 0.45f
private const val FILL_ALPHA_MAX = 0xC8
private const val STROKE_ALPHA_MAX = 0x99

/**
 * Draws the organic liquid neck (metaball-style Bezier bridge) connecting the
 * sidebar bubble icon to the moving panel card during Liquid Drop open/close.
 * Zero per-frame allocations; completely non-interactive.
 */
@SuppressLint("ViewConstructor")
class LiquidBridgeView(ctx: Context) : View(ctx) {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = ctx.dpF(STROKE_WIDTH_DP)
        strokeCap = Paint.Cap.ROUND
    }
    private val bridgePath = Path()
    private val edgePath = Path()
    private val tuckPx = ctx.dpF(2f)
    private val rampPx = ctx.dpF(FADE_RAMP_DP)
    private val minPinchPx = ctx.dpF(MIN_PINCH_DP)

    private var baseColor = 0xFFE6E8EC.toInt()
    private var active = false

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun applyPalette(p: Palette) {
        baseColor = p.of(ColorKey.FRAME)
        invalidate()
    }

    /**
     * Updates the liquid neck geometry in root-window coordinates.
     * [anchor] is the bubble icon box; [cardBox] is the current morphed card box;
     * [visualRadius] keeps the bridge attached to the straight card edge rather than corner air.
     */
    fun update(
        anchor: Box,
        cardBox: Box,
        alignRight: Boolean,
        strength: Float,
        visualRadius: Float = 0f
    ) {
        val raw = strength.coerceIn(0f, 1f)
        val bx = anchor.left + anchor.width / 2f
        val by = anchor.top + anchor.height / 2f
        val br = min(anchor.width, anchor.height) / 2f
        val cardEdgeX = if (alignRight) cardBox.left + cardBox.width else cardBox.left
        val gap = if (alignRight) bx - cardEdgeX else cardEdgeX - bx
        // Smoothly ramp opacity as the gap opens so the bridge never pops abruptly in/out.
        val gapFade = ((gap - tuckPx) / rampPx).coerceIn(0f, 1f)
        val s = raw * gapFade
        val visible = raw > MIN_STRENGTH && gap > tuckPx && s > MIN_STRENGTH
        if (!visible) {
            clear()
            return
        }
        val dir = if (alignRight) 1f else -1f
        val halfCard = min(
            br * (CARD_HALF_BASE_SCALE + s * CARD_HALF_GROW_SCALE), cardBox.height * CARD_HALF_MAX_HEIGHT_FRACTION
        ).coerceAtLeast(minPinchPx)
        val halfBub = (br * (BUBBLE_HALF_BASE_SCALE + s * BUBBLE_HALF_GROW_SCALE)).coerceAtLeast(minPinchPx)
        val midX = (cardEdgeX + bx) * MIDPOINT_FRACTION
        val pinch = maxOf(minPinchPx, halfBub * (PINCH_BASE_FRACTION + s * PINCH_GROW_FRACTION))
        val edgePad = maxOf(halfCard, visualRadius.coerceAtMost(cardBox.height * EDGE_PAD_RADIUS_FRACTION))
        val minY = cardBox.top + edgePad
        val maxY = (cardBox.top + cardBox.height - edgePad).coerceAtLeast(minY)
        val attachY = by.coerceIn(minY, maxY)
        val xCard = cardEdgeX - dir * tuckPx

        bridgePath.reset()
        bridgePath.moveTo(xCard, attachY - halfCard)
        bridgePath.cubicTo(
            midX, (attachY + by) * MIDPOINT_FRACTION - pinch,
            midX, by - pinch,
            bx, by - halfBub
        )
        bridgePath.lineTo(bx, by + halfBub)
        bridgePath.cubicTo(
            midX, by + pinch,
            midX, (attachY + by) * MIDPOINT_FRACTION + pinch,
            xCard, attachY + halfCard
        )
        bridgePath.close()

        // Stroke only the two curved side necks (never the flat end-caps inside card/icon).
        edgePath.reset()
        edgePath.moveTo(xCard, attachY - halfCard)
        edgePath.cubicTo(
            midX, (attachY + by) * MIDPOINT_FRACTION - pinch,
            midX, by - pinch,
            bx, by - halfBub
        )
        edgePath.moveTo(bx, by + halfBub)
        edgePath.cubicTo(
            midX, by + pinch,
            midX, (attachY + by) * MIDPOINT_FRACTION + pinch,
            xCard, attachY + halfCard
        )
        finishBridge(s)
    }

    private fun finishBridge(s: Float) {
        fillPaint.color = withAlpha(baseColor, (s * FILL_ALPHA_MAX).roundToInt())
        strokePaint.color = withAlpha(baseColor, (s * STROKE_ALPHA_MAX).roundToInt())
        active = true
        if (visibility != VISIBLE) visibility = VISIBLE
        invalidate()
    }

    fun clear() {
        if (!active && isGone) return
        active = false
        bridgePath.reset()
        edgePath.reset()
        visibility = GONE
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (!active || bridgePath.isEmpty) return
        canvas.drawPath(bridgePath, fillPaint)
        canvas.drawPath(edgePath, strokePaint)
    }
}

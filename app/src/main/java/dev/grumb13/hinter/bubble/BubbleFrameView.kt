package dev.grumb13.hinter.bubble

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.Property
import android.view.View
import kotlin.math.ceil

private const val STROKE_WIDTH_DP = 1.75f
private const val TIP_HALF_HEIGHT_DP = 11f
private const val DEFAULT_CORNER_RADIUS_DP = 28f
private const val CORNER_START_TOP_RIGHT_DEG = 270f
private const val CORNER_SWEEP_DEG = 90f
private const val TIP_EDGE_CONTROL_Y_FRACTION = 0.45f
private const val TIP_END_CONTROL_X_FRACTION = 0.25f
private const val TIP_END_CONTROL_Y_FRACTION = 0.16f
private const val CORNER_START_BOTTOM_LEFT_DEG = 90f
private const val CORNER_START_TOP_LEFT_DEG = 180f
private const val TIP_TUCK_SCALE = 0.6f

/** Everything [BubbleFrameView.configure] needs to lay out the frame. */
data class FrameConfig(
    val cardWidth: Int,
    val cardHeight: Int,
    val tipLength: Int,
    val alignRight: Boolean,
    val cornerRadiusPx: Float,
    val showTip: Boolean
)

/**
 * Speech-bubble outline laid directly above the panel card: draws one continuous
 * rounded border around the card plus a smooth solid-filled pointer toward the
 * active sidebar item, leaving the live app surface inside the card untouched.
 */
@SuppressLint("ViewConstructor")
class BubbleFrameView(ctx: Context) : View(ctx) {

    private val strokeWidthPx = ctx.dpF(STROKE_WIDTH_DP)
    val padPx: Int = ceil(strokeWidthPx).toInt().coerceAtLeast(ctx.dp(2))
    private val tipHalfH = ctx.dpF(TIP_HALF_HEIGHT_DP)

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokeWidthPx
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }

    private val outlinePath = Path()
    private val tipFillPath = Path()
    private val arcRect = RectF()

    private var alignRight = true
    private var cardW = 0
    private var cardH = 0
    private var tipLen = 0
    private var cornerR = ctx.dpF(DEFAULT_CORNER_RADIUS_DP)
    private var showTip = true
    private var frameColor = 0xFFE6E8EC.toInt()
    private var stalledColor = 0xFFE5534B.toInt()
    private var stalled = false

    /** Tip centre Y in this view's local pixel coordinates. */
    var tipY: Float = 0f
        set(value) {
            if (field == value) return
            field = value
            rebuildPaths()
            invalidate()
        }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun applyPalette(p: Palette) {
        frameColor = p.of(ColorKey.FRAME)
        stalledColor = p.stalled
        val active = if (stalled) stalledColor else frameColor
        fillPaint.color = active
        strokePaint.color = active
        invalidate()
    }

    fun setStalled(isStalled: Boolean) {
        if (stalled == isStalled) return
        stalled = isStalled
        val active = if (stalled) stalledColor else frameColor
        fillPaint.color = active
        strokePaint.color = active
        invalidate()
    }

    fun setCornerRadius(radiusPx: Float) {
        if (cornerR == radiusPx) return
        cornerR = radiusPx
        rebuildPaths()
        invalidate()
    }

    fun setShowTip(show: Boolean) {
        if (showTip == show) return
        showTip = show
        rebuildPaths()
        invalidate()
    }

    fun configure(config: FrameConfig) {
        this.cardW = config.cardWidth
        this.cardH = config.cardHeight
        this.tipLen = config.tipLength
        this.alignRight = config.alignRight
        this.cornerR = config.cornerRadiusPx
        this.showTip = config.showTip
        rebuildPaths()
        invalidate()
    }

    /** Clamps a desired local Y so the pointer stays on the straight edge between corners. */
    fun clampTipY(localY: Float): Float {
        if (cardH <= 0) return localY
        val cTop = padPx.toFloat()
        val cBottom = cTop + cardH
        val r = cornerR.coerceIn(0f, minOf(cardW, cardH) / 2f)
        val th = minOf(tipHalfH, ((cardH - 2f * r) / 2f).coerceAtLeast(0f))
        val minY = cTop + r + th
        val maxY = (cBottom - r - th).coerceAtLeast(minY)
        return localY.coerceIn(minY, maxY)
    }

    private fun rebuildPaths() {
        outlinePath.reset()
        tipFillPath.reset()
        if (cardW <= 0 || cardH <= 0) return

        val cLeft = if (alignRight) padPx.toFloat() else (padPx + tipLen).toFloat()
        val cTop = padPx.toFloat()
        val cRight = cLeft + cardW
        val cBottom = cTop + cardH
        val r = cornerR.coerceIn(0f, minOf(cardW, cardH) / 2f)
        val th = minOf(tipHalfH, ((cardH - 2f * r) / 2f).coerceAtLeast(0f))
        val hasTip = showTip && tipLen > 0 && th >= 2f
        val tl = tipLen.toFloat()
        val ty = clampTipY(if (tipY > 0f) tipY else (cTop + cBottom) / 2f)

        // Clockwise continuous path: top -> top-right -> right (+tip if alignRight)
        // -> bottom-right -> bottom -> bottom-left -> left (+tip if !alignRight) -> top-left.
        outlinePath.moveTo(cLeft + r, cTop)
        outlinePath.lineTo(cRight - r, cTop)
        arcRect.set(cRight - 2f * r, cTop, cRight, cTop + 2f * r)
        appendCorner(CORNER_START_TOP_RIGHT_DEG, r)

        if (hasTip && alignRight) appendRightTip(cRight, ty, th, tl)
        outlinePath.lineTo(cRight, cBottom - r)

        arcRect.set(cRight - 2f * r, cBottom - 2f * r, cRight, cBottom)
        appendCorner(0f, r)
        outlinePath.lineTo(cLeft + r, cBottom)

        arcRect.set(cLeft, cBottom - 2f * r, cLeft + 2f * r, cBottom)
        appendCorner(CORNER_START_BOTTOM_LEFT_DEG, r)

        if (hasTip && !alignRight) appendLeftTip(cLeft, ty, th, tl)
        outlinePath.lineTo(cLeft, cTop + r)

        arcRect.set(cLeft, cTop, cLeft + 2f * r, cTop + 2f * r)
        appendCorner(CORNER_START_TOP_LEFT_DEG, r)
        outlinePath.close()
    }

    private fun appendCorner(startDeg: Float, radius: Float) {
        if (radius > 0f) {
            outlinePath.arcTo(arcRect, startDeg, CORNER_SWEEP_DEG, false)
        }
    }

    private fun appendRightTip(cRight: Float, ty: Float, th: Float, tl: Float) {
        val tipX = cRight + tl
        outlinePath.lineTo(cRight, ty - th)
        outlinePath.cubicTo(
            cRight, ty - th * TIP_EDGE_CONTROL_Y_FRACTION,
            tipX - tl * TIP_END_CONTROL_X_FRACTION, ty - th * TIP_END_CONTROL_Y_FRACTION,
            tipX, ty
        )
        outlinePath.cubicTo(
            tipX - tl * TIP_END_CONTROL_X_FRACTION, ty + th * TIP_END_CONTROL_Y_FRACTION,
            cRight, ty + th * TIP_EDGE_CONTROL_Y_FRACTION,
            cRight, ty + th
        )
        buildTipFill(cRight, tipX, ty, th, dir = 1f)
    }

    private fun appendLeftTip(cLeft: Float, ty: Float, th: Float, tl: Float) {
        val tipX = cLeft - tl
        outlinePath.lineTo(cLeft, ty + th)
        outlinePath.cubicTo(
            cLeft, ty + th * TIP_EDGE_CONTROL_Y_FRACTION,
            tipX + tl * TIP_END_CONTROL_X_FRACTION, ty + th * TIP_END_CONTROL_Y_FRACTION,
            tipX, ty
        )
        outlinePath.cubicTo(
            tipX + tl * TIP_END_CONTROL_X_FRACTION, ty - th * TIP_END_CONTROL_Y_FRACTION,
            cLeft, ty - th * TIP_EDGE_CONTROL_Y_FRACTION,
            cLeft, ty - th
        )
        buildTipFill(cLeft, tipX, ty, th, dir = -1f)
    }

    private fun buildTipFill(edgeX: Float, tipX: Float, ty: Float, th: Float, dir: Float) {
        val tuck = strokeWidthPx * TIP_TUCK_SCALE
        val tl = tipLen.toFloat()
        tipFillPath.moveTo(edgeX - dir * tuck, ty - th)
        tipFillPath.lineTo(edgeX, ty - th)
        tipFillPath.cubicTo(
            edgeX, ty - th * TIP_EDGE_CONTROL_Y_FRACTION,
            tipX - dir * tl * TIP_END_CONTROL_X_FRACTION, ty - th * TIP_END_CONTROL_Y_FRACTION,
            tipX, ty
        )
        tipFillPath.cubicTo(
            tipX - dir * tl * TIP_END_CONTROL_X_FRACTION, ty + th * TIP_END_CONTROL_Y_FRACTION,
            edgeX, ty + th * TIP_EDGE_CONTROL_Y_FRACTION,
            edgeX, ty + th
        )
        tipFillPath.lineTo(edgeX - dir * tuck, ty + th)
        tipFillPath.close()
    }

    override fun onDraw(canvas: Canvas) {
        if (!tipFillPath.isEmpty) canvas.drawPath(tipFillPath, fillPaint)
        if (!outlinePath.isEmpty) canvas.drawPath(outlinePath, strokePaint)
    }

    companion object {
        val TIP_Y: Property<BubbleFrameView, Float> =
            object : Property<BubbleFrameView, Float>(Float::class.java, "tipY") {
                override fun get(view: BubbleFrameView): Float = view.tipY
                override fun set(view: BubbleFrameView, value: Float) {
                    view.tipY = value
                }
            }
    }
}

package dev.grumb13.hinter.bubble

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable

private const val FLARE_DP = 5f
private const val TAB_CORNER_DP = 5f
private const val FULL_ALPHA = 255
private const val STRIPE_WIDTH_DP = 2.5f
private const val STRIPE_MAX_DIVISOR = 3f
private const val STRIPE_INSET_DP = 4f
private const val STRIPE_INSET_Y_DP = 9f
private const val DOT_RADIUS_DP = 2.3f
private const val STRIPE_GAP_DP = 3f
private const val ALPHA_SHIFT = 24
private const val ALPHA_MASK = 0xFF
private const val ALPHA_ROUND_BIAS = 127
private const val ALPHA_RANGE = 255

/**
 * Lab 9: the collapsed sidebar's handle - the edge tab ([EdgeTabDrawable])
 * with its stripe(s) or dots ([StripePlan]). Shared by the real handle and
 * the settings page's preview, so both look the same. [density] = px per dp.
 */
class HandleDrawable(private val density: Float) : Drawable() {
    private val flare = FLARE_DP * density
    val tab = EdgeTabDrawable(0xFF000000.toInt(), flare, TAB_CORNER_DP * density)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private var drawableAlpha = FULL_ALPHA

    var plan: StripePlan = StripePlan.NONE
        set(v) {
            field = v
            invalidateSelf()
        }

    var onRight: Boolean
        get() = tab.onRight
        set(v) {
            tab.onRight = v
            invalidateSelf()
        }

    /** The flare above and below the body, px (part of the bounds' height). */
    val flarePx: Float get() = flare

    fun setLook(fill: Int, cornerDp: Float) {
        tab.setLook(fill, cornerDp * density)
        invalidateSelf()
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        tab.bounds = bounds
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        tab.draw(canvas)
        val colors = plan.colors
        if (colors.isEmpty()) return
        val w = b.width().toFloat()
        val sw = (STRIPE_WIDTH_DP * density).coerceAtMost(w / STRIPE_MAX_DIVISOR)
        val inset = (STRIPE_INSET_DP * density).coerceAtMost(w / 2f - sw / 2f)
        val x = if (onRight) b.right - inset - sw / 2f else b.left + inset + sw / 2f
        val top = b.top + flare + STRIPE_INSET_Y_DP * density
        val bottom = b.bottom - flare - STRIPE_INSET_Y_DP * density
        if (bottom <= top) return
        drawStripes(canvas, x, sw, top, bottom)
    }

    private fun drawStripes(canvas: Canvas, x: Float, sw: Float, top: Float, bottom: Float) {
        val colors = plan.colors
        if (plan.dots) {
            val step = (bottom - top) / (colors.size + 1)
            val r = DOT_RADIUS_DP * density
            colors.forEachIndexed { i, c ->
                paint.color = modulateAlpha(c)
                canvas.drawCircle(x, top + step * (i + 1), r, paint)
            }
        } else {
            val gap = STRIPE_GAP_DP * density
            val each = ((bottom - top) - gap * (colors.size - 1)) / colors.size
            if (each > 0f) {
                colors.forEachIndexed { i, c ->
                    val y = top + i * (each + gap)
                    rect.set(x - sw / 2f, y, x + sw / 2f, y + each)
                    paint.color = modulateAlpha(c)
                    canvas.drawRoundRect(rect, sw / 2f, sw / 2f, paint)
                }
            }
        }
    }

    private fun modulateAlpha(color: Int): Int {
        val baseA = (color ushr ALPHA_SHIFT) and ALPHA_MASK
        val effectiveA = (baseA * drawableAlpha + ALPHA_ROUND_BIAS) / ALPHA_RANGE
        return withAlpha(color, effectiveA)
    }

    override fun setAlpha(alpha: Int) {
        drawableAlpha = alpha.coerceIn(0, FULL_ALPHA)
        tab.alpha = drawableAlpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        tab.colorFilter = colorFilter
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

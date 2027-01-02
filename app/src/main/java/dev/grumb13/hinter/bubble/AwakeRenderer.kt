package dev.grumb13.hinter.bubble

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.atan2
import kotlin.math.min
import kotlin.math.sqrt

private const val MOON_RADIUS_OF_HEIGHT = 0.28f
private const val MOON_RADIUS_OF_WIDTH = 0.16f
private const val MOON_CENTER_X_FRACTION = 0.34f
private const val MOON_CUT_RADIUS = 0.82f
private const val MOON_CUT_OFFSET = 0.45f
private const val CHECK_STROKE_OF_HEIGHT = 0.10f
private const val CHECK_START_X_FRACTION = 0.59f
private const val CHECK_START_Y_FRACTION = 0.02f
private const val CHECK_MID_X_FRACTION = 0.655f
private const val CHECK_MID_Y_FRACTION = 0.13f
private const val CHECK_END_X_FRACTION = 0.78f
private const val CHECK_END_Y_FRACTION = -0.16f
private const val DEGREES_PER_HALF_TURN = 360f
private const val TWO = 2f
private const val MIN_STROKE_PX = 1f

/**
 * Draws the active Awake control: a filled capsule in the Awake fill colour
 * with a contrast-ink crescent moon and check mark, all inside [bounds].
 * Shared by the real panel button and the settings preview so both show the
 * same shape and colours.
 */
fun drawActiveAwake(canvas: Canvas, bounds: RectF, palette: Palette) {
    val w = bounds.width()
    val h = bounds.height()
    if (w <= 0f || h <= 0f) return

    val fill = awakeOnColor(palette)
    val glyph = contrastInk(fill)
    val radius = min(w, h) / TWO

    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = fill
    }
    canvas.drawRoundRect(bounds, radius, radius, fillPaint)

    val cy = bounds.centerY()
    val moonR = min(h * MOON_RADIUS_OF_HEIGHT, w * MOON_RADIUS_OF_WIDTH)
    val moonCx = bounds.left + w * MOON_CENTER_X_FRACTION
    val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = glyph
    }
    canvas.drawPath(crescentPath(moonCx, cy, moonR), glyphPaint)

    val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = glyph
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = maxOf(h * CHECK_STROKE_OF_HEIGHT, MIN_STROKE_PX)
    }
    val check = Path().apply {
        moveTo(
            bounds.left + w * CHECK_START_X_FRACTION,
            cy + h * CHECK_START_Y_FRACTION
        )
        lineTo(
            bounds.left + w * CHECK_MID_X_FRACTION,
            cy + h * CHECK_MID_Y_FRACTION
        )
        lineTo(
            bounds.left + w * CHECK_END_X_FRACTION,
            cy + h * CHECK_END_Y_FRACTION
        )
    }
    canvas.drawPath(check, checkPaint)
}

/** A crescent opening to the right, centred at ([cx], [cy]) with outer [radius]. */
private fun crescentPath(cx: Float, cy: Float, radius: Float): Path {
    val d = radius * MOON_CUT_OFFSET
    val r = radius * MOON_CUT_RADIUS
    val x = (radius * radius - r * r + d * d) / (TWO * d)
    val y = sqrt((radius * radius - x * x).coerceAtLeast(0f))
    val phi = Math.toDegrees(atan2(y.toDouble(), x.toDouble())).toFloat()
    val psi = Math.toDegrees(atan2(y.toDouble(), (x - d).toDouble())).toFloat()
    val outer = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
    val cut = RectF(cx + d - r, cy - r, cx + d + r, cy + r)
    return Path().apply {
        arcTo(outer, -phi, -(DEGREES_PER_HALF_TURN - TWO * phi), true)
        arcTo(cut, psi, DEGREES_PER_HALF_TURN - TWO * psi, false)
        close()
    }
}

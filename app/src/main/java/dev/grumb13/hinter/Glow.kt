package dev.grumb13.hinter

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toDrawable
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import dev.grumb13.hinter.bubble.LookAndroid
import dev.grumb13.hinter.bubble.LookSettings
import dev.grumb13.hinter.bubble.readable
import dev.grumb13.hinter.bubble.withAlpha

private const val NIGHT_EDGE_ALPHA = 0x3D
private const val DAY_EDGE_ALPHA = 0x38
private const val BUTTON_RIPPLE_ALPHA = 0x26
private const val BUTTON_RADIUS_DP = 14f
private const val BUTTON_FRAME_INSET_DP = 5f
private const val SWITCH_TRACK_RADIUS_DP = 16f
private const val SWITCH_THUMB_DISABLED_ALPHA = 0x61
private const val SLIDER_INACTIVE_TRACK_ALPHA = 0x33
private const val SLIDER_HALO_ALPHA = 0x40
private const val ACCENT_CONTRAST_MIN = 4.5f
private const val ACTIVE_RIM_STROKE_SCALE = 1.5f
private const val SHADOW_RADIUS_SCALE = 7f
private const val NIGHT_SHADOW_ALPHA = 0x73
private const val DAY_SHADOW_ALPHA = 0x59
private const val INNER_RIM_STROKE_SCALE = 3f
private const val NIGHT_INNER_ALPHA = 0x21
private const val DAY_INNER_ALPHA = 0x14
private const val INNER_RIM_INSET_SCALE = 1.5f
private const val SWITCH_TRACK_WIDTH_DP = 52
private const val SWITCH_TRACK_HEIGHT_DP = 32
private const val CHOICE_FRAME_RADIUS_DP = 14f
private const val CHOICE_FRAME_INSET_X_DP = 3f
private const val CHOICE_FRAME_INSET_Y_DP = 5f

/** The phone sets the background; the selected theme supplies the accent. */
data class Glow(val base: Int, val night: Boolean) {
    private val paper get() = if (night) Color.BLACK else Color.WHITE
    private val neutral get() = if (night) Color.WHITE else Color.BLACK
    val edge get() = withAlpha(neutral, if (night) NIGHT_EDGE_ALPHA else DAY_EDGE_ALPHA)
    val line get() = withAlpha(neutral, 0x1F)

    fun page(): Drawable = paper.toDrawable()

    fun divider() = GradientDrawable().apply {
        setColor(line)
        setSize(1, 1)
    }

    fun dock(): Drawable = android.graphics.drawable.LayerDrawable(arrayOf(line.toDrawable(), page())).apply {
        setLayerInset(1, 0, 1, 0, 0)
    }

    fun frame(ctx: Context, radius: Float, insetX: Float, insetY: Float, active: Boolean = true): Drawable =
        GlowFrame(this, px(ctx, radius), px(ctx, insetX), px(ctx, insetY), px(ctx, 1f), active)

    fun button(ctx: Context): Drawable = RippleDrawable(
        ColorStateList.valueOf(withAlpha(base, BUTTON_RIPPLE_ALPHA)),
        frame(ctx, BUTTON_RADIUS_DP, BUTTON_FRAME_INSET_DP, BUTTON_FRAME_INSET_DP),
        GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = px(ctx, BUTTON_RADIUS_DP) }
    )

    fun tint(switch: MaterialSwitch) {
        val ctx = switch.context
        switch.trackTintList = null
        switch.trackDrawable = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_checked), frame(ctx, SWITCH_TRACK_RADIUS_DP, 0f, 0f))
            addState(intArrayOf(), frame(ctx, SWITCH_TRACK_RADIUS_DP, 0f, 0f, active = false))
        }
        val muted = ContextCompat.getColor(ctx, R.color.muted)
        switch.thumbTintList = ColorStateList(
            arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(withAlpha(muted, SWITCH_THUMB_DISABLED_ALPHA), base, muted)
        )
    }

    fun tint(slider: Slider) {
        slider.trackActiveTintList = ColorStateList.valueOf(base)
        slider.trackInactiveTintList = ColorStateList.valueOf(withAlpha(base, SLIDER_INACTIVE_TRACK_ALPHA))
        slider.thumbTintList = ColorStateList.valueOf(base)
        slider.haloTintList = ColorStateList.valueOf(withAlpha(base, SLIDER_HALO_ALPHA))
    }

    fun marked(other: Int) = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(base, other)
    )

    companion object {
        fun of(ctx: Context, look: LookSettings): Glow {
            val night = LookAndroid.isNight(ctx)
            val paper = if (night) Color.BLACK else Color.WHITE
            val accent = LookAndroid.palette(ctx, look).accent
            return Glow(readable(accent, listOf(paper), ACCENT_CONTRAST_MIN), night)
        }

        private fun px(ctx: Context, dp: Float) = dp * ctx.resources.displayMetrics.density
    }
}

/** A crisp rim with a diffuse shadow on both sides. The centre stays transparent. */
private class GlowFrame(
    glow: Glow, private val radius: Float, private val insetX: Float, private val insetY: Float,
    private val line: Float, active: Boolean
) : Drawable() {
    private val box = RectF()
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = if (active) ACTIVE_RIM_STROKE_SCALE * line else line
        color = if (active) glow.base else glow.edge
        if (active) {
            setShadowLayer(
                SHADOW_RADIUS_SCALE * line,
                0f,
                0f,
                withAlpha(glow.base, if (glow.night) NIGHT_SHADOW_ALPHA else DAY_SHADOW_ALPHA)
            )
        }
    }
    private val inner = if (active) Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = INNER_RIM_STROKE_SCALE * line
        color = withAlpha(glow.base, if (glow.night) NIGHT_INNER_ALPHA else DAY_INNER_ALPHA)
    } else null

    override fun onBoundsChange(bounds: Rect) {
        box.set(bounds)
        box.inset(insetX + rim.strokeWidth / 2, insetY + rim.strokeWidth / 2)
    }

    override fun draw(canvas: Canvas) {
        if (box.isEmpty) return
        inner?.let {
            box.inset(line * INNER_RIM_INSET_SCALE, line * INNER_RIM_INSET_SCALE)
            canvas.drawRoundRect(box, radius - line * INNER_RIM_INSET_SCALE, radius - line * INNER_RIM_INSET_SCALE, it)
            box.inset(-line * INNER_RIM_INSET_SCALE, -line * INNER_RIM_INSET_SCALE)
        }
        canvas.drawRoundRect(box, radius, radius, rim)
    }

    // Only the switch's track asks for a size of its own.
    override fun getIntrinsicWidth() = if (insetX == 0f) (SWITCH_TRACK_WIDTH_DP * line).toInt() else -1
    override fun getIntrinsicHeight() = if (insetX == 0f) (SWITCH_TRACK_HEIGHT_DP * line).toInt() else -1
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Joined buttons with the shine under the chosen one (Material's own can only be one flat colour). */
@SuppressLint("ViewConstructor") // Only made in code.
class GlowChoice(context: Context, glow: Glow) : MaterialButtonToggleGroup(context) {
    private val mark = glow.frame(context, CHOICE_FRAME_RADIUS_DP, CHOICE_FRAME_INSET_X_DP, CHOICE_FRAME_INSET_Y_DP)
    private val idle =
        glow.frame(context, CHOICE_FRAME_RADIUS_DP, CHOICE_FRAME_INSET_X_DP, CHOICE_FRAME_INSET_Y_DP, active = false)

    init {
        addOnButtonCheckedListener { _, _, _ -> invalidate() }
    }

    override fun dispatchDraw(canvas: Canvas) {
        for (i in 0 until childCount) {
            val item = getChildAt(i)
            if (item.visibility != View.VISIBLE) continue
            val frame = if (item.id == checkedButtonId) mark else idle
            frame.setBounds(item.left, item.top, item.right, item.bottom)
            frame.draw(canvas)
        }
        super.dispatchDraw(canvas)
    }
}

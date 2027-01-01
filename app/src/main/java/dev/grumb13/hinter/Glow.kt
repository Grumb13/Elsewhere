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

/** The phone sets the background; the selected theme supplies the accent. */
data class Glow(val base: Int, val night: Boolean) {
    private val paper get() = if (night) Color.BLACK else Color.WHITE
    private val neutral get() = if (night) Color.WHITE else Color.BLACK
    val edge get() = withAlpha(neutral, if (night) 0x3D else 0x38)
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
        ColorStateList.valueOf(withAlpha(base, 0x26)),
        frame(ctx, 14f, 5f, 5f),
        GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = px(ctx, 14f) }
    )

    fun tint(switch: MaterialSwitch) {
        val ctx = switch.context
        switch.trackTintList = null
        switch.trackDrawable = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_checked), frame(ctx, 16f, 0f, 0f))
            addState(intArrayOf(), frame(ctx, 16f, 0f, 0f, active = false))
        }
        val muted = ContextCompat.getColor(ctx, R.color.muted)
        switch.thumbTintList = ColorStateList(
            arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(withAlpha(muted, 0x61), base, muted)
        )
    }

    fun tint(slider: Slider) {
        slider.trackActiveTintList = ColorStateList.valueOf(base)
        slider.trackInactiveTintList = ColorStateList.valueOf(withAlpha(base, 0x33))
        slider.thumbTintList = ColorStateList.valueOf(base)
        slider.haloTintList = ColorStateList.valueOf(withAlpha(base, 0x40))
    }

    fun marked(other: Int) = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(base, other)
    )

    companion object {
        fun of(ctx: Context, look: LookSettings): Glow {
            val night = LookAndroid.isNight(ctx)
            val paper = if (night) Color.BLACK else Color.WHITE
            val accent = LookAndroid.palette(ctx, look).accent
            return Glow(readable(accent, listOf(paper), 4.5f), night)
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
        strokeWidth = if (active) 1.5f * line else line
        color = if (active) glow.base else glow.edge
        if (active) setShadowLayer(7f * line, 0f, 0f, withAlpha(glow.base, if (glow.night) 0x73 else 0x59))
    }
    private val inner = if (active) Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * line
        color = withAlpha(glow.base, if (glow.night) 0x21 else 0x14)
    } else null

    override fun onBoundsChange(bounds: Rect) {
        box.set(bounds)
        box.inset(insetX + rim.strokeWidth / 2, insetY + rim.strokeWidth / 2)
    }

    override fun draw(canvas: Canvas) {
        if (box.isEmpty) return
        inner?.let {
            box.inset(line * 1.5f, line * 1.5f)
            canvas.drawRoundRect(box, radius - line * 1.5f, radius - line * 1.5f, it)
            box.inset(-line * 1.5f, -line * 1.5f)
        }
        canvas.drawRoundRect(box, radius, radius, rim)
    }

    // Only the switch's track asks for a size of its own.
    override fun getIntrinsicWidth() = if (insetX == 0f) (52 * line).toInt() else -1
    override fun getIntrinsicHeight() = if (insetX == 0f) (32 * line).toInt() else -1
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** Joined buttons with the shine under the chosen one (Material's own can only be one flat colour). */
@SuppressLint("ViewConstructor") // Only made in code.
class GlowChoice(context: Context, glow: Glow) : MaterialButtonToggleGroup(context) {
    private val mark = glow.frame(context, 14f, 3f, 5f)
    private val idle = glow.frame(context, 14f, 3f, 5f, active = false)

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

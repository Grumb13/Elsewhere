package dev.grumb13.hinter

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.view.View
import androidx.core.graphics.drawable.toDrawable
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider

import dev.grumb13.hinter.bubble.withAlpha

private const val SECTION_RADIUS_DP = 20f
private const val SWITCH_TRACK_RADIUS_DP = 16f
private const val SWITCH_THUMB_DISABLED_ALPHA = 0x61
private const val SLIDER_HALO_ALPHA = 0x40

private const val SWITCH_TRACK_WIDTH_DP = 52
private const val SWITCH_TRACK_HEIGHT_DP = 32
private const val CHOICE_FRAME_RADIUS_DP = 14f
private const val CHOICE_FRAME_INSET_X_DP = 3f
private const val CHOICE_FRAME_INSET_Y_DP = 5f

/** System colours stay independent of the app panel's theme. */
data class Glow(val base: Int, val paper: Int, val surface: Int, val edge: Int, val activeFill: Int) {
    fun section(ctx: Context) = GradientDrawable().apply {
        cornerRadius = px(ctx, SECTION_RADIUS_DP)
        setColor(surface)
        setStroke(px(ctx, 1f).toInt(), edge)
    }

    fun page(): Drawable = paper.toDrawable()

    fun divider() = GradientDrawable().apply {
        setColor(edge)
        setSize(1, 1)
    }

    fun dock(ctx: Context): Drawable = section(ctx)

    fun selection(ctx: Context, radius: Float) = GradientDrawable().apply {
        cornerRadius = px(ctx, radius)
        setColor(activeFill)
    }

    fun tint(switch: MaterialSwitch) {
        val ctx = switch.context
        fun track(color: Int) = GradientDrawable().apply {
            cornerRadius = px(ctx, SWITCH_TRACK_RADIUS_DP)
            setSize(px(ctx, SWITCH_TRACK_WIDTH_DP.toFloat()).toInt(), px(ctx, SWITCH_TRACK_HEIGHT_DP.toFloat()).toInt())
            setColor(color)
        }
        switch.trackTintList = null
        val colors = ctx.appColors
        switch.trackDrawable = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_checked), track(base))
            addState(intArrayOf(), track(colors.switchIdle))
        }
        val idle = colors.switchIdleThumb
        switch.thumbTintList = ColorStateList(
            arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(withAlpha(idle, SWITCH_THUMB_DISABLED_ALPHA), colors.onPrimary, idle)
        )
    }

    fun tint(slider: Slider) {
        slider.trackActiveTintList = ColorStateList.valueOf(base)
        slider.trackInactiveTintList = ColorStateList.valueOf(slider.context.appColors.sliderRail)
        slider.thumbTintList = ColorStateList.valueOf(base)
        slider.haloTintList = ColorStateList.valueOf(withAlpha(base, SLIDER_HALO_ALPHA))
    }

    fun marked(other: Int) = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(base, other)
    )

    companion object {
        fun of(ctx: Context): Glow {
            val colors = ctx.appColors
            return Glow(colors.primary, colors.background, colors.surface, colors.edge, colors.activeFill)
        }

        private fun px(ctx: Context, dp: Float) = dp * ctx.resources.displayMetrics.density
    }
}

/** Selected segments get a filled background behind the label. */
@SuppressLint("ViewConstructor") // Only made in code.
class GlowChoice(context: Context, glow: Glow) : MaterialButtonToggleGroup(context) {
    private val insetX = (CHOICE_FRAME_INSET_X_DP * resources.displayMetrics.density).toInt()
    private val insetY = (CHOICE_FRAME_INSET_Y_DP * resources.displayMetrics.density).toInt()
    private val mark = InsetDrawable(
        glow.selection(context, CHOICE_FRAME_RADIUS_DP), insetX, insetY, insetX, insetY
    )

    init {
        addOnButtonCheckedListener { _, _, _ -> invalidate() }
    }

    override fun dispatchDraw(canvas: Canvas) {
        for (i in 0 until childCount) {
            val item = getChildAt(i)
            if (item.visibility != View.VISIBLE) continue
            if (item.id != checkedButtonId) continue
            mark.setBounds(item.left, item.top, item.right, item.bottom)
            mark.draw(canvas)
        }
        super.dispatchDraw(canvas)
    }
}

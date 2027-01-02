package dev.grumb13.hinter

import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ReplacementSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import dev.grumb13.hinter.bubble.HueSliderSpec
import dev.grumb13.hinter.bubble.LookAndroid
import dev.grumb13.hinter.bubble.LookSettings
import dev.grumb13.hinter.bubble.LookTheme
import dev.grumb13.hinter.bubble.hex
import dev.grumb13.hinter.bubble.withAlpha
import kotlin.math.roundToInt

private const val DOT_RADIUS_DP = 8
private const val DOT_OUTLINE_ALPHA = 115
private const val PICKER_PAD_H_DP = 20
private const val PICKER_PAD_TOP_DP = 8
private const val PICKER_PAD_BOTTOM_DP = 4
private const val PICKER_DESC_SP = 13f
private const val PICKER_DESC_BOTTOM_DP = 10
private const val PICKER_SAMPLE_HEIGHT_DP = 36
private const val PICKER_HUE_LABEL_SP = 13f
private const val PICKER_HUE_TOP_DP = 12
private const val HSV_ARRAY_SIZE = 3
private const val HSV_MIN_CHANNEL = 0.15f
private const val HSV_FALLBACK_SATURATION = 0.72f
private const val HSV_FALLBACK_VALUE = 0.82f
private const val HUE_SLIDER_HEIGHT_DP = 44
private const val PRESET_SWATCH_SIZE_DP = 44
private const val PRESET_SWATCH_GAP_DP = 6
private const val PRESET_SCROLL_HEIGHT_DP = 52
private const val PRESET_SCROLL_TOP_GAP_DP = 8
private const val SWATCH_CORNER_RADIUS_DP = 12
private const val DOT_STEP_FACTOR = 2.5f

/** Shared picker UI. Each page supplies its own preview and persistence. */
abstract class ThemePageFragment : SettingsPageFragment() {
    /** [name] with the theme's own bar, tile and accent colours as dots after it. */
    protected fun withDots(name: String, theme: LookTheme): CharSequence {
        val p = LookAndroid.palette(requireContext().applicationContext, LookSettings(theme = theme))
        return withColorDots(name, intArrayOf(p.barFill, p.tile, p.accent))
    }

    protected fun withColorDots(name: String, colors: IntArray): CharSequence {
        val dots = DotsSpan(colors, dp(DOT_RADIUS_DP).toFloat(), dp(1).toFloat(),
            withAlpha(themeColor(android.R.attr.textColorPrimary), DOT_OUTLINE_ALPHA))
        // The span stands in for one space, so TalkBack still reads only the name.
        return SpannableString("$name  ").apply {
            setSpan(dots, name.length + 1, name.length + 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    protected fun pickColor(
        title: String, detail: String, initial: Int,
        preview: (Int) -> Unit = {}, dismissed: () -> Unit = {}, save: (Int?) -> Unit
    ) {
        activeDialog?.dismiss()
        val pick = ColorPick(initial)
        preview(initial)
        val body = ScrollView(requireContext()).apply {
            addView(pickerPanel(detail, pick, preview), FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        activeDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(title)
            .setView(body)
            .setNegativeButton(R.string.action_cancel, null)
            .setNeutralButton(R.string.look_use_theme) { _, _ -> if (isAdded && view != null) save(null) }
            .setPositiveButton(R.string.action_apply) { _, _ -> if (isAdded && view != null) save(pick.color) }
            .setOnDismissListener {
                if (activeDialog === it) {
                    activeDialog = null
                    dismissed()
                }
            }
            .showThemed()
    }

    /** The colour being picked, with the hue, saturation and brightness the slider works on. */
    private class ColorPick(var color: Int) {
        private val hsv = FloatArray(HSV_ARRAY_SIZE)
        val hue: Float get() = HueSliderSpec.clampInitialHue(hsv[0])

        init {
            readHsv()
        }

        fun choose(c: Int) {
            color = c
            readHsv()
        }

        fun turnHue(hue: Float) {
            hsv[0] = hue
            color = Color.HSVToColor(hsv)
        }

        /** A grey or black start gets some colour, or the hue slider would change nothing. */
        private fun readHsv() {
            Color.colorToHSV(color, hsv)
            if (hsv[1] < HSV_MIN_CHANNEL) hsv[1] = HSV_FALLBACK_SATURATION
            if (hsv[2] < HSV_MIN_CHANNEL) hsv[2] = HSV_FALLBACK_VALUE
        }
    }

    private fun pickerPanel(detail: String, pick: ColorPick, preview: (Int) -> Unit): LinearLayout {
        val panel = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(PICKER_PAD_H_DP), dp(PICKER_PAD_TOP_DP), dp(PICKER_PAD_H_DP), dp(PICKER_PAD_BOTTOM_DP))
        }
        val desc = TextView(requireContext()).apply {
            text = detail
            textSize = PICKER_DESC_SP
            setTextColor(themeColor(android.R.attr.textColorSecondary))
            setPadding(0, 0, 0, dp(PICKER_DESC_BOTTOM_DP))
        }
        panel.addView(desc)
        val sample = View(requireContext()).apply { background = colorSwatch(pick.color) }
        val showPick = {
            sample.background = colorSwatch(pick.color)
            preview(pick.color)
        }
        panel.addView(sample, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(PICKER_SAMPLE_HEIGHT_DP)))
        val hueText = TextView(requireContext()).apply {
            text = getString(R.string.look_hue)
            textSize = PICKER_HUE_LABEL_SP
            setTextColor(themeColor(android.R.attr.textColorSecondary))
            setPadding(0, dp(PICKER_HUE_TOP_DP), 0, 0)
        }
        panel.addView(hueText)
        val hue = hueSlider(pick, showPick)
        panel.addView(hue, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(HUE_SLIDER_HEIGHT_DP)))
        val presets = presetRow { color ->
            pick.choose(color)
            hue.value = pick.hue
            showPick()
        }
        panel.addView(
            presets,
            LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(PRESET_SCROLL_HEIGHT_DP)).apply {
                topMargin = dp(PRESET_SCROLL_TOP_GAP_DP)
            }
        )
        return panel
    }

    private fun hueSlider(pick: ColorPick, showPick: () -> Unit) = Slider(requireContext()).apply {
        glow.tint(this)
        valueFrom = HueSliderSpec.MIN_HUE
        valueTo = HueSliderSpec.MAX_HUE
        stepSize = HueSliderSpec.STEP_SIZE
        value = pick.hue
        contentDescription = getString(R.string.look_hue)
        addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                pick.turnHue(value)
                showPick()
            }
        }
    }

    private fun presetRow(onPick: (Int) -> Unit): View {
        val swatches = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val swatchScroll = HorizontalScrollView(requireContext()).apply {
            isHorizontalScrollBarEnabled = false
            addView(swatches)
        }
        PRESET_COLORS.forEach { color ->
            val swatch = MaterialButton(requireContext()).apply {
                text = ""
                minWidth = dp(PRESET_SWATCH_SIZE_DP)
                minimumHeight = dp(PRESET_SWATCH_SIZE_DP)
                insetTop = 0
                insetBottom = 0
                setPadding(0, 0, 0, 0)
                backgroundTintList = ColorStateList.valueOf(color)
                strokeWidth = dp(1)
                strokeColor = ColorStateList.valueOf(faintOutline())
                contentDescription = getString(R.string.look_color_preset, hex(color))
                setOnClickListener { onPick(color) }
            }
            swatches.addView(swatch, LinearLayout.LayoutParams(
                dp(PRESET_SWATCH_SIZE_DP), dp(PRESET_SWATCH_SIZE_DP)
            ).apply { marginEnd = dp(PRESET_SWATCH_GAP_DP) })
        }
        return swatchScroll
    }

    protected fun colorSwatch(color: Int) = android.graphics.drawable.GradientDrawable().apply {
        cornerRadius = dp(SWATCH_CORNER_RADIUS_DP).toFloat()
        setColor(color)
        setStroke(dp(1), faintOutline())
    }

    private class DotsSpan(
        private val colors: IntArray, private val radius: Float, private val stroke: Float, private val outline: Int
    ) : ReplacementSpan() {
        private val step = radius * DOT_STEP_FACTOR

        override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int =
            (step * colors.size + radius).roundToInt()

        override fun draw(
            c: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint
        ) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val cy = y + (paint.ascent() + paint.descent()) / 2f
            colors.forEachIndexed { i, color ->
                val cx = x + radius * 2f + i * step
                p.style = Paint.Style.FILL
                p.color = color
                c.drawCircle(cx, cy, radius, p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = stroke
                p.color = outline
                c.drawCircle(cx, cy, radius, p)
            }
        }
    }

    companion object {
        private val PRESET_COLORS = intArrayOf(
            0xFF000000.toInt(), 0xFF121417.toInt(), 0xFF2B2F36.toInt(), 0xFF697386.toInt(),
            0xFF9BA3AF.toInt(), 0xFFE6E8EC.toInt(), 0xFFFFFFFF.toInt(),
            0xFF3D7EFF.toInt(), 0xFF46B8D8.toInt(), 0xFF42A879.toInt(), 0xFFB3C947.toInt(),
            0xFFFFC247.toInt(), 0xFFFF8B45.toInt(), 0xFFE35A59.toInt(), 0xFFC05CC7.toInt()
        )
    }
}

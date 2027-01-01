package dev.grumb13.hinter

import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ReplacementSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import dev.grumb13.hinter.bubble.AnimSpeed
import dev.grumb13.hinter.bubble.ColorKey
import dev.grumb13.hinter.bubble.Corners
import dev.grumb13.hinter.bubble.HandleDrawable
import dev.grumb13.hinter.bubble.HueSliderSpec
import dev.grumb13.hinter.bubble.IconSize
import dev.grumb13.hinter.bubble.LookAndroid
import dev.grumb13.hinter.bubble.LookRules
import dev.grumb13.hinter.bubble.LookSettings
import dev.grumb13.hinter.bubble.LookTheme
import dev.grumb13.hinter.bubble.Palette
import dev.grumb13.hinter.bubble.RingKind
import dev.grumb13.hinter.bubble.RingState
import dev.grumb13.hinter.bubble.StripeColor
import dev.grumb13.hinter.bubble.StripeShow
import dev.grumb13.hinter.bubble.StripeStyle
import dev.grumb13.hinter.bubble.blend
import dev.grumb13.hinter.bubble.hex
import dev.grumb13.hinter.bubble.luminance
import dev.grumb13.hinter.bubble.withAlpha
import dev.grumb13.hinter.services.ExtendService
import kotlin.math.roundToInt

/**
 * How Elsewhere looks: theme and colours, the sidebar, the handle and where it sits, the panel
 * and its motion, with a live preview on top. What touches do is on [BehaviorFragment].
 */
class AppearanceFragment : SettingsPageFragment() {

    override val titleRes = R.string.look_title
    override val resetMessageRes = R.string.look_reset_message

    private var palette = Palette.graphite(true)
    private var preview: LookPreviewView? = null
    private var pinPreview = true
    private val colorRows = LinkedHashMap<ColorKey, Pair<View, View>>()
    private var stripeColorRow: View? = null
    private var stripeStyleRow: View? = null
    private var appNamesRow: View? = null
    // Dragging the handle moves it too, so these refresh every time the page is shown.
    private var edgeRow: PickRow? = null
    private var heightRow: SliderRow? = null
    private var previewHighlight: ColorKey? = null
    // 1.6.7: the colour rows fold into one line; open stays open across rebuilds.
    private var colorsOpen = false

    // 1.7.0: the colours stay folded open across a recreation (turn, fold, text size).
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        colorsOpen = savedInstanceState?.getBoolean(KEY_COLORS_OPEN) ?: colorsOpen
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_COLORS_OPEN, colorsOpen)
    }

    override val compact = false

    override fun addPinned(root: LinearLayout) {
        val context = requireContext()
        palette = LookAndroid.palette(context, look)
        pinPreview = context.resources.configuration.screenHeightDp >= 520
        if (pinPreview) {
            val previewWrap = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(18), 0, dp(18), dp(12))
            }
            val previewView = LookPreviewView(context).also {
                preview = it
                it.update(look, palette, previewHighlight)
            }
            previewWrap.addView(previewView, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(164)))
            val previewFrame = MaxWidthFrameLayout(context).apply {
                addView(previewWrap, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            }
            root.addView(previewFrame, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
    }

    override fun onDestroyView() {
        colorRows.clear()
        stripeColorRow = null
        stripeStyleRow = null
        appNamesRow = null
        edgeRow = null
        heightRow = null
        preview = null
        super.onDestroyView()
    }

    override fun refreshFromHost() {
        super.refreshFromHost()
        edgeRow?.setSelected?.invoke(if (prefs.sidebarOnRight) 1 else 0)
        heightRow?.setValue?.invoke(currentSidebarPercent())
    }

    override fun resetPage() {
        prefs.sidebarOnRight = true
        prefs.sidebarCentre = SidebarSettings.CENTRE_DEFAULT
        prefs.sidebarCentreLand = Float.NaN
        update(prefs.look.appearanceReset())
        ExtendService.instance?.controller?.onSidebarSettingsChanged(true)
    }

    private fun isLandscape() = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    private fun currentSidebarPercent(): Int {
        val centre = if (isLandscape() && !prefs.sidebarCentreLand.isNaN()) prefs.sidebarCentreLand else prefs.sidebarCentre
        return SidebarSettings.centreToPercent(centre).roundToInt()
    }

    override fun buildRows() {
        val content = this.content ?: return
        colorRows.clear()
        if (!pinPreview) {
            val previewView = LookPreviewView(requireContext())
            preview = previewView
            previewView.update(look, palette, previewHighlight)
            content.addView(previewView, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(164)).apply {
                bottomMargin = dp(16)
            })
        } else {
            preview?.update(look, palette, previewHighlight)
        }

        val themeSection = addSection(getString(R.string.look_section_theme))
        val themes = buildList {
            add(LookTheme.GRAPHITE to getString(R.string.look_theme_graphite))
            add(LookTheme.AMOLED to getString(R.string.look_theme_amoled))
            add(LookTheme.LIGHT to getString(R.string.look_theme_light))
            if (LookAndroid.hasSystemColors) add(LookTheme.YOU to getString(R.string.look_theme_you))
            add(LookTheme.BERRY to getString(R.string.look_theme_berry))
            add(LookTheme.SAGE to getString(R.string.look_theme_sage))
            add(LookTheme.CURRANT to getString(R.string.look_theme_currant))
            add(LookTheme.DAWN to getString(R.string.look_theme_dawn))
            add(LookTheme.IVORY to getString(R.string.look_theme_ivory))
            add(LookTheme.BISCUIT to getString(R.string.look_theme_biscuit))
            add(LookTheme.WHEAT to getString(R.string.look_theme_wheat))
            add(LookTheme.ROSE to getString(R.string.look_theme_rose))
            add(LookTheme.AQUA to getString(R.string.look_theme_aqua))
        }
        choice(themeSection, getString(R.string.look_theme), getString(R.string.look_theme_desc),
            themes.map { it.second }, themes.indexOfFirst { it.first == look.theme }.coerceAtLeast(0),
            themes.map { (theme, name) -> withDots(name, theme) }) { i ->
            look.copy(theme = themes[i].first)
        }
        choice(themeSection, getString(R.string.look_corners), getString(R.string.look_corners_desc),
            listOf(getString(R.string.look_round), getString(R.string.look_soft), getString(R.string.look_sharp)),
            Corners.entries.indexOf(look.corners)) { i -> look.copy(corners = Corners.entries[i]) }
        buildColors(themeSection)

        val sidebar = addSection(getString(R.string.look_section_sidebar))
        choice(sidebar, getString(R.string.look_icon_size), getString(R.string.look_icon_size_desc),
            listOf(getString(R.string.size_small_short), getString(R.string.size_medium_short), getString(R.string.size_large_short)), IconSize.entries.indexOf(look.iconSize)) { i -> look.copy(iconSize = IconSize.entries[i]) }
        slider(sidebar, getString(R.string.look_transparency), getString(R.string.look_transparency_desc),
            0, LookSettings.SEE_THROUGH_MAX, look.seeThrough, { getString(R.string.unit_percent, it) }) { n -> look.copy(seeThrough = n) }
        switch(sidebar, getString(R.string.look_fps_display), getString(R.string.look_fps_display_desc), look.showFps) {
            look.withFpsDisplay(it)
        }
        switch(sidebar, getString(R.string.look_fps_ring), getString(R.string.look_fps_ring_desc), look.ringFps) {
            look.copy(ringFps = it)
        }
        appNamesRow = switch(sidebar, getString(R.string.look_app_names), getString(R.string.look_app_names_desc), look.names) {
            look.copy(names = it)
        }

        val place = addSection(getString(R.string.look_section_place))
        edgeRow = pickRow(place, getString(R.string.main_sidebar_edge), getString(R.string.look_sidebar_edge_desc),
            listOf(getString(R.string.main_sidebar_left), getString(R.string.main_sidebar_right)),
            if (prefs.sidebarOnRight) 1 else 0) { i ->
            prefs.sidebarOnRight = i == 1
            ExtendService.instance?.controller?.onSidebarSettingsChanged(true)
        }
        heightRow = sliderRow(place, getString(R.string.main_sidebar_height), getString(R.string.main_sidebar_height_desc),
            10, 85, currentSidebarPercent(), { getString(R.string.unit_percent, it) }) { n, done ->
            val fraction = SidebarSettings.percentToCentre(n.toFloat())
            if (isLandscape()) prefs.sidebarCentreLand = fraction else prefs.sidebarCentre = fraction
            ExtendService.instance?.controller?.onSidebarSettingsChanged(done)
        }
        switch(place, getString(R.string.look_lock), getString(R.string.look_lock_desc), look.lock) { look.copy(lock = it) }

        val handle = addSection(getString(R.string.look_section_handle))
        slider(handle, getString(R.string.look_handle_length), getString(R.string.look_handle_length_desc),
            LookSettings.LEN_MIN, LookSettings.LEN_MAX, look.handleLenDp, { getString(R.string.unit_dp, it) }) { n -> look.copy(handleLenDp = n) }
        slider(handle, getString(R.string.look_handle_thickness), getString(R.string.look_handle_thickness_desc),
            LookSettings.THICK_MIN, LookSettings.THICK_MAX, look.handleThickDp, { getString(R.string.unit_dp, it) }) { n -> look.copy(handleThickDp = n) }
        choice(handle, getString(R.string.look_stripe_show), getString(R.string.look_stripe_show_desc),
            listOf(getString(R.string.look_stripe_off), getString(R.string.look_stripe_running), getString(R.string.look_stripe_always)),
            StripeShow.entries.indexOf(look.stripeShow)) { i -> look.copy(stripeShow = StripeShow.entries[i]) }
        stripeColorRow = choice(handle, getString(R.string.look_stripe_color), getString(R.string.look_stripe_color_desc),
            listOf(getString(R.string.look_stripe_status), getString(R.string.look_stripe_fps), getString(R.string.look_stripe_app), getString(R.string.look_stripe_fixed)),
            StripeColor.entries.indexOf(look.stripeColor)) { i -> look.copy(stripeColor = StripeColor.entries[i]) }
        stripeStyleRow = choice(handle, getString(R.string.look_stripe_style), getString(R.string.look_stripe_style_desc),
            listOf(getString(R.string.look_per_app), getString(R.string.look_one), getString(R.string.look_dots)),
            StripeStyle.entries.indexOf(look.stripeStyle)) { i -> look.copy(stripeStyle = StripeStyle.entries[i]) }
        refreshDependentRows()
        switch(handle, getString(R.string.look_dim), getString(R.string.look_dim_desc), look.dim) {
            look.copy(dim = it)
        }

        val panel = addSection(getString(R.string.look_section_motion))
        choice(panel, getString(R.string.look_backdrop), getString(R.string.look_backdrop_desc),
            listOf(getString(R.string.look_theme_default)) + listOf(0, 35, 50, 65, 80).map { getString(R.string.unit_percent, it) },
            listOf(-1, 0, 35, 50, 65, 80).indexOf(look.scrimPercent).coerceAtLeast(0)) { i ->
            look.copy(scrimPercent = listOf(-1, 0, 35, 50, 65, 80)[i])
        }
        choice(panel, getString(R.string.look_animation), getString(R.string.look_animation_desc),
            listOf(getString(R.string.look_calm), getString(R.string.look_normal), getString(R.string.look_fast), getString(R.string.look_off)),
            AnimSpeed.entries.indexOf(look.anim)) { i -> look.copy(anim = AnimSpeed.entries[i]) }
    }

    /** 1.6.7: every colour, folded to one line until it is tapped. */
    private fun buildColors(section: LinearLayout) {
        val colorsBody = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (colorsOpen) View.VISIBLE else View.GONE
        }
        val allKeys = OVERLAY_COLOR_KEYS + STATUS_COLOR_KEYS
        val foldSummary = { if (colorsOpen) getString(R.string.look_colors_open) else resources.getQuantityString(R.plurals.look_colors_closed, allKeys.size, allKeys.size) }
        val foldRow = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
            minimumHeight = dp(64)
            isClickable = true
            isFocusable = true
            background = selectableItemBackground()
        }
        val foldText = textColumn(getString(R.string.look_colors_title), foldSummary())
        foldRow.addView(foldText, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        val chevron = TextView(requireContext()).apply {
            text = if (colorsOpen) "\u25B4" else "\u25BE"
            textSize = 18f
            setTextColor(themeColor(android.R.attr.textColorSecondary))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        foldRow.addView(chevron, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = dp(12) })
        foldRow.setOnClickListener {
            colorsOpen = !colorsOpen
            (foldText.getChildAt(1) as? TextView)?.text = foldSummary()
            chevron.text = if (colorsOpen) "\u25B4" else "\u25BE"
            animateFold()
            colorsBody.visibility = if (colorsOpen) View.VISIBLE else View.GONE
        }
        section.addView(foldRow, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        section.addView(colorsBody, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        OVERLAY_COLOR_KEYS.forEach { key ->
            colorRow(colorsBody, key, colorName(key), colorSummary(key), palette.of(key)) { showColorPicker(key) }
        }
        colorsBody.addView(TextView(requireContext()).apply {
            text = getString(R.string.look_section_status_colors)
            textSize = 12f
            isAllCaps = true
            letterSpacing = 0.08f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(themeColor(android.R.attr.textColorSecondary))
            setPadding(dp(16), dp(12), dp(16), dp(4))
        })
        STATUS_COLOR_KEYS.forEach { key ->
            colorRow(colorsBody, key, colorName(key), colorSummary(key), palette.of(key)) { showColorPicker(key) }
        }
    }

    /** [name] with the theme's own bar, tile and accent colours as dots after it. */
    private fun withDots(name: String, theme: LookTheme): CharSequence {
        val p = LookAndroid.palette(requireContext(), LookSettings(theme = theme))
        val dots = DotsSpan(intArrayOf(p.barFill, p.tile, p.accent), dp(8).toFloat(), dp(1).toFloat(),
            withAlpha(themeColor(android.R.attr.textColorPrimary), 115))
        // The span stands in for one space, so TalkBack still reads only the name.
        return SpannableString("$name  ").apply {
            setSpan(dots, name.length + 1, name.length + 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun colorRow(section: LinearLayout, key: ColorKey, title: String, summary: String, color: Int, action: () -> Unit) {
        val row = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
            minimumHeight = dp(64)
            isClickable = true
            isFocusable = true
            background = selectableItemBackground()
            contentDescription = getString(R.string.look_change_color, title, hex(color))
            setOnClickListener { action() }
        }
        row.addView(textColumn(title, summary), LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        val swatch = View(requireContext()).apply {
            background = colorSwatch(color)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        row.addView(swatch, LinearLayout.LayoutParams(dp(44), dp(34)).apply { marginStart = dp(12) })
        colorRows[key] = row to swatch
        section.addView(row, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private fun showColorPicker(key: ColorKey) {
        var chosen = look.colors[key] ?: palette.of(key)
        val previewColor: (Int) -> Unit = { c ->
            val tempLook = look.copy(colors = look.colors + (key to c))
            val tempPalette = LookAndroid.palette(requireContext(), tempLook)
            previewHighlight = key
            preview?.update(tempLook, tempPalette, key)
        }
        previewColor(chosen)
        val panel = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val desc = TextView(requireContext()).apply {
            text = colorSummary(key)
            textSize = 13f
            setTextColor(themeColor(android.R.attr.textColorSecondary))
            setPadding(0, 0, 0, dp(10))
        }
        panel.addView(desc)
        val sample = View(requireContext()).apply { background = colorSwatch(chosen) }
        panel.addView(sample, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(36)))
        val hueText = TextView(requireContext()).apply {
            text = getString(R.string.look_hue)
            textSize = 13f
            setTextColor(themeColor(android.R.attr.textColorSecondary))
            setPadding(0, dp(12), 0, 0)
        }
        panel.addView(hueText)
        val hsv = FloatArray(3)
        Color.colorToHSV(chosen, hsv)
        if (hsv[1] < 0.15f) hsv[1] = 0.72f
        if (hsv[2] < 0.15f) hsv[2] = 0.82f
        val hue = Slider(requireContext()).apply {
            valueFrom = HueSliderSpec.MIN_HUE
            valueTo = HueSliderSpec.MAX_HUE
            stepSize = HueSliderSpec.STEP_SIZE
            value = HueSliderSpec.clampInitialHue(hsv[0])
            contentDescription = getString(R.string.look_hue)
            addOnChangeListener { _, value, fromUser ->
                if (fromUser) {
                    hsv[0] = value
                    chosen = Color.HSVToColor(hsv)
                    sample.background = colorSwatch(chosen)
                    previewColor(chosen)
                }
            }
        }
        panel.addView(hue, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(44)))
        val swatches = LinearLayout(requireContext()).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val swatchScroll = HorizontalScrollView(requireContext()).apply {
            isHorizontalScrollBarEnabled = false
            addView(swatches)
        }
        PRESET_COLORS.forEach { color ->
            val swatch = MaterialButton(requireContext()).apply {
                text = ""
                minWidth = dp(44)
                minimumHeight = dp(44)
                insetTop = 0
                insetBottom = 0
                setPadding(0, 0, 0, 0)
                backgroundTintList = ColorStateList.valueOf(color)
                strokeWidth = dp(1)
                strokeColor = ColorStateList.valueOf(faintOutline())
                contentDescription = getString(R.string.look_color_preset, hex(color))
                setOnClickListener {
                    chosen = color
                    Color.colorToHSV(chosen, hsv)
                    if (hsv[1] < 0.15f) hsv[1] = 0.72f
                    if (hsv[2] < 0.15f) hsv[2] = 0.82f
                    hue.value = HueSliderSpec.clampInitialHue(hsv[0])
                    sample.background = colorSwatch(chosen)
                    previewColor(chosen)
                }
            }
            swatches.addView(swatch, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(6) })
        }
        panel.addView(swatchScroll, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(52)).apply { topMargin = dp(8) })

        val dialogBody = ScrollView(requireContext()).apply {
            addView(panel, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        activeDialog?.dismiss()
        var dialog: androidx.appcompat.app.AlertDialog? = null
        dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(titleFor(key))
            .setView(dialogBody)
            .setNegativeButton(R.string.action_cancel, null)
            .setNeutralButton(R.string.look_use_theme) { _, _ ->
                if (!isAdded || view == null) return@setNeutralButton
                look = look.copy(colors = look.colors - key)
                saveLook()
            }
            .setPositiveButton(R.string.action_apply) { _, _ ->
                if (!isAdded || view == null) return@setPositiveButton
                look = look.copy(colors = look.colors + (key to chosen))
                saveLook()
            }
            .setOnDismissListener {
                if (activeDialog === dialog) {
                    activeDialog = null
                    previewHighlight = null
                    if (isAdded && view != null) updatePreview()
                }
            }
            .show()
        activeDialog = dialog
    }

    private fun titleFor(key: ColorKey): String = colorName(key)

    private fun colorName(key: ColorKey): String = when (key) {
        ColorKey.FRAME -> getString(R.string.look_color_frame)
        ColorKey.BAR -> getString(R.string.look_color_bar)
        ColorKey.ACCENT -> getString(R.string.look_color_accent)
        ColorKey.TILE -> getString(R.string.look_color_tile)
        ColorKey.TEXT -> getString(R.string.look_color_text)
        ColorKey.CLOSE -> getString(R.string.look_color_close)
        ColorKey.LIVE -> getString(R.string.look_color_live)
        ColorKey.CAPPED -> getString(R.string.look_color_capped)
        ColorKey.ASLEEP -> getString(R.string.look_color_asleep)
        ColorKey.STALLED -> getString(R.string.look_color_stalled)
    }

    private fun colorSummary(key: ColorKey): String = when (key) {
        ColorKey.FRAME -> getString(R.string.look_color_frame_desc)
        ColorKey.BAR -> getString(R.string.look_color_bar_desc)
        ColorKey.ACCENT -> getString(R.string.look_color_accent_desc)
        ColorKey.TILE -> getString(R.string.look_color_tile_desc)
        ColorKey.TEXT -> getString(R.string.look_color_text_desc)
        ColorKey.CLOSE -> getString(R.string.look_color_close_desc)
        ColorKey.LIVE -> getString(R.string.look_color_live_desc)
        ColorKey.CAPPED -> getString(R.string.look_color_capped_desc)
        ColorKey.ASLEEP -> getString(R.string.look_color_asleep_desc)
        ColorKey.STALLED -> getString(R.string.look_color_stalled_desc)
    }

    override fun onLookShown() {
        palette = LookAndroid.palette(requireContext(), look)
        refreshColorRows()
        refreshDependentRows()
        updatePreview()
    }

    private fun refreshDependentRows() {
        val stripesOn = look.stripeShow != StripeShow.OFF
        setRowEnabled(stripeColorRow, stripesOn)
        setRowEnabled(stripeStyleRow, stripesOn)
        setRowEnabled(appNamesRow, !look.showFps)
    }

    private fun setRowEnabled(row: View?, enabled: Boolean) {
        if (row == null) return
        row.alpha = if (enabled) 1f else 0.42f
        row.isEnabled = enabled
        if (row is ViewGroup) {
            for (i in 0 until row.childCount) {
                row.getChildAt(i).isEnabled = enabled
            }
        }
    }

    private fun refreshColorRows() {
        colorRows.forEach { (key, views) ->
            val color = palette.of(key)
            views.first.contentDescription = getString(R.string.look_change_color, colorName(key), hex(color))
            views.second.background = colorSwatch(color)
        }
    }

    private fun updatePreview() {
        palette = LookAndroid.palette(requireContext(), look)
        val previewView = preview ?: return
        previewView.update(look, palette, previewHighlight)
        previewView.invalidate()
    }

    private fun colorSwatch(color: Int) = android.graphics.drawable.GradientDrawable().apply {
        cornerRadius = dp(12).toFloat()
        setColor(color)
        setStroke(dp(1), faintOutline())
    }

    private class DotsSpan(
        private val colors: IntArray, private val radius: Float, private val stroke: Float, private val outline: Int
    ) : ReplacementSpan() {
        private val step = radius * 2.5f

        override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int =
            (step * colors.size + radius).roundToInt()

        override fun draw(c: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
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

    private class LookPreviewView(context: android.content.Context) : View(context) {
        private val density = resources.displayMetrics.density
        private var look = LookSettings()
        private var palette = Palette.graphite(true)
        private var highlight: ColorKey? = null
        private val handle = HandleDrawable(density).apply { onRight = true }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
        private val dashEffect = DashPathEffect(floatArrayOf(d(2.6f), d(2.6f)), 0f)
        private val rect = RectF()
        private val tmpRect = RectF()
        private val path = Path()
        private val tipFill = Path()
        private val ringYs = FloatArray(3)
        private val captionLabels = arrayOf("", "", "")
        private val baseRings = listOf(
            RingState(RingKind.SHOWN, 1f, 60, false),
            RingState(RingKind.CAPPED, 0.5f, 30, false),
            RingState(RingKind.ASLEEP, 1f, null, false)
        )
        private val stalledRings = listOf(
            RingState(RingKind.SHOWN, 1f, 60, false),
            RingState(RingKind.CAPPED, 0.5f, 30, false),
            RingState(RingKind.STALLED, 1f, 0, false)
        )

        init {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            val hw = d(look.handleThickDp.toFloat()).toInt().coerceIn(d(6f).toInt(), d(14f).toInt())
            handle.setBounds(w - hw, d(28f).toInt(), w, h - d(28f).toInt())
        }

        fun update(s: LookSettings, p: Palette, highlightKey: ColorKey? = null) {
            look = s
            palette = p
            highlight = highlightKey
            val rings = if (highlightKey == ColorKey.STALLED) stalledRings else baseRings
            handle.setLook(p.barFill, s.corners.handleDp)
            if (width > 0 && height > 0) {
                val hw = d(s.handleThickDp.toFloat()).toInt().coerceIn(d(6f).toInt(), d(14f).toInt())
                handle.setBounds(width - hw, d(28f).toInt(), width, height - d(28f).toInt())
            }
            handle.plan = LookRules.stripes(
                rings,
                listOf(0xFF74A9FF.toInt(), 0xFFFFB653.toInt(), 0xFF70D6A3.toInt()),
                s,
                p
            )
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val rings = if (highlight == ColorKey.STALLED) stalledRings else baseRings

            // 1. Wallpaper base + subtle grid pattern + backdrop scrim
            val outerR = d(20f)
            rect.set(0f, 0f, w, h)
            paint.style = Paint.Style.FILL
            paint.pathEffect = null
            paint.color = palette.wall
            canvas.drawRoundRect(rect, outerR, outerR, paint)
            // Soft wallpaper accent blob so transparency & scrim darkness read clearly
            paint.color = withAlpha(palette.accent, 0x26)
            canvas.drawCircle(w * 0.25f, h * 0.3f, d(46f), paint)
            paint.color = withAlpha(palette.live, 0x1E)
            canvas.drawCircle(w * 0.72f, h * 0.72f, d(52f), paint)
            // Scrim darkness preview (scaled down gently so the scene stays readable)
            val scrimAlpha = ((palette.scrim ushr 24) * 0.55f).roundToInt().coerceIn(0, 170)
            paint.color = withAlpha(palette.scrim, scrimAlpha)
            canvas.drawRoundRect(rect, outerR, outerR, paint)

            // Layout geometry
            val handleW = d(look.handleThickDp.toFloat()).coerceIn(d(6f), d(14f))
            val barW = d(44f)
            val barRight = w - handleW - d(8f)
            val barLeft = barRight - barW
            val barTop = d(12f)
            val barBottom = h - d(12f)
            val barCx = (barLeft + barRight) / 2f

            val tipLen = d(6f)
            val cardLeft = d(12f)
            val cardTop = d(12f)
            val cardRight = (barLeft - tipLen - d(4f)).coerceAtLeast(cardLeft + d(120f))
            val pillH = d(24f)
            val pillGap = d(6f)
            val cardBottom = h - d(12f) - pillH - pillGap
            val cardR = d((look.corners.cardDp * 0.65f).coerceAtLeast(6f))

            // Sidebar item centers: +, App 1 (active), App 2 (30 fps), App 3 (asleep/stalled)
            val plusY = barTop + d(16f)
            val ringY0 = barTop + d(46f)
            val ringY1 = barTop + d(81f)
            val ringY2 = barTop + d(115f)
            ringYs[0] = ringY0
            ringYs[1] = ringY1
            ringYs[2] = ringY2

            // 2. Sidebar dock background (ColorKey.BAR + transparency)
            rect.set(barLeft, barTop, barRight, barBottom)
            paint.style = Paint.Style.FILL
            paint.color = palette.barFill
            val barR = d((look.corners.barDp * 0.6f).coerceAtLeast(5f))
            canvas.drawRoundRect(rect, barR, barR, paint)
            if (highlight == ColorKey.BAR) drawHighlightRect(canvas, rect, barR)

            // 3. Open panel card + continuous speech-bubble border + pointer (ColorKey.FRAME)
            rect.set(cardLeft, cardTop, cardRight, cardBottom)
            paint.style = Paint.Style.FILL
            paint.color = palette.card
            canvas.drawRoundRect(rect, cardR, cardR, paint)

            // Subtle mini app skeleton inside the card
            paint.color = withAlpha(palette.cardText, 0x18)
            val skelTop = cardTop + d(12f)
            val skelL = cardLeft + d(12f)
            val skelW = (cardRight - cardLeft - d(24f)).coerceAtLeast(d(40f))
            tmpRect.set(skelL, skelTop, skelL + skelW * 0.55f, skelTop + d(8f))
            canvas.drawRoundRect(tmpRect, d(4f), d(4f), paint)
            paint.color = withAlpha(palette.cardText, 0x10)
            tmpRect.set(skelL, skelTop + d(14f), skelL + skelW, skelTop + d(46f))
            canvas.drawRoundRect(tmpRect, d(8f), d(8f), paint)
            tmpRect.set(skelL, skelTop + d(52f), skelL + skelW * 0.72f, skelTop + d(60f))
            canvas.drawRoundRect(tmpRect, d(4f), d(4f), paint)

            // Panel label inside card
            textPaint.textSize = d(8.5f)
            textPaint.color = withAlpha(palette.cardMuted, 0xCC)
            canvas.drawText(
                context.getString(R.string.look_preview_app),
                (cardLeft + cardRight) / 2f,
                cardBottom - d(10f),
                textPaint
            )

            // Speech-bubble outline + pointer aimed at App 1 (ringY0)
            val tipY = ringY0.coerceIn(cardTop + cardR + d(8f), cardBottom - cardR - d(8f))
            val tipHalf = d(7f)
            path.reset()
            path.moveTo(cardLeft + cardR, cardTop)
            path.lineTo(cardRight - cardR, cardTop)
            tmpRect.set(cardRight - 2 * cardR, cardTop, cardRight, cardTop + 2 * cardR)
            path.arcTo(tmpRect, 270f, 90f, false)
            path.lineTo(cardRight, tipY - tipHalf)
            path.lineTo(cardRight + tipLen, tipY)
            path.lineTo(cardRight, tipY + tipHalf)
            path.lineTo(cardRight, cardBottom - cardR)
            tmpRect.set(cardRight - 2 * cardR, cardBottom - 2 * cardR, cardRight, cardBottom)
            path.arcTo(tmpRect, 0f, 90f, false)
            path.lineTo(cardLeft + cardR, cardBottom)
            tmpRect.set(cardLeft, cardBottom - 2 * cardR, cardLeft + 2 * cardR, cardBottom)
            path.arcTo(tmpRect, 90f, 90f, false)
            path.lineTo(cardLeft, cardTop + cardR)
            tmpRect.set(cardLeft, cardTop, cardLeft + 2 * cardR, cardTop + 2 * cardR)
            path.arcTo(tmpRect, 180f, 90f, false)
            path.close()
            // Fill the pointer tip solidly in the frame color
            paint.style = Paint.Style.FILL
            paint.color = if (highlight == ColorKey.STALLED) palette.stalled else palette.frame
            tipFill.reset()
            tipFill.moveTo(cardRight - d(1f), tipY - tipHalf)
            tipFill.lineTo(cardRight + tipLen, tipY)
            tipFill.lineTo(cardRight - d(1f), tipY + tipHalf)
            tipFill.close()
            canvas.drawPath(tipFill, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = d(if (highlight == ColorKey.FRAME) 2.6f else 1.75f)
            paint.color = if (highlight == ColorKey.STALLED) palette.stalled else palette.frame
            canvas.drawPath(path, paint)
            if (highlight == ColorKey.FRAME) {
                paint.strokeWidth = d(4.5f)
                paint.color = withAlpha(palette.frame, 0x44)
                canvas.drawPath(path, paint)
            }

            // 4. Concept B Labeled Action Dock below card (dock capsule, glowing Awake, divider, coral Close)
            val colW = d(20f)
            val colGap = d(4f)
            val colCount = 6
            val pillW = (colCount * colW + (colCount - 1) * colGap + d(18f)).coerceAtMost(cardRight - cardLeft)
            val pillLeft = (cardLeft + cardRight - pillW) / 2f
            val pillTop = cardBottom + pillGap
            rect.set(pillLeft, pillTop, pillLeft + pillW, pillTop + pillH)
            paint.style = Paint.Style.FILL
            paint.color = palette.dock
            canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = d(1f)
            paint.color = palette.line
            canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, paint)
            if (highlight == ColorKey.TILE) drawHighlightRect(canvas, rect, pillH / 2f)

            val colsTotalW = colCount * colW + (colCount - 1) * colGap + d(4f)
            var cx = pillLeft + (pillW - colsTotalW) / 2f + colW / 2f
            val iconY = pillTop + pillH * 0.42f
            val labelY = pillTop + pillH * 0.80f
            for (i in 0 until colCount) {
                if (i == 5) {
                    // Subtle vertical divider before Close
                    val divX = cx - colW / 2f - colGap / 2f
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = d(1f)
                    paint.color = palette.line
                    canvas.drawLine(divX, pillTop + d(5f), divX, pillTop + pillH - d(5f), paint)
                    cx += d(4f)
                }
                when (i) {
                    3 -> {
                        // Active Awake pill with accent glow
                        tmpRect.set(cx - d(8f), iconY - d(5.5f), cx + d(8f), iconY + d(5.5f))
                        paint.style = Paint.Style.FILL
                        paint.color = withAlpha(palette.accent, 0x3A)
                        canvas.drawRoundRect(tmpRect, d(5.5f), d(5.5f), paint)
                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = d(1f)
                        paint.color = palette.accent
                        canvas.drawRoundRect(tmpRect, d(5.5f), d(5.5f), paint)
                        paint.style = Paint.Style.FILL
                        paint.color = palette.accent
                        canvas.drawCircle(cx, iconY, d(2.4f), paint)
                        if (highlight == ColorKey.ACCENT) drawHighlightRect(canvas, tmpRect, d(5.5f))
                    }
                    5 -> {
                        // Coral Close circular badge
                        paint.style = Paint.Style.FILL
                        paint.color = blend(palette.dock, palette.close, 0.24f)
                        canvas.drawCircle(cx, iconY, d(6f), paint)
                        paint.style = Paint.Style.STROKE
                        paint.strokeWidth = d(1.4f)
                        paint.color = palette.close
                        val s = d(2.8f)
                        canvas.drawLine(cx - s, iconY - s, cx + s, iconY + s, paint)
                        canvas.drawLine(cx + s, iconY - s, cx - s, iconY + s, paint)
                        if (highlight == ColorKey.CLOSE) drawHighlightCircle(canvas, cx, iconY, d(8f))
                    }
                    else -> {
                        paint.style = Paint.Style.FILL
                        paint.color = palette.text
                        canvas.drawCircle(cx, iconY, d(2.6f), paint)
                        if (highlight == ColorKey.TEXT && i == 0) drawHighlightCircle(canvas, cx, iconY, d(6.5f))
                    }
                }
                // Mini label bar under each dock icon
                paint.style = Paint.Style.FILL
                paint.color = if (i == 3) palette.accent else withAlpha(palette.text, 0xAA)
                tmpRect.set(cx - d(5.5f), labelY - d(1f), cx + d(5.5f), labelY + d(1f))
                canvas.drawRoundRect(tmpRect, d(1f), d(1f), paint)
                cx += colW + colGap
            }

            // 5. Sidebar "+" button (tile + dashed accent rim + text "+")
            val plusR = d(10f)
            paint.style = Paint.Style.FILL
            paint.color = palette.tile
            canvas.drawCircle(barCx, plusY, plusR, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = d(1.3f)
            paint.pathEffect = dashEffect
            paint.color = palette.accent
            canvas.drawCircle(barCx, plusY, plusR, paint)
            paint.pathEffect = null
            paint.color = palette.text
            paint.strokeWidth = d(1.5f)
            val ps = d(3.8f)
            canvas.drawLine(barCx - ps, plusY, barCx + ps, plusY, paint)
            canvas.drawLine(barCx, plusY - ps, barCx, plusY + ps, paint)
            if (highlight == ColorKey.ACCENT || highlight == ColorKey.TILE) {
                drawHighlightCircle(canvas, barCx, plusY, plusR + d(2.5f))
            }

            // 6. Sidebar app rings (Live, 30 fps cap, Asleep/Stalled)
            val ringR = when (look.iconSize) {
                IconSize.S -> d(9.5f)
                IconSize.M -> d(11f)
                IconSize.L -> d(12.2f)
            }
            captionLabels[0] = if (look.showFps) "60" else if (look.names) "App" else ""
            captionLabels[1] = if (look.showFps) "30" else if (look.names) "Game" else ""
            captionLabels[2] = if (highlight == ColorKey.STALLED) "!" else "zzz"
            rings.forEachIndexed { index, state ->
                val y = ringYs[index]
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = d(2.1f)
                if (state.kind == RingKind.ASLEEP) {
                    paint.pathEffect = dashEffect
                    paint.color = palette.asleep
                    canvas.drawCircle(barCx, y, ringR, paint)
                    paint.pathEffect = null
                } else {
                    paint.pathEffect = null
                    paint.color = palette.track
                    canvas.drawCircle(barCx, y, ringR, paint)
                    paint.color = palette.ring(state.kind)
                    canvas.drawArc(
                        barCx - ringR, y - ringR, barCx + ringR, y + ringR,
                        -90f, 360f * LookRules.fill(state, look), false, paint
                    )
                }
                // Inner icon circle
                paint.style = Paint.Style.FILL
                paint.color = palette.tile
                canvas.drawCircle(barCx, y, ringR - d(3.2f), paint)
                paint.color = palette.text
                canvas.drawCircle(barCx, y, d(2.8f), paint)

                // Caption under ring
                val cap = captionLabels[index]
                if (cap.isNotEmpty()) {
                    textPaint.textSize = d(6.8f)
                    textPaint.color = palette.text
                    canvas.drawText(cap, barCx, y + ringR + d(7f), textPaint)
                }

                // Highlight specific status ring when editing it
                val match = (highlight == ColorKey.LIVE && index == 0) ||
                    (highlight == ColorKey.CAPPED && index == 1) ||
                    (highlight == ColorKey.ASLEEP && index == 2) ||
                    (highlight == ColorKey.STALLED && index == 2) ||
                    (highlight == ColorKey.TEXT && index == 0)
                if (match) drawHighlightCircle(canvas, barCx, y, ringR + d(3f))
            }

            // 7. Edge handle on the far right
            handle.draw(canvas)

            // 8. Live editing badge when a color picker dialog is open
            highlight?.let { key ->
                val label = context.getString(R.string.look_preview_editing, colorLabel(key))
                textPaint.textSize = d(9.5f)
                val tw = textPaint.measureText(label)
                val bx = cardLeft + d(8f)
                val by = cardTop + d(8f)
                tmpRect.set(bx, by, bx + tw + d(14f), by + d(18f))
                paint.style = Paint.Style.FILL
                paint.color = 0xD9111417.toInt()
                canvas.drawRoundRect(tmpRect, d(9f), d(9f), paint)
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = d(1f)
                paint.color = palette.of(key)
                canvas.drawRoundRect(tmpRect, d(9f), d(9f), paint)
                textPaint.color = 0xFFFFFFFF.toInt()
                canvas.drawText(label, tmpRect.centerX(), tmpRect.centerY() + d(3.2f), textPaint)
            }
        }

        private fun highlightColor(): Int =
            if (luminance(palette.wall) > 0.55f) 0xE6111417.toInt() else 0xE6FFFFFF.toInt()

        private fun drawHighlightRect(canvas: Canvas, r: RectF, radius: Float) {
            paint.style = Paint.Style.STROKE
            paint.pathEffect = null
            paint.strokeWidth = d(2f)
            paint.color = highlightColor()
            tmpRect.set(r.left - d(2f), r.top - d(2f), r.right + d(2f), r.bottom + d(2f))
            canvas.drawRoundRect(tmpRect, radius + d(2f), radius + d(2f), paint)
        }

        private fun drawHighlightCircle(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
            paint.style = Paint.Style.STROKE
            paint.pathEffect = null
            paint.strokeWidth = d(2f)
            paint.color = highlightColor()
            canvas.drawCircle(cx, cy, radius, paint)
        }

        private fun colorLabel(key: ColorKey): String = when (key) {
            ColorKey.FRAME -> context.getString(R.string.look_color_frame)
            ColorKey.BAR -> context.getString(R.string.look_color_bar)
            ColorKey.ACCENT -> context.getString(R.string.look_color_accent)
            ColorKey.TILE -> context.getString(R.string.look_color_tile)
            ColorKey.TEXT -> context.getString(R.string.look_color_text)
            ColorKey.CLOSE -> context.getString(R.string.look_color_close)
            ColorKey.LIVE -> context.getString(R.string.look_color_live)
            ColorKey.CAPPED -> context.getString(R.string.look_color_capped)
            ColorKey.ASLEEP -> context.getString(R.string.look_color_asleep)
            ColorKey.STALLED -> context.getString(R.string.look_color_stalled)
        }

        private fun d(dp: Float): Float = dp * density
    }

    companion object {
        private const val KEY_COLORS_OPEN = "colorsOpen"
        private val OVERLAY_COLOR_KEYS = listOf(
            ColorKey.FRAME, ColorKey.BAR, ColorKey.ACCENT, ColorKey.TILE, ColorKey.TEXT, ColorKey.CLOSE
        )
        private val STATUS_COLOR_KEYS = listOf(
            ColorKey.LIVE, ColorKey.CAPPED, ColorKey.ASLEEP, ColorKey.STALLED
        )
        private val PRESET_COLORS = intArrayOf(
            0xFF000000.toInt(), 0xFF121417.toInt(), 0xFF2B2F36.toInt(), 0xFF697386.toInt(),
            0xFF9BA3AF.toInt(), 0xFFE6E8EC.toInt(), 0xFFFFFFFF.toInt(),
            0xFF3D7EFF.toInt(), 0xFF46B8D8.toInt(), 0xFF42A879.toInt(), 0xFFB3C947.toInt(),
            0xFFFFC247.toInt(), 0xFFFF8B45.toInt(), 0xFFE35A59.toInt(), 0xFFC05CC7.toInt()
        )
    }
}

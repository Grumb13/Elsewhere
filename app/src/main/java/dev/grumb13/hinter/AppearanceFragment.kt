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

private const val PIN_PREVIEW_MIN_HEIGHT_DP = 520
private const val PREVIEW_PAD_H_DP = 18
private const val PREVIEW_PAD_BOTTOM_DP = 12
private const val PREVIEW_HEIGHT_DP = 164
private const val PREVIEW_BOTTOM_GAP_DP = 16
private const val SIDEBAR_HEIGHT_MIN_PCT = 10
private const val SIDEBAR_HEIGHT_MAX_PCT = 85
private const val SCRIM_LOW_PCT = 35
private const val SCRIM_MEDIUM_PCT = 50
private const val SCRIM_HIGH_PCT = 65
private const val SCRIM_MAX_PCT = 80
private const val ROW_PAD_H_DP = 16
private const val ROW_PAD_V_DP = 10
private const val ROW_MIN_HEIGHT_DP = 64
private const val FOLD_CHEVRON_SP = 18f
private const val FOLD_CHEVRON_GAP_DP = 12
private const val STATUS_TITLE_SP = 12f
private const val STATUS_TITLE_LETTER_SPACING = 0.08f
private const val STATUS_TITLE_PAD_TOP_DP = 12
private const val STATUS_TITLE_PAD_BOTTOM_DP = 4
private const val DOT_RADIUS_DP = 8
private const val DOT_OUTLINE_ALPHA = 115
private const val SWATCH_WIDTH_DP = 44
private const val SWATCH_HEIGHT_DP = 34
private const val SWATCH_GAP_DP = 12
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
private const val DISABLED_ROW_ALPHA = 0.42f
private const val SWATCH_CORNER_RADIUS_DP = 12
private const val DOT_STEP_FACTOR = 2.5f
private const val RING_DASH_LEN_DP = 2.6f
private const val RING_COUNT = 3
private const val DEMO_RING_FPS = 60
private const val CAPPED_RING_FILL = 0.5f
private const val CAPPED_RING_FPS = 30
private const val HANDLE_MIN_THICK_DP = 6f
private const val HANDLE_MAX_THICK_DP = 14f
private const val HANDLE_INSET_DP = 28f
private const val PREVIEW_OUTER_RADIUS_DP = 20f
private const val ACCENT_BLOB_ALPHA = 0x26
private const val ACCENT_BLOB_X_FRACTION = 0.25f
private const val ACCENT_BLOB_Y_FRACTION = 0.3f
private const val ACCENT_BLOB_RADIUS_DP = 46f
private const val LIVE_BLOB_ALPHA = 0x1E
private const val LIVE_BLOB_POS_FRACTION = 0.72f
private const val LIVE_BLOB_RADIUS_DP = 52f
private const val ALPHA_SHIFT_BITS = 24
private const val SCRIM_PREVIEW_FACTOR = 0.55f
private const val SCRIM_PREVIEW_MAX_ALPHA = 170
private const val SIDEBAR_BAR_WIDTH_DP = 44f
private const val SIDEBAR_BAR_END_GAP_DP = 8f
private const val PREVIEW_INSET_DP = 12f
private const val TIP_LENGTH_DP = 6f
private const val TIP_CARD_GAP_DP = 4f
private const val CARD_MIN_WIDTH_DP = 120f
private const val DOCK_PILL_HEIGHT_DP = 24f
private const val DOCK_PILL_GAP_DP = 6f
private const val CARD_RADIUS_SCALE = 0.65f
private const val CARD_MIN_RADIUS_DP = 6f
private const val PLUS_TOP_OFFSET_DP = 16f
private const val PREVIEW_RING0_OFFSET_DP = 46f
private const val PREVIEW_RING1_OFFSET_DP = 81f
private const val PREVIEW_RING2_OFFSET_DP = 115f
private const val BAR_RADIUS_SCALE = 0.6f
private const val BAR_MIN_RADIUS_DP = 5f
private const val SKELETON_TITLE_ALPHA = 0x18
private const val CARD_PAD_DP = 12f
private const val CARD_INSET_TOTAL_DP = 24f
private const val SKELETON_MIN_WIDTH_DP = 40f
private const val SKELETON_TITLE_WIDTH_FRACTION = 0.55f
private const val SKELETON_TITLE_HEIGHT_DP = 8f
private const val SKELETON_BAR_RADIUS_DP = 4f
private const val SKELETON_BODY_ALPHA = 0x10
private const val SKELETON_BODY_TOP_DP = 14f
private const val SKELETON_BODY_BOTTOM_DP = 46f
private const val SKELETON_BODY_RADIUS_DP = 8f
private const val SKELETON_FOOTER_TOP_DP = 52f
private const val SKELETON_FOOTER_WIDTH_FRACTION = 0.72f
private const val SKELETON_FOOTER_BOTTOM_DP = 60f
private const val PANEL_LABEL_TEXT_DP = 8.5f
private const val PANEL_LABEL_ALPHA = 0xCC
private const val PANEL_LABEL_BOTTOM_DP = 10f
private const val TIP_EDGE_INSET_DP = 8f
private const val TIP_HALF_HEIGHT_DP = 7f
private const val ARC_TOP_RIGHT_START_DEG = 270f
private const val ARC_SWEEP_DEG = 90f
private const val ARC_BOTTOM_RIGHT_START_DEG = 90f
private const val ARC_BOTTOM_LEFT_START_DEG = 180f
private const val FRAME_STROKE_ACTIVE_DP = 2.6f
private const val FRAME_STROKE_IDLE_DP = 1.75f
private const val FRAME_GLOW_STROKE_DP = 4.5f
private const val FRAME_GLOW_ALPHA = 0x44
private const val DOCK_COLUMN_WIDTH_DP = 20f
private const val DOCK_COLUMN_GAP_DP = 4f
private const val DOCK_COLUMN_COUNT = 6
private const val DOCK_PILL_EXTRA_PAD_DP = 18f
private const val DOCK_COLUMNS_PAD_DP = 4f
private const val DOCK_ICON_Y_FRACTION = 0.42f
private const val DOCK_LABEL_Y_FRACTION = 0.80f
private const val DOCK_CLOSE_INDEX = 5
private const val DOCK_DIVIDER_PAD_V_DP = 5f
private const val DOCK_DIVIDER_GAP_DP = 4f
private const val DOCK_AWAKE_INDEX = 3
private const val AWAKE_PILL_HALF_WIDTH_DP = 8f
private const val AWAKE_PILL_HALF_HEIGHT_DP = 5.5f
private const val AWAKE_GLOW_ALPHA = 0x3A
private const val AWAKE_PILL_RADIUS_DP = 5.5f
private const val AWAKE_DOT_RADIUS_DP = 2.4f
private const val CLOSE_BADGE_TINT_FRACTION = 0.24f
private const val CLOSE_BADGE_RADIUS_DP = 6f
private const val CLOSE_CROSS_STROKE_DP = 1.4f
private const val CLOSE_CROSS_HALF_DP = 2.8f
private const val CLOSE_HIGHLIGHT_RADIUS_DP = 8f
private const val DOCK_DOT_RADIUS_DP = 2.6f
private const val TEXT_HIGHLIGHT_RADIUS_DP = 6.5f
private const val DOCK_LABEL_ALPHA = 0xAA
private const val DOCK_LABEL_HALF_WIDTH_DP = 5.5f
private const val PLUS_BUTTON_RADIUS_DP = 10f
private const val PLUS_RING_STROKE_DP = 1.3f
private const val PLUS_SIGN_STROKE_DP = 1.5f
private const val PLUS_SIGN_HALF_DP = 3.8f
private const val PLUS_HIGHLIGHT_EXTRA_DP = 2.5f
private const val RING_RADIUS_SMALL_DP = 9.5f
private const val RING_RADIUS_MEDIUM_DP = 11f
private const val RING_RADIUS_LARGE_DP = 12.2f
private const val RING_STROKE_WIDTH_DP = 2.1f
private const val RING_ARC_START_DEG = 90f
private const val FULL_CIRCLE_DEG = 360f
private const val RING_INNER_INSET_DP = 3.2f
private const val RING_ICON_DOT_RADIUS_DP = 2.8f
private const val RING_CAPTION_TEXT_DP = 6.8f
private const val RING_CAPTION_GAP_DP = 7f
private const val RING_HIGHLIGHT_EXTRA_DP = 3f
private const val EDIT_BADGE_TEXT_DP = 9.5f
private const val EDIT_BADGE_INSET_DP = 8f
private const val EDIT_BADGE_PAD_W_DP = 14f
private const val EDIT_BADGE_HEIGHT_DP = 18f
private const val EDIT_BADGE_RADIUS_DP = 9f
private const val EDIT_BADGE_TEXT_BASELINE_DP = 3.2f
private const val LIGHT_WALL_LUMINANCE = 0.55f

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
        pinPreview = context.resources.configuration.screenHeightDp >= PIN_PREVIEW_MIN_HEIGHT_DP
        if (pinPreview) {
            val previewWrap = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(PREVIEW_PAD_H_DP), 0, dp(PREVIEW_PAD_H_DP), dp(PREVIEW_PAD_BOTTOM_DP))
            }
            val previewView = LookPreviewView(context).also {
                preview = it
                it.update(look, palette, previewHighlight)
            }
            previewWrap.addView(
                previewView,
                LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(PREVIEW_HEIGHT_DP))
            )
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
        val centre = if (
            isLandscape() && !prefs.sidebarCentreLand.isNaN()
        ) prefs.sidebarCentreLand else prefs.sidebarCentre
        return SidebarSettings.centreToPercent(centre).roundToInt()
    }

    override fun buildRows() {
        val content = this.content ?: return
        colorRows.clear()
        if (!pinPreview) {
            val previewView = LookPreviewView(requireContext())
            preview = previewView
            previewView.update(look, palette, previewHighlight)
            content.addView(previewView, LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, dp(PREVIEW_HEIGHT_DP)
            ).apply {
                bottomMargin = dp(PREVIEW_BOTTOM_GAP_DP)
            })
        } else {
            preview?.update(look, palette, previewHighlight)
        }
        buildThemeRows()
        buildSidebarRows()
        buildPlaceRows()
        buildHandleRows()
        buildMotionRows()
    }

    private fun buildThemeRows() {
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
        choice(
            themeSection,
            RowText(getString(R.string.look_theme), getString(R.string.look_theme_desc)),
            Choices(
                themes.map { it.second },
                themes.indexOfFirst { it.first == look.theme }.coerceAtLeast(0),
                themes.map { (theme, name) -> withDots(name, theme) }
            )
        ) { i ->
            look.copy(theme = themes[i].first)
        }
        choice(
            themeSection,
            RowText(getString(R.string.look_corners), getString(R.string.look_corners_desc)),
            Choices(
                listOf(getString(R.string.look_round), getString(R.string.look_soft), getString(R.string.look_sharp)),
                Corners.entries.indexOf(look.corners)
            )
        ) { i -> look.copy(corners = Corners.entries[i]) }
        buildColors(themeSection)
    }

    private fun buildSidebarRows() {
        val sidebar = addSection(getString(R.string.look_section_sidebar))
        choice(
            sidebar,
            RowText(getString(R.string.look_icon_size), getString(R.string.look_icon_size_desc)),
            Choices(
                listOf(
                    getString(R.string.size_small_short),
                    getString(R.string.size_medium_short),
                    getString(R.string.size_large_short)
                ),
                IconSize.entries.indexOf(look.iconSize)
            )
        ) { i ->
            look.copy(iconSize = IconSize.entries[i])
        }
        slider(
            sidebar,
            RowText(getString(R.string.look_transparency), getString(R.string.look_transparency_desc)),
            SliderRange(0, LookSettings.SEE_THROUGH_MAX, look.seeThrough),
            { getString(R.string.unit_percent, it) }
        ) { n ->
            look.copy(seeThrough = n)
        }
        switch(sidebar, getString(R.string.look_fps_display), getString(R.string.look_fps_display_desc), look.showFps) {
            look.withFpsDisplay(it)
        }
        switch(sidebar, getString(R.string.look_fps_ring), getString(R.string.look_fps_ring_desc), look.ringFps) {
            look.copy(ringFps = it)
        }
        appNamesRow = switch(
            sidebar, getString(R.string.look_app_names), getString(R.string.look_app_names_desc), look.names
        ) {
            look.copy(names = it)
        }
    }

    private fun buildPlaceRows() {
        val place = addSection(getString(R.string.look_section_place))
        edgeRow = pickRow(
            place,
            RowText(getString(R.string.main_sidebar_edge), getString(R.string.look_sidebar_edge_desc)),
            Choices(
                listOf(getString(R.string.main_sidebar_left), getString(R.string.main_sidebar_right)),
                if (prefs.sidebarOnRight) 1 else 0
            )
        ) { i ->
            prefs.sidebarOnRight = i == 1
            ExtendService.instance?.controller?.onSidebarSettingsChanged(true)
        }
        heightRow = sliderRow(
            place,
            RowText(getString(R.string.main_sidebar_height), getString(R.string.main_sidebar_height_desc)),
            SliderRange(SIDEBAR_HEIGHT_MIN_PCT, SIDEBAR_HEIGHT_MAX_PCT, currentSidebarPercent()),
            { getString(R.string.unit_percent, it) }
        ) { n, done ->
            val fraction = SidebarSettings.percentToCentre(n.toFloat())
            if (isLandscape()) prefs.sidebarCentreLand = fraction else prefs.sidebarCentre = fraction
            ExtendService.instance?.controller?.onSidebarSettingsChanged(done)
        }
        switch(place, getString(R.string.look_lock), getString(R.string.look_lock_desc), look.lock) {
            look.copy(lock = it)
        }
    }

    private fun buildHandleRows() {
        val handle = addSection(getString(R.string.look_section_handle))
        slider(
            handle,
            RowText(getString(R.string.look_handle_length), getString(R.string.look_handle_length_desc)),
            SliderRange(LookSettings.LEN_MIN, LookSettings.LEN_MAX, look.handleLenDp),
            { getString(R.string.unit_dp, it) }
        ) { n ->
            look.copy(handleLenDp = n)
        }
        slider(
            handle,
            RowText(getString(R.string.look_handle_thickness), getString(R.string.look_handle_thickness_desc)),
            SliderRange(LookSettings.THICK_MIN, LookSettings.THICK_MAX, look.handleThickDp),
            { getString(R.string.unit_dp, it) }
        ) { n ->
            look.copy(handleThickDp = n)
        }
        choice(
            handle,
            RowText(getString(R.string.look_stripe_show), getString(R.string.look_stripe_show_desc)),
            Choices(
                listOf(
                    getString(R.string.look_stripe_off),
                    getString(R.string.look_stripe_running),
                    getString(R.string.look_stripe_always)
                ),
                StripeShow.entries.indexOf(look.stripeShow)
            )
        ) { i -> look.copy(stripeShow = StripeShow.entries[i]) }
        stripeColorRow = choice(
            handle,
            RowText(getString(R.string.look_stripe_color), getString(R.string.look_stripe_color_desc)),
            Choices(
                listOf(
                    getString(R.string.look_stripe_status),
                    getString(R.string.look_stripe_fps),
                    getString(R.string.look_stripe_app),
                    getString(R.string.look_stripe_fixed)
                ),
                StripeColor.entries.indexOf(look.stripeColor)
            )
        ) { i -> look.copy(stripeColor = StripeColor.entries[i]) }
        stripeStyleRow = choice(
            handle,
            RowText(getString(R.string.look_stripe_style), getString(R.string.look_stripe_style_desc)),
            Choices(
                listOf(getString(R.string.look_per_app), getString(R.string.look_one), getString(R.string.look_dots)),
                StripeStyle.entries.indexOf(look.stripeStyle)
            )
        ) { i -> look.copy(stripeStyle = StripeStyle.entries[i]) }
        refreshDependentRows()
        switch(handle, getString(R.string.look_dim), getString(R.string.look_dim_desc), look.dim) {
            look.copy(dim = it)
        }
    }

    private fun buildMotionRows() {
        val panel = addSection(getString(R.string.look_section_motion))
        choice(
            panel,
            RowText(getString(R.string.look_backdrop), getString(R.string.look_backdrop_desc)),
            Choices(
                listOf(
                    getString(R.string.look_theme_default)
                ) + listOf(
                    0, SCRIM_LOW_PCT, SCRIM_MEDIUM_PCT, SCRIM_HIGH_PCT, SCRIM_MAX_PCT
                ).map { getString(R.string.unit_percent, it) },
                listOf(
                    -1, 0, SCRIM_LOW_PCT, SCRIM_MEDIUM_PCT, SCRIM_HIGH_PCT, SCRIM_MAX_PCT
                ).indexOf(look.scrimPercent).coerceAtLeast(0)
            )
        ) { i ->
            look.copy(scrimPercent = listOf(-1, 0, SCRIM_LOW_PCT, SCRIM_MEDIUM_PCT, SCRIM_HIGH_PCT, SCRIM_MAX_PCT)[i])
        }
        choice(
            panel,
            RowText(getString(R.string.look_animation), getString(R.string.look_animation_desc)),
            Choices(
                listOf(
                    getString(R.string.look_calm),
                    getString(R.string.look_normal),
                    getString(R.string.look_fast),
                    getString(R.string.look_off)
                ),
                AnimSpeed.entries.indexOf(look.anim)
            )
        ) { i -> look.copy(anim = AnimSpeed.entries[i]) }
    }

    /** 1.6.7: every colour, folded to one line until it is tapped. */
    private fun buildColors(section: LinearLayout) {
        val colorsBody = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (colorsOpen) View.VISIBLE else View.GONE
        }
        val allKeys = OVERLAY_COLOR_KEYS + STATUS_COLOR_KEYS
        val foldSummary = {
            if (colorsOpen) getString(R.string.look_colors_open) else resources.getQuantityString(
                R.plurals.look_colors_closed, allKeys.size, allKeys.size
            )
        }
        val foldRow = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(ROW_PAD_H_DP), dp(ROW_PAD_V_DP), dp(ROW_PAD_H_DP), dp(ROW_PAD_V_DP))
            minimumHeight = dp(ROW_MIN_HEIGHT_DP)
            isClickable = true
            isFocusable = true
            background = selectableItemBackground()
        }
        val foldText = textColumn(getString(R.string.look_colors_title), foldSummary())
        foldRow.addView(foldText, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        val chevron = TextView(requireContext()).apply {
            text = if (colorsOpen) "\u25B4" else "\u25BE"
            textSize = FOLD_CHEVRON_SP
            setTextColor(themeColor(android.R.attr.textColorSecondary))
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        foldRow.addView(
            chevron,
            LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(FOLD_CHEVRON_GAP_DP)
            }
        )
        foldRow.setOnClickListener {
            colorsOpen = !colorsOpen
            (foldText.getChildAt(1) as? TextView)?.text = foldSummary()
            chevron.text = if (colorsOpen) "\u25B4" else "\u25BE"
            animateFold()
            colorsBody.visibility = if (colorsOpen) View.VISIBLE else View.GONE
        }
        section.addView(foldRow, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        section.addView(colorsBody, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addColorRows(colorsBody)
    }

    /** All overlay colours, then the status title, then the status colours. */
    private fun addColorRows(body: LinearLayout) {
        OVERLAY_COLOR_KEYS.forEach { key ->
            colorRow(
                body, key,
                RowText(colorName(key), colorSummary(key)), palette.of(key)
            ) { showColorPicker(key) }
        }
        body.addView(TextView(requireContext()).apply {
            text = getString(R.string.look_section_status_colors)
            textSize = STATUS_TITLE_SP
            isAllCaps = true
            letterSpacing = STATUS_TITLE_LETTER_SPACING
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(themeColor(android.R.attr.textColorSecondary))
            setPadding(dp(ROW_PAD_H_DP), dp(STATUS_TITLE_PAD_TOP_DP), dp(ROW_PAD_H_DP), dp(STATUS_TITLE_PAD_BOTTOM_DP))
        })
        STATUS_COLOR_KEYS.forEach { key ->
            colorRow(
                body, key,
                RowText(colorName(key), colorSummary(key)), palette.of(key)
            ) { showColorPicker(key) }
        }
    }

    /** [name] with the theme's own bar, tile and accent colours as dots after it. */
    private fun withDots(name: String, theme: LookTheme): CharSequence {
        val p = LookAndroid.palette(requireContext(), LookSettings(theme = theme))
        val dots = DotsSpan(intArrayOf(p.barFill, p.tile, p.accent), dp(DOT_RADIUS_DP).toFloat(), dp(1).toFloat(),
            withAlpha(themeColor(android.R.attr.textColorPrimary), DOT_OUTLINE_ALPHA))
        // The span stands in for one space, so TalkBack still reads only the name.
        return SpannableString("$name  ").apply {
            setSpan(dots, name.length + 1, name.length + 2, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    private fun colorRow(
        section: LinearLayout, key: ColorKey, rowText: RowText, color: Int, action: () -> Unit
    ) {
        val row = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(ROW_PAD_H_DP), dp(ROW_PAD_V_DP), dp(ROW_PAD_H_DP), dp(ROW_PAD_V_DP))
            minimumHeight = dp(ROW_MIN_HEIGHT_DP)
            isClickable = true
            isFocusable = true
            background = selectableItemBackground()
            contentDescription = getString(R.string.look_change_color, rowText.title, hex(color))
            setOnClickListener { action() }
        }
        row.addView(
            textColumn(rowText.title, rowText.summary),
            LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        )
        val swatch = View(requireContext()).apply {
            background = colorSwatch(color)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        row.addView(swatch, LinearLayout.LayoutParams(
            dp(SWATCH_WIDTH_DP), dp(SWATCH_HEIGHT_DP)
        ).apply { marginStart = dp(SWATCH_GAP_DP) })
        colorRows[key] = row to swatch
        section.addView(row, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    private fun showColorPicker(key: ColorKey) {
        val pick = ColorPick(look.colors[key] ?: palette.of(key))
        previewColor(key, pick.color)
        val dialogBody = ScrollView(requireContext()).apply {
            addView(
                pickerPanel(key, pick), FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            )
        }
        activeDialog?.dismiss()
        var dialog: androidx.appcompat.app.AlertDialog? = null
        dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(titleFor(key))
            .setView(dialogBody)
            .setNegativeButton(R.string.action_cancel, null)
            .setNeutralButton(R.string.look_use_theme) { _, _ -> saveColors(look.colors - key) }
            .setPositiveButton(R.string.action_apply) { _, _ -> saveColors(look.colors + (key to pick.color)) }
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

    private fun saveColors(colors: Map<ColorKey, Int>) {
        if (!isAdded || view == null) return
        look = look.copy(colors = colors)
        saveLook()
    }

    private fun previewColor(key: ColorKey, color: Int) {
        val tempLook = look.copy(colors = look.colors + (key to color))
        val tempPalette = LookAndroid.palette(requireContext(), tempLook)
        previewHighlight = key
        preview?.update(tempLook, tempPalette, key)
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

    private fun pickerPanel(key: ColorKey, pick: ColorPick): LinearLayout {
        val panel = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(PICKER_PAD_H_DP), dp(PICKER_PAD_TOP_DP), dp(PICKER_PAD_H_DP), dp(PICKER_PAD_BOTTOM_DP))
        }
        val desc = TextView(requireContext()).apply {
            text = colorSummary(key)
            textSize = PICKER_DESC_SP
            setTextColor(themeColor(android.R.attr.textColorSecondary))
            setPadding(0, 0, 0, dp(PICKER_DESC_BOTTOM_DP))
        }
        panel.addView(desc)
        val sample = View(requireContext()).apply { background = colorSwatch(pick.color) }
        val showPick = {
            sample.background = colorSwatch(pick.color)
            previewColor(key, pick.color)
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
        row.alpha = if (enabled) 1f else DISABLED_ROW_ALPHA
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
        private val dashEffect = DashPathEffect(floatArrayOf(d(RING_DASH_LEN_DP), d(RING_DASH_LEN_DP)), 0f)
        private val rect = RectF()
        private val tmpRect = RectF()
        private val path = Path()
        private val tipFill = Path()
        // Where the scene's parts go; set by measureScene before each drawing.
        private val bar = RectF()
        private val pill = RectF()
        private var barCx = 0f
        private var plusY = 0f
        private var cardLeft = 0f
        private var cardTop = 0f
        private var cardRight = 0f
        private var cardBottom = 0f
        private var cardR = 0f
        private val ringYs = FloatArray(RING_COUNT)
        private val captionLabels = arrayOf("", "", "")
        private val baseRings = listOf(
            RingState(RingKind.SHOWN, 1f, DEMO_RING_FPS, false),
            RingState(RingKind.CAPPED, CAPPED_RING_FILL, CAPPED_RING_FPS, false),
            RingState(RingKind.ASLEEP, 1f, null, false)
        )
        private val stalledRings = listOf(
            RingState(RingKind.SHOWN, 1f, DEMO_RING_FPS, false),
            RingState(RingKind.CAPPED, CAPPED_RING_FILL, CAPPED_RING_FPS, false),
            RingState(RingKind.STALLED, 1f, 0, false)
        )

        init {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            val hw = d(look.handleThickDp.toFloat()).toInt().coerceIn(
                d(HANDLE_MIN_THICK_DP).toInt(), d(HANDLE_MAX_THICK_DP).toInt()
            )
            handle.setBounds(w - hw, d(HANDLE_INSET_DP).toInt(), w, h - d(HANDLE_INSET_DP).toInt())
        }

        fun update(s: LookSettings, p: Palette, highlightKey: ColorKey? = null) {
            look = s
            palette = p
            highlight = highlightKey
            val rings = if (highlightKey == ColorKey.STALLED) stalledRings else baseRings
            handle.setLook(p.barFill, s.corners.handleDp)
            if (width > 0 && height > 0) {
                val hw = d(s.handleThickDp.toFloat()).toInt().coerceIn(
                    d(HANDLE_MIN_THICK_DP).toInt(), d(HANDLE_MAX_THICK_DP).toInt()
                )
                handle.setBounds(width - hw, d(HANDLE_INSET_DP).toInt(), width, height - d(HANDLE_INSET_DP).toInt())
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
            measureScene(w, h)
            drawWallpaper(canvas, w, h)
            drawBar(canvas)
            drawCard(canvas)
            drawCardOutline(canvas)
            drawDockPill(canvas)
            drawDockItems(canvas)
            drawPlus(canvas)
            drawRings(canvas)
            // 7. Edge handle on the far right
            handle.draw(canvas)
            highlight?.let { drawEditBadge(canvas, it) }
        }

        /** 1. Wallpaper base + subtle grid pattern + backdrop scrim. */
        private fun drawWallpaper(canvas: Canvas, w: Float, h: Float) {
            val outerR = d(PREVIEW_OUTER_RADIUS_DP)
            rect.set(0f, 0f, w, h)
            paint.style = Paint.Style.FILL
            paint.pathEffect = null
            paint.color = palette.wall
            canvas.drawRoundRect(rect, outerR, outerR, paint)
            // Soft wallpaper accent blob so transparency & scrim darkness read clearly
            paint.color = withAlpha(palette.accent, ACCENT_BLOB_ALPHA)
            canvas.drawCircle(w * ACCENT_BLOB_X_FRACTION, h * ACCENT_BLOB_Y_FRACTION, d(ACCENT_BLOB_RADIUS_DP), paint)
            paint.color = withAlpha(palette.live, LIVE_BLOB_ALPHA)
            canvas.drawCircle(w * LIVE_BLOB_POS_FRACTION, h * LIVE_BLOB_POS_FRACTION, d(LIVE_BLOB_RADIUS_DP), paint)
            // Scrim darkness preview (scaled down gently so the scene stays readable)
            val scrimAlpha = ((palette.scrim ushr ALPHA_SHIFT_BITS) * SCRIM_PREVIEW_FACTOR)
                .roundToInt().coerceIn(0, SCRIM_PREVIEW_MAX_ALPHA)
            paint.color = withAlpha(palette.scrim, scrimAlpha)
            canvas.drawRoundRect(rect, outerR, outerR, paint)
        }

        /** Where everything in the scene goes, for a view of [w] x [h]. */
        private fun measureScene(w: Float, h: Float) {
            val handleW = d(look.handleThickDp.toFloat()).coerceIn(d(HANDLE_MIN_THICK_DP), d(HANDLE_MAX_THICK_DP))
            val inset = d(PREVIEW_INSET_DP)
            val barRight = w - handleW - d(SIDEBAR_BAR_END_GAP_DP)
            bar.set(barRight - d(SIDEBAR_BAR_WIDTH_DP), inset, barRight, h - inset)
            barCx = (bar.left + bar.right) / 2f

            cardLeft = inset
            cardTop = inset
            cardRight = (bar.left - d(TIP_LENGTH_DP) - d(TIP_CARD_GAP_DP))
                .coerceAtLeast(cardLeft + d(CARD_MIN_WIDTH_DP))
            val pillH = d(DOCK_PILL_HEIGHT_DP)
            val pillGap = d(DOCK_PILL_GAP_DP)
            cardBottom = h - inset - pillH - pillGap
            cardR = d((look.corners.cardDp * CARD_RADIUS_SCALE).coerceAtLeast(CARD_MIN_RADIUS_DP))

            val pillW = (
                DOCK_COLUMN_COUNT * d(DOCK_COLUMN_WIDTH_DP) +
                    (DOCK_COLUMN_COUNT - 1) * d(DOCK_COLUMN_GAP_DP) + d(DOCK_PILL_EXTRA_PAD_DP)
            ).coerceAtMost(cardRight - cardLeft)
            val pillLeft = (cardLeft + cardRight - pillW) / 2f
            val pillTop = cardBottom + pillGap
            pill.set(pillLeft, pillTop, pillLeft + pillW, pillTop + pillH)

            // Sidebar item centers: +, App 1 (active), App 2 (30 fps), App 3 (asleep/stalled)
            plusY = bar.top + d(PLUS_TOP_OFFSET_DP)
            ringYs[0] = bar.top + d(PREVIEW_RING0_OFFSET_DP)
            ringYs[1] = bar.top + d(PREVIEW_RING1_OFFSET_DP)
            ringYs[2] = bar.top + d(PREVIEW_RING2_OFFSET_DP)
        }

        /** 2. Sidebar dock background (ColorKey.BAR + transparency). */
        private fun drawBar(canvas: Canvas) {
            rect.set(bar)
            paint.style = Paint.Style.FILL
            paint.color = palette.barFill
            val barR = d((look.corners.barDp * BAR_RADIUS_SCALE).coerceAtLeast(BAR_MIN_RADIUS_DP))
            canvas.drawRoundRect(rect, barR, barR, paint)
            if (highlight == ColorKey.BAR) drawHighlightRect(canvas, rect, barR)
        }

        /** 3. Open panel card with a mini app skeleton and its label. */
        private fun drawCard(canvas: Canvas) {
            rect.set(cardLeft, cardTop, cardRight, cardBottom)
            paint.style = Paint.Style.FILL
            paint.color = palette.card
            canvas.drawRoundRect(rect, cardR, cardR, paint)

            // Subtle mini app skeleton inside the card
            paint.color = withAlpha(palette.cardText, SKELETON_TITLE_ALPHA)
            val skelTop = cardTop + d(CARD_PAD_DP)
            val skelL = cardLeft + d(CARD_PAD_DP)
            val skelW = (cardRight - cardLeft - d(CARD_INSET_TOTAL_DP)).coerceAtLeast(d(SKELETON_MIN_WIDTH_DP))
            tmpRect.set(
                skelL, skelTop, skelL + skelW * SKELETON_TITLE_WIDTH_FRACTION,
                skelTop + d(SKELETON_TITLE_HEIGHT_DP)
            )
            canvas.drawRoundRect(tmpRect, d(SKELETON_BAR_RADIUS_DP), d(SKELETON_BAR_RADIUS_DP), paint)
            paint.color = withAlpha(palette.cardText, SKELETON_BODY_ALPHA)
            tmpRect.set(skelL, skelTop + d(SKELETON_BODY_TOP_DP), skelL + skelW, skelTop + d(SKELETON_BODY_BOTTOM_DP))
            canvas.drawRoundRect(tmpRect, d(SKELETON_BODY_RADIUS_DP), d(SKELETON_BODY_RADIUS_DP), paint)
            tmpRect.set(
                skelL, skelTop + d(SKELETON_FOOTER_TOP_DP),
                skelL + skelW * SKELETON_FOOTER_WIDTH_FRACTION,
                skelTop + d(SKELETON_FOOTER_BOTTOM_DP)
            )
            canvas.drawRoundRect(tmpRect, d(SKELETON_BAR_RADIUS_DP), d(SKELETON_BAR_RADIUS_DP), paint)

            // Panel label inside card
            textPaint.textSize = d(PANEL_LABEL_TEXT_DP)
            textPaint.color = withAlpha(palette.cardMuted, PANEL_LABEL_ALPHA)
            canvas.drawText(
                context.getString(R.string.look_preview_app),
                (cardLeft + cardRight) / 2f,
                cardBottom - d(PANEL_LABEL_BOTTOM_DP),
                textPaint
            )
        }

        /** Continuous speech-bubble border (ColorKey.FRAME) with its pointer aimed at App 1. */
        private fun drawCardOutline(canvas: Canvas) {
            val tipLen = d(TIP_LENGTH_DP)
            val tipY = ringYs[0].coerceIn(
                cardTop + cardR + d(TIP_EDGE_INSET_DP),
                cardBottom - cardR - d(TIP_EDGE_INSET_DP)
            )
            val tipHalf = d(TIP_HALF_HEIGHT_DP)
            path.reset()
            path.moveTo(cardLeft + cardR, cardTop)
            path.lineTo(cardRight - cardR, cardTop)
            tmpRect.set(cardRight - 2 * cardR, cardTop, cardRight, cardTop + 2 * cardR)
            path.arcTo(tmpRect, ARC_TOP_RIGHT_START_DEG, ARC_SWEEP_DEG, false)
            path.lineTo(cardRight, tipY - tipHalf)
            path.lineTo(cardRight + tipLen, tipY)
            path.lineTo(cardRight, tipY + tipHalf)
            path.lineTo(cardRight, cardBottom - cardR)
            tmpRect.set(cardRight - 2 * cardR, cardBottom - 2 * cardR, cardRight, cardBottom)
            path.arcTo(tmpRect, 0f, ARC_SWEEP_DEG, false)
            path.lineTo(cardLeft + cardR, cardBottom)
            tmpRect.set(cardLeft, cardBottom - 2 * cardR, cardLeft + 2 * cardR, cardBottom)
            path.arcTo(tmpRect, ARC_BOTTOM_RIGHT_START_DEG, ARC_SWEEP_DEG, false)
            path.lineTo(cardLeft, cardTop + cardR)
            tmpRect.set(cardLeft, cardTop, cardLeft + 2 * cardR, cardTop + 2 * cardR)
            path.arcTo(tmpRect, ARC_BOTTOM_LEFT_START_DEG, ARC_SWEEP_DEG, false)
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
            paint.strokeWidth = d(if (highlight == ColorKey.FRAME) FRAME_STROKE_ACTIVE_DP else FRAME_STROKE_IDLE_DP)
            paint.color = if (highlight == ColorKey.STALLED) palette.stalled else palette.frame
            canvas.drawPath(path, paint)
            if (highlight == ColorKey.FRAME) {
                paint.strokeWidth = d(FRAME_GLOW_STROKE_DP)
                paint.color = withAlpha(palette.frame, FRAME_GLOW_ALPHA)
                canvas.drawPath(path, paint)
            }
        }

        /** 4. Concept B Labeled Action Dock below card (dock capsule, glowing Awake, divider, coral Close). */
        private fun drawDockPill(canvas: Canvas) {
            val pillH = d(DOCK_PILL_HEIGHT_DP)
            rect.set(pill)
            paint.style = Paint.Style.FILL
            paint.color = palette.dock
            canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = d(1f)
            paint.color = palette.line
            canvas.drawRoundRect(rect, pillH / 2f, pillH / 2f, paint)
            if (highlight == ColorKey.TILE) drawHighlightRect(canvas, rect, pillH / 2f)
        }

        private fun drawDockItems(canvas: Canvas) {
            val colW = d(DOCK_COLUMN_WIDTH_DP)
            val colGap = d(DOCK_COLUMN_GAP_DP)
            val colCount = DOCK_COLUMN_COUNT
            val colsTotalW = colCount * colW + (colCount - 1) * colGap + d(DOCK_COLUMNS_PAD_DP)
            var cx = pill.left + (pill.width() - colsTotalW) / 2f + colW / 2f
            val iconY = pill.top + d(DOCK_PILL_HEIGHT_DP) * DOCK_ICON_Y_FRACTION
            val labelY = pill.top + d(DOCK_PILL_HEIGHT_DP) * DOCK_LABEL_Y_FRACTION
            for (i in 0 until colCount) {
                if (i == DOCK_CLOSE_INDEX) {
                    // Subtle vertical divider before Close
                    val divX = cx - colW / 2f - colGap / 2f
                    paint.style = Paint.Style.STROKE
                    paint.strokeWidth = d(1f)
                    paint.color = palette.line
                    canvas.drawLine(
                        divX, pill.top + d(DOCK_DIVIDER_PAD_V_DP),
                        divX, pill.bottom - d(DOCK_DIVIDER_PAD_V_DP), paint
                    )
                    cx += d(DOCK_DIVIDER_GAP_DP)
                }
                when (i) {
                    DOCK_AWAKE_INDEX -> drawAwakeItem(canvas, cx, iconY)
                    DOCK_CLOSE_INDEX -> drawCloseItem(canvas, cx, iconY)
                    else -> {
                        paint.style = Paint.Style.FILL
                        paint.color = palette.text
                        canvas.drawCircle(cx, iconY, d(DOCK_DOT_RADIUS_DP), paint)
                        if (highlight == ColorKey.TEXT && i == 0) drawHighlightCircle(
                            canvas, cx, iconY, d(TEXT_HIGHLIGHT_RADIUS_DP)
                        )
                    }
                }
                // Mini label bar under each dock icon
                paint.style = Paint.Style.FILL
                paint.color = if (i == DOCK_AWAKE_INDEX) palette.accent else withAlpha(palette.text, DOCK_LABEL_ALPHA)
                tmpRect.set(
                    cx - d(DOCK_LABEL_HALF_WIDTH_DP), labelY - d(1f),
                    cx + d(DOCK_LABEL_HALF_WIDTH_DP), labelY + d(1f)
                )
                canvas.drawRoundRect(tmpRect, d(1f), d(1f), paint)
                cx += colW + colGap
            }
        }

        /** Active Awake pill with accent glow. */
        private fun drawAwakeItem(canvas: Canvas, cx: Float, iconY: Float) {
            tmpRect.set(
                cx - d(AWAKE_PILL_HALF_WIDTH_DP),
                iconY - d(AWAKE_PILL_HALF_HEIGHT_DP),
                cx + d(AWAKE_PILL_HALF_WIDTH_DP),
                iconY + d(AWAKE_PILL_HALF_HEIGHT_DP)
            )
            paint.style = Paint.Style.FILL
            paint.color = withAlpha(palette.accent, AWAKE_GLOW_ALPHA)
            canvas.drawRoundRect(tmpRect, d(AWAKE_PILL_RADIUS_DP), d(AWAKE_PILL_RADIUS_DP), paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = d(1f)
            paint.color = palette.accent
            canvas.drawRoundRect(tmpRect, d(AWAKE_PILL_RADIUS_DP), d(AWAKE_PILL_RADIUS_DP), paint)
            paint.style = Paint.Style.FILL
            paint.color = palette.accent
            canvas.drawCircle(cx, iconY, d(AWAKE_DOT_RADIUS_DP), paint)
            if (highlight == ColorKey.ACCENT) drawHighlightRect(canvas, tmpRect, d(AWAKE_PILL_RADIUS_DP))
        }

        /** Coral Close circular badge. */
        private fun drawCloseItem(canvas: Canvas, cx: Float, iconY: Float) {
            paint.style = Paint.Style.FILL
            paint.color = blend(palette.dock, palette.close, CLOSE_BADGE_TINT_FRACTION)
            canvas.drawCircle(cx, iconY, d(CLOSE_BADGE_RADIUS_DP), paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = d(CLOSE_CROSS_STROKE_DP)
            paint.color = palette.close
            val s = d(CLOSE_CROSS_HALF_DP)
            canvas.drawLine(cx - s, iconY - s, cx + s, iconY + s, paint)
            canvas.drawLine(cx + s, iconY - s, cx - s, iconY + s, paint)
            if (highlight == ColorKey.CLOSE) drawHighlightCircle(canvas, cx, iconY, d(CLOSE_HIGHLIGHT_RADIUS_DP))
        }

        /** 5. Sidebar "+" button (tile + dashed accent rim + text "+"). */
        private fun drawPlus(canvas: Canvas) {
            val plusR = d(PLUS_BUTTON_RADIUS_DP)
            paint.style = Paint.Style.FILL
            paint.color = palette.tile
            canvas.drawCircle(barCx, plusY, plusR, paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = d(PLUS_RING_STROKE_DP)
            paint.pathEffect = dashEffect
            paint.color = palette.accent
            canvas.drawCircle(barCx, plusY, plusR, paint)
            paint.pathEffect = null
            paint.color = palette.text
            paint.strokeWidth = d(PLUS_SIGN_STROKE_DP)
            val ps = d(PLUS_SIGN_HALF_DP)
            canvas.drawLine(barCx - ps, plusY, barCx + ps, plusY, paint)
            canvas.drawLine(barCx, plusY - ps, barCx, plusY + ps, paint)
            if (highlight == ColorKey.ACCENT || highlight == ColorKey.TILE) {
                drawHighlightCircle(canvas, barCx, plusY, plusR + d(PLUS_HIGHLIGHT_EXTRA_DP))
            }
        }

        /** 6. Sidebar app rings (Live, 30 fps cap, Asleep/Stalled). */
        private fun drawRings(canvas: Canvas) {
            val rings = if (highlight == ColorKey.STALLED) stalledRings else baseRings
            val ringR = when (look.iconSize) {
                IconSize.S -> d(RING_RADIUS_SMALL_DP)
                IconSize.M -> d(RING_RADIUS_MEDIUM_DP)
                IconSize.L -> d(RING_RADIUS_LARGE_DP)
            }
            captionLabels[0] = if (look.showFps) "60" else if (look.names) "App" else ""
            captionLabels[1] = if (look.showFps) "30" else if (look.names) "Game" else ""
            captionLabels[2] = if (highlight == ColorKey.STALLED) "!" else "zzz"
            rings.forEachIndexed { index, state -> drawRing(canvas, index, state, ringR) }
        }

        private fun drawRing(canvas: Canvas, index: Int, state: RingState, ringR: Float) {
            val y = ringYs[index]
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = d(RING_STROKE_WIDTH_DP)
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
                    -RING_ARC_START_DEG, FULL_CIRCLE_DEG * LookRules.fill(state, look), false, paint
                )
            }
            // Inner icon circle
            paint.style = Paint.Style.FILL
            paint.color = palette.tile
            canvas.drawCircle(barCx, y, ringR - d(RING_INNER_INSET_DP), paint)
            paint.color = palette.text
            canvas.drawCircle(barCx, y, d(RING_ICON_DOT_RADIUS_DP), paint)

            // Caption under ring
            val cap = captionLabels[index]
            if (cap.isNotEmpty()) {
                textPaint.textSize = d(RING_CAPTION_TEXT_DP)
                textPaint.color = palette.text
                canvas.drawText(cap, barCx, y + ringR + d(RING_CAPTION_GAP_DP), textPaint)
            }
            if (isEditedRing(index)) drawHighlightCircle(canvas, barCx, y, ringR + d(RING_HIGHLIGHT_EXTRA_DP))
        }

        /** True for the ring that shows the colour being edited. */
        private fun isEditedRing(index: Int): Boolean = when (highlight) {
            ColorKey.LIVE, ColorKey.TEXT -> index == 0
            ColorKey.CAPPED -> index == 1
            ColorKey.ASLEEP, ColorKey.STALLED -> index == 2
            else -> false
        }

        /** 8. Live editing badge when a color picker dialog is open. */
        private fun drawEditBadge(canvas: Canvas, key: ColorKey) {
            val label = context.getString(R.string.look_preview_editing, colorLabel(key))
            textPaint.textSize = d(EDIT_BADGE_TEXT_DP)
            val tw = textPaint.measureText(label)
            val bx = cardLeft + d(EDIT_BADGE_INSET_DP)
            val by = cardTop + d(EDIT_BADGE_INSET_DP)
            tmpRect.set(bx, by, bx + tw + d(EDIT_BADGE_PAD_W_DP), by + d(EDIT_BADGE_HEIGHT_DP))
            paint.style = Paint.Style.FILL
            paint.color = 0xD9111417.toInt()
            canvas.drawRoundRect(tmpRect, d(EDIT_BADGE_RADIUS_DP), d(EDIT_BADGE_RADIUS_DP), paint)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = d(1f)
            paint.color = palette.of(key)
            canvas.drawRoundRect(tmpRect, d(EDIT_BADGE_RADIUS_DP), d(EDIT_BADGE_RADIUS_DP), paint)
            textPaint.color = 0xFFFFFFFF.toInt()
            canvas.drawText(label, tmpRect.centerX(), tmpRect.centerY() + d(EDIT_BADGE_TEXT_BASELINE_DP), textPaint)
        }

        private fun highlightColor(): Int =
            if (luminance(palette.wall) > LIGHT_WALL_LUMINANCE) 0xE6111417.toInt() else 0xE6FFFFFF.toInt()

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

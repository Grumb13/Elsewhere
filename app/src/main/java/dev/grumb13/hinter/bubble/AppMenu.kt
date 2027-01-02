package dev.grumb13.hinter.bubble

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.isNotEmpty
import dev.grumb13.hinter.R

private const val FADING_EDGE_DP = 16
private const val CARD_PADDING_H_DP = 12
private const val CARD_PADDING_TOP_DP = 8
private const val CARD_PADDING_BOTTOM_DP = 6
private const val CARD_ELEVATION_DP = 14f
private const val CARD_CORNER_DP = 22f
private const val CARD_BACKGROUND_ALPHA = 0xFA
private const val CARD_STROKE_ALPHA = 0x26
private const val HEADER_BOTTOM_GAP_DP = 4
private const val HEADER_ICON_DP = 26
private const val HEADER_ICON_GAP_DP = 8
private const val TITLE_TEXT_SP = 14f
private const val SMALL_TEXT_SP = 11f
private const val SUBTITLE_ALPHA = 0x99
private const val RESET_TEXT_SP = 12f
private const val TOUCH_TARGET_DP = 48
private const val RESET_PADDING_START_DP = 10
private const val RESET_PADDING_END_DP = 4
private const val GROUP_HEADER_TOP_DP = 4
private const val DIVIDER_ALPHA = 0x14
private const val DIVIDER_GAP_DP = 4
private const val GROUP_TITLE_TEXT_SP = 10.5f
private const val GROUP_TITLE_ALPHA = 0xA0
private const val GROUP_TITLE_LETTER_SPACING = 0.05f
private const val SECTION_TITLE_TEXT_SP = 13f
private const val MAX_WRAP_LINES = 3
private const val SOURCE_ALPHA = 0xD0
private const val SOURCE_WIDTH_DP = 64
private const val LOCK_ICON_ALPHA = 0xCC
private const val LOCK_ICON_DP = 12
private const val LOCK_ICON_GAP_DP = 3
private const val VALUE_TEXT_SP = 12f
private const val VALUE_MIN_WIDTH_DP = 58
private const val DISABLED_ALPHA = 0.65f
private const val CHEVRON_TEXT_SP = 16f
private const val CHEVRON_ALPHA = 0xAA
private const val NOTE_ALPHA = 0xBB
private const val PILLS_HORIZONTAL_INSET_DP = 24
private const val PILL_WIDTH_DP = 50
private const val PILL_ROW_GAP_DP = 4
private const val PILL_CORNER_DP = 11f
private const val PILL_SELECTED_TINT_FRACTION = 0.22f
private const val PILL_SELECTED_STROKE_ALPHA = 0x88
private const val PILL_FILL_ALPHA = 0x10

/**
 * 1.6.7: one app's own choices, shown in its menu in the bubble (the dock's App button,
 * or a long press on its icon in the sidebar). [panelSize] is null in the long-press
 * menu, which has no panel size. [own] holds the app's choice per row (null = it
 * follows Settings, [FpsPolicy.APP_OFF] = no limit); [global] the Settings rows.
 */
data class AppMenuState(
    val pkg: String,
    val label: String,
    val icon: Drawable?,
    val panelSize: PanelSize?,
    val global: Map<FpsPolicy.Kind, FpsPolicy.Row>,
    val own: Map<FpsPolicy.Kind, Int?>,
    /** The Resolution row - Settings' value and the app's own (null = follow Settings). */
    val showScale: Boolean = false,
    val globalScale: Int = DisplayScale.DEFAULT,
    val ownScale: Int? = null,
    /** 1.7.0: Settings' switch per [AppToggle] and the app's own choice (null = follow Settings). */
    val toggles: Map<AppToggle, ToggleChoice> = emptyMap(),
    /** 1.7.0: the app's display now (true = landscape); null hides the Orientation row. */
    val landscape: Boolean? = null,
    /** 1.7.0: the orientation is the app's own choice (not from its manifest). */
    val ownOrientation: Boolean = false,
    /** Beta9: live current orientation lock (true = landscape); null = no known lock. */
    val lockedLandscape: Boolean? = null
) {
    val hasOwn: Boolean get() = own.values.any { it != null } || ownScale != null ||
        toggles.values.any { it.own != null } || ownOrientation
}

/** 1.7.0: one on/off row of an app's menu. [available] false greys it out (this phone lacks it). */
data class ToggleChoice(val global: Boolean, val own: Boolean?, val available: Boolean = true)

/** One pill in a row: [value] null = follow Settings ("Global"). Pure, so it is unit-tested. */
data class AppMenuOption(val value: Int?, val selected: Boolean)

object AppMenuModel {
    /** What the Orientation row shows: a reliable lock wins over the display's current shape. */
    data class OrientationDisplay(val landscape: Boolean, val locked: Boolean)

    fun orientation(landscape: Boolean, lockedLandscape: Boolean?): OrientationDisplay =
        OrientationDisplay(lockedLandscape ?: landscape, lockedLandscape != null)

    /** Global first, then the row's values from high to low, then Off. */
    fun options(kind: FpsPolicy.Kind, own: Int?): List<AppMenuOption> =
        listOf(AppMenuOption(null, own == null)) +
            kind.choices.map { AppMenuOption(it, own == it) } +
            AppMenuOption(FpsPolicy.APP_OFF, own == FpsPolicy.APP_OFF)
}

/**
 * The menu card itself. Drawn by hand like the rest of the overlay (Material widgets
 * need a Material theme, the overlay runs on the service context). Every tap goes to
 * [listener]; the owner answers with [bind] and the new state.
 */
@SuppressLint("ViewConstructor")
class AppMenuView(private val ctx: Context, private val listener: Listener) : LinearLayout(ctx) {

    interface Listener {
        fun onPick(pkg: String, kind: FpsPolicy.Kind, value: Int?)
        fun onPanelSize(pkg: String, size: PanelSize)
        fun onReset(pkg: String)

        /** The app's own resolution; [value] null = follow Settings. */
        fun onScale(pkg: String, value: Int?)

        /** 1.7.0: the app's own on/off choice for [toggle]; [value] null = follow Settings. */
        fun onToggle(pkg: String, toggle: AppToggle, value: Boolean?)

        /** 1.7.0: turn the app's display (true = landscape). */
        fun onOrientation(pkg: String, landscape: Boolean)
    }

    private var palette = Palette.graphite(true)
    private var look = LookSettings()
    private val bg = GradientDrawable()

    // 1.7.0 (U6): the rows scroll under the header when the card is taller than the screen.
    // Kept across bind(), so a choice in a lower row does not jump back to the top.
    private val body = LinearLayout(ctx).apply { orientation = VERTICAL }
    private val scroll = ScrollView(ctx).apply {
        isVerticalScrollBarEnabled = false
        isVerticalFadingEdgeEnabled = true
        setFadingEdgeLength(ctx.dp(FADING_EDGE_DP))
        overScrollMode = OVER_SCROLL_NEVER
        addView(
            body, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT)
        )
    }

    init {
        orientation = VERTICAL
        val p = ctx.dp(CARD_PADDING_H_DP)
        setPadding(p, ctx.dp(CARD_PADDING_TOP_DP), p, ctx.dp(CARD_PADDING_BOTTOM_DP))
        background = bg
        elevation = ctx.dpF(CARD_ELEVATION_DP)
        isClickable = true
    }

    private var previous: AppMenuState? = null
    private val keys = mutableListOf<Any>()

    fun bind(state: AppMenuState, look: LookSettings, palette: Palette) {
        fold()
        val old = previous
        val rebuild = needsRebuild(old, state, look, palette)
        previous = state
        this.look = look
        this.palette = palette
        if (rebuild) {
            bg.cornerRadius = ctx.dpF(CARD_CORNER_DP)
            bg.setColor(withAlpha(palette.of(ColorKey.TILE), CARD_BACKGROUND_ALPHA))
            bg.setStroke(ctx.dp(1), withAlpha(palette.of(ColorKey.TEXT), CARD_STROKE_ALPHA))
            body.removeAllViews()
            keys.clear()
            scroll.scrollTo(0, 0)
        }
        if (rebuild || old?.hasOwn != state.hasOwn) {
            if (isNotEmpty()) removeViewAt(0)
            addView(header(state), 0)
            if (scroll.parent == null) {
                addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
            }
        }
        bindRows(state)
    }

    private fun needsRebuild(
        old: AppMenuState?, state: AppMenuState, look: LookSettings, palette: Palette
    ): Boolean {
        val sameBox = old != null && old.pkg == state.pkg && this.look == look && this.palette == palette
        val sameShape = sameBox && old!!.showScale == state.showScale
        val sameKeys = sameShape && old.toggles.keys == state.toggles.keys
        val samePresence = sameKeys &&
            (old.panelSize == null) == (state.panelSize == null) &&
            (old.landscape == null) == (state.landscape == null)
        return !samePresence
    }

    private fun bindRows(state: AppMenuState) {
        var index = 0
        fun row(key: Any, make: () -> View) {
            val i = index++
            if (keys.getOrNull(i) == key) return
            if (i < keys.size) {
                body.removeViewAt(i)
                keys[i] = key
            } else keys.add(key)
            body.addView(make(), i)
        }
        fun group(title: Int) = row(title) { groupHeader(ctx.getString(title)) }
        fun toggle(type: AppToggle, title: Int, yes: Int, no: Int) {
            val choice = state.toggles[type] ?: return
            row(choice) { toggleRow(state.pkg, type, choice, Triple(title, yes, no)) }
        }
        group(R.string.app_menu_group_panel)
        state.panelSize?.let { size -> row(size) { sizeRow(state.pkg, size) } }
        state.landscape?.let { landscape ->
            row(Triple(landscape, state.ownOrientation, state.lockedLandscape)) { orientationRow(state, landscape) }
        }
        if (state.showScale) row(state.globalScale to state.ownScale) { scaleRow(state) }
        toggle(AppToggle.SIXTY, R.string.app_menu_sixty, R.string.app_menu_on, R.string.app_menu_off)
        toggle(AppToggle.STEADY, R.string.app_menu_steady, R.string.app_menu_on, R.string.app_menu_off)
        if (state.showScale) {
            group(R.string.app_menu_group_frame_rate)
            listOf(
                FpsPolicy.Kind.HIDDEN to R.string.app_menu_hidden,
                FpsPolicy.Kind.PLAYING to R.string.app_menu_playing,
                FpsPolicy.Kind.SCREEN_OFF to R.string.app_menu_screen_off,
                FpsPolicy.Kind.HOT to R.string.app_menu_hot
            ).forEach { (kind, title) ->
                row(state.global[kind] to state.own[kind]) { fpsRow(state, kind, ctx.getString(title)) }
            }
        }
        group(R.string.app_menu_group_sound)
        toggle(AppToggle.MUTE, R.string.app_menu_sound, R.string.app_menu_mute, R.string.app_menu_sound_on)
    }

    private fun orientationRow(state: AppMenuState, landscape: Boolean): View {
        val title = ctx.getString(R.string.app_menu_orientation)
        val shown = AppMenuModel.orientation(landscape, state.lockedLandscape)
        val locked = shown.locked
        return section(title, listOf(false, true).map { l ->
            val label = ctx.getString(if (l) R.string.app_menu_landscape else R.string.app_menu_portrait)
            val desc = if (locked) "$title: $label, ${ctx.getString(R.string.app_menu_locked, label)}"
                else "$title: $label"
            Pill(label, l == shown.landscape, desc = desc, alwaysTap = locked) { listener.onOrientation(state.pkg, l) }
        }, SectionMeta(
            note = ctx.getString(if (state.ownOrientation) R.string.app_menu_own else R.string.app_menu_from_app),
            fps = false,
            origin = if (state.ownOrientation) ctx.getString(R.string.app_menu_custom) else "",
            locked = locked
        ))
    }

    private fun toggleRow(pkg: String, t: AppToggle, c: ToggleChoice, labels: Triple<Int, Int, Int>): View {
        val title = ctx.getString(labels.first)
        if (!c.available) return section(title, emptyList(), SectionMeta(null, false, null, false))
        val on = ctx.getString(labels.second)
        val off = ctx.getString(labels.third)
        return section(title, listOf<Boolean?>(null, true, false).map { v ->
            val label = when (v) {
                null -> ctx.getString(R.string.app_menu_global, if (c.global) on else off)
                true -> on
                false -> off
            }
            Pill(label, v == c.own, "$title: $label", global = v == null) { listener.onToggle(pkg, t, v) }
        }, SectionMeta(null, false, null, false))
    }

    private fun scaleRow(state: AppMenuState): View {
        val title = ctx.getString(R.string.app_menu_resolution)
        return section(title, (listOf<Int?>(null) + DisplayScale.CHOICES.toList()).map { v ->
            val label = if (v == null) ctx.getString(R.string.app_menu_global, "${state.globalScale} %") else "$v %"
            Pill(label, v == state.ownScale, "$title: $label", global = v == null) { listener.onScale(state.pkg, v) }
        }, SectionMeta(note = ctx.getString(R.string.app_menu_resolution_when), fps = false,
            origin = null, locked = false))
    }

    private fun header(state: AppMenuState): View = LinearLayout(ctx).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, 0, 0, ctx.dp(HEADER_BOTTOM_GAP_DP))
        addView(ImageView(ctx).apply {
            setImageDrawable(state.icon?.constantState?.newDrawable()?.mutate() ?: state.icon)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(ctx.dp(HEADER_ICON_DP), ctx.dp(HEADER_ICON_DP)).apply {
            marginEnd = ctx.dp(HEADER_ICON_GAP_DP)
        })
        addView(LinearLayout(ctx).apply {
            orientation = VERTICAL
            addView(text(state.label, TITLE_TEXT_SP, palette.of(ColorKey.TEXT), bold = true))
            addView(
                text(
                    ctx.getString(R.string.app_menu_only_this),
                    SMALL_TEXT_SP,
                    withAlpha(palette.of(ColorKey.TEXT), SUBTITLE_ALPHA)
                )
            )
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        if (state.hasOwn) {
            addView(text(ctx.getString(R.string.app_menu_reset), RESET_TEXT_SP, palette.live, bold = true).apply {
                gravity = Gravity.CENTER
                minimumWidth = ctx.dp(TOUCH_TARGET_DP)
                setPadding(ctx.dp(RESET_PADDING_START_DP), 0, ctx.dp(RESET_PADDING_END_DP), 0)
                isClickable = true
                isFocusable = true
                contentDescription = ctx.getString(R.string.app_menu_reset_desc, state.label)
                setOnClickListener {
                    LookAndroid.tick(this, look)
                    listener.onReset(state.pkg)
                }
            }, LayoutParams(LayoutParams.WRAP_CONTENT, ctx.dp(TOUCH_TARGET_DP)))
        }
    }

    private fun sizeRow(pkg: String, size: PanelSize): View = section(ctx.getString(R.string.app_menu_panel_size),
        PanelSize.entries.map { s ->
            Pill(s.shortLabel, s == size, ctx.getString(R.string.app_menu_size_desc, s.shortLabel)) {
                listener.onPanelSize(pkg, s)
            }
        }, SectionMeta(null, false, null, false))

    private fun fpsRow(state: AppMenuState, kind: FpsPolicy.Kind, title: String): View {
        val global = state.global[kind] ?: kind.default
        val off = ctx.getString(R.string.app_menu_off)
        return section(title, AppMenuModel.options(kind, state.own[kind]).map { o ->
            val label = when (o.value) {
                null -> ctx.getString(R.string.app_menu_global, global.limit?.toString() ?: off)
                FpsPolicy.APP_OFF -> off
                else -> o.value.toString()
            }
            Pill(label, o.selected, "$title: $label", global = o.value == null) {
                listener.onPick(state.pkg, kind, o.value)
            }
        }, SectionMeta(null, true, null, false))
    }

    private class Pill(
        val label: String, val selected: Boolean, val desc: String,
        val global: Boolean = false, val alwaysTap: Boolean = false,
        val onTap: () -> Unit
    ) {
        val enabled = true
    }

    private fun groupHeader(title: String): View = LinearLayout(ctx).apply {
        orientation = VERTICAL
        setPadding(0, ctx.dp(GROUP_HEADER_TOP_DP), 0, 0)
        addView(View(ctx).apply { setBackgroundColor(withAlpha(palette.of(ColorKey.TEXT), DIVIDER_ALPHA)) },
            LayoutParams(LayoutParams.MATCH_PARENT, ctx.dp(1)).apply { bottomMargin = ctx.dp(DIVIDER_GAP_DP) })
        addView(text(
            title.uppercase(), GROUP_TITLE_TEXT_SP, withAlpha(palette.of(ColorKey.TEXT), GROUP_TITLE_ALPHA), bold = true
        ).apply {
            letterSpacing = GROUP_TITLE_LETTER_SPACING
        })
    }

    private var expandedRow: LinearLayout? = null
    var onResize: () -> Unit = {}
    var closing = false

    override fun onInterceptTouchEvent(event: android.view.MotionEvent): Boolean =
        closing || super.onInterceptTouchEvent(event)

    fun revealContent(fraction: Float) {
        for (i in 0 until childCount) getChildAt(i).alpha = fraction
    }

    fun fold() {
        expandedRow?.let { row ->
            while (row.childCount > 1) row.removeViewAt(1)
            row.getChildAt(0).isSelected = false
            row.getChildAt(0).contentDescription = row.tag as String
        }
        expandedRow = null
    }

    private data class SectionMeta(val note: String?, val fps: Boolean, val origin: String?, val locked: Boolean)

    private data class SectionValue(val source: String, val value: String, val color: Int, val summary: String)

    /** Keep summaries attached. Inflate the options for just the one open row. */
    private fun section(title: String, items: List<Pill>, meta: SectionMeta): View {
        val note = meta.note
        val fps = meta.fps
        val origin = meta.origin
        val locked = meta.locked
        val row = LinearLayout(ctx)
        row.orientation = VERTICAL
        val choice = items.firstOrNull { it.selected }
        val source = when {
            origin != null -> origin
            choice?.global == true -> ctx.getString(R.string.app_menu_inherit)
            items.any { it.global } -> ctx.getString(R.string.app_menu_custom)
            else -> ""
        }
        val raw = choice?.label?.removePrefix(ctx.getString(R.string.app_menu_global, ""))
        val value = if (fps && raw?.toIntOrNull() != null) ctx.getString(R.string.app_menu_rate, raw.toInt())
            else raw ?: ctx.getString(R.string.app_menu_unavailable)
        val color = if (source == ctx.getString(R.string.app_menu_custom)) palette.live else palette.of(ColorKey.TEXT)
        val lockLabel = if (locked) ctx.getString(R.string.app_menu_locked, value) else null
        val summary = listOfNotNull(title, source, value.takeIf { it.isNotEmpty() }, lockLabel)
            .filter { it.isNotEmpty() }.joinToString(", ")
        row.tag = ctx.getString(R.string.app_menu_open, summary)
        buildSectionContent(row, title, items, meta, SectionValue(source, value, color, summary))
        return row
    }

    private fun buildSectionContent(
        row: LinearLayout, title: String, items: List<Pill>, meta: SectionMeta, display: SectionValue
    ) {
        val note = meta.note
        val locked = meta.locked
        val source = display.source
        val value = display.value
        val color = display.color
        val summary = display.summary
        val content = LinearLayout(ctx)
        content.gravity = Gravity.CENTER_VERTICAL
        content.minimumHeight = ctx.dp(TOUCH_TARGET_DP)
        content.addView(
            text(title, SECTION_TITLE_TEXT_SP, palette.of(ColorKey.TEXT)).apply { maxLines = MAX_WRAP_LINES },
            LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        )
        if (source.isNotEmpty()) content.addView(text(source, SMALL_TEXT_SP, withAlpha(color, SOURCE_ALPHA)).apply {
            gravity = Gravity.CENTER
        }, LayoutParams(ctx.dp(SOURCE_WIDTH_DP), LayoutParams.WRAP_CONTENT))
        if (locked) content.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.ic_lock)
            setColorFilter(withAlpha(color, LOCK_ICON_ALPHA))
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LayoutParams(ctx.dp(LOCK_ICON_DP), ctx.dp(LOCK_ICON_DP)).apply { marginEnd = ctx.dp(LOCK_ICON_GAP_DP) })
        content.addView(text(value, VALUE_TEXT_SP, color, bold = items.isNotEmpty()).apply {
            gravity = Gravity.END
            if (source.isNotEmpty()) minimumWidth = ctx.dp(VALUE_MIN_WIDTH_DP)
        })
        if (items.isEmpty()) {
            content.alpha = DISABLED_ALPHA
            content.contentDescription = summary
        } else {
            content.addView(text("  ›", CHEVRON_TEXT_SP, withAlpha(color, CHEVRON_ALPHA)))
            content.contentDescription = row.tag as String
            content.isFocusable = true
            content.setOnClickListener { onSectionClick(row, content, items, note, summary) }
        }
        row.addView(content)
    }

    private fun onSectionClick(
        row: LinearLayout, content: LinearLayout, items: List<Pill>, note: String?, summary: String
    ) {
        if (closing) return
        LookAndroid.tick(content, look)
        val open = expandedRow !== row
        fold()
        if (open) {
            expandedRow = row
            content.isSelected = true
            content.contentDescription = ctx.getString(R.string.app_menu_fold, summary)
            row.addView(pills(items))
            if (note != null) {
                row.addView(
                    text(note, SMALL_TEXT_SP, withAlpha(palette.of(ColorKey.TEXT), NOTE_ALPHA)).apply {
                        maxLines = MAX_WRAP_LINES
                    }
                )
            }
            row.post {
                if (expandedRow === row) row.requestRectangleOnScreen(
                    android.graphics.Rect(0, 0, row.width, row.height), true)
            }
        }
        onResize()
    }

    private fun pills(items: List<Pill>): View = LinearLayout(ctx).apply {
        orientation = VERTICAL
        val columns = ((this@AppMenuView.width - ctx.dp(PILLS_HORIZONTAL_INSET_DP) + ctx.dp(2)) /
            ctx.dp(PILL_WIDTH_DP)).coerceAtLeast(2)
        var line = LinearLayout(ctx)
        items.forEachIndexed { i, p ->
            if (i == 0 || items[i - 1].global || line.childCount >= columns) {
                line = LinearLayout(ctx)
                addView(line, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = ctx.dp(PILL_ROW_GAP_DP)
                })
            }
            val pillBg = GradientDrawable().apply {
                cornerRadius = ctx.dpF(PILL_CORNER_DP)
                if (p.selected) {
                    setColor(blend(palette.of(ColorKey.TILE), palette.live, PILL_SELECTED_TINT_FRACTION))
                    setStroke(ctx.dp(1), withAlpha(palette.live, PILL_SELECTED_STROKE_ALPHA))
                } else {
                    setColor(withAlpha(palette.of(ColorKey.TEXT), PILL_FILL_ALPHA))
                }
            }
            val v = text(p.label, SMALL_TEXT_SP, if (p.selected) palette.live else palette.of(ColorKey.TEXT), bold = true).apply {
                gravity = Gravity.CENTER
                background = pillBg
                setPadding(ctx.dp(2), 0, ctx.dp(2), 0)
                isClickable = p.enabled
                isFocusable = p.enabled
                isEnabled = p.enabled
                isSelected = p.selected
                contentDescription = p.desc
                if (p.enabled) setOnClickListener {
                    LookAndroid.tick(this, look)
                    if (!p.selected || p.alwaysTap) p.onTap() else { fold(); onResize() }
                }
            }
            v.minimumHeight = ctx.dp(TOUCH_TARGET_DP)
            val lp = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
            if (line.isNotEmpty()) lp.marginStart = ctx.dp(2)
            line.addView(v, lp)
        }
    }

    private fun text(s: String, sizeDp: Float, color: Int, bold: Boolean = false) = TextView(ctx).apply {
        text = s
        setCappedSpSize(sizeDp)
        setTextColor(color)
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }
}

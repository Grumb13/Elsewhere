package dev.grumb13.hinter

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.TextUtils
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.Slider
import dev.grumb13.hinter.bubble.LookSettings
import dev.grumb13.hinter.services.ExtendService
import kotlin.math.roundToInt

private const val TOOLBAR_PAD_START_DP = 22
private const val TOOLBAR_PAD_TOP_DP = 24
private const val PAGE_PAD_H_DP = 18
private const val TOOLBAR_PAD_BOTTOM_DP = 16
private const val TOOLBAR_MIN_HEIGHT_DP = 64
private const val TOOLBAR_TITLE_GAP_DP = 12
private const val RESET_BUTTON_HEIGHT_DP = 48
private const val PAGE_PAD_TOP_DP = 4
private const val PAGE_PAD_BOTTOM_DP = 32
private const val SECTION_TITLE_SP = 12f
private const val SECTION_TITLE_LETTER_SPACING = 0.08f
private const val ROW_PAD_H_DP = 16
private const val SECTION_TITLE_PAD_TOP_DP = 18
private const val SECTION_TITLE_PAD_BOTTOM_DP = 8
private const val DIVIDER_INSET_DP = 16
private const val ROW_PAD_V_DP = 10
private const val PICK_ROW_PAD_END_DP = 12
private const val PICK_ROW_MIN_HEIGHT_DP = 68
private const val PICK_BUTTON_MIN_WIDTH_DP = 72
private const val PICK_BUTTON_MIN_HEIGHT_DP = 52
private const val PICK_BUTTON_GAP_DP = 8
private const val FIT_BUTTON_PAD_DP = 12
private const val COMPACT_PAD_V_DP = 8
private const val BUTTON_GROUP_GAP_DP = 8
private const val CHOICE_BUTTON_PAD_H_DP = 4
private const val CHOICE_BUTTON_INSET_DP = 6
private const val SWITCH_ROW_COMPACT_HEIGHT_DP = 56
private const val SWITCH_ROW_HEIGHT_DP = 68
private const val SWITCH_ROW_CONTROL_GAP_DP = 12
private const val GROUP_MARGIN_H_DP = 16
private const val NOTE_TEXT_SP = 13f
private const val NOTE_LINE_SPACING_DP = 3
private const val NOTE_PAD_V_DP = 8
private const val SLIDER_PAD_TOP_DP = 12
private const val SLIDER_VALUE_SP = 14f
private const val SLIDER_HEIGHT_DP = 48
private const val TEXT_COLUMN_TITLE_SP = 16f
private const val TEXT_COLUMN_SUMMARY_SP = 13f
private const val RGB_MASK = 0x00FFFFFF
private const val FAINT_OUTLINE_TINT = 0x1F000000

/**
 * One page of settings, built in code: a title (with Reset where the page has one), then
 * sections of rows. Appearance, Performance, Behavior and Settings are such pages, so a
 * row looks and works the same on all of them.
 */
abstract class SettingsPageFragment : Fragment() {

    protected val prefs by lazy { Prefs(requireContext().applicationContext) }

    /** The stored look. Two pages edit it, so every change starts from [Prefs.look]. */
    protected var look = LookSettings()
    private lateinit var glow: Glow
    private var resetButton: MaterialButton? = null
    protected var content: LinearLayout? = null
        private set
    private var scrollView: ScrollView? = null
    protected var activeDialog: androidx.appcompat.app.AlertDialog? = null

    protected abstract val titleRes: Int

    /** What Reset says it will do; null = no Reset on this page. */
    protected open val resetMessageRes: Int? = null

    /**
     * Compact pages show choices side by side. Appearance opens a list instead.
     */
    protected open val compact = true

    /** Adds the page's sections to [content]. */
    protected abstract fun buildRows()

    /** Puts this page's settings back; the rows are built again afterwards. */
    protected open fun resetPage() = Unit

    /** Views that stay above the scrolling part. */
    protected open fun addPinned(root: LinearLayout) = Unit

    /** [look] changed, stored or still being dragged. */
    protected open fun onLookShown() = Unit

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        look = prefs.look
        val context = requireContext()
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val toolbar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.TOP
            // Baseline alignment pushed the Reset button a few px below the title, past
            // the row's padded edge, which clips children: its outline lost its bottom.
            isBaselineAligned = false
            setPadding(dp(TOOLBAR_PAD_START_DP), dp(TOOLBAR_PAD_TOP_DP), dp(PAGE_PAD_H_DP), dp(TOOLBAR_PAD_BOTTOM_DP))
            minimumHeight = dp(TOOLBAR_MIN_HEIGHT_DP)
        }
        val heading = TextView(context).apply {
            text = getString(titleRes)
            setTextAppearance(R.style.HinterScreenTitle)
        }
        toolbar.addView(heading, LinearLayout.LayoutParams(
            0, LayoutParams.WRAP_CONTENT, 1f
        ).apply { marginEnd = dp(TOOLBAR_TITLE_GAP_DP) })
        resetMessageRes?.let { message ->
            val resetBtn = MaterialButton(
                context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle
            ).apply {
                text = getString(R.string.look_reset)
                insetTop = 0
                insetBottom = 0
                minHeight = dp(RESET_BUTTON_HEIGHT_DP)
                minimumHeight = dp(RESET_BUTTON_HEIGHT_DP)
                setOnClickListener { confirmReset(message) }
            }
            resetButton = resetBtn
            toolbar.addView(resetBtn, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        }
        val toolbarFrame = MaxWidthFrameLayout(context).apply {
            addView(toolbar, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        root.addView(toolbarFrame, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addPinned(root)

        val scroll = ScrollView(context).apply {
            // A real id, so Android restores the position on recreation too.
            id = R.id.appearanceScroll
            clipToPadding = false
        }
        scrollView = scroll
        TabInsets.apply(scroll)
        val settingsContent = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(PAGE_PAD_H_DP), dp(PAGE_PAD_TOP_DP), dp(PAGE_PAD_H_DP), dp(PAGE_PAD_BOTTOM_DP))
        }
        content = settingsContent
        val body = MaxWidthFrameLayout(context).apply {
            addView(settingsContent, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        }
        scroll.addView(body, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        root.addView(scroll, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        rebuild()
        return root
    }

    override fun onDestroyView() {
        activeDialog?.dismiss()
        activeDialog = null
        content = null
        resetButton = null
        scrollView = null
        super.onDestroyView()
    }

    override fun onResume() {
        super.onResume()
        refreshFromHost()
    }

    /**
     * The page is shown again. The list is only rebuilt when the stored look differs from
     * what it shows (the other page, or a restored backup, changed it).
     */
    protected open fun refreshFromHost() {
        if (!isAdded || view == null) return
        val stored = prefs.look
        if (stored == look) return
        look = stored
        onLookShown()
        rebuild()
    }

    private fun confirmReset(message: Int) {
        activeDialog?.dismiss()
        var dialog: androidx.appcompat.app.AlertDialog? = null
        dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(getString(R.string.page_reset_title, getString(titleRes)))
            .setMessage(message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.look_reset) { _, _ ->
                if (!isAdded || view == null) return@setPositiveButton
                resetPage()
                rebuild()
            }
            .setOnDismissListener { if (activeDialog === dialog) activeDialog = null }
            .show()
        activeDialog = dialog
    }

    protected fun rebuild() {
        val content = this.content ?: return
        glow = Glow.of(requireContext(), look)
        resetButton?.apply {
            background = glow.button(context)
            backgroundTintList = null
            setTextColor(glow.base)
        }
        // Keep the reader where they were. Only a list already laid out has a position to
        // keep; on the first build Android restores the position itself.
        val sv = scrollView
        val savedY = if (sv != null && sv.isLaidOut) sv.scrollY else -1
        content.removeAllViews()
        buildRows()
        if (sv != null && savedY > 0) restoreScrollBeforeDraw(sv, savedY)
    }

    protected fun update(next: LookSettings) {
        look = next
        saveLook()
    }

    protected fun saveLook() {
        prefs.look = look
        onLookShown()
        ExtendService.instance?.controller?.onLookSettingsChanged(say = true)
        // Another theme or accent: this page and the menu shine in the new colour at once.
        if (content != null && Glow.of(requireContext(), look) != glow) {
            (activity as? MainActivity)?.showGlow()
            rebuild()
        }
    }

    protected fun animateFold() {
        content?.let { TransitionManager.beginDelayedTransition(it, AutoTransition().setDuration(FOLD_MS)) }
    }

    /** Flat sections with a hairline between visible rows. */
    protected fun addSection(title: String? = null): LinearLayout {
        if (title != null) {
            content?.addView(TextView(requireContext()).apply {
                text = title
                textSize = SECTION_TITLE_SP
                isAllCaps = true
                letterSpacing = SECTION_TITLE_LETTER_SPACING
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(glow.base)
                setPadding(
                    dp(ROW_PAD_H_DP), dp(SECTION_TITLE_PAD_TOP_DP),
                    dp(ROW_PAD_H_DP), dp(SECTION_TITLE_PAD_BOTTOM_DP)
                )
                ViewCompat.setAccessibilityHeading(this, true)
            })
        }
        val rows = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            dividerDrawable = glow.divider()
            showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
            dividerPadding = dp(DIVIDER_INSET_DP)
        }
        content?.addView(rows, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        return rows
    }

    /**
     * 1.6.6: puts [sv] back at [y] after the rebuilt list's layout but before it is drawn.
     * A posted scrollTo let one frame show the list at the clamped (shorter) position
     * first - a visible jump.
     */
    private fun restoreScrollBeforeDraw(sv: ScrollView, y: Int) {
        val vto = sv.viewTreeObserver
        if (!vto.isAlive) return
        vto.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val live = sv.viewTreeObserver
                if (live.isAlive) live.removeOnPreDrawListener(this)
                if (scrollView === sv) sv.scrollTo(0, y)
                return true
            }
        })
    }

    /** A row's title and summary text. */
    protected data class RowText(val title: String, val summary: String)

    /** Labels to pick from, the selected index, and optional dialog text. */
    protected data class Choices(
        val labels: List<String>,
        val selected: Int,
        val listed: List<CharSequence> = labels
    )

    /** Button group labels with the switch state and the selected index. */
    protected data class ChoiceSwitch(
        val labels: List<String>,
        val checked: Boolean,
        val selected: Int,
        val enabled: Boolean = true
    )

    /** A slider's range and starting value. */
    protected data class SliderRange(val min: Int, val max: Int, val initial: Int)

    /** A row to pick one of a few values; [setSelected] moves it without calling [onPick]. */
    protected class PickRow(val row: View, val setSelected: (Int) -> Unit)

    protected fun pickRow(
        section: LinearLayout,
        rowText: RowText,
        choices: Choices,
        onPick: (Int) -> Unit
    ): PickRow {
        val labels = choices.labels
        val selected = choices.selected
        if (compact && fitsAsButtons(labels)) return buttonsRow(section, rowText, choices, onPick)
        val row = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(ROW_PAD_H_DP), dp(ROW_PAD_V_DP), dp(PICK_ROW_PAD_END_DP), dp(ROW_PAD_V_DP))
            minimumHeight = dp(PICK_ROW_MIN_HEIGHT_DP)
        }
        val copy = textColumn(rowText.title, rowText.summary)
        row.addView(copy, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        var currentSelection = selected
        val button = MaterialButton(requireContext()).apply {
            text = labels.getOrElse(selected) { labels.firstOrNull().orEmpty() }
            minWidth = dp(PICK_BUTTON_MIN_WIDTH_DP)
            minimumHeight = dp(PICK_BUTTON_MIN_HEIGHT_DP)
            background = glow.button(context)
            backgroundTintList = null // After the background: Material puts its own tint on it.
            setTextColor(glow.base)
            contentDescription = getString(R.string.look_choose_value, rowText.title, text)
        }
        val show: (Int) -> Unit = { i ->
            currentSelection = i
            button.text = labels.getOrElse(i) { labels.firstOrNull().orEmpty() }
            button.contentDescription = getString(R.string.look_choose_value, rowText.title, button.text)
        }
        button.setOnClickListener {
            showChoice(rowText.title, choices.listed, currentSelection) { i ->
                show(i)
                onPick(i)
            }
        }
        row.addView(
            button,
            LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(PICK_BUTTON_GAP_DP)
            }
        )
        section.addView(row, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        return PickRow(row, show)
    }

    /** Whether every label is readable side by side; with large text they open as a list instead. */
    private fun fitsAsButtons(labels: List<String>): Boolean {
        val paint = MaterialButton(requireContext()).paint
        val page = minOf(resources.configuration.screenWidthDp, MaxWidthFrameLayout.MAX_WIDTH_DP)
        // Page and row edges, then each button's own padding.
        val room = dp(page - 2 * (PAGE_PAD_H_DP + ROW_PAD_H_DP)) / labels.size - dp(FIT_BUTTON_PAD_DP)
        return labels.all { paint.measureText(it) <= room }
    }

    private fun buttonsRow(
        section: LinearLayout,
        rowText: RowText,
        choices: Choices,
        onPick: (Int) -> Unit
    ): PickRow {
        val labels = choices.labels
        val selected = choices.selected
        val box = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(ROW_PAD_H_DP), dp(COMPACT_PAD_V_DP), dp(ROW_PAD_H_DP), dp(COMPACT_PAD_V_DP))
        }
        box.addView(textColumn(rowText.title, rowText.summary))
        var byUser = true
        val group = buttonGroup(rowText.title, labels, selected) { if (byUser) onPick(it) }
        box.addView(
            group,
            LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(BUTTON_GROUP_GAP_DP)
            }
        )
        section.addView(box, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        return PickRow(box) { i ->
            byUser = false
            group.check(group.getChildAt(i.coerceIn(labels.indices)).id)
            byUser = true
        }
    }

    /** [labels] as joined buttons, one of them chosen. */
    private fun buttonGroup(
        title: String, labels: List<String>, selected: Int, onPick: (Int) -> Unit
    ): MaterialButtonToggleGroup {
        val group = GlowChoice(requireContext(), glow).apply {
            isSingleSelection = true
            isSelectionRequired = true
        }
        val ids = labels.map { label ->
            val button = MaterialButton(
                requireContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle
            ).apply {
                id = View.generateViewId()
                text = label
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                contentDescription = getString(R.string.look_current_value, title, label)
                setPadding(dp(CHOICE_BUTTON_PAD_H_DP), paddingTop, dp(CHOICE_BUTTON_PAD_H_DP), paddingBottom)
                insetTop = dp(CHOICE_BUTTON_INSET_DP)
                insetBottom = dp(CHOICE_BUTTON_INSET_DP)
                strokeWidth = 0
                backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT) // The group draws the chosen one.
                setTextColor(glow.marked(themeColor(android.R.attr.textColorSecondary)))
            }
            group.addView(button, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            button.id
        }
        group.check(ids[selected.coerceIn(ids.indices)])
        group.addOnButtonCheckedListener { _, id, isChecked -> if (isChecked) onPick(ids.indexOf(id)) }
        return group
    }

    protected fun choice(
        section: LinearLayout,
        rowText: RowText,
        choices: Choices,
        reduce: (Int) -> LookSettings
    ): View = pickRow(section, rowText, choices) { i ->
        look = prefs.look
        update(reduce(i))
    }.row

    protected fun showChoice(title: String, labels: List<CharSequence>, selected: Int, onSelect: (Int) -> Unit) {
        activeDialog?.dismiss()
        var dialog: androidx.appcompat.app.AlertDialog? = null
        dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(title)
            .setSingleChoiceItems(labels.toTypedArray(), selected) { d, which ->
                if (isAdded && view != null) onSelect(which)
                d.dismiss()
            }
            .setNegativeButton(R.string.action_cancel, null)
            .setOnDismissListener { if (activeDialog === dialog) activeDialog = null }
            .show()
        activeDialog = dialog
    }

    protected fun switch(
        section: LinearLayout, title: String, summary: String, checked: Boolean, reduce: (Boolean) -> LookSettings
    ): View =
        switchRow(section, RowText(title, summary), checked) { value ->
            look = prefs.look
            update(reduce(value))
        }

    /** A row with a switch; the whole row can be tapped. [onChange] gets what the user picked. */
    protected fun switchRow(
        section: LinearLayout,
        rowText: RowText,
        checked: Boolean,
        enabled: Boolean = true,
        onChange: (Boolean) -> Unit
    ): View {
        val row = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                dp(ROW_PAD_H_DP),
                dp(if (compact) COMPACT_PAD_V_DP else ROW_PAD_V_DP),
                dp(ROW_PAD_H_DP),
                dp(if (compact) COMPACT_PAD_V_DP else ROW_PAD_V_DP)
            )
            minimumHeight = dp(if (compact) SWITCH_ROW_COMPACT_HEIGHT_DP else SWITCH_ROW_HEIGHT_DP)
            background = selectableItemBackground()
        }
        row.addView(
            textColumn(rowText.title, rowText.summary),
            LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        )
        val control = MaterialSwitch(requireContext()).apply {
            glow.tint(this)
            isChecked = checked && enabled
            isEnabled = enabled
            contentDescription = rowText.title
            setOnCheckedChangeListener { _, value -> onChange(value) }
        }
        row.addView(
            control,
            LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(SWITCH_ROW_CONTROL_GAP_DP)
            }
        )
        row.setOnClickListener { if (control.isEnabled) control.isChecked = !control.isChecked }
        section.addView(row, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        return row
    }

    /**
     * A switch whose [labels] fold out as buttons while it is on. [onSwitch] and [onPick]
     * only get what the user changed.
     */
    protected fun switchWithChoices(
        section: LinearLayout,
        rowText: RowText,
        state: ChoiceSwitch,
        onSwitch: (Boolean) -> Unit,
        onPick: (Int) -> Unit
    ) {
        val labels = state.labels
        val checked = state.checked
        val selected = state.selected
        val enabled = state.enabled
        val group = buttonGroup(rowText.title, labels, selected, onPick).apply {
            visibility = if (checked && enabled) View.VISIBLE else View.GONE
        }
        val row = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
        section.addView(row)
        switchRow(row, rowText, checked, enabled) { value ->
            onSwitch(value)
            animateFold()
            group.visibility = if (value) View.VISIBLE else View.GONE
        }
        row.addView(group, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(GROUP_MARGIN_H_DP)
            marginEnd = dp(GROUP_MARGIN_H_DP)
            bottomMargin = dp(BUTTON_GROUP_GAP_DP)
        })
    }

    /** A row that opens another screen. */
    protected fun linkRow(section: LinearLayout, icon: Int, title: String, onTap: () -> Unit) {
        val row = layoutInflater.inflate(R.layout.item_link_row, section, false)
        row.background = selectableItemBackground()
        row.findViewById<ImageView>(R.id.linkIcon).setImageResource(icon)
        row.findViewById<TextView>(R.id.linkTitle).text = title
        row.setOnClickListener { onTap() }
        section.addView(row)
    }

    /** Plain text at the end of a section. */
    protected fun note(section: LinearLayout, value: String) {
        section.addView(TextView(requireContext()).apply {
            text = value
            textSize = NOTE_TEXT_SP
            setLineSpacing(dp(NOTE_LINE_SPACING_DP).toFloat(), 1f)
            setTextColor(themeColor(android.R.attr.textColorSecondary))
            setPadding(dp(ROW_PAD_H_DP), dp(NOTE_PAD_V_DP), dp(ROW_PAD_H_DP), dp(NOTE_PAD_V_DP))
        })
    }

    /** A slider row; [setValue] moves it without calling its listener. */
    protected class SliderRow(val setValue: (Int) -> Unit)

    /** [onChange] gets every value from the user; done = false while a drag is still going on. */
    protected fun sliderRow(
        section: LinearLayout,
        rowText: RowText,
        range: SliderRange,
        format: (Int) -> String,
        onChange: (value: Int, done: Boolean) -> Unit
    ): SliderRow {
        val min = range.min
        val max = range.max
        val initial = range.initial
        val box = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            if (compact) {
                setPadding(dp(ROW_PAD_H_DP), dp(COMPACT_PAD_V_DP), dp(ROW_PAD_H_DP), 0)
            } else {
                setPadding(dp(ROW_PAD_H_DP), dp(SLIDER_PAD_TOP_DP), dp(ROW_PAD_H_DP), dp(ROW_PAD_V_DP))
            }
        }
        val heading = LinearLayout(requireContext()).apply { gravity = Gravity.CENTER_VERTICAL }
        val titleView = textColumn(rowText.title, rowText.summary)
        heading.addView(titleView, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        val valueView = TextView(requireContext()).apply {
            text = format(initial)
            textSize = SLIDER_VALUE_SP
            setTextColor(themeColor(android.R.attr.textColorSecondary))
            contentDescription = getString(R.string.look_current_value, rowText.title, text)
        }
        heading.addView(valueView)
        box.addView(heading)
        var trackingTouch = false
        val showValue: (Int) -> Unit = { n ->
            valueView.text = format(n)
            valueView.contentDescription = getString(R.string.look_current_value, rowText.title, valueView.text)
        }
        val control = Slider(requireContext()).apply {
            glow.tint(this)
            valueFrom = min.toFloat()
            valueTo = max.toFloat()
            stepSize = 1f
            value = initial.coerceIn(min, max).toFloat()
            contentDescription = rowText.title
            addOnChangeListener { _, v, fromUser ->
                if (fromUser) {
                    val n = v.roundToInt()
                    showValue(n)
                    // A tap on the track, TalkBack or the keyboard changes the value
                    // without ever starting a drag, so it counts as done as well.
                    onChange(n, !trackingTouch)
                }
            }
            addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
                override fun onStartTrackingTouch(slider: Slider) { trackingTouch = true }
                override fun onStopTrackingTouch(slider: Slider) {
                    trackingTouch = false
                    onChange(slider.value.roundToInt(), true)
                }
            })
        }
        box.addView(control, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(SLIDER_HEIGHT_DP)))
        section.addView(box, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        return SliderRow { n ->
            if (!trackingTouch) {
                control.value = n.coerceIn(min, max).toFloat()
                showValue(n.coerceIn(min, max))
            }
        }
    }

    protected fun slider(
        section: LinearLayout,
        rowText: RowText,
        range: SliderRange,
        format: (Int) -> String,
        reduce: (Int) -> LookSettings
    ) {
        sliderRow(section, rowText, range, format) { n, done ->
            look = prefs.look
            look = reduce(n)
            onLookShown()
            if (done) saveLook()
        }
    }

    // The settings screen is drawn in the phone's own theme, never in the overlay's
    // palette: a light overlay theme on a dark phone (or the reverse) made this text
    // black on black. palette stays for the preview and the colour swatches.
    protected fun textColumn(title: String, summary: String) = LinearLayout(requireContext()).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(requireContext()).apply {
            text = title
            textSize = TEXT_COLUMN_TITLE_SP
            if (compact) typeface = Typeface.DEFAULT_BOLD
            setTextColor(themeColor(android.R.attr.textColorPrimary))
        })
        addView(TextView(requireContext()).apply {
            text = summary
            textSize = TEXT_COLUMN_SUMMARY_SP
            setTextColor(themeColor(android.R.attr.textColorSecondary))
            setPadding(0, dp(2), 0, 0)
        })
    }

    protected fun selectableItemBackground(): android.graphics.drawable.Drawable? {
        val ta = requireContext().obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
        return try { ta.getDrawable(0) } finally { ta.recycle() }
    }

    protected fun themeColor(attr: Int): Int {
        val value = android.util.TypedValue()
        requireContext().theme.resolveAttribute(attr, value, true)
        return if (value.resourceId != 0) ContextCompat.getColor(requireContext(), value.resourceId) else value.data
    }

    /** A weak outline taken from the phone theme, so cards read in light and dark alike. */
    protected fun faintOutline(): Int =
        (themeColor(android.R.attr.textColorPrimary) and RGB_MASK) or FAINT_OUTLINE_TINT

    protected fun dp(value: Int): Int = (value * requireContext().resources.displayMetrics.density).roundToInt()

    private companion object {
        const val FOLD_MS = 180L
    }
}

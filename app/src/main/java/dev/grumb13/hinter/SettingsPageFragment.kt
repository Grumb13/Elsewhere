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
            setPadding(dp(22), dp(24), dp(18), dp(16))
            minimumHeight = dp(64)
        }
        val heading = TextView(context).apply {
            text = getString(titleRes)
            setTextAppearance(R.style.HinterScreenTitle)
        }
        toolbar.addView(heading, LinearLayout.LayoutParams(
            0, LayoutParams.WRAP_CONTENT, 1f
        ).apply { marginEnd = dp(12) })
        resetMessageRes?.let { message ->
            val resetBtn = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                text = getString(R.string.look_reset)
                insetTop = 0
                insetBottom = 0
                minHeight = dp(48)
                minimumHeight = dp(48)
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
            setPadding(dp(18), dp(4), dp(18), dp(32))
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
                textSize = 12f
                isAllCaps = true
                letterSpacing = 0.08f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(glow.base)
                setPadding(dp(16), dp(18), dp(16), dp(8))
                ViewCompat.setAccessibilityHeading(this, true)
            })
        }
        val rows = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            dividerDrawable = glow.divider()
            showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
            dividerPadding = dp(16)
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

    /** A row to pick one of a few values; [setSelected] moves it without calling [onPick]. */
    protected class PickRow(val row: View, val setSelected: (Int) -> Unit)

    protected fun pickRow(
        section: LinearLayout,
        title: String,
        summary: String,
        labels: List<String>,
        selected: Int,
        listed: List<CharSequence> = labels,
        onPick: (Int) -> Unit
    ): PickRow {
        if (compact && fitsAsButtons(labels)) return buttonsRow(section, title, summary, labels, selected, onPick)
        val row = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(12), dp(10))
            minimumHeight = dp(68)
        }
        val copy = textColumn(title, summary)
        row.addView(copy, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        var currentSelection = selected
        val button = MaterialButton(requireContext()).apply {
            text = labels.getOrElse(selected) { labels.firstOrNull().orEmpty() }
            minWidth = dp(72)
            minimumHeight = dp(52)
            background = glow.button(context)
            backgroundTintList = null // After the background: Material puts its own tint on it.
            setTextColor(glow.base)
            contentDescription = getString(R.string.look_choose_value, title, text)
        }
        val show: (Int) -> Unit = { i ->
            currentSelection = i
            button.text = labels.getOrElse(i) { labels.firstOrNull().orEmpty() }
            button.contentDescription = getString(R.string.look_choose_value, title, button.text)
        }
        button.setOnClickListener {
            showChoice(title, listed, currentSelection) { i ->
                show(i)
                onPick(i)
            }
        }
        row.addView(button, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) })
        section.addView(row, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        return PickRow(row, show)
    }

    /** Whether every label is readable side by side; with large text they open as a list instead. */
    private fun fitsAsButtons(labels: List<String>): Boolean {
        val paint = MaterialButton(requireContext()).paint
        val page = minOf(resources.configuration.screenWidthDp, MaxWidthFrameLayout.MAX_WIDTH_DP)
        // Page and row edges, then each button's own padding.
        val room = dp(page - 2 * (18 + 16)) / labels.size - dp(12)
        return labels.all { paint.measureText(it) <= room }
    }

    private fun buttonsRow(
        section: LinearLayout,
        title: String,
        summary: String,
        labels: List<String>,
        selected: Int,
        onPick: (Int) -> Unit
    ): PickRow {
        val box = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        box.addView(textColumn(title, summary))
        var byUser = true
        val group = buttonGroup(title, labels, selected) { if (byUser) onPick(it) }
        box.addView(group, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        section.addView(box, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        return PickRow(box) { i ->
            byUser = false
            group.check(group.getChildAt(i.coerceIn(labels.indices)).id)
            byUser = true
        }
    }

    /** [labels] as joined buttons, one of them chosen. */
    private fun buttonGroup(title: String, labels: List<String>, selected: Int, onPick: (Int) -> Unit): MaterialButtonToggleGroup {
        val group = GlowChoice(requireContext(), glow).apply {
            isSingleSelection = true
            isSelectionRequired = true
        }
        val ids = labels.map { label ->
            val button = MaterialButton(requireContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
                id = View.generateViewId()
                text = label
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                contentDescription = getString(R.string.look_current_value, title, label)
                setPadding(dp(4), paddingTop, dp(4), paddingBottom)
                insetTop = dp(6)
                insetBottom = dp(6)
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
        title: String,
        summary: String,
        labels: List<String>,
        selected: Int,
        listed: List<CharSequence> = labels,
        reduce: (Int) -> LookSettings
    ): View = pickRow(section, title, summary, labels, selected, listed) { i ->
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

    protected fun switch(section: LinearLayout, title: String, summary: String, checked: Boolean, reduce: (Boolean) -> LookSettings): View =
        switchRow(section, title, summary, checked) { value ->
            look = prefs.look
            update(reduce(value))
        }

    /** A row with a switch; the whole row can be tapped. [onChange] gets what the user picked. */
    protected fun switchRow(
        section: LinearLayout,
        title: String,
        summary: String,
        checked: Boolean,
        enabled: Boolean = true,
        onChange: (Boolean) -> Unit
    ): View {
        val row = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(if (compact) 8 else 10), dp(16), dp(if (compact) 8 else 10))
            minimumHeight = dp(if (compact) 56 else 68)
            background = selectableItemBackground()
        }
        row.addView(textColumn(title, summary), LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        val control = MaterialSwitch(requireContext()).apply {
            glow.tint(this)
            isChecked = checked && enabled
            isEnabled = enabled
            contentDescription = title
            setOnCheckedChangeListener { _, value -> onChange(value) }
        }
        row.addView(control, LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = dp(12) })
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
        title: String,
        summary: String,
        labels: List<String>,
        checked: Boolean,
        selected: Int,
        enabled: Boolean = true,
        onSwitch: (Boolean) -> Unit,
        onPick: (Int) -> Unit
    ) {
        val group = buttonGroup(title, labels, selected, onPick).apply {
            visibility = if (checked && enabled) View.VISIBLE else View.GONE
        }
        val row = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
        section.addView(row)
        switchRow(row, title, summary, checked, enabled) { value ->
            onSwitch(value)
            animateFold()
            group.visibility = if (value) View.VISIBLE else View.GONE
        }
        row.addView(group, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(16); marginEnd = dp(16); bottomMargin = dp(8)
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
            textSize = 13f
            setLineSpacing(dp(3).toFloat(), 1f)
            setTextColor(themeColor(android.R.attr.textColorSecondary))
            setPadding(dp(16), dp(8), dp(16), dp(8))
        })
    }

    /** A slider row; [setValue] moves it without calling its listener. */
    protected class SliderRow(val setValue: (Int) -> Unit)

    /** [onChange] gets every value from the user; done = false while a drag is still going on. */
    protected fun sliderRow(
        section: LinearLayout,
        title: String,
        summary: String,
        min: Int,
        max: Int,
        initial: Int,
        format: (Int) -> String,
        onChange: (value: Int, done: Boolean) -> Unit
    ): SliderRow {
        val box = LinearLayout(requireContext()).apply {
            orientation = LinearLayout.VERTICAL
            if (compact) setPadding(dp(16), dp(8), dp(16), 0) else setPadding(dp(16), dp(12), dp(16), dp(10))
        }
        val heading = LinearLayout(requireContext()).apply { gravity = Gravity.CENTER_VERTICAL }
        val titleView = textColumn(title, summary)
        heading.addView(titleView, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        val valueView = TextView(requireContext()).apply {
            text = format(initial)
            textSize = 14f
            setTextColor(themeColor(android.R.attr.textColorSecondary))
            contentDescription = getString(R.string.look_current_value, title, text)
        }
        heading.addView(valueView)
        box.addView(heading)
        var trackingTouch = false
        val showValue: (Int) -> Unit = { n ->
            valueView.text = format(n)
            valueView.contentDescription = getString(R.string.look_current_value, title, valueView.text)
        }
        val control = Slider(requireContext()).apply {
            glow.tint(this)
            valueFrom = min.toFloat()
            valueTo = max.toFloat()
            stepSize = 1f
            value = initial.coerceIn(min, max).toFloat()
            contentDescription = title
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
        box.addView(control, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(48)))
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
        title: String,
        summary: String,
        min: Int,
        max: Int,
        initial: Int,
        format: (Int) -> String,
        reduce: (Int) -> LookSettings
    ) {
        sliderRow(section, title, summary, min, max, initial, format) { n, done ->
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
            textSize = 16f
            if (compact) typeface = Typeface.DEFAULT_BOLD
            setTextColor(themeColor(android.R.attr.textColorPrimary))
        })
        addView(TextView(requireContext()).apply {
            text = summary
            textSize = 13f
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
        (themeColor(android.R.attr.textColorPrimary) and 0x00FFFFFF) or 0x1F000000

    protected fun dp(value: Int): Int = (value * requireContext().resources.displayMetrics.density).roundToInt()

    private companion object {
        const val FOLD_MS = 180L
    }
}

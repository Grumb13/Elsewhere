package dev.grumb13.hinter

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams
import android.widget.LinearLayout
import android.widget.Toast
import androidx.core.net.toUri
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dev.grumb13.hinter.bubble.LookAndroid
import dev.grumb13.hinter.bubble.LookTheme
import dev.grumb13.hinter.bubble.hex
import dev.grumb13.hinter.services.ExtendService

/** The rest: burn-in protection, tips for this phone, the Logs and what they record. */
class SettingsFragment : ThemePageFragment() {

    override val titleRes = R.string.nav_settings

    private var loggingShown = false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        prefs.tapLogging.observe(viewLifecycleOwner) { if (it != loggingShown) rebuild() }
    }

    private fun setLogging(enabled: Boolean) {
        prefs.logTapPositions = enabled
        ExtendService.instance?.controller?.onTapPositionLoggingChanged(enabled)
    }

    private fun confirmLogging() {
        rebuild() // Undo the switch gesture before showing the consent prompt.
        activeDialog?.dismiss()
        activeDialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.tap_warning_title)
            .setMessage(R.string.tap_warning_message)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.tap_warning_enable) { _, _ ->
                if (isAdded && view != null) setLogging(true)
            }
            .setOnDismissListener { if (activeDialog === it) activeDialog = null }
            .showThemed()
    }

    private fun appAppearance() {
        val section = addSection(getString(R.string.app_appearance))
        val ids = appThemeIds(LookAndroid.hasSystemColors)
        val selected = ids.indexOf(prefs.appThemeId).coerceAtLeast(0)
        val id = ids[selected]
        val labels = ids.map { key ->
            when (key) {
                "system" -> getString(R.string.app_theme_system)
                "dark" -> getString(R.string.app_theme_dark)
                else -> getString(LookTheme.entries.first { it.key == key }.labelRes())
            }
        }
        val choices = ids.mapIndexed { index, key ->
            val theme = LookTheme.entries.firstOrNull { it.key == key }
            if (theme == null) labels[index] else withDots(labels[index], theme)
        }
        pickRow(
            section, RowText(getString(R.string.app_theme_title), getString(R.string.app_theme_desc)),
            Choices(labels, selected, choices)
        ) { index ->
            if (index != selected) {
                prefs.appThemeId = ids[index]
                requireActivity().recreate()
            }
        }
        val custom = prefs.appAccent(id)
        val color = custom ?: defaultAppAccent(requireContext(), id)
        val title = getString(R.string.app_accent_title)
        val detail = getString(R.string.app_accent_desc)
        val row = LinearLayout(requireContext()).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            isFocusable = true
            background = selectableItemBackground()
            contentDescription = getString(R.string.look_change_color, title, hex(color))
            setOnClickListener {
                pickColor(title, detail, color) { value ->
                    if (value != custom) {
                        prefs.setAppAccent(id, value)
                        requireActivity().recreate()
                    }
                }
            }
        }
        val name = if (custom == null) title else getString(R.string.look_color_custom, title)
        row.addView(textColumn(name, detail), LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        row.addView(View(requireContext()).apply { background = colorSwatch(color) },
            LinearLayout.LayoutParams(dp(44), dp(34)).apply { marginStart = dp(12) })
        section.addView(row)
    }

    override fun buildRows() {
        appAppearance()
        val brand = PhoneTips.brandOf(Build.MANUFACTURER)
        val screen = addSection(getString(R.string.settings_section_screen))
        switch(screen, getString(R.string.look_shift), getString(R.string.look_shift_desc), look.shift) {
            look.copy(shift = it)
        }
        val trouble = addSection(getString(R.string.main_troubleshoot_title))
        linkRow(trouble, R.drawable.rounded_short_text_24, getString(R.string.main_logs)) {
            startActivity(Intent(requireContext(), LogsActivity::class.java))
        }
        // Read when the panel next shows an app.
        switchRow(
            trouble,
            RowText(getString(R.string.main_measure_hitches), getString(R.string.main_measure_hitches_desc)),
            prefs.measureHitches
        ) {
            prefs.measureHitches = it
        }
        loggingShown = prefs.logTapPositions
        switchRow(
            trouble,
            RowText(getString(R.string.main_log_tap_positions), getString(R.string.main_log_tap_positions_desc)),
            loggingShown
        ) {
            if (it) confirmLogging() else setLogging(false)
        }

        val tips = addSection(
            if (brand != null) getString(R.string.tips_title_brand, brand.label) else getString(R.string.tips_title)
        )
        note(tips, getString(
            R.string.tips_body,
            PhoneTips.tips(brand).joinToString("\n") { getString(R.string.tips_bullet, getString(it)) },
            getString(R.string.tips_names_differ)
        ))

        val support = addSection(getString(R.string.settings_support_elsewhere))
        linkRow(support, R.drawable.outline_coffee_24, getString(R.string.settings_kofi)) {
            val context = requireContext()
            try {
                startActivity(Intent(Intent.ACTION_VIEW, getString(R.string.url_kofi).toUri()))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(context, R.string.kofi_open_failed, Toast.LENGTH_SHORT).show()
            } catch (_: SecurityException) {
                Toast.makeText(context, R.string.kofi_open_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }
}

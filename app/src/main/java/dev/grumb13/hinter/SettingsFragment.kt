package dev.grumb13.hinter

import android.content.Intent
import android.os.Build
import dev.grumb13.hinter.services.ExtendService

/** The rest: burn-in protection, tips for this phone, the Logs and what they record. */
class SettingsFragment : SettingsPageFragment() {

    override val titleRes = R.string.nav_settings

    override fun buildRows() {
        val brand = PhoneTips.brandOf(Build.MANUFACTURER)
        val screen = addSection(getString(R.string.settings_section_screen))
        switch(screen, getString(R.string.look_shift), getString(R.string.look_shift_desc), look.shift) {
            look.copy(shift = it)
        }
        linkRow(addSection(), R.drawable.rounded_short_text_24, getString(R.string.main_logs)) {
            startActivity(Intent(requireContext(), LogsActivity::class.java))
        }
        val trouble = addSection(getString(R.string.main_troubleshoot_title))
        // Read when the panel next shows an app.
        switchRow(
            trouble,
            RowText(getString(R.string.main_measure_hitches), getString(R.string.main_measure_hitches_desc)),
            prefs.measureHitches
        ) {
            prefs.measureHitches = it
        }
        switchRow(
            trouble,
            RowText(getString(R.string.main_log_tap_positions), getString(R.string.main_log_tap_positions_desc)),
            prefs.logTapPositions
        ) {
            prefs.logTapPositions = it
            ExtendService.instance?.controller?.onTapPositionLoggingChanged(it)
        }

        val tips = addSection(
            if (brand != null) getString(R.string.tips_title_brand, brand.label) else getString(R.string.tips_title)
        )
        note(tips, getString(
            R.string.tips_body,
            PhoneTips.tips(brand).joinToString("\n") { getString(R.string.tips_bullet, getString(it)) },
            getString(R.string.tips_names_differ)
        ))
    }
}

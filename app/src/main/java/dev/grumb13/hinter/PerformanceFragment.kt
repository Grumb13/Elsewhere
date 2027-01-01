package dev.grumb13.hinter

import android.os.Build
import android.widget.LinearLayout
import dev.grumb13.hinter.bubble.DisplayScale
import dev.grumb13.hinter.bubble.FpsPolicy
import dev.grumb13.hinter.bubble.PanelPower
import dev.grumb13.hinter.services.ExtendService
import java.util.Locale

/** What saves power and heat: the frame-rate limits, and how games run in the panel. */
class PerformanceFragment : SettingsPageFragment() {

    override val titleRes = R.string.nav_performance
    override val resetMessageRes = R.string.performance_reset_message

    override fun buildRows() {
        // Below Android 13 nothing is limited, so no row may look switched on.
        val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val limits = addSection(getString(R.string.performance_section_limits))
        limitRow(limits, FpsPolicy.Kind.HIDDEN, R.string.main_perf_hidden, R.string.main_perf_hidden_desc, supported)
        limitRow(limits, FpsPolicy.Kind.PLAYING, R.string.main_perf_playing, R.string.main_perf_playing_desc, supported)
        limitRow(
            limits,
            FpsPolicy.Kind.SCREEN_OFF,
            R.string.main_perf_screen_off,
            R.string.main_perf_screen_off_desc,
            supported
        )
        limitRow(limits, FpsPolicy.Kind.HOT, R.string.main_perf_hot, R.string.main_perf_hot_desc, supported)
        note(limits, getString(if (supported) R.string.main_perf_foot else R.string.main_fps_limit_unsupported))

        val games = addSection(getString(R.string.performance_section_games))
        // Read when a game is added, so nothing is handed to the running bubble.
        val scales = DisplayScale.ON_CHOICES
        switchWithChoices(
            games,
            RowText(getString(R.string.main_perf_res), getString(R.string.main_perf_res_desc)),
            ChoiceSwitch(
                scales.map { getString(R.string.main_perf_res_value, it) },
                prefs.bubbleScalePercent < DisplayScale.DEFAULT,
                scales.indexOf(prefs.bubbleScaleLast)
            ),
            onSwitch = { on -> prefs.bubbleScalePercent = if (on) prefs.bubbleScaleLast else DisplayScale.DEFAULT },
            onPick = { i ->
                prefs.bubbleScaleLast = scales[i]
                if (prefs.bubbleScalePercent < DisplayScale.DEFAULT) prefs.bubbleScalePercent = scales[i]
            }
        )
        switchRow(
            games,
            RowText(getString(R.string.main_perf_sixty), getString(R.string.main_perf_sixty_desc)),
            prefs.sixtyWhilePlaying,
            PanelPower.canCapRefreshRate
        ) {
            prefs.sixtyWhilePlaying = it
            ExtendService.instance?.controller?.onPanelPowerSettingsChanged()
        }
        val steadyOk = PanelPower.steadyAvailable(requireContext())
        val steadyNote = getString(if (steadyOk) R.string.main_perf_steady_yes else R.string.main_perf_steady_no)
        switchRow(
            games,
            RowText(
                getString(R.string.main_perf_steady),
                getString(R.string.main_perf_steady_desc) + "\n" + steadyNote
            ),
            prefs.steadyWhilePlaying,
            steadyOk
        ) {
            prefs.steadyWhilePlaying = it
            ExtendService.instance?.controller?.onPanelPowerSettingsChanged()
        }
    }

    private fun limitRow(section: LinearLayout, kind: FpsPolicy.Kind, title: Int, summary: Int, supported: Boolean) {
        val stored = prefs.fpsRow(kind)
        switchWithChoices(
            section,
            RowText(getString(title), getString(summary)),
            ChoiceSwitch(
                kind.choices.map { String.format(Locale.getDefault(), "%d", it) },
                stored.on,
                kind.choices.indexOf(stored.fps),
                supported
            ),
            // The value stays: switched on again, the row has its last choice.
            onSwitch = { on -> save(kind, prefs.fpsRow(kind).copy(on = on)) },
            onPick = { i -> save(kind, prefs.fpsRow(kind).copy(fps = kind.choices[i])) }
        )
    }

    private fun save(kind: FpsPolicy.Kind, row: FpsPolicy.Row) {
        prefs.setFpsRow(kind, row)
        ExtendService.instance?.controller?.onFpsSettingsChanged()
    }

    override fun resetPage() {
        FpsPolicy.Kind.entries.forEach { prefs.setFpsRow(it, it.default) }
        prefs.bubbleScalePercent = DisplayScale.DEFAULT
        prefs.sixtyWhilePlaying = false
        prefs.steadyWhilePlaying = false
        ExtendService.instance?.controller?.run {
            onFpsSettingsChanged()
            onPanelPowerSettingsChanged()
        }
    }
}

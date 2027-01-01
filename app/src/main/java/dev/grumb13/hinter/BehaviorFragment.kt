package dev.grumb13.hinter

import dev.grumb13.hinter.bubble.HandleLongPress
import dev.grumb13.hinter.bubble.LookSettings
import dev.grumb13.hinter.bubble.Outside
import dev.grumb13.hinter.bubble.Sensitivity
import dev.grumb13.hinter.bubble.VideoMode
import dev.grumb13.hinter.services.ExtendService

/** What touches do, and what happens to apps in the bubble. */
class BehaviorFragment : SettingsPageFragment() {

    override val titleRes = R.string.nav_behavior
    override val resetMessageRes = R.string.behavior_reset_message

    private var hideRow: PickRow? = null

    override fun buildRows() {
        buildTouchRows()
        buildPanelRows()
        buildAppRows()
    }

    private fun buildTouchRows() {
        val touch = addSection(getString(R.string.behavior_section_touch))
        choice(
            touch,
            RowText(getString(R.string.look_long_press), getString(R.string.look_long_press_desc)),
            Choices(
                listOf(
                    getString(R.string.look_long_press_move),
                    getString(R.string.look_long_press_open),
                    getString(R.string.look_off)
                ),
                HandleLongPress.entries.indexOf(look.longPress)
            )
        ) { i -> look.copy(longPress = HandleLongPress.entries[i]) }
        choice(
            touch,
            RowText(getString(R.string.look_sensitivity), getString(R.string.look_sensitivity_desc)),
            Choices(
                listOf(getString(R.string.look_low), getString(R.string.look_medium), getString(R.string.look_high)),
                Sensitivity.entries.indexOf(look.sensitivity)
            )
        ) { i -> look.copy(sensitivity = Sensitivity.entries[i]) }
        slider(
            touch,
            RowText(getString(R.string.look_grip), getString(R.string.look_grip_desc)),
            SliderRange(LookSettings.GRIP_MIN, LookSettings.GRIP_MAX, look.gripDp),
            { getString(R.string.unit_dp, it) }
        ) { n -> look.copy(gripDp = n) }
        val sidebar = addSection(getString(R.string.look_section_sidebar))
        hideRow = pickRow(
            sidebar,
            RowText(getString(R.string.main_sidebar_hide), getString(R.string.look_sidebar_hide_desc)),
            Choices(
                SidebarSettings.HIDE_CHOICES_S.map {
                    if (it > 0) getString(R.string.main_sidebar_hide_s, it)
                    else getString(R.string.main_sidebar_hide_never)
                },
                currentHideIndex()
            )
        ) { i ->
            prefs.sidebarHideSeconds = SidebarSettings.HIDE_CHOICES_S[i]
            ExtendService.instance?.controller?.onSidebarSettingsChanged(true)
        }
        switch(sidebar, getString(R.string.look_haptics), getString(R.string.look_haptics_desc), look.haptics) {
            look.copy(haptics = it)
        }
    }

    private fun buildPanelRows() {
        val panel = addSection(getString(R.string.look_section_panel))
        choice(
            panel,
            RowText(getString(R.string.look_outside), getString(R.string.look_outside_desc)),
            Choices(
                listOf(getString(R.string.look_back_to_bar), getString(R.string.look_close_all)),
                Outside.entries.indexOf(look.outside)
            )
        ) { i -> look.copy(outside = Outside.entries[i]) }
        pickRow(
            panel,
            RowText(getString(R.string.main_drag_away), getString(R.string.main_drag_away_desc)),
            Choices(
                listOf(getString(R.string.main_drag_away_close), getString(R.string.main_drag_away_next)),
                if (prefs.dragAwayShowsNext) 1 else 0
            )
        ) { i ->
            prefs.dragAwayShowsNext = i == 1
            ExtendService.instance?.controller?.onPanelSettingsChanged()
        }
    }

    private fun buildAppRows() {
        val apps = addSection(getString(R.string.behavior_section_apps))
        switchRow(
            apps,
            RowText(getString(R.string.main_mute_hidden), getString(R.string.main_mute_hidden_desc)),
            prefs.muteHidden
        ) {
            prefs.muteHidden = it
            ExtendService.instance?.controller?.onSoundSettingsChanged()
        }
        pickRow(
            apps,
            RowText(getString(R.string.main_video_mode), getString(R.string.main_video_mode_desc)),
            Choices(
                listOf(getString(R.string.main_video_mode_fit), getString(R.string.main_video_mode_rotate)),
                if (prefs.videoMode == VideoMode.ROTATE_WITHIN_PANEL) 1 else 0
            )
        ) { i ->
            prefs.videoMode = if (i == 1) VideoMode.ROTATE_WITHIN_PANEL else VideoMode.FIT_TO_PANEL
        }
        switchRow(
            apps,
            RowText(getString(R.string.main_hide_system_bar), getString(R.string.main_hide_system_bar_desc)),
            prefs.hideNonGameSystemBar
        ) {
            prefs.hideNonGameSystemBar = it
        }
    }

    override fun refreshFromHost() {
        super.refreshFromHost()
        hideRow?.setSelected?.invoke(currentHideIndex())
    }

    override fun onDestroyView() {
        hideRow = null
        super.onDestroyView()
    }

    override fun resetPage() {
        prefs.sidebarHideSeconds = SidebarSettings.HIDE_DEFAULT_S
        prefs.dragAwayShowsNext = false
        prefs.muteHidden = false
        prefs.videoMode = VideoMode.DEFAULT
        prefs.hideNonGameSystemBar = true
        update(prefs.look.behaviorReset())
        ExtendService.instance?.controller?.run {
            onSidebarSettingsChanged(true)
            onPanelSettingsChanged()
            onSoundSettingsChanged()
        }
    }

    private fun currentHideIndex(): Int =
        SidebarSettings.HIDE_CHOICES_S.indexOf(SidebarSettings.hideChoice(prefs.sidebarHideSeconds)).coerceAtLeast(0)
}

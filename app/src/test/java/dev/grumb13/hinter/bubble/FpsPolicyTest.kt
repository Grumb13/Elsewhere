package dev.grumb13.hinter.bubble

import dev.grumb13.hinter.bubble.FpsPolicy.Kind
import dev.grumb13.hinter.bubble.FpsPolicy.Limits
import dev.grumb13.hinter.bubble.FpsPolicy.Row
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FpsPolicyTest {

    private fun t(
        shown: Boolean = false,
        limits: FpsPolicy.Limits = FpsPolicy.Limits(30, 30),
        phoneOff: Boolean = false,
        awake: Boolean = false,
        thermal: Int = 0
    ) = FpsPolicy.target(shown, limits, phoneOff, awake, thermal)

    @Test
    fun defaults_limit_hidden_games_to_30_and_leave_the_shown_one_alone() {
        assertEquals(Row(true, 30), Kind.HIDDEN.default)
        assertEquals(Row(true, 30), Kind.SCREEN_OFF.default)
        assertEquals(Row(false, 30), Kind.HOT.default)
        assertEquals(30, t())
        assertNull(t(shown = true, thermal = 3))
    }

    @Test
    fun hidden_row_limits_hidden_apps_only_and_60_is_a_real_limit() {
        assertEquals(15, t(limits = Limits(15, null)))
        assertEquals(60, t(limits = Limits(60, null)))
        assertNull(t(limits = Limits(null, null)))
        assertNull(t(shown = true))
    }

    @Test
    fun screen_off_row_needs_the_moon_and_the_screen_off() {
        assertEquals(15, t(limits = Limits(null, 15), phoneOff = true, awake = true))
        assertNull(t(limits = Limits(null, 15), phoneOff = true, awake = false))
        assertNull(t(limits = Limits(null, 15), phoneOff = false, awake = true))
    }

    @Test
    fun lowest_limit_wins_when_both_hidden_rows_apply() {
        assertEquals(15, t(limits = Limits(15, 30), phoneOff = true, awake = true))
        assertEquals(15, t(limits = Limits(30, 15), phoneOff = true, awake = true))
        assertEquals(45, t(limits = Limits(45, 60), phoneOff = true, awake = true))
        assertEquals(45, t(limits = Limits(45, null), phoneOff = true, awake = true))
    }

    @Test
    fun hot_row_applies_to_the_shown_app_from_light() {
        assertNull(t(shown = true, limits = Limits(30, 30, hot = 30), thermal = 0))
        assertEquals(30, t(shown = true, limits = Limits(30, 30, hot = 30), thermal = 1))
        assertEquals(60, t(shown = true, limits = Limits(30, 30, hot = 60), thermal = 4))
        assertNull(t(shown = true, limits = Limits(30, 30, hot = 30), thermal = -1))
        assertNull(t(shown = true, thermal = 2))
        assertEquals(30, t(limits = Limits(30, 30, hot = 15), thermal = 2))
    }

    @Test
    fun stored_rows_win_and_bad_values_start_at_30() {
        assertEquals(Row(false, 45), FpsPolicy.row(Kind.HIDDEN, false, 45, 15, true))
        assertEquals(Row(true, 60), FpsPolicy.row(Kind.HOT, true, 60, null, null))
        assertEquals(Row(true, 30), FpsPolicy.row(Kind.HOT, true, 15, null, null))
        assertEquals(Row(true, 30), FpsPolicy.row(Kind.SCREEN_OFF, true, null, null, null))
    }

    @Test
    fun older_versions_keep_their_meaning() {
        // 1.6.5/1.6.6: 60 was "no limit" -> off; a lower number stays.
        assertEquals(Row(false, 30), FpsPolicy.row(Kind.HIDDEN, null, null, 60, null))
        assertEquals(Row(true, 15), FpsPolicy.row(Kind.HIDDEN, null, null, 15, null))
        assertEquals(Row(true, 30), FpsPolicy.row(Kind.SCREEN_OFF, null, null, 30, null))
        assertEquals(Row(false, 30), FpsPolicy.row(Kind.HOT, null, null, 60, null))
        assertEquals(Row(true, 45), FpsPolicy.row(Kind.HOT, null, null, 45, null))
        assertEquals(Row(false, 30), FpsPolicy.row(Kind.HOT, null, null, 20, null))
        // 1.6.4's switch "30 fps for hidden games".
        assertEquals(Row(true, 30), FpsPolicy.row(Kind.HIDDEN, null, null, null, true))
        assertEquals(Row(false, 30), FpsPolicy.row(Kind.HIDDEN, null, null, null, false))
        // A fresh install.
        assertEquals(Row(true, 30), FpsPolicy.row(Kind.HIDDEN, null, null, null, null))
        assertEquals(Row(false, 30), FpsPolicy.row(Kind.HOT, null, null, null, null))
    }

    @Test
    fun an_app_choice_wins_over_settings() {
        assertEquals(30, FpsPolicy.appLimit(Row(true, 30), null))
        assertNull(FpsPolicy.appLimit(Row(false, 30), null))
        assertEquals(15, FpsPolicy.appLimit(Row(false, 30), 15))
        assertEquals(60, FpsPolicy.appLimit(Row(true, 30), 60))
        assertNull(FpsPolicy.appLimit(Row(true, 30), FpsPolicy.APP_OFF))
    }

    @Test
    fun app_choices_are_sanitized_per_row() {
        assertEquals(15, FpsPolicy.sanitizeApp(Kind.HIDDEN, 15))
        assertEquals(FpsPolicy.APP_OFF, FpsPolicy.sanitizeApp(Kind.HOT, 0))
        assertNull(FpsPolicy.sanitizeApp(Kind.HOT, 15))
        assertNull(FpsPolicy.sanitizeApp(Kind.SCREEN_OFF, 20))
        assertNull(FpsPolicy.sanitizeApp(Kind.SCREEN_OFF, null))
    }

    @Test
    fun sanitize_falls_back_on_unknown_values() {
        assertEquals(45, FpsPolicy.sanitize(45, Kind.HIDDEN.choices, 30))
        assertEquals(30, FpsPolicy.sanitize(20, Kind.HIDDEN.choices, 30))
        assertEquals(30, FpsPolicy.sanitize(15, Kind.HOT.choices, 30))
    }

    @Test
    fun reason_and_screen_off_lowering() {
        assertEquals("the phone is hot", FpsPolicy.reason(true, false, false, Limits(30, 30)))
        assertEquals("screen off", FpsPolicy.reason(false, true, true, Limits(30, 15)))
        assertEquals("screen off", FpsPolicy.reason(false, true, true, Limits(null, 30)))
        assertEquals("hidden", FpsPolicy.reason(false, true, true, Limits(15, 30)))
        assertEquals("hidden", FpsPolicy.reason(false, true, true, Limits(30, null)))
        assertEquals("hidden", FpsPolicy.reason(false, false, false, Limits(30, 15)))
        assertTrue(FpsPolicy.screenOffLowers(null, 30))
        assertTrue(FpsPolicy.screenOffLowers(30, 15))
        assertFalse(FpsPolicy.screenOffLowers(15, 30))
        assertFalse(FpsPolicy.screenOffLowers(30, null))
        assertEquals("off", FpsPolicy.describe(null))
        assertEquals("60 fps", FpsPolicy.describe(60))
    }

    @Test
    fun playing_row_lowers_hidden_games_while_another_game_is_in_the_panel() {
        assertEquals(FpsPolicy.Row(true, 15), FpsPolicy.Kind.PLAYING.default)
        assertEquals(15, FpsPolicy.target(false, Limits(30, 30, playing = 15), false, false, 0))
        assertEquals(30, FpsPolicy.target(false, Limits(30, 30, playing = null), false, false, 0))
        // The shown game itself never gets it.
        assertNull(FpsPolicy.target(true, Limits(30, 30, playing = 15), false, false, 0))
        // Hidden games switched off: the row still limits while another game is shown.
        assertEquals(30, FpsPolicy.target(false, Limits(null, null, playing = 30), false, false, 0))
        assertEquals(
            "another game is in the panel",
            FpsPolicy.reason(false, false, false, Limits(30, 30, playing = 15))
        )
        assertEquals("hidden", FpsPolicy.reason(false, false, false, Limits(15, 30, playing = 30)))
        assertEquals("screen off", FpsPolicy.reason(false, true, true, Limits(30, 15, playing = 15)))
    }

    @Test
    fun playing_row_first_on_keeps_its_own_default() {
        assertEquals(FpsPolicy.Row(true, 15), FpsPolicy.row(FpsPolicy.Kind.PLAYING, true, null, null, null))
        assertEquals(FpsPolicy.Row(false, 15), FpsPolicy.row(FpsPolicy.Kind.PLAYING, false, 45, null, null))
        assertEquals(FpsPolicy.Row(true, 30), FpsPolicy.row(FpsPolicy.Kind.PLAYING, true, 30, null, null))
        assertEquals(FpsPolicy.Row(true, 15), FpsPolicy.row(FpsPolicy.Kind.PLAYING, null, null, null, null))
    }
}

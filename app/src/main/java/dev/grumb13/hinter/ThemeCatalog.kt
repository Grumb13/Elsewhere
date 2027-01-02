package dev.grumb13.hinter

import dev.grumb13.hinter.bubble.ColorKey
import dev.grumb13.hinter.bubble.LookTheme

internal fun overlayThemes(dynamic: Boolean) = LookTheme.entries.filter { dynamic || it != LookTheme.YOU }

internal fun appThemeIds(dynamic: Boolean) = listOf("system", LookTheme.LIGHT.key, "dark") +
    overlayThemes(dynamic).filterNot { it == LookTheme.LIGHT }.map { it.key }

internal fun LookTheme.labelRes(): Int = when (this) {
    LookTheme.GRAPHITE -> R.string.look_theme_graphite
    LookTheme.AMOLED -> R.string.look_theme_amoled
    LookTheme.LIGHT -> R.string.look_theme_light
    LookTheme.YOU -> R.string.look_theme_you
    LookTheme.BERRY -> R.string.look_theme_berry
    LookTheme.SAGE -> R.string.look_theme_sage
    LookTheme.CURRANT -> R.string.look_theme_currant
    LookTheme.DAWN -> R.string.look_theme_dawn
    LookTheme.IVORY -> R.string.look_theme_ivory
    LookTheme.BISCUIT -> R.string.look_theme_biscuit
    LookTheme.WHEAT -> R.string.look_theme_wheat
    LookTheme.ROSE -> R.string.look_theme_rose
    LookTheme.AQUA -> R.string.look_theme_aqua
}

internal val overlayGroups = linkedMapOf(
    R.string.look_section_sidebar to listOf(
        ColorKey.BAR, ColorKey.SELECTED, ColorKey.PLUS_SYMBOL, ColorKey.PLUS_BACKGROUND, ColorKey.PLUS_RING, ColorKey.BADGE
    ),
    R.string.look_section_handle to listOf(
        ColorKey.HANDLE, ColorKey.STRIPE
    ),
    R.string.look_section_panel to listOf(
        ColorKey.FRAME, ColorKey.TILE, ColorKey.ACTION_ICONS, ColorKey.ACTION_LABELS, ColorKey.CLOSE, ColorKey.AWAKE
    ),
    R.string.look_section_general to listOf(
        ColorKey.ACCENT, ColorKey.TEXT
    ),
    R.string.look_section_status_colors to listOf(
        ColorKey.LIVE, ColorKey.CAPPED, ColorKey.ASLEEP, ColorKey.STALLED
    ),
)

internal fun ColorKey.labelRes(): Int = when (this) {
    ColorKey.BAR -> R.string.look_color_bar
    ColorKey.SELECTED -> R.string.look_color_selected
    ColorKey.PLUS_SYMBOL -> R.string.look_color_plus_symbol
    ColorKey.PLUS_BACKGROUND -> R.string.look_color_plus_background
    ColorKey.PLUS_RING -> R.string.look_color_plus_ring
    ColorKey.BADGE -> R.string.look_color_badge
    ColorKey.HANDLE -> R.string.look_color_handle
    ColorKey.STRIPE -> R.string.look_color_stripe
    ColorKey.FRAME -> R.string.look_color_frame
    ColorKey.TILE -> R.string.look_color_tile
    ColorKey.ACTION_ICONS -> R.string.look_color_action_icons
    ColorKey.ACTION_LABELS -> R.string.look_color_action_labels
    ColorKey.CLOSE -> R.string.look_color_close
    ColorKey.AWAKE -> R.string.look_color_awake
    ColorKey.ACCENT -> R.string.look_color_accent
    ColorKey.TEXT -> R.string.look_color_text
    ColorKey.LIVE -> R.string.look_color_live
    ColorKey.CAPPED -> R.string.look_color_capped
    ColorKey.ASLEEP -> R.string.look_color_asleep
    ColorKey.STALLED -> R.string.look_color_stalled
}

internal fun ColorKey.detailRes(): Int = when (this) {
    ColorKey.BAR -> R.string.look_color_bar_desc
    ColorKey.SELECTED -> R.string.look_color_selected_desc
    ColorKey.PLUS_SYMBOL -> R.string.look_color_plus_symbol_desc
    ColorKey.PLUS_BACKGROUND -> R.string.look_color_plus_background_desc
    ColorKey.PLUS_RING -> R.string.look_color_plus_ring_desc
    ColorKey.BADGE -> R.string.look_color_badge_desc
    ColorKey.HANDLE -> R.string.look_color_handle_desc
    ColorKey.STRIPE -> R.string.look_color_stripe_desc
    ColorKey.FRAME -> R.string.look_color_frame_desc
    ColorKey.TILE -> R.string.look_color_tile_desc
    ColorKey.ACTION_ICONS -> R.string.look_color_action_icons_desc
    ColorKey.ACTION_LABELS -> R.string.look_color_action_labels_desc
    ColorKey.CLOSE -> R.string.look_color_close_desc
    ColorKey.AWAKE -> R.string.look_color_awake_desc
    ColorKey.ACCENT -> R.string.look_color_accent_desc
    ColorKey.TEXT -> R.string.look_color_text_desc
    ColorKey.LIVE -> R.string.look_color_live_desc
    ColorKey.CAPPED -> R.string.look_color_capped_desc
    ColorKey.ASLEEP -> R.string.look_color_asleep_desc
    ColorKey.STALLED -> R.string.look_color_stalled_desc
}

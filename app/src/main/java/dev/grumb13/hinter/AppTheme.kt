package dev.grumb13.hinter

import dev.grumb13.hinter.bubble.LookSettings
import dev.grumb13.hinter.bubble.LookTheme
import dev.grumb13.hinter.bubble.Palette
import dev.grumb13.hinter.bubble.SystemColors
import dev.grumb13.hinter.bubble.accentFor
import dev.grumb13.hinter.bubble.blend
import dev.grumb13.hinter.bubble.contrastInk
import dev.grumb13.hinter.bubble.luminance
import dev.grumb13.hinter.bubble.readable
import kotlin.math.abs

internal const val APP_THEME_SYSTEM = "system"
internal const val APP_THEME_DARK = "dark"

private const val OPAQUE = 0xFF000000.toInt()
private const val PRIMARY_CONTAINER_MIX = 0.16f
private const val SWITCH_IDLE_MIX = 0.65f
private const val OUTLINE_MIX = 0.14f
private const val CONTRAST_TEXT = 4.5f
private const val CONTRAST_UI = 3f
private const val BAR_DIFFERS_FROM_CARD = 0.5f

/** The current app's light and dark colours, copied from values(-night)/colors.xml. */
private const val LIGHT_BACKGROUND = 0xFFF5F5F7.toInt()
private const val LIGHT_SURFACE = 0xFFFFFFFF.toInt()
private const val LIGHT_SURFACE2 = 0xFFEBEBEF.toInt()
private const val LIGHT_TEXT = 0xFF19191D.toInt()
private const val LIGHT_MUTED = 0xFF585860.toInt()
private const val LIGHT_PRIMARY = 0xFF286448.toInt()
private const val LIGHT_ON_PRIMARY = 0xFFFFFFFF.toInt()
private const val LIGHT_LIVE = 0xFF286448.toInt()
private const val LIGHT_CAPPED = 0xFF805000.toInt()
private const val LIGHT_EDGE = 0xFFDEDEE3.toInt()
private const val LIGHT_ACTIVE = 0xFFE3E3E8.toInt()
private const val LIGHT_BUBBLE = 0xFFFFFFFF.toInt()
private const val LIGHT_SWITCH_IDLE = 0xFF686871.toInt()
private const val LIGHT_SWITCH_THUMB = 0xFFFFFFFF.toInt()
private const val LIGHT_SLIDER_RAIL = 0xFFCCCCD2.toInt()
private const val LIGHT_RIPPLE = 0x1F000000
private const val LIGHT_SCRIM = 0x99000000.toInt()

private const val DARK_BACKGROUND = 0xFF000000.toInt()
private const val DARK_SURFACE = 0xFF141416.toInt()
private const val DARK_SURFACE2 = 0xFF202023.toInt()
private const val DARK_TEXT = 0xFFF1F1F3.toInt()
private const val DARK_MUTED = 0xFFABABB2.toInt()
private const val DARK_PRIMARY = 0xFF82CBA4.toInt()
private const val DARK_ON_PRIMARY = 0xFF082411.toInt()
private const val DARK_LIVE = 0xFF82CBA4.toInt()
private const val DARK_CAPPED = 0xFFEAC071.toInt()
private const val DARK_EDGE = 0xFF2A2A2E.toInt()
private const val DARK_ACTIVE = 0xFF303035.toInt()
private const val DARK_BUBBLE = 0xFF19191C.toInt()
private const val DARK_SWITCH_IDLE = 0xFF515157.toInt()
private const val DARK_SWITCH_THUMB = 0xFFDDDDDD.toInt()
private const val DARK_SLIDER_RAIL = 0xFF515157.toInt()
private const val DARK_RIPPLE = 0x33FFFFFF
private const val DARK_SCRIM = 0xB3000000.toInt()

private const val PALETTE_ASLEEP_LIGHT = 0xFF737A84.toInt()
private const val PALETTE_ASLEEP_DARK = 0xFF6B6F78.toInt()
private const val PALETTE_STALLED_LIGHT = 0xFFD4433B.toInt()
private const val PALETTE_STALLED_DARK = 0xFFE5534B.toInt()
private const val PALETTE_CLOSE_LIGHT = 0xFFC0413B.toInt()
private const val PALETTE_CLOSE_DARK = 0xFFC46A66.toInt()

/** Every Material role the app screens draw with. */
internal data class AppThemeSpec(
    val id: String,
    val isNight: Boolean,
    val background: Int,
    val surface: Int,
    val surface2: Int,
    val text: Int,
    val muted: Int,
    val primary: Int,
    val onPrimary: Int,
    val navContent: Int,
    val outline: Int,
    val outlineVariant: Int,
    val edge: Int,
    val activeFill: Int,
    val bubbleActiveSurface: Int,
    val switchIdle: Int,
    val switchIdleThumb: Int,
    val sliderRail: Int,
    val ripple: Int,
    val live: Int,
    val capped: Int,
    val asleep: Int,
    val stalled: Int,
    val close: Int,
    val scrim: Int,
    val accentOverridden: Boolean = false
) {
    /**
     * Apply a user accent on top of the theme. Surfaces, text and status colours
     * stay untouched; only primary/on-primary and the selected navigation fill
     * follow the accent.
     */
    fun withAccent(accent: Int?): AppThemeSpec {
        if (accent == null) return this
        val opaque = accent or OPAQUE
        val fills = listOf(background, surface, surface2)
        val primary = accentFor(opaque, fills)
        return copy(
            primary = primary,
            onPrimary = contrastInk(primary),
            activeFill = blend(surface, primary, PRIMARY_CONTAINER_MIX),
            accentOverridden = true
        )
    }
}

private val LEGACY_LIGHT = AppThemeSpec(
    id = APP_THEME_SYSTEM, isNight = false,
    background = LIGHT_BACKGROUND, surface = LIGHT_SURFACE, surface2 = LIGHT_SURFACE2,
    text = LIGHT_TEXT, muted = LIGHT_MUTED, primary = LIGHT_PRIMARY, onPrimary = LIGHT_ON_PRIMARY,
    navContent = LIGHT_MUTED, outline = LIGHT_MUTED, outlineVariant = LIGHT_SURFACE2,
    edge = LIGHT_EDGE, activeFill = LIGHT_ACTIVE, bubbleActiveSurface = LIGHT_BUBBLE,
    switchIdle = LIGHT_SWITCH_IDLE, switchIdleThumb = LIGHT_SWITCH_THUMB, sliderRail = LIGHT_SLIDER_RAIL,
    ripple = LIGHT_RIPPLE, live = LIGHT_LIVE, capped = LIGHT_CAPPED,
    asleep = PALETTE_ASLEEP_LIGHT, stalled = PALETTE_STALLED_LIGHT, close = PALETTE_CLOSE_LIGHT,
    scrim = LIGHT_SCRIM
)

private val LEGACY_DARK = AppThemeSpec(
    id = APP_THEME_DARK, isNight = true,
    background = DARK_BACKGROUND, surface = DARK_SURFACE, surface2 = DARK_SURFACE2,
    text = DARK_TEXT, muted = DARK_MUTED, primary = DARK_PRIMARY, onPrimary = DARK_ON_PRIMARY,
    navContent = DARK_MUTED, outline = DARK_MUTED, outlineVariant = DARK_SURFACE2,
    edge = DARK_EDGE, activeFill = DARK_ACTIVE, bubbleActiveSurface = DARK_BUBBLE,
    switchIdle = DARK_SWITCH_IDLE, switchIdleThumb = DARK_SWITCH_THUMB, sliderRail = DARK_SLIDER_RAIL,
    ripple = DARK_RIPPLE, live = DARK_LIVE, capped = DARK_CAPPED,
    asleep = PALETTE_ASLEEP_DARK, stalled = PALETTE_STALLED_DARK, close = PALETTE_CLOSE_DARK,
    scrim = DARK_SCRIM
)

/** Stable id for a stored app theme; unknown or empty values mean Follow system. */
internal fun normalizeAppThemeId(id: String?): String {
    if (id == APP_THEME_SYSTEM || id == APP_THEME_DARK) return id
    val look = LookTheme.entries.firstOrNull { it.key == id }
    return look?.key ?: APP_THEME_SYSTEM
}

/** Accent preference key: every app theme choice owns its own accent. */
internal fun appThemeAccentKey(id: String?): String = "appAccent.${normalizeAppThemeId(id)}"

/** True when the theme has separate light and dark variants that follow the phone. */
internal fun appThemeFollowsSystem(id: String?): Boolean = when (normalizeAppThemeId(id)) {
    "light", "dark", "amoled" -> false
    else -> true
}

/** Which palette variant applies for [id] while the phone is in [systemNight]. */
internal fun appThemeVariantNight(id: String?, systemNight: Boolean): Boolean = when (normalizeAppThemeId(id)) {
    "light" -> false
    "dark", "amoled" -> true
    else -> systemNight
}

/**
 * Resolve [id] for the current system night, using [systemColors] for Material
 * You. Below Android 12 (or when system colours are unavailable) Material You
 * falls back to Follow system.
 */
internal fun resolveAppTheme(id: String?, systemNight: Boolean, systemColors: SystemColors?): AppThemeSpec {
    val key = normalizeAppThemeId(id)
    return when (key) {
        APP_THEME_SYSTEM -> (if (systemNight) LEGACY_DARK else LEGACY_LIGHT).copy(id = APP_THEME_SYSTEM)
        APP_THEME_DARK -> LEGACY_DARK.copy(id = APP_THEME_DARK)
        else -> {
            val theme = LookTheme.entries.first { it.key == key }
            if (theme == LookTheme.YOU && systemColors == null) {
                return resolveAppTheme(APP_THEME_SYSTEM, systemNight, null)
            }
            val night = appThemeVariantNight(key, systemNight)
            val palette = Palette.of(LookSettings(theme = theme), night, systemColors)
            fromPalette(key, palette)
        }
    }
}

internal fun resolveAppTheme(id: String?, systemNight: Boolean): AppThemeSpec =
    resolveAppTheme(id, systemNight, null)

private fun fromPalette(id: String, p: Palette): AppThemeSpec {
    // Graphite's sidebar is black even in light mode; using it as the page
    // background would put dark text cards on a black page. Use the card as the
    // background whenever the two differ that sharply.
    val background = if (abs(luminance(p.bar) - luminance(p.card)) > BAR_DIFFERS_FROM_CARD) p.card else p.bar
    val surface = p.card
    val surface2 = if (abs(luminance(p.tile) - luminance(surface)) > BAR_DIFFERS_FROM_CARD) {
        blend(surface, p.cardText, OUTLINE_MIX)
    } else p.tile
    val fills = listOf(background, surface, surface2)
    val text = readable(p.cardText, fills, CONTRAST_TEXT)
    val muted = readable(p.cardMuted, fills, CONTRAST_TEXT)
    val primary = accentFor(p.accent, fills)
    val live = readable(p.live, fills, CONTRAST_UI)
    val capped = readable(p.capped, fills, CONTRAST_UI)
    val outline = readable(p.cardMuted, fills, CONTRAST_UI)
    val switchIdle = blend(surface, muted, SWITCH_IDLE_MIX)
    val isNight = luminance(background) < 0.5f
    return AppThemeSpec(
        id = id, isNight = isNight,
        background = background, surface = surface, surface2 = surface2,
        text = text, muted = muted, primary = primary, onPrimary = contrastInk(primary),
        navContent = muted, outline = outline, outlineVariant = blend(surface, text, OUTLINE_MIX),
        edge = blend(surface, text, OUTLINE_MIX),
        activeFill = blend(surface, primary, PRIMARY_CONTAINER_MIX),
        bubbleActiveSurface = p.card,
        switchIdle = switchIdle,
        switchIdleThumb = readable(p.card, listOf(switchIdle), CONTRAST_TEXT),
        sliderRail = p.track, ripple = p.ripple,
        live = live, capped = capped,
        asleep = readable(p.asleep, fills, CONTRAST_UI),
        stalled = readable(p.stalled, fills, CONTRAST_UI),
        close = readable(p.close, fills, CONTRAST_UI),
        scrim = p.scrim
    )
}

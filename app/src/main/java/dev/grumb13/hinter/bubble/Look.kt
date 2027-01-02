package dev.grumb13.hinter.bubble

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val BERRY_DARK = 0x3D425F
private const val BERRY_MID = 0x7A7385
private const val BERRY_GLOW = 0xAA9089
private const val BERRY_BOLD = 0x987D8C
private const val BERRY_LIGHT = 0xCDC1C0
private const val SAGE_DARK = 0x394326
private const val SAGE_MID = 0x5E6A4F
private const val SAGE_GLOW = 0x9CB878
private const val SAGE_BOLD = 0x5E6A4F
private const val SAGE_LIGHT = 0xFDF0EA
private const val CURRANT_DARK = 0x2C1D3B
private const val CURRANT_MID = 0x63356C
private const val CURRANT_GLOW = 0xD0D44B
private const val CURRANT_BOLD = 0xB93C4A
private const val CURRANT_LIGHT = 0xFBF7CC
private const val DAWN_DARK = 0x10182F
private const val DAWN_MID = 0x455799
private const val DAWN_GLOW = 0xE2A9CA
private const val DAWN_BOLD = 0x455799
private const val DAWN_LIGHT = 0xFEF5EE
private const val IVORY_DARK = 0x1A1712
private const val IVORY_MID = 0x524841
private const val IVORY_GLOW = 0xB5B1AD
private const val IVORY_BOLD = 0x746E61
private const val IVORY_LIGHT = 0xD8D3CD
private const val BISCUIT_DARK = 0x0B1513
private const val BISCUIT_MID = 0x5A4740
private const val BISCUIT_GLOW = 0xD7A888
private const val BISCUIT_BOLD = 0x298F60
private const val BISCUIT_LIGHT = 0xF1E9E6
private const val WHEAT_DARK = 0x270601
private const val WHEAT_MID = 0xD4824C
private const val WHEAT_GLOW = 0xFECB92
private const val WHEAT_BOLD = 0x6499A7
private const val WHEAT_LIGHT = 0xF5F3EA
private const val ROSE_DARK = 0x0A100E
private const val ROSE_MID = 0x505950
private const val ROSE_GLOW = 0xF29DBA
private const val ROSE_BOLD = 0xC23036
private const val ROSE_LIGHT = 0xF0DFF1
private const val AQUA_DARK = 0x013330
private const val AQUA_MID = 0x1CB5B0
private const val AQUA_GLOW = 0x79D7D4
private const val AQUA_BOLD = 0x1CB5B0
private const val AQUA_LIGHT = 0xF8FCFF
private const val ROUND_BAR_DP = 24f
private const val ROUND_CARD_DP = 28f
private const val ROUND_TILE_DP = 10f
private const val ROUND_HANDLE_DP = 5f
private const val SOFT_BAR_DP = 16f
private const val SOFT_CARD_DP = 20f
private const val SOFT_TILE_DP = 8f
private const val SOFT_HANDLE_DP = 4f
private const val SHARP_BAR_DP = 6f
private const val SHARP_CARD_DP = 10f
private const val SHARP_TILE_DP = 4f
private const val LOW_SWIPE_DP = 48
private const val MID_SWIPE_DP = 24
private const val ICON_RING_S_DP = 40
private const val ICON_GLYPH_S_DP = 28
private const val ICON_RING_M_DP = 46
private const val ICON_GLYPH_M_DP = 34
private const val ICON_RING_L_DP = 52
private const val ICON_GLYPH_L_DP = 40
private const val COMPACT_PANEL_FRACTION = 0.72f
private const val NORMAL_PANEL_FRACTION = 0.86f
private const val CALM_ANIM_FACTOR = 1.4f
private const val FAST_ANIM_FACTOR = 0.65f
private const val ACCENT_LINE_ALPHA = 0x24
private const val YOU_NIGHT_WALL_FRACTION = 0.25f
private const val YOU_LIGHT_TILE_FRACTION = 0.24f
private const val YOU_LIGHT_DOCK_FRACTION = 0.35f
private const val YOU_LIGHT_LINE_ALPHA = 0x1A
private const val YOU_LIGHT_WALL_FRACTION = 0.35f
private const val BAR_DARKEN_LUMINANCE_MAX = 0.02f
private const val BAR_DARKEN_FRACTION = 0.1f
private const val DARK_TILE_FRACTION = 0.22f
private const val DARK_CARD_FRACTION = 0.10f
private const val CONTRAST_TEXT_MIN = 4.5f
private const val DARK_DOCK_FRACTION = 0.10f
private const val CONTRAST_UI_MIN = 3f
private const val CONTRAST_CARD_TEXT_MIN = 7f
private const val DARK_CARD_MUTED_FRACTION = 0.35f
private const val DARK_TRACK_FRACTION = 0.35f
private const val DARK_WALL_FRACTION = 0.55f
private const val LIGHT_TILE_FRACTION = 0.18f
private const val LIGHT_CARD_FRACTION = 0.55f
private const val LIGHT_DOCK_FRACTION = 0.08f
private const val LIGHT_CARD_MUTED_FRACTION = 0.35f
private const val LIGHT_LINE_ALPHA = 0x1A
private const val LIGHT_TRACK_FRACTION = 0.35f
private const val LIGHT_WALL_FRACTION = 0.45f
private const val PERCENT_FULL = 100
private const val ALPHA_MAX = 255
private const val PERCENT_SCALE = 100f
private const val FPS_STRIPE_HUE = 120f
private const val FPS_STRIPE_SATURATION = 0.62f
private const val FPS_STRIPE_VALUE = 0.86f
private const val RGB_MASK = 0x00FFFFFF
private const val ALPHA_SHIFT = 24
private const val DARK_FILL_LUMINANCE_MAX = 0.18f
private const val ACCENT_CONTRAST_STEPS = 20
private const val ACCENT_FADE_FRACTION = 0.04f
private const val WCAG_LUMINANCE_OFFSET = 0.05f
private const val READABLE_ADJUST_STEPS = 40
private const val READABLE_FADE_FRACTION = 0.08f
private const val SRGB_CHANNEL_MAX = 255.0
private const val SRGB_LINEAR_THRESHOLD = 0.03928
private const val SRGB_LINEAR_SLOPE = 12.92
private const val SRGB_GAMMA_OFFSET = 0.055
private const val SRGB_GAMMA_SCALE = 1.055
private const val SRGB_GAMMA_EXPONENT = 2.4
private const val LUMA_RED_WEIGHT = 0.2126
private const val RED_SHIFT = 16
private const val CHANNEL_MASK = 0xFF
private const val LUMA_GREEN_WEIGHT = 0.7152
private const val GREEN_SHIFT = 8
private const val LUMA_BLUE_WEIGHT = 0.0722
private const val CHANNEL_MAX = 255
private const val HUE_DEGREES = 360f
private const val HUE_SECTOR_DEGREES = 60f
private const val HSV_SECTOR_CYAN = 3
private const val HSV_SECTOR_BLUE = 4
private const val CHANNEL_MAX_F = 255f
private const val HEX_RGB_MASK = 0xFFFFFF

/*
 * Lab 9: the overlay's look and feel, set on the settings pages (plan
 * notes/2026-12-13-customization-plan.md, mockup notes/2026-12-13-redesign-mockup.html).
 * Pure Kotlin (no Android classes), so every rule here is unit-tested.
 * The defaults give the look and behaviour of lab 8d, except for the lab 9
 * panel redesign itself (floating bar, tongue, thin card border).
 */

/**
 * The colour themes. [YOU] takes the phone's own colours (Android 12+). The ones
 * with a [swatch] are made from a set of picked colours and follow light/dark mode.
 */
enum class LookTheme(val key: String, val swatch: Swatch? = null) {
    GRAPHITE("graphite"), AMOLED("amoled"), LIGHT("light"), YOU("you"),
    BERRY("berry", Swatch(BERRY_DARK, BERRY_MID, BERRY_GLOW, BERRY_BOLD, BERRY_LIGHT)),
    SAGE("sage", Swatch(SAGE_DARK, SAGE_MID, SAGE_GLOW, SAGE_BOLD, SAGE_LIGHT)),
    CURRANT("currant", Swatch(CURRANT_DARK, CURRANT_MID, CURRANT_GLOW, CURRANT_BOLD, CURRANT_LIGHT)),
    DAWN("dawn", Swatch(DAWN_DARK, DAWN_MID, DAWN_GLOW, DAWN_BOLD, DAWN_LIGHT)),
    IVORY("ivory", Swatch(IVORY_DARK, IVORY_MID, IVORY_GLOW, IVORY_BOLD, IVORY_LIGHT)),
    BISCUIT("biscuit", Swatch(BISCUIT_DARK, BISCUIT_MID, BISCUIT_GLOW, BISCUIT_BOLD, BISCUIT_LIGHT)),
    WHEAT("wheat", Swatch(WHEAT_DARK, WHEAT_MID, WHEAT_GLOW, WHEAT_BOLD, WHEAT_LIGHT)),
    ROSE("rose", Swatch(ROSE_DARK, ROSE_MID, ROSE_GLOW, ROSE_BOLD, ROSE_LIGHT)),
    AQUA("aqua", Swatch(AQUA_DARK, AQUA_MID, AQUA_GLOW, AQUA_BOLD, AQUA_LIGHT))
}

/** The colours (RGB) a theme is made from: [glow] is the accent on dark, [bold] the one on light. */
data class Swatch(val dark: Int, val mid: Int, val glow: Int, val bold: Int, val light: Int)

/** Corner shapes in dp: the bar, the panel card, the bar's tiles and the handle. */
enum class Corners(val key: String, val barDp: Float, val cardDp: Float, val tileDp: Float, val handleDp: Float) {
    ROUND("round", ROUND_BAR_DP, ROUND_CARD_DP, ROUND_TILE_DP, ROUND_HANDLE_DP),
    SOFT("soft", SOFT_BAR_DP, SOFT_CARD_DP, SOFT_TILE_DP, SOFT_HANDLE_DP),
    SHARP("sharp", SHARP_BAR_DP, SHARP_CARD_DP, SHARP_TILE_DP, 2f)
}

/** When the handle shows its stripe. */
enum class StripeShow(val key: String) { OFF("off"), RUNNING("running"), ALWAYS("always") }

/** What colours the stripe. */
enum class StripeColor(val key: String) { STATUS("status"), FPS("fps"), APP("app"), FIXED("fixed") }

/** One stripe per app, one for all, or a dot per app. */
enum class StripeStyle(val key: String) { PER_APP("perapp"), ONE("one"), DOTS("dots") }

/** What holding the edge handle without swiping does. */
enum class HandleLongPress(val key: String) { MOVE("move"), OPEN("open"), OFF("off") }

/** How far a swipe in from the edge goes before the bar opens; 0 dp = the system's touch slop (lab 8). */
enum class Sensitivity(val key: String, val swipeDp: Int) {
    LOW("low", LOW_SWIPE_DP), MID("mid", MID_SWIPE_DP), HIGH("high", 0)
}

/** The apps' rings in the bar. */
enum class IconSize(val key: String, val ringDp: Int, val iconDp: Int) {
    S("s", ICON_RING_S_DP, ICON_GLYPH_S_DP), M("m", ICON_RING_M_DP, ICON_GLYPH_M_DP), L(
        "l", ICON_RING_L_DP, ICON_GLYPH_L_DP
    )
}

/** The panel's share of the room beside the bar; [LARGE] = all of it (lab 8). */
enum class PanelSize(val key: String, val fraction: Float, val shortLabel: String) {
    COMPACT("compact", COMPACT_PANEL_FRACTION, "S"),
    NORMAL("normal", NORMAL_PANEL_FRACTION, "M"),
    LARGE("large", 1f, "L");

    /** Cycles Compact -> Normal -> Large -> Compact. */
    fun next(): PanelSize = when (this) {
        COMPACT -> NORMAL
        NORMAL -> LARGE
        LARGE -> COMPACT
    }

    companion object {
        fun fromKey(key: String?): PanelSize? = entries.firstOrNull { it.key == key }
    }
}

/** A tap outside the open panel: back to the bar (lab 8) or close it all. */
enum class Outside(val key: String) { BAR("bar"), CLOSE("close") }

enum class OutsideTapAction { TO_BAR, COLLAPSE }

/** The app's animation speed, as a factor on every duration; 0 = no animations. */
enum class AnimSpeed(val key: String, val factor: Float) {
    CALM("calm", CALM_ANIM_FACTOR), NORMAL("normal", 1f), FAST("fast", FAST_ANIM_FACTOR), OFF("off", 0f);

    fun durationMillis(base: Long): Long =
        if (this == OFF) 0L else (base * factor).roundToInt().toLong().coerceAtLeast(if (base > 0) 1L else 0L)

    fun delayMillis(base: Long): Long =
        if (this == OFF) 0L else (base * factor).roundToInt().toLong().coerceAtLeast(0L)

    fun scaleSpringStiffness(base: Float): Float =
        if (this == OFF) base else (base / (factor * factor)).coerceAtLeast(1f)
}

/** The colours a user can set by hand, each over the theme's own. */
enum class ColorKey(val key: String) {
    FRAME("frame"), BAR("bar"), ACCENT("accent"), TILE("tile"), TEXT("text"), CLOSE("close"),
    LIVE("live"), CAPPED("capped"), ASLEEP("asleep"), STALLED("stalled"),
    HANDLE("handle"), STRIPE("stripe"), SELECTED("selected"),
    PLUS_SYMBOL("plusSymbol"), PLUS_BACKGROUND("plusBackground"), PLUS_RING("plusRing"),
    BADGE("badge"), ACTION_ICONS("actionIcons"), ACTION_LABELS("actionLabels"), AWAKE("awake")
}

/** Every look setting; the defaults are lab 8's look and behaviour. */
data class LookSettings(
    val theme: LookTheme = LookTheme.GRAPHITE,
    val colors: Map<ColorKey, Int> = emptyMap(),
    /** The sidebar's see-through part, 0..[SEE_THROUGH_MAX] %. */
    val seeThrough: Int = 0,
    val corners: Corners = Corners.ROUND,
    val stripeShow: StripeShow = StripeShow.RUNNING,
    val stripeColor: StripeColor = StripeColor.STATUS,
    val stripeStyle: StripeStyle = StripeStyle.PER_APP,
    /** "31 fps" under the apps in the bar. */
    val showFps: Boolean = true,
    /** The ring fills with the frame rate; off = always full. */
    val ringFps: Boolean = true,
    /** Dragging the handle no longer moves it. */
    val lock: Boolean = false,
    /** What holding the handle does (default: hold to move up/down). */
    val longPress: HandleLongPress = HandleLongPress.MOVE,
    val sensitivity: Sensitivity = Sensitivity.HIGH,
    /** The handle's window: how wide a strip of the edge catches a swipe. */
    val gripDp: Int = 30,
    val haptics: Boolean = false,
    val anim: AnimSpeed = AnimSpeed.NORMAL,
    val handleLenDp: Int = 72,
    val handleThickDp: Int = 10,
    /** The handle fades to [DIM_ALPHA] after a while without a touch. */
    val dim: Boolean = true,
    /** The handle moves a few pixels now and then, so it does not wear one spot of the screen. */
    val shift: Boolean = true,
    /** App names under the apps (where no fps is shown). */
    val names: Boolean = false,
    val iconSize: IconSize = IconSize.M,
    val panelSize: PanelSize = PanelSize.LARGE,
    /** How dark the screen behind the panel gets, %; -1 = the theme's own. */
    val scrimPercent: Int = -1,
    val outside: Outside = Outside.BAR
) {
    /** Changes only the FPS text under sidebar icons; it never changes the 30 fps cap. */
    fun withFpsDisplay(enabled: Boolean): LookSettings = copy(showFps = enabled)

    /** Reset on the Behavior page: what touches do goes back, the look stays. */
    fun behaviorReset(): LookSettings = LookSettings().let {
        copy(longPress = it.longPress, sensitivity = it.sensitivity, gripDp = it.gripDp,
            haptics = it.haptics, outside = it.outside)
    }

    /** Reset on the Appearance page: the other way round. [shift] is a feature on the Settings page. */
    fun appearanceReset(): LookSettings = LookSettings(longPress = longPress, sensitivity = sensitivity,
        gripDp = gripDp, haptics = haptics, outside = outside, shift = shift)

    companion object {
        const val SEE_THROUGH_MAX = 40
        const val GRIP_MIN = 10
        const val GRIP_MAX = 40
        const val LEN_MIN = 48
        const val LEN_MAX = 120
        const val THICK_MIN = 6
        const val THICK_MAX = 14
        const val SCRIM_MAX = 80
        const val DIM_ALPHA = 0.4f
        const val DIM_AFTER_MS = 3000L

        const val SHIFT_EVERY_MS = 3 * 60_000L
        private val SHIFT_STEPS_DP = intArrayOf(0, 2, 4, 2, 0, -2, -4, -2)

        /** How far the handle sits from its own height at [step], in dp. */
        fun shiftDp(step: Int): Int = SHIFT_STEPS_DP[step.mod(SHIFT_STEPS_DP.size)]

        private const val P = "look_"
        private const val COLOR_P = "look_color_"

        /** Reads the stored settings; anything missing or unknown keeps its default. */
        fun fromMap(m: Map<String, *>): LookSettings {
            val d = LookSettings()
            fun str(k: String) = m[P + k] as? String
            fun int(k: String, def: Int, lo: Int, hi: Int) = ((m[P + k] as? Int) ?: def).coerceIn(lo, hi)
            fun bool(k: String, def: Boolean) = (m[P + k] as? Boolean) ?: def
            fun <E : Enum<E>> pick(k: String, all: Array<E>, keyOf: (E) -> String, def: E): E {
                val s = str(k) ?: return def
                return all.firstOrNull { keyOf(it) == s } ?: def
            }
            val colors = LinkedHashMap<ColorKey, Int>()
            ColorKey.entries.forEach { c -> (m[COLOR_P + c.key] as? Int)?.let { colors[c] = it or OPAQUE } }
            val scrim = (m[P + "scrim"] as? Int) ?: d.scrimPercent
            return LookSettings(
                theme = pick("theme", LookTheme.entries.toTypedArray(), { it.key }, d.theme),
                colors = colors,
                seeThrough = int("seeThrough", d.seeThrough, 0, SEE_THROUGH_MAX),
                corners = pick("corners", Corners.entries.toTypedArray(), { it.key }, d.corners),
                stripeShow = pick("stripeShow", StripeShow.entries.toTypedArray(), { it.key }, d.stripeShow),
                stripeColor = pick("stripeColor", StripeColor.entries.toTypedArray(), { it.key }, d.stripeColor),
                stripeStyle = pick("stripeStyle", StripeStyle.entries.toTypedArray(), { it.key }, d.stripeStyle),
                showFps = bool("showFps", d.showFps),
                ringFps = bool("ringFps", d.ringFps),
                lock = bool("lock", d.lock),
                longPress = pick("longPress", HandleLongPress.entries.toTypedArray(), { it.key }, d.longPress),
                sensitivity = pick("sensitivity", Sensitivity.entries.toTypedArray(), { it.key }, d.sensitivity),
                gripDp = int("grip", d.gripDp, GRIP_MIN, GRIP_MAX),
                haptics = bool("haptics", d.haptics),
                anim = pick("anim", AnimSpeed.entries.toTypedArray(), { it.key }, d.anim),
                handleLenDp = int("handleLen", d.handleLenDp, LEN_MIN, LEN_MAX),
                handleThickDp = int("handleThick", d.handleThickDp, THICK_MIN, THICK_MAX),
                dim = bool("dim", d.dim),
                shift = bool("shift", d.shift),
                names = bool("names", d.names),
                iconSize = pick("iconSize", IconSize.entries.toTypedArray(), { it.key }, d.iconSize),
                panelSize = pick("panelSize", PanelSize.entries.toTypedArray(), { it.key }, d.panelSize),
                scrimPercent = if (scrim < 0) -1 else scrim.coerceAtMost(SCRIM_MAX),
                outside = pick("outside", Outside.entries.toTypedArray(), { it.key }, d.outside)
            )
        }

        /** The color keys as stored, so an edit can remove the ones no longer set. */
        val colorPrefKeys: List<String> get() = ColorKey.entries.map { COLOR_P + it.key }
    }

    /** Every value to store (String, Int or Boolean); colours only where set. */
    fun toMap(): Map<String, Any> {
        val m = LinkedHashMap<String, Any>()
        m[P + "theme"] = theme.key
        m[P + "seeThrough"] = seeThrough
        m[P + "corners"] = corners.key
        m[P + "stripeShow"] = stripeShow.key
        m[P + "stripeColor"] = stripeColor.key
        m[P + "stripeStyle"] = stripeStyle.key
        m[P + "showFps"] = showFps
        m[P + "ringFps"] = ringFps
        m[P + "lock"] = lock
        m[P + "longPress"] = longPress.key
        m[P + "sensitivity"] = sensitivity.key
        m[P + "grip"] = gripDp
        m[P + "haptics"] = haptics
        m[P + "anim"] = anim.key
        m[P + "handleLen"] = handleLenDp
        m[P + "handleThick"] = handleThickDp
        m[P + "dim"] = dim
        m[P + "shift"] = shift
        m[P + "names"] = names
        m[P + "iconSize"] = iconSize.key
        m[P + "panelSize"] = panelSize.key
        m[P + "scrim"] = scrimPercent
        m[P + "outside"] = outside.key
        colors.forEach { (k, v) -> m[COLOR_P + k.key] = v or OPAQUE }
        return m
    }

    /** A short line for the log. */
    fun describe(): String = "theme ${theme.key}" +
        (if (colors.isNotEmpty()) " + ${colors.size} own colour(s)" else "") +
        ", see-through $seeThrough %, corners ${corners.key}, stripe " +
            "${stripeShow.key}/${stripeColor.key}/${stripeStyle.key}" +
        ", fps label ${onOff(showFps)}, ring by fps ${onOff(ringFps)}, names ${onOff(names)}, icons ${iconSize.key}" +
        "; handle ${handleLenDp}x$handleThickDp dp, grip $gripDp dp, swipe ${sensitivity.key}" +
        ", long-press ${longPress.key}, lock ${onOff(lock)}, dim ${onOff(dim)}, shift ${onOff(shift)}, haptics " +
            "${onOff(haptics)}, animations ${anim.key}" +
        "; panel ${panelSize.key}, darken ${if (scrimPercent < 0) "theme" else "$scrimPercent %"}, outside " +
            "${outside.key}"

    private fun onOff(b: Boolean) = if (b) "on" else "off"
}

private const val OPAQUE = 0xFF000000.toInt()

/** The phone's own colours (Material You), read on Android 12+. */
data class SystemColors(
    val accent100: Int, val accent200: Int, val accent900: Int,
    val neutral50: Int, val neutral800: Int, val neutral900: Int,
    val neutralVariant200: Int, val neutralVariant700: Int, val neutralVariant800: Int, val neutralVariant900: Int
)

/** Every colour the overlay draws with (ARGB). */
data class Palette(
    val bar: Int,
    val text: Int,
    val tile: Int,
    val dock: Int,
    val accent: Int,
    val ink: Int,
    val live: Int,
    val capped: Int,
    val asleep: Int,
    val stalled: Int,
    val close: Int,
    val card: Int,
    val cardText: Int,
    val cardMuted: Int,
    val line: Int,
    val track: Int,
    val ripple: Int,
    val scrim: Int,
    /** Behind the settings page's preview (a stand-in for the wallpaper). */
    val wall: Int,
    /** [bar] with the see-through part applied: what the handle and bar are filled with. */
    val barFill: Int = bar,
    /** Border and pointer colour of the open bubble panel; defaults to the theme's accent. */
    val frame: Int = accent,
    /** Background of the edge handle; defaults to the sidebar fill. */
    val handle: Int = barFill,
    /** Handle stripe for Fixed/Always; defaults to the theme's accent. */
    val stripe: Int = accent,
    /** Outline of the selected app in the sidebar; defaults to the theme's accent. */
    val selected: Int = accent,
    /** Plus symbol, its background and ring; each defaults from the theme. */
    val plusSymbol: Int = text,
    val plusBackground: Int = tile,
    val plusRing: Int = accent,
    /** Moon badge in the sidebar; defaults to the theme's accent. */
    val badge: Int = accent,
    /** Bottom-bar action icons and labels; both resolve readable on [dock]. */
    val actionIcons: Int = text,
    val actionLabels: Int = text,
    /** Raw Awake-active colour; defaults to the resolved accent and is made readable by [awakeOnColor]. */
    val awake: Int = accent
) {
    companion object {
        /** Graphite = lab 8's colours; the card follows the phone's light or dark mode, as before. */
        fun graphite(night: Boolean) = Palette(
            bar = 0xFF000000.toInt(), text = 0xFFC9CCD3.toInt(), tile = 0xFF24262B.toInt(), dock = 0xFF121316.toInt(),
            accent = 0xFFE6E8EC.toInt(), ink = 0xFF111111.toInt(),
            live = 0xFF5FD38D.toInt(), capped = 0xFFE3C04F.toInt(), asleep = 0xFF6B6F78.toInt(),
            stalled = 0xFFE5534B.toInt(), close = 0xFFC46A66.toInt(),
            card = if (night) 0xFF1A1B1F.toInt() else 0xFFFFFFFF.toInt(),
            cardText = if (night) 0xFFE8E9EC.toInt() else 0xFF16171B.toInt(),
            cardMuted = if (night) 0xFF9A9DA5.toInt() else 0xFF5F626B.toInt(),
            line = if (night) 0x14FFFFFF else 0x14000000,
            track = 0xFF2B2D33.toInt(), ripple = 0x33FFFFFF,
            scrim = if (night) 0xB3000000.toInt() else 0x99000000.toInt(),
            wall = 0xFF2C3440.toInt()
        )

        val AMOLED = Palette(
            bar = 0xFF000000.toInt(), text = 0xFFE8E9EC.toInt(), tile = 0xFF141517.toInt(), dock = 0xFF000000.toInt(),
            accent = 0xFFFFFFFF.toInt(), ink = 0xFF000000.toInt(),
            live = 0xFF4ADE80.toInt(), capped = 0xFFFACC15.toInt(), asleep = 0xFF5B5F68.toInt(),
            stalled = 0xFFF25C54.toInt(), close = 0xFFE06A64.toInt(),
            card = 0xFF000000.toInt(), cardText = 0xFFE8E9EC.toInt(), cardMuted = 0xFF9A9DA5.toInt(),
            line = 0x21FFFFFF, track = 0xFF1E2024.toInt(), ripple = 0x33FFFFFF,
            scrim = 0xCC000000.toInt(), wall = 0xFF15181E.toInt()
        )

        val LIGHT = Palette(
            bar = 0xFFF3F4F6.toInt(), text = 0xFF2B2D32.toInt(), tile = 0xFFE2E4E8.toInt(), dock = 0xFFEBEDF0.toInt(),
            accent = 0xFF1F2125.toInt(), ink = 0xFFFFFFFF.toInt(),
            // capped/asleep: at least 3:1 against bar, tile and dock (WCAG 1.4.11), so the
            // ring states stay apart on the light fills (were 2.4-2.8:1).
            live = 0xFF1E9E5A.toInt(), capped = 0xFF9A6E00.toInt(), asleep = 0xFF737A84.toInt(),
            stalled = 0xFFD4433B.toInt(), close = 0xFFC0413B.toInt(),
            card = 0xFFFFFFFF.toInt(), cardText = 0xFF16171B.toInt(), cardMuted = 0xFF5F626B.toInt(),
            line = 0x1A000000, track = 0xFFD5D8DD.toInt(), ripple = 0x1F000000,
            scrim = 0x66000000, wall = 0xFFC4CED8.toInt()
        )

        /** Material You from the phone's colours; follows system light/dark mode. */
        fun you(sys: SystemColors, night: Boolean): Palette {
            val g = graphite(night)
            return if (night) {
                g.copy(
                    bar = sys.neutral900, text = sys.accent100, tile = sys.neutralVariant800,
                    dock = sys.neutralVariant900, accent = sys.accent200, ink = sys.accent900, frame = sys.accent200,
                    card = sys.neutral800, cardText = sys.neutral50, cardMuted = sys.neutralVariant200,
                    line = withAlpha(sys.accent200, ACCENT_LINE_ALPHA), track = sys.neutralVariant700,
                    scrim = 0xB3000000.toInt(), wall = blend(
                        sys.neutralVariant700, sys.accent200, YOU_NIGHT_WALL_FRACTION
                    )
                )
            } else {
                LIGHT.copy(
                    bar = sys.neutral50,
                    text = sys.neutral900,
                    tile = blend(sys.neutral50, sys.accent200, YOU_LIGHT_TILE_FRACTION),
                    dock = blend(sys.neutral50, sys.neutralVariant200, YOU_LIGHT_DOCK_FRACTION),
                    accent = sys.accent900,
                    ink = sys.neutral50,
                    frame = sys.accent900,
                    card = sys.neutral50,
                    cardText = sys.neutral900,
                    cardMuted = sys.neutralVariant700,
                    line = withAlpha(sys.neutral900, YOU_LIGHT_LINE_ALPHA),
                    track = sys.neutralVariant200,
                    ripple = 0x1F000000,
                    scrim = 0x66000000,
                    wall = blend(sys.neutralVariant200, sys.accent200, YOU_LIGHT_WALL_FRACTION)
                )
            }
        }

        /** A theme made from [w]. Every colour that carries meaning is moved until it reads on its fills. */
        fun from(w: Swatch, night: Boolean): Palette {
            val black = 0xFF000000.toInt()
            val white = 0xFFFFFFFF.toInt()
            val light = w.light or black
            val mid = w.mid or black
            if (night) {
                var bar = w.dark or black
                while (luminance(bar) > BAR_DARKEN_LUMINANCE_MAX) bar = blend(bar, black, BAR_DARKEN_FRACTION)
                val tile = blend(bar, mid, DARK_TILE_FRACTION)
                val fills = listOf(bar, tile)
                val accent = accentFor(w.glow or black, fills)
                val card = blend(bar, mid, DARK_CARD_FRACTION)
                val g = graphite(true)
                return g.copy(
                    bar = bar, text = readable(
                        light, fills, CONTRAST_TEXT_MIN
                    ), tile = tile, dock = blend(bar, mid, DARK_DOCK_FRACTION),
                    accent = accent, ink = contrastInk(accent), frame = accent,
                    live = readable(g.live, fills, CONTRAST_UI_MIN), capped = readable(
                        g.capped, fills, CONTRAST_UI_MIN
                    ),
                    asleep = readable(g.asleep, fills, CONTRAST_UI_MIN), stalled = readable(
                        g.stalled, fills, CONTRAST_UI_MIN
                    ),
                    close = readable(g.close, fills, CONTRAST_UI_MIN),
                    card = card, cardText = readable(light, listOf(card), CONTRAST_CARD_TEXT_MIN),
                    cardMuted = readable(blend(light, card, DARK_CARD_MUTED_FRACTION), listOf(card), CONTRAST_TEXT_MIN),
                    line = withAlpha(accent, ACCENT_LINE_ALPHA), track = blend(bar, mid, DARK_TRACK_FRACTION),
                    wall = blend(bar, mid, DARK_WALL_FRACTION)
                )
            }
            val tile = blend(light, mid, LIGHT_TILE_FRACTION)
            val fills = listOf(light, tile)
            val accent = accentFor(w.bold or black, fills)
            val card = blend(light, white, LIGHT_CARD_FRACTION)
            val dark = w.dark or black
            return LIGHT.copy(
                bar = light, text = readable(dark, fills, CONTRAST_TEXT_MIN), tile = tile, dock = blend(
                    light, mid, LIGHT_DOCK_FRACTION
                ),
                accent = accent, ink = contrastInk(accent), frame = accent,
                live = readable(LIGHT.live, fills, CONTRAST_UI_MIN), capped = readable(
                    LIGHT.capped, fills, CONTRAST_UI_MIN
                ),
                asleep = readable(LIGHT.asleep, fills, CONTRAST_UI_MIN), stalled = readable(
                    LIGHT.stalled, fills, CONTRAST_UI_MIN
                ),
                close = readable(LIGHT.close, fills, CONTRAST_UI_MIN),
                card = card, cardText = readable(dark, listOf(card), CONTRAST_CARD_TEXT_MIN),
                cardMuted = readable(blend(dark, card, LIGHT_CARD_MUTED_FRACTION), listOf(card), CONTRAST_TEXT_MIN),
                line = withAlpha(dark, LIGHT_LINE_ALPHA), track = blend(light, mid, LIGHT_TRACK_FRACTION),
                wall = blend(light, mid, LIGHT_WALL_FRACTION)
            )
        }

        /** The palette of a theme without a swatch of its own. */
        private fun builtIn(theme: LookTheme, night: Boolean, sys: SystemColors?): Palette = when {
            theme == LookTheme.AMOLED -> AMOLED
            theme == LookTheme.LIGHT -> LIGHT
            theme == LookTheme.YOU && sys != null -> you(sys, night)
            else -> graphite(night)
        }

        /** [p] with the user's own colour [v] for [k]. */
        private fun withColor(p: Palette, k: ColorKey, v: Int): Palette = when (k) {
            ColorKey.FRAME -> p.copy(frame = v)
            ColorKey.BAR -> p.copy(bar = v)
            ColorKey.ACCENT -> p.copy(accent = v)
            ColorKey.TILE -> p.copy(tile = v, dock = v)
            ColorKey.TEXT -> p.copy(text = v)
            ColorKey.CLOSE -> p.copy(close = v)
            ColorKey.LIVE -> p.copy(live = v)
            ColorKey.CAPPED -> p.copy(capped = v)
            ColorKey.ASLEEP -> p.copy(asleep = v)
            ColorKey.STALLED -> p.copy(stalled = v)
            ColorKey.HANDLE -> p.copy(handle = v)
            ColorKey.STRIPE -> p.copy(stripe = v)
            ColorKey.SELECTED -> p.copy(selected = v)
            ColorKey.PLUS_SYMBOL -> p.copy(plusSymbol = v)
            ColorKey.PLUS_BACKGROUND -> p.copy(plusBackground = v)
            ColorKey.PLUS_RING -> p.copy(plusRing = v)
            ColorKey.BADGE -> p.copy(badge = v)
            ColorKey.ACTION_ICONS -> p.copy(actionIcons = v)
            ColorKey.ACTION_LABELS -> p.copy(actionLabels = v)
            ColorKey.AWAKE -> p.copy(awake = v)
        }

        /** The palette for [s]: theme, own colours, see-through and darkness. [sys] = null below Android 12. */
        fun of(s: LookSettings, night: Boolean, sys: SystemColors?): Palette {
            val base = s.theme.swatch?.let { from(it, night) } ?: builtIn(s.theme, night, sys)
            val see = s.seeThrough.coerceIn(0, LookSettings.SEE_THROUGH_MAX)
            val baseFill = if (see > 0) withAlpha(
                base.bar, ((PERCENT_FULL - see) * ALPHA_MAX / PERCENT_SCALE).roundToInt()
            ) else base.bar
            val scrim = if (s.scrimPercent >= 0) withAlpha(
                0, (s.scrimPercent.coerceAtMost(LookSettings.SCRIM_MAX) * ALPHA_MAX / PERCENT_SCALE).roundToInt()
            ) else base.scrim
            // First the theme's own palette, then each role's default from the
            // untouched theme, and only then the user's explicit choices: no
            // role copies another role that the user has already overridden.
            val defaults = base.copy(
                barFill = baseFill,
                scrim = scrim,
                handle = baseFill,
                stripe = base.accent,
                selected = base.accent,
                plusBackground = base.tile,
                plusSymbol = base.text,
                plusRing = base.accent,
                badge = base.accent,
                actionIcons = base.text,
                actionLabels = base.text,
                awake = base.accent
            )
            var p = defaults
            s.colors.forEach { (k, v) -> p = withColor(p, k, v) }
            // Awake inherits the resolved overlay accent unless it has its own
            // colour; the remaining readable roles are contrast-adjusted last.
            val awake = s.colors[ColorKey.AWAKE] ?: p.accent
            val plusSymbol = readable(s.colors[ColorKey.PLUS_SYMBOL] ?: base.text, listOf(p.plusBackground), CONTRAST_TEXT_MIN)
            val actionIcons = readable(s.colors[ColorKey.ACTION_ICONS] ?: base.text, listOf(p.dock), CONTRAST_UI_MIN)
            val actionLabels = readable(s.colors[ColorKey.ACTION_LABELS] ?: base.text, listOf(p.dock), CONTRAST_TEXT_MIN)
            return p.copy(
                ink = contrastInk(p.accent),
                awake = awake,
                plusSymbol = plusSymbol,
                actionIcons = actionIcons,
                actionLabels = actionLabels
            )
        }
    }

    /** A colour of this palette by its key (the settings page shows them), with derived roles resolved. */
    fun of(k: ColorKey): Int = when (k) {
        ColorKey.FRAME -> frame
        ColorKey.BAR -> bar
        ColorKey.ACCENT -> accent
        ColorKey.TILE -> dock
        ColorKey.TEXT -> text
        ColorKey.CLOSE -> close
        ColorKey.LIVE -> live
        ColorKey.CAPPED -> capped
        ColorKey.ASLEEP -> asleep
        ColorKey.STALLED -> stalled
        ColorKey.HANDLE -> handle
        ColorKey.STRIPE -> stripe
        ColorKey.SELECTED -> selected
        ColorKey.PLUS_SYMBOL -> plusSymbol
        ColorKey.PLUS_BACKGROUND -> plusBackground
        ColorKey.PLUS_RING -> plusRing
        ColorKey.BADGE -> badge
        ColorKey.ACTION_ICONS -> actionIcons
        ColorKey.ACTION_LABELS -> actionLabels
        ColorKey.AWAKE -> awakeOnColor(this)
    }

    /** The ring colour of [kind]. */
    fun ring(kind: RingKind): Int = when (kind) {
        RingKind.CAPPED -> capped
        RingKind.STALLED -> stalled
        RingKind.ASLEEP -> asleep
        else -> live
    }
}

/** What the small text under an app in the bar says. */
enum class RingLabel { NONE, SHOWN, ASLEEP, STUCK, FPS, NAME }

/** The stripe(s) in the handle: one colour per stripe (or dot). Empty = no stripe. */
data class StripePlan(val colors: List<Int>, val dots: Boolean = false) {
    companion object {
        val NONE = StripePlan(emptyList())
    }
}

object LookRules {
    /** A tap outside the open panel follows the saved choice; outside the bar always closes it. */
    fun outsideTap(inBar: Boolean, outside: Outside): OutsideTapAction = when {
        inBar || outside == Outside.CLOSE -> OutsideTapAction.COLLAPSE
        else -> OutsideTapAction.TO_BAR
    }

    /** The label under an app in the bar (N fps / asleep / stuck / optional name; no "shown"). */
    fun label(r: RingState?, s: LookSettings, appName: String? = null): RingLabel = when {
        r == null -> RingLabel.NONE
        r.kind == RingKind.STALLED -> RingLabel.STUCK
        r.kind == RingKind.ASLEEP -> RingLabel.ASLEEP
        s.showFps && r.fps != null -> RingLabel.FPS
        s.names && !appName.isNullOrBlank() -> RingLabel.NAME
        else -> RingLabel.NONE
    }

    /** How much of the ring is drawn: the frame rate's share, or all of it. */
    fun fill(r: RingState, s: LookSettings): Float = if (s.ringFps) r.fill.coerceIn(0f, 1f) else 1f

    /**
     * The handle's stripes for the apps' rings in sidebar order. [appColors]
     * = each app's own colour (same order), used for [StripeColor.APP].
     */
    fun stripes(rings: List<RingState?>, appColors: List<Int?>, s: LookSettings, p: Palette): StripePlan {
        val colors = when {
            s.stripeShow == StripeShow.OFF -> emptyList()
            rings.isNotEmpty() -> rings.mapIndexed { i, r -> stripeColor(r, appColors.getOrNull(i), s, p) }
            s.stripeShow == StripeShow.ALWAYS -> listOf(p.stripe)
            else -> emptyList()
        }
        return when {
            colors.isEmpty() -> StripePlan.NONE
            rings.isEmpty() || s.stripeStyle == StripeStyle.PER_APP -> StripePlan(colors)
            s.stripeStyle == StripeStyle.DOTS -> StripePlan(colors, dots = true)
            else -> {
                val stuck = rings.indexOfFirst { it?.kind == RingKind.STALLED }
                StripePlan(listOf(colors[if (stuck >= 0) stuck else 0]))
            }
        }
    }

    fun stripeColor(r: RingState?, appColor: Int?, s: LookSettings, p: Palette): Int = when {
        s.stripeColor == StripeColor.FIXED -> p.stripe
        r?.kind == RingKind.STALLED -> p.stalled
        s.stripeColor == StripeColor.APP -> appColor ?: p.live
        r == null -> p.live
        s.stripeColor != StripeColor.FPS -> p.ring(r.kind)
        r.kind == RingKind.ASLEEP -> p.asleep
        // Red (hardly drawing) through yellow to green (full speed).
        else -> hsv(FPS_STRIPE_HUE * r.fill.coerceIn(0f, 1f), FPS_STRIPE_SATURATION, FPS_STRIPE_VALUE)
    }

    /** The swipe distance before the bar opens, in px: at least the system's [slopPx]. */
    fun openDistancePx(s: LookSettings, density: Float, slopPx: Int): Int =
        maxOf(slopPx, (s.sensitivity.swipeDp * density).roundToInt())

    /** True only for a sufficiently large horizontal swipe directed inward from the handle's edge. */
    fun shouldOpenHandle(onRight: Boolean, deltaX: Float, deltaY: Float, thresholdPx: Int): Boolean {
        val inward = if (onRight) -deltaX else deltaX
        return inward > thresholdPx && inward > abs(deltaY)
    }

    /** Effective long-press action on the handle (respects position lock). */
    fun effectiveLongPress(s: LookSettings): HandleLongPress =
        if (s.longPress == HandleLongPress.MOVE && s.lock) HandleLongPress.OFF else s.longPress
}

/** [c] with alpha [a] (0..255). */
fun withAlpha(c: Int, a: Int): Int = (c and RGB_MASK) or (a.coerceIn(0, ALPHA_MAX) shl ALPHA_SHIFT)

/** Black-ish or white, whichever reads on [c]. */
fun contrastInk(c: Int): Int {
    val dark = 0xFF111111.toInt()
    val light = 0xFFFFFFFF.toInt()
    return if (contrast(dark, c) >= contrast(light, c)) dark else light
}

/** [c] as an accent: seen on [fills] (3:1), and [contrastInk] reads on it (4.5:1). */
fun accentFor(c: Int, fills: List<Int>): Int {
    val towards = if (fills.all { luminance(it) < DARK_FILL_LUMINANCE_MAX }) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
    var out = readable(c, fills, CONTRAST_UI_MIN)
    repeat(ACCENT_CONTRAST_STEPS) {
        if (contrast(contrastInk(out), out) >= CONTRAST_TEXT_MIN) return out
        out = blend(out, towards, ACCENT_FADE_FRACTION)
    }
    return out
}

/**
 * The Awake button's resolved fill while it is on: its own colour, or the
 * overlay accent when it has none, kept readable on the bottom bar. The moon
 * and checkmark on the capsule use [contrastInk] of this fill.
 */
fun awakeOnColor(p: Palette): Int = readable(p.awake, listOf(p.dock), CONTRAST_UI_MIN)

/** WCAG contrast between two opaque colours, 1..21. */
fun contrast(a: Int, b: Int): Float {
    val la = luminance(a)
    val lb = luminance(b)
    return (maxOf(la, lb) + WCAG_LUMINANCE_OFFSET) / (minOf(la, lb) + WCAG_LUMINANCE_OFFSET)
}

/** [c], moved towards white (on dark [fills]) or black until it has [min] contrast on all of them. */
fun readable(c: Int, fills: List<Int>, min: Float): Int {
    val towards = if (fills.all { luminance(it) < DARK_FILL_LUMINANCE_MAX }) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
    var out = c
    repeat(READABLE_ADJUST_STEPS) {
        if (fills.all { f -> contrast(out, f) >= min }) return out
        out = blend(out, towards, READABLE_FADE_FRACTION)
    }
    return towards
}

/** Relative luminance 0..1 (sRGB, WCAG). */
fun luminance(c: Int): Float {
    fun ch(v: Int): Double {
        val x = v / SRGB_CHANNEL_MAX
        return if (x <= SRGB_LINEAR_THRESHOLD) x / SRGB_LINEAR_SLOPE else Math.pow(
            (x + SRGB_GAMMA_OFFSET) / SRGB_GAMMA_SCALE, SRGB_GAMMA_EXPONENT
        )
    }
    return (
        LUMA_RED_WEIGHT * ch((c shr RED_SHIFT) and CHANNEL_MASK) + LUMA_GREEN_WEIGHT * ch(
            (c shr GREEN_SHIFT) and CHANNEL_MASK
        ) + LUMA_BLUE_WEIGHT * ch(c and CHANNEL_MASK)
    ).toFloat()
}

/** [a] mixed with [b]; [t] = 0 gives [a], 1 gives [b]. Opaque. */
fun blend(a: Int, b: Int, t: Float): Int {
    fun mix(sh: Int) = (
        (((a shr sh) and CHANNEL_MASK) * (1 - t)) + (((b shr sh) and CHANNEL_MASK) * t)
    ).roundToInt().coerceIn(0, CHANNEL_MAX)
    return OPAQUE or (mix(RED_SHIFT) shl RED_SHIFT) or (mix(GREEN_SHIFT) shl GREEN_SHIFT) or mix(0)
}

/** An opaque colour from hue 0..360, saturation and value 0..1. */
fun hsv(h: Float, s: Float, v: Float): Int {
    val hh = ((h % HUE_DEGREES) + HUE_DEGREES) % HUE_DEGREES / HUE_SECTOR_DEGREES
    val c = v * s
    val x = c * (1 - abs(hh % 2f - 1))
    val (r, g, b) = when (hh.toInt()) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        HSV_SECTOR_CYAN -> Triple(0f, x, c)
        HSV_SECTOR_BLUE -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val m = v - c
    fun ch(f: Float) = ((f + m) * CHANNEL_MAX_F).roundToInt().coerceIn(0, CHANNEL_MAX)
    return OPAQUE or (ch(r) shl RED_SHIFT) or (ch(g) shl GREEN_SHIFT) or ch(b)
}

/** "#RRGGBB" for [c]. */
fun hex(c: Int): String = String.format(Locale.ROOT, "#%06X", c and HEX_RGB_MASK)

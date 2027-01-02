package dev.grumb13.hinter

import dev.grumb13.hinter.bubble.ColorKey
import dev.grumb13.hinter.bubble.LookSettings
import dev.grumb13.hinter.bubble.LookTheme

private const val OPAQUE = 0xFF000000.toInt()

/** A set of SharedPreferences edits; [puts] and [removes] are committed in one edit. */
internal data class PrefEdits(
    val puts: Map<String, Any> = emptyMap(),
    val removes: Set<String> = emptySet()
) {
    val isEmpty: Boolean get() = puts.isEmpty() && removes.isEmpty()

    fun applyTo(map: MutableMap<String, Any>) {
        removes.forEach { map.remove(it) }
        map.putAll(puts)
    }
}

/** Result of resetting the appearance settings: the look to save and the profile edits already owed. */
internal data class AppearanceReset(val look: LookSettings, val edits: PrefEdits)

/**
 * Per-theme, per-role overlay colour storage. Only explicitly chosen colours are
 * stored, under `overlayColor.<themeId>.<role>`; the light/dark variant and dynamic
 * system colours keep following the theme for every role without an override.
 */
internal object OverlayColorProfiles {
    const val COLOR_PREFIX = "overlayColor."
    const val LEGACY_COLOR_PREFIX = "look_color_"
    const val MIGRATION_KEY = "overlayColorMigrated"
    private const val THEME_KEY = "look_theme"

    /** Legacy global colour -> the new roles it represented in 2.2.1. */
    private val LEGACY_TARGETS: Map<ColorKey, List<ColorKey>> = linkedMapOf(
        ColorKey.FRAME to listOf(ColorKey.FRAME),
        ColorKey.BAR to listOf(ColorKey.BAR, ColorKey.HANDLE),
        ColorKey.ACCENT to listOf(
            ColorKey.ACCENT, ColorKey.PLUS_RING, ColorKey.SELECTED, ColorKey.BADGE, ColorKey.STRIPE
        ),
        ColorKey.TILE to listOf(ColorKey.TILE, ColorKey.PLUS_BACKGROUND),
        ColorKey.TEXT to listOf(
            ColorKey.TEXT, ColorKey.ACTION_ICONS, ColorKey.ACTION_LABELS, ColorKey.PLUS_SYMBOL
        ),
        ColorKey.CLOSE to listOf(ColorKey.CLOSE),
        ColorKey.LIVE to listOf(ColorKey.LIVE),
        ColorKey.CAPPED to listOf(ColorKey.CAPPED),
        ColorKey.ASLEEP to listOf(ColorKey.ASLEEP),
        ColorKey.STALLED to listOf(ColorKey.STALLED)
        // LIVE never maps to AWAKE: Awake inherits the accent unless chosen separately.
    )

    fun profileKey(theme: LookTheme, role: ColorKey): String =
        "$COLOR_PREFIX${theme.key}.${role.key}"

    fun profileKeys(theme: LookTheme): List<String> = ColorKey.entries.map { profileKey(theme, it) }

    /** Reads the explicitly stored colours for [theme]; unknown keys/types are ignored. */
    fun readProfile(map: Map<String, *>, theme: LookTheme): Map<ColorKey, Int> {
        val out = LinkedHashMap<ColorKey, Int>()
        ColorKey.entries.forEach { role ->
            (map[profileKey(theme, role)] as? Int)?.let { out[role] = it or OPAQUE }
        }
        return out
    }

    /** Replaces [theme]'s profile with exactly [colors]; no other theme is touched. */
    fun replaceProfile(theme: LookTheme, colors: Map<ColorKey, Int>): PrefEdits {
        val puts = LinkedHashMap<String, Any>()
        colors.forEach { (role, value) -> puts[profileKey(theme, role)] = value or OPAQUE }
        val removes = profileKeys(theme).filter { it !in puts }.toSet()
        return PrefEdits(puts, removes)
    }

    /** Removes all stored colours for [theme] only. */
    fun clearProfile(theme: LookTheme): PrefEdits = PrefEdits(removes = profileKeys(theme).toSet())

    /**
     * One-time migration of the old global `look_color_*` keys to the active
     * overlay theme. Existing new values win; the marker and copied colours go
     * into the same edit so old colours cannot return after a reset or restart.
     */
    fun migrate(map: Map<String, *>): PrefEdits {
        if (map[MIGRATION_KEY] == true) return PrefEdits()
        val theme = activeTheme(map)
        val puts = LinkedHashMap<String, Any>()
        val removes = LinkedHashSet<String>()
        LEGACY_TARGETS.forEach { (legacy, targets) ->
            val legacyKey = LEGACY_COLOR_PREFIX + legacy.key
            if (!map.containsKey(legacyKey)) return@forEach
            removes.add(legacyKey)
            val raw = map[legacyKey] as? Int ?: return@forEach
            val value = raw or OPAQUE
            targets.forEach { role ->
                val key = profileKey(theme, role)
                if (!map.containsKey(key) && !puts.containsKey(key)) puts[key] = value
            }
        }
        puts[MIGRATION_KEY] = true
        return PrefEdits(puts, removes)
    }

    /** The theme whose profile should receive legacy choices; unknown/missing -> Graphite. */
    private fun activeTheme(map: Map<String, *>): LookTheme {
        val key = map[THEME_KEY] as? String
        return LookTheme.entries.firstOrNull { it.key == key } ?: LookTheme.GRAPHITE
    }

    /** [current]'s non-colour settings with [theme]'s stored profile loaded. */
    fun lookForTheme(current: LookSettings, stored: Map<String, *>, theme: LookTheme): LookSettings =
        current.copy(theme = theme, colors = readProfile(stored, theme))

    /**
     * Clears only [current]'s active-theme profile and returns the reset look.
     * If the reset lands on another theme, its stored profile is loaded so the
     * editor saves that destination profile back unchanged.
     */
    fun resetAppearanceLook(current: LookSettings, stored: Map<String, *>): AppearanceReset {
        val edits = clearProfile(current.theme)
        val reset = current.appearanceReset()
        val colors = if (reset.theme == current.theme) emptyMap() else readProfile(stored, reset.theme)
        return AppearanceReset(reset.copy(colors = colors), edits)
    }
}

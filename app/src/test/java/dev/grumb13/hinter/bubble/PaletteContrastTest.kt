package dev.grumb13.hinter.bubble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/** Ring and stripe states must stay apart from the fills they sit on (WCAG 1.4.11: 3:1). */
class PaletteContrastTest {
    private fun channel(c: Int): Double {
        val s = c / 255.0
        return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(argb: Int): Double =
        0.2126 * channel((argb shr 16) and 0xFF) + 0.7152 * channel((argb shr 8) and 0xFF) +
            0.0722 * channel(argb and 0xFF)

    private fun contrast(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    @Test
    fun everySwatchThemeReadsInLightAndDark() {
        val themes = LookTheme.entries.filter { it.swatch != null }
        assertTrue(themes.size == 9)
        for (theme in themes) for (night in listOf(true, false)) assertReads(theme, night)
    }

    private fun assertReads(theme: LookTheme, night: Boolean) {
        val p = Palette.of(LookSettings(theme = theme), night, null)
        fun check(name: String, fg: Int, bg: Int, min: Double) {
            val r = contrast(fg, bg)
            assertTrue("${theme.key} night=$night: $name is $r", r >= min)
        }
        listOf(p.bar, p.tile, p.dock).forEach { bg ->
            check("text", p.text, bg, 4.49)
            listOf(p.live, p.capped, p.asleep, p.stalled, p.close, p.accent).forEach { check("state", it, bg, 2.99) }
        }
        check("card text", p.cardText, p.card, 6.99)
        check("muted card text", p.cardMuted, p.card, 4.49)
        check("ink", p.ink, p.accent, 4.49)
        assertTrue(night == (luminance(p.bar) < 0.18))
    }

    @Test
    fun awakeInheritsAccentAndReadsOnTheDockInEveryTheme() {
        for (theme in LookTheme.entries) for (night in listOf(true, false)) {
            val p = Palette.of(LookSettings(theme = theme), night, null)
            val fill = awakeOnColor(p)
            val name = "${theme.key} night=$night"
            assertEquals("$name awake inherits the accent", readable(p.accent, listOf(p.dock), 3f), fill)
            assertTrue("$name awake fill must read on the dock", contrast(fill, p.dock) >= 2.99)
            assertTrue(
                "$name moon ink must read on the awake fill",
                contrast(contrastInk(fill), fill) >= 2.99
            )
        }
    }

    @Test
    fun awakeIsIndependentFromRunningAndHonoursItsOwnGreen() {
        val theme = LookTheme.GRAPHITE
        val base = Palette.of(LookSettings(theme = theme), true, null)
        val liveChanged = Palette.of(
            LookSettings(theme = theme, colors = mapOf(ColorKey.LIVE to 0xFFE5534B.toInt())),
            true,
            null
        )
        assertEquals("awake fill must not follow running/live", awakeOnColor(base), awakeOnColor(liveChanged))
        assertEquals("raw awake role must not follow running/live", base.awake, liveChanged.awake)

        val green = 0xFF5FD38D.toInt()
        val manual = Palette.of(
            LookSettings(theme = theme, colors = mapOf(ColorKey.AWAKE to green)),
            true,
            null
        )
        val fill = awakeOnColor(manual)
        val r = (fill shr 16) and 0xFF
        val g = (fill shr 8) and 0xFF
        val b = fill and 0xFF
        assertTrue("chosen green must stay green: #${hex(fill)}", g > r + 30 && g > b + 30)
        assertTrue("chosen green must read on the dock", contrast(fill, manual.dock) >= 2.99)
        assertTrue("moon must read on the green capsule", contrast(contrastInk(fill), fill) >= 2.99)

        val accent = 0xFF3D7EFF.toInt()
        val both = Palette.of(
            LookSettings(theme = theme, colors = linkedMapOf(ColorKey.ACCENT to accent, ColorKey.AWAKE to green)),
            true,
            null
        )
        assertEquals("own Awake colour beats accent inheritance", fill, awakeOnColor(both))

        val accentOnly = Palette.of(
            LookSettings(theme = theme, colors = mapOf(ColorKey.ACCENT to accent)),
            true,
            null
        )
        assertEquals(
            "inherited Awake follows the chosen accent and stays readable",
            readable(accent, listOf(accentOnly.dock), 3f),
            awakeOnColor(accentOnly)
        )
        assertTrue(awakeOnColor(accentOnly) != awakeOnColor(base))
    }

    @Test
    fun lightThemeStatusColoursReachThreeToOne() {
        val p = Palette.LIGHT
        listOf("asleep" to p.asleep, "capped" to p.capped).forEach { (name, colour) ->
            listOf("bar" to p.bar, "tile" to p.tile, "dock" to p.dock).forEach { (fill, bg) ->
                val ratio = contrast(colour, bg)
                assertTrue("$name on $fill is ${"%.2f".format(java.util.Locale.ROOT, ratio)}:1", ratio >= 3.0)
            }
        }
    }

    private fun roleSampleColors(): Map<ColorKey, Int> {
        val values = ColorKey.entries.mapIndexed { i, _ ->
            0xFF000000.toInt() or
                (((0x90 + (i * 7) % 0x60) and 0xFF) shl 16) or
                (((0x90 + (i * 11) % 0x60) and 0xFF) shl 8) or
                ((0x90 + (i * 13) % 0x60) and 0xFF)
        }
        assertEquals("sample colours must be unique", ColorKey.entries.size, values.toSet().size)
        return ColorKey.entries.zip(values).toMap()
    }

    @Test
    fun eachColorKeyResolvesToItsOwnRoleWithUniqueSampleColours() {
        assertEquals(
            "color keys must be unique",
            ColorKey.entries.size,
            ColorKey.entries.map { it.key }.toSet().size
        )
        for ((key, colour) in roleSampleColors()) {
            val p = Palette.of(LookSettings(theme = LookTheme.AMOLED, colors = mapOf(key to colour)), true, null)
            assertEquals("resolved colour for $key", colour, p.of(key))
        }
    }

    @Test
    fun overridingOneRoleLeavesUnrelatedRolesAtThemeDefaults() {
        val base = Palette.of(LookSettings(theme = LookTheme.GRAPHITE), true, null)
        val custom = 0xFF3D7EFF.toInt()

        // Accent and dependent ink change, but the separate roles derived from
        // the original theme accent do not follow it.
        val accent = Palette.of(
            LookSettings(theme = LookTheme.GRAPHITE, colors = mapOf(ColorKey.ACCENT to custom)),
            true,
            null
        )
        assertEquals(custom, accent.accent)
        assertEquals(contrastInk(custom), accent.ink)
        assertEquals(base.plusRing, accent.plusRing)
        assertEquals(base.selected, accent.selected)
        assertEquals(base.badge, accent.badge)
        assertEquals(base.stripe, accent.stripe)
        assertEquals(base.frame, accent.frame)
        assertEquals(base.handle, accent.handle)

        // TEXT is general text only; icons and labels have their own keys.
        val text = Palette.of(
            LookSettings(theme = LookTheme.GRAPHITE, colors = mapOf(ColorKey.TEXT to custom)),
            true,
            null
        )
        assertEquals(custom, text.text)
        assertEquals(base.actionIcons, text.actionIcons)
        assertEquals(base.actionLabels, text.actionLabels)
        assertEquals(base.plusSymbol, text.plusSymbol)

        // BAR is the sidebar; the handle has its own role.
        val bar = Palette.of(
            LookSettings(theme = LookTheme.GRAPHITE, colors = mapOf(ColorKey.BAR to custom)),
            true,
            null
        )
        assertEquals(custom, bar.bar)
        assertEquals(base.handle, bar.handle)
        assertEquals(base.frame, bar.frame)

        // TILE is the bottom bar; plus background is separate.
        val dockColour = 0xFF1A2233.toInt()
        val tile = Palette.of(
            LookSettings(theme = LookTheme.GRAPHITE, colors = mapOf(ColorKey.TILE to dockColour)),
            true,
            null
        )
        assertEquals(dockColour, tile.dock)
        assertEquals(dockColour, tile.of(ColorKey.TILE))
        assertEquals(base.plusBackground, tile.plusBackground)
        assertEquals(base.plusRing, tile.plusRing)

        // LIVE is Running only, never Awake.
        val live = Palette.of(
            LookSettings(theme = LookTheme.GRAPHITE, colors = mapOf(ColorKey.LIVE to 0xFFE5534B.toInt())),
            true,
            null
        )
        assertEquals(base.awake, live.awake)
        assertEquals(awakeOnColor(base), awakeOnColor(live))

        // A separate Awake colour does not move the accent or states.
        val awake = Palette.of(
            LookSettings(theme = LookTheme.GRAPHITE, colors = mapOf(ColorKey.AWAKE to 0xFF5FD38D.toInt())),
            true,
            null
        )
        assertEquals(base.accent, awake.accent)
        assertEquals(base.live, awake.live)
        assertEquals(base.selected, awake.selected)
    }

    @Test
    fun colorOverrideOrderDoesNotChangeResolvedPalette() {
        val entries = listOf(
            ColorKey.ACCENT to 0xFF3D7EFF.toInt(),
            ColorKey.TEXT to 0xFFF0E0D0.toInt(),
            ColorKey.TILE to 0xFF1A2233.toInt(),
            ColorKey.PLUS_BACKGROUND to 0xFF2A2030.toInt(),
            ColorKey.ACTION_LABELS to 0xFFABCDEF.toInt(),
            ColorKey.AWAKE to 0xFF5FD38D.toInt()
        )
        val forward = LinkedHashMap<ColorKey, Int>().apply { entries.forEach { put(it.first, it.second) } }
        val reverse = LinkedHashMap<ColorKey, Int>().apply { entries.reversed().forEach { put(it.first, it.second) } }

        val a = Palette.of(LookSettings(theme = LookTheme.BERRY, colors = forward), true, null)
        val b = Palette.of(LookSettings(theme = LookTheme.BERRY, colors = reverse), true, null)
        assertEquals(a, b)
    }

    @Test
    fun handleStripeDefaultsToAccentAndUsesItsOwnRoleWhenSet() {
        val base = Palette.of(LookSettings(theme = LookTheme.GRAPHITE), true, null)
        assertEquals(base.accent, base.stripe)

        val custom = 0xFF40C080.toInt()
        val p = Palette.of(
            LookSettings(theme = LookTheme.GRAPHITE, colors = mapOf(ColorKey.STRIPE to custom)),
            true,
            null
        )
        assertEquals(custom, p.stripe)
        val rings = listOf(RingState(RingKind.SHOWN, 1f, 30, awake = false))
        val fixed = LookRules.stripes(
            rings,
            listOf(null),
            LookSettings(theme = LookTheme.GRAPHITE, colors = mapOf(ColorKey.STRIPE to custom), stripeColor = StripeColor.FIXED),
            p
        )
        assertEquals(listOf(custom), fixed.colors)
        val always = LookRules.stripes(
            emptyList(),
            emptyList(),
            LookSettings(theme = LookTheme.GRAPHITE, colors = mapOf(ColorKey.STRIPE to custom), stripeShow = StripeShow.ALWAYS),
            p
        )
        assertEquals(listOf(custom), always.colors)
    }
}

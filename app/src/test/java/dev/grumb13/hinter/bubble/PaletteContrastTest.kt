package dev.grumb13.hinter.bubble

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
    fun activeAwakeButtonIsGreenInEveryTheme() {
        for (theme in LookTheme.entries) for (night in listOf(true, false)) {
            val p = Palette.of(LookSettings(theme = theme), night, null)
            val c = awakeOnColor(p)
            val (r, g, b) = listOf((c shr 16) and 0xFF, (c shr 8) and 0xFF, c and 0xFF)
            val name = "${theme.key} night=$night: ${Integer.toHexString(c)}"
            assertTrue("$name is not green", g > r + 30 && g > b + 30)
            assertTrue("$name does not read on the bottom bar", contrast(c, p.dock) >= 2.99)
        }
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
}

package dev.grumb13.hinter

import dev.grumb13.hinter.bubble.LookTheme
import dev.grumb13.hinter.bubble.SystemColors
import dev.grumb13.hinter.bubble.contrast
import dev.grumb13.hinter.bubble.luminance
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppThemeTest {
    private val sys = SystemColors(
        accent100 = 0xFFEADDFF.toInt(), accent200 = 0xFFD0BCFF.toInt(), accent900 = 0xFF21005D.toInt(),
        neutral50 = 0xFFFEF7FF.toInt(), neutral800 = 0xFF332D41.toInt(), neutral900 = 0xFF1D1B20.toInt(),
        neutralVariant200 = 0xFFCAC4D0.toInt(), neutralVariant700 = 0xFF49454F.toInt(),
        neutralVariant800 = 0xFF36343B.toInt(), neutralVariant900 = 0xFF1D1B20.toInt()
    )

    private fun fills(s: AppThemeSpec) = listOf(s.background, s.surface, s.surface2)

    @Test fun materialResourcesMatchTheUnmodifiedTemplates() {
        fun styles(folder: String): Map<String, Map<String, Int>> {
            val file = File("src/main/res/$folder/app_palettes.xml")
            val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            val named = document.getElementsByTagName("color").let { list ->
                (0 until list.length).associate { i ->
                    "@color/" + (list.item(i) as Element).getAttribute("name") to list.item(i).textContent
                }
            }
            val nodes = document.getElementsByTagName("style")
            return (0 until nodes.length).associate { i ->
                val style = nodes.item(i) as Element
                val items = style.getElementsByTagName("item")
                style.getAttribute("name").lowercase() to (0 until items.length).mapNotNull { j ->
                    val item = items.item(j) as Element
                    val name = item.getAttribute("name")
                    val raw = item.textContent
                    if (name.startsWith("android:textColor")) assertTrue("$name needs a resource id: $raw", raw in named)
                    val value = (named[raw] ?: raw).removePrefix("#").toIntOrNull(16) ?: return@mapNotNull null
                    name to (value or 0xff000000.toInt())
                }.toMap()
            }
        }
        val day = styles("values")
        val night = styles("values-night")
        for (theme in LookTheme.entries.filterNot { it == LookTheme.YOU }) {
            for (dark in listOf(false, true)) {
                val spec = resolveAppTheme(theme.key, dark)
                val name = "apppalette.${theme.key}"
                val values = day.getValue("apppalette") +
                    (if (spec.isNight) night[name] ?: day.getValue(name) else day.getValue(name))
                assertEquals("$name night=$dark", mapOf(
                    "android:colorBackground" to spec.background, "colorSurface" to spec.surface,
                    "colorSurfaceContainerHigh" to spec.surface2, "android:textColorPrimary" to spec.text,
                    "android:textColorSecondary" to spec.muted, "colorPrimary" to spec.primary,
                    "colorOnPrimary" to spec.onPrimary
                ), values)
            }
        }
    }

    @Test fun unknownChoiceFallsBackToFollowSystem() {
        assertEquals(resolveAppTheme("system", false), resolveAppTheme("", false))
        assertEquals(resolveAppTheme("system", true), resolveAppTheme("no-such-theme", true))
        assertEquals(resolveAppTheme("system", false), resolveAppTheme(null, false))
    }

    @Test fun followSystemIsCurrentAppLightAndDark() {
        val day = resolveAppTheme("system", false)
        val night = resolveAppTheme("system", true)
        assertFalse(day.isNight)
        assertTrue(night.isNight)
        assertEquals(0xFFF5F5F7.toInt(), day.background)
        assertEquals(0xFF286448.toInt(), day.primary)
        assertEquals(0xFF000000.toInt(), night.background)
        assertEquals(0xFF82CBA4.toInt(), night.primary)
    }

    @Test fun fixedThemesIgnoreSystemLightDark() {
        for (id in listOf("light", "dark", "amoled")) {
            val day = resolveAppTheme(id, false)
            val night = resolveAppTheme(id, true)
            assertEquals("$id must not follow system", day, night)
            assertEquals(id, day.id)
        }
        assertFalse(resolveAppTheme("light", true).isNight)
        assertTrue(resolveAppTheme("dark", false).isNight)
        assertTrue(resolveAppTheme("amoled", false).isNight)
    }

    @Test fun darkIsCurrentDarkApp() {
        val dark = resolveAppTheme("dark", false)
        val currentNight = resolveAppTheme("system", true).copy(id = "dark")
        assertEquals(currentNight, dark)
    }

    @Test fun swatchThemesFollowSystemAndKeepFamily() {
        for (theme in LookTheme.entries.filter { it.swatch != null }) {
            val day = resolveAppTheme(theme.key, false)
            val night = resolveAppTheme(theme.key, true)
            assertEquals(theme.key, day.id)
            assertFalse("${theme.key} day", day.isNight)
            assertTrue("${theme.key} night", night.isNight)
            assertNotEquals("${theme.key} changes with system", day.background, night.background)
        }
    }

    @Test fun lightIsListedOnlyOnceAndSystemDarkStayOutsideOverlayThemes() {
        val all = appThemeIds(true)
        assertEquals("system", all.first())
        assertEquals(1, all.count { it == "light" })
        assertTrue(all.contains("dark"))
        for (theme in LookTheme.entries) {
            if (theme == LookTheme.YOU) continue
            assertTrue("missing ${theme.key}", all.contains(theme.key))
        }
        assertFalse(LookTheme.entries.any { it.key == "system" || it.key == "dark" })
        assertTrue(appThemeIds(true).contains("you"))
        assertFalse(appThemeIds(false).contains("you"))
    }

    @Test fun onlyDesignatedThemesFollowSystemVariant() {
        assertTrue(appThemeFollowsSystem("system"))
        assertTrue(appThemeFollowsSystem("you"))
        assertTrue(appThemeFollowsSystem("graphite"))
        assertTrue(appThemeFollowsSystem("berry"))
        assertFalse(appThemeFollowsSystem("light"))
        assertFalse(appThemeFollowsSystem("dark"))
        assertFalse(appThemeFollowsSystem("amoled"))
    }

    @Test fun materialYouWithoutSystemColorsFallsBackSafely() {
        assertEquals(resolveAppTheme("system", false), resolveAppTheme("you", false, null))
        assertEquals(resolveAppTheme("system", true), resolveAppTheme("you", true, null))
    }

    @Test fun materialYouUsesPhoneColorsWhenAvailable() {
        val day = resolveAppTheme("you", false, sys)
        assertFalse(day.isNight)
        assertEquals("you", day.id)
        assertEquals(sys.neutral50, day.background)
        assertTrue(contrast(day.primary, day.background) >= 3f)
        val night = resolveAppTheme("you", true, sys)
        assertTrue(night.isNight)
        assertEquals(sys.neutral900, night.background)
        assertEquals(sys.neutral50, night.text)
        assertNotEquals(day.primary, night.primary)
    }

    @Test fun accentsExistSeparatelyPerChoice() {
        val keys = listOf("system", "dark", "berry", "sage", "aqua").map(::appThemeAccentKey)
        assertEquals(keys.size, keys.toSet().size)
        assertEquals("appAccent.berry", appThemeAccentKey("berry"))
        assertEquals("appAccent.system", appThemeAccentKey("no-such-theme"))
    }

    @Test fun customAccentChangesAccentRolesOnly() {
        val base = resolveAppTheme("berry", false)
        val custom = base.withAccent(0xFF7A1FA2.toInt())
        assertEquals(base.background, custom.background)
        assertEquals(base.surface, custom.surface)
        assertEquals(base.text, custom.text)
        assertEquals(base.muted, custom.muted)
        assertEquals(base.live, custom.live)
        assertEquals(base.capped, custom.capped)
        assertNotEquals(base.primary, custom.primary)
        assertTrue(contrast(custom.onPrimary, custom.primary) >= 4.5f)
        assertNotEquals(base.activeFill, custom.activeFill)
        assertTrue(custom.accentOverridden)
        assertEquals(base, base.withAccent(null))
        assertFalse(base.accentOverridden)
    }

    @Test fun customAccentKeepsAppReadable() {
        val seeds = listOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFFFE600.toInt(), 0xFF00E5FF.toInt(), 0xFF7A1FA2.toInt())
        for (id in appThemeIds(true)) {
            for (night in listOf(false, true)) {
                val base = resolveAppTheme(id, night, sys)
                for (seed in seeds) {
                    val s = base.withAccent(seed)
                    assertTrue("$id/$night text", fills(s).all { contrast(s.text, it) >= 4.49f })
                    assertTrue("$id/$night primary", fills(s).all { contrast(s.primary, it) >= 2.99f })
                    assertTrue("$id/$night onPrimary", contrast(s.onPrimary, s.primary) >= 4.49f)
                }
            }
        }
    }

    @Test fun everyAppThemeMeetsContrastFloors() {
        for (id in appThemeIds(true)) {
            for (night in listOf(false, true)) {
                val s = resolveAppTheme(id, night, sys)
                for (fill in fills(s)) {
                    assertTrue("$id/$night text on ${Integer.toHexString(fill)}", contrast(s.text, fill) >= 4.49f)
                    assertTrue("$id/$night muted", contrast(s.muted, fill) >= 4.49f)
                    assertTrue("$id/$night primary", contrast(s.primary, fill) >= 2.99f)
                    assertTrue("$id/$night live", contrast(s.live, fill) >= 2.99f)
                    assertTrue("$id/$night capped", contrast(s.capped, fill) >= 2.99f)
                }
                assertTrue("$id/$night onPrimary", contrast(s.onPrimary, s.primary) >= 4.49f)
                assertTrue("$id/$night nav content", contrast(s.navContent, s.surface) >= 4.49f)
                assertTrue("$id/$night outline", contrast(s.outline, s.surface) >= 2.99f)
                assertTrue("$id/$night switch idle", contrast(s.switchIdle, s.surface) >= 1.5f)
                assertTrue("$id/$night switch thumb", contrast(s.switchIdleThumb, s.switchIdle) >= 3f)
            }
        }
    }

    @Test fun lightAndDarkSystemFlagsAreBasedOnBackground() {
        for (id in appThemeIds(true)) {
            for (night in listOf(false, true)) {
                val s = resolveAppTheme(id, night, sys)
                assertEquals(s.isNight, luminance(s.background) < 0.5f)
            }
        }
    }
}

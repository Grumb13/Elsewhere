package dev.grumb13.hinter

import dev.grumb13.hinter.bubble.ColorKey
import dev.grumb13.hinter.bubble.Corners
import dev.grumb13.hinter.bubble.LookSettings
import dev.grumb13.hinter.bubble.LookTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Phase 2: per-theme overlay colour profiles, migration and reset scope. */
class OverlayColorProfilesTest {

    private fun sampleColors(): Map<ColorKey, Int> {
        val values = ColorKey.entries.mapIndexed { i, _ ->
            0xFF000000.toInt() or
                (((0x90 + (i * 7) % 0x60) and 0xFF) shl 16) or
                (((0x90 + (i * 11) % 0x60) and 0xFF) shl 8) or
                ((0x90 + (i * 13) % 0x60) and 0xFF)
        }
        assertEquals("sample colours must be unique per role", ColorKey.entries.size, values.toSet().size)
        return ColorKey.entries.zip(values).toMap()
    }

    @Test
    fun profileKeyUsesStableThemeIdAndRoleKey() {
        assertEquals("overlayColor.berry.selected", OverlayColorProfiles.profileKey(LookTheme.BERRY, ColorKey.SELECTED))
    }

    @Test
    fun everyRoleRoundTripsInsideItsOwnThemeProfile() {
        val store = mutableMapOf<String, Any>()
        val berrySamples = sampleColors()
        OverlayColorProfiles.replaceProfile(LookTheme.BERRY, berrySamples).applyTo(store)
        assertEquals(berrySamples, OverlayColorProfiles.readProfile(store, LookTheme.BERRY))
        assertTrue(OverlayColorProfiles.readProfile(store, LookTheme.SAGE).isEmpty())

        val sageSamples = berrySamples.mapValues { (_, c) -> c xor 0x00101010 }
        OverlayColorProfiles.replaceProfile(LookTheme.SAGE, sageSamples).applyTo(store)
        assertEquals(berrySamples, OverlayColorProfiles.readProfile(store, LookTheme.BERRY))
        assertEquals(sageSamples, OverlayColorProfiles.readProfile(store, LookTheme.SAGE))
    }

    @Test
    fun profileAToBToAPreservesEachThemeIndependently() {
        val store = mutableMapOf<String, Any>()
        val berry = mapOf(ColorKey.BAR to 0xFF112233.toInt(), ColorKey.STRIPE to 0xFF445566.toInt())
        val sage = mapOf(ColorKey.BAR to 0xFF778899.toInt(), ColorKey.BADGE to 0xFFAABBCC.toInt())

        OverlayColorProfiles.replaceProfile(LookTheme.BERRY, berry).applyTo(store)
        OverlayColorProfiles.replaceProfile(LookTheme.SAGE, sage).applyTo(store)
        OverlayColorProfiles.replaceProfile(LookTheme.GRAPHITE, mapOf(ColorKey.SELECTED to 0xFF010203.toInt()))
            .applyTo(store)

        OverlayColorProfiles.replaceProfile(LookTheme.BERRY, mapOf(ColorKey.STRIPE to 0xFF102030.toInt()))
            .applyTo(store)
        assertEquals(sage, OverlayColorProfiles.readProfile(store, LookTheme.SAGE))
        assertEquals(mapOf(ColorKey.SELECTED to 0xFF010203.toInt()), OverlayColorProfiles.readProfile(store, LookTheme.GRAPHITE))

        OverlayColorProfiles.replaceProfile(LookTheme.BERRY, berry).applyTo(store)
        assertEquals(berry, OverlayColorProfiles.readProfile(store, LookTheme.BERRY))
        assertEquals(sage, OverlayColorProfiles.readProfile(store, LookTheme.SAGE))
        assertEquals(mapOf(ColorKey.SELECTED to 0xFF010203.toInt()), OverlayColorProfiles.readProfile(store, LookTheme.GRAPHITE))
    }

    @Test
    fun legacyGlobalColoursMigrateOnlyToActiveThemeOnceAndNeverOwesAwake() {
        val c = sampleColors()
        val legacy = linkedMapOf<String, Any>(
            "look_theme" to "berry",
            "look_color_frame" to c.getValue(ColorKey.FRAME),
            "look_color_bar" to c.getValue(ColorKey.BAR),
            "look_color_accent" to c.getValue(ColorKey.ACCENT),
            "look_color_tile" to c.getValue(ColorKey.TILE),
            "look_color_text" to c.getValue(ColorKey.TEXT),
            "look_color_close" to c.getValue(ColorKey.CLOSE),
            "look_color_live" to c.getValue(ColorKey.LIVE),
            "look_color_capped" to c.getValue(ColorKey.CAPPED),
            "look_color_asleep" to c.getValue(ColorKey.ASLEEP),
            "look_color_stalled" to c.getValue(ColorKey.STALLED),
            "overlayColor.berry.plusRing" to 0xFF0A0B0C.toInt(),
            "look_color_unknown" to 0x01020304,
            "overlayColor.berry.unknownRole" to 0xFF050607.toInt(),
            "otherSetting" to true
        )

        val first = OverlayColorProfiles.migrate(legacy)
        assertTrue("migration marker written in same edit", first.puts[OverlayColorProfiles.MIGRATION_KEY] == true)
        val out = legacy.toMutableMap().also { first.applyTo(it) }

        fun role(key: ColorKey) = out[OverlayColorProfiles.profileKey(LookTheme.BERRY, key)]
        // BAR -> sidebar + handle
        assertEquals(c.getValue(ColorKey.BAR), role(ColorKey.BAR))
        assertEquals(c.getValue(ColorKey.BAR), role(ColorKey.HANDLE))
        // TILE -> bottom bar + plus background
        assertEquals(c.getValue(ColorKey.TILE), role(ColorKey.TILE))
        assertEquals(c.getValue(ColorKey.TILE), role(ColorKey.PLUS_BACKGROUND))
        // TEXT -> general text + action icons + action labels + plus symbol
        assertEquals(c.getValue(ColorKey.TEXT), role(ColorKey.TEXT))
        assertEquals(c.getValue(ColorKey.TEXT), role(ColorKey.ACTION_ICONS))
        assertEquals(c.getValue(ColorKey.TEXT), role(ColorKey.ACTION_LABELS))
        assertEquals(c.getValue(ColorKey.TEXT), role(ColorKey.PLUS_SYMBOL))
        // ACCENT -> accent + plus ring + selected + badge + stripe, but protected existing value stays
        assertEquals(c.getValue(ColorKey.ACCENT), role(ColorKey.ACCENT))
        assertEquals(0xFF0A0B0C.toInt(), role(ColorKey.PLUS_RING))
        assertEquals(c.getValue(ColorKey.ACCENT), role(ColorKey.SELECTED))
        assertEquals(c.getValue(ColorKey.ACCENT), role(ColorKey.BADGE))
        assertEquals(c.getValue(ColorKey.ACCENT), role(ColorKey.STRIPE))
        // Same-meaning keys follow directly
        assertEquals(c.getValue(ColorKey.FRAME), role(ColorKey.FRAME))
        assertEquals(c.getValue(ColorKey.CLOSE), role(ColorKey.CLOSE))
        assertEquals(c.getValue(ColorKey.LIVE), role(ColorKey.LIVE))
        assertEquals(c.getValue(ColorKey.CAPPED), role(ColorKey.CAPPED))
        assertEquals(c.getValue(ColorKey.ASLEEP), role(ColorKey.ASLEEP))
        assertEquals(c.getValue(ColorKey.STALLED), role(ColorKey.STALLED))
        // LIVE must not become a hidden Awake override.
        assertFalse(out.containsKey(OverlayColorProfiles.profileKey(LookTheme.BERRY, ColorKey.AWAKE)))
        // No other theme profile is touched.
        assertTrue(OverlayColorProfiles.readProfile(out, LookTheme.SAGE).isEmpty())
        // Old global keys are gone; unrelated keys stay.
        assertFalse(out.containsKey("look_color_accent"))
        assertFalse(out.containsKey("look_color_live"))
        assertEquals(0x01020304, out["look_color_unknown"])
        assertEquals(0xFF050607.toInt(), out["overlayColor.berry.unknownRole"])
        assertEquals(true, out["otherSetting"])
        assertEquals("berry", out["look_theme"])

        val second = OverlayColorProfiles.migrate(out)
        assertTrue("second upgrade is a no-op", second.isEmpty)
        val settled = out.toMutableMap().also { second.applyTo(it) }
        assertEquals(out, settled)
    }

    @Test
    fun migrationOnlyCopiesLegacyKeysThatActuallyExisted() {
        val legacy = mapOf<String, Any>("look_theme" to "sage", "look_color_bar" to 0xFF123456.toInt())
        val edits = OverlayColorProfiles.migrate(legacy)
        val out = legacy.toMutableMap().also { edits.applyTo(it) }
        assertEquals(0xFF123456.toInt(), out[OverlayColorProfiles.profileKey(LookTheme.SAGE, ColorKey.BAR)])
        assertEquals(0xFF123456.toInt(), out[OverlayColorProfiles.profileKey(LookTheme.SAGE, ColorKey.HANDLE)])
        assertFalse(out.containsKey(OverlayColorProfiles.profileKey(LookTheme.SAGE, ColorKey.ACCENT)))
        assertFalse(out.containsKey(OverlayColorProfiles.profileKey(LookTheme.SAGE, ColorKey.TILE)))
        assertFalse(out.containsKey(OverlayColorProfiles.profileKey(LookTheme.SAGE, ColorKey.TEXT)))
        assertFalse(out.containsKey("look_color_bar"))
        assertEquals(true, out[OverlayColorProfiles.MIGRATION_KEY])
    }

    @Test
    fun missingOrUnknownActiveThemeFallsBackToGraphiteAndFreshInstallJustMarksMigrated() {
        val fresh = OverlayColorProfiles.migrate(emptyMap<String, Any>())
        val out = mutableMapOf<String, Any>().also { fresh.applyTo(it) }
        assertEquals(setOf(OverlayColorProfiles.MIGRATION_KEY), out.keys)
        assertTrue(OverlayColorProfiles.migrate(out).isEmpty)

        val unknown = mapOf<String, Any>("look_theme" to "not-a-theme", "look_color_frame" to 0xFF102030.toInt())
        val migrated = unknown.toMutableMap().also { OverlayColorProfiles.migrate(unknown).applyTo(it) }
        assertEquals(0xFF102030.toInt(), migrated[OverlayColorProfiles.profileKey(LookTheme.GRAPHITE, ColorKey.FRAME)])
        assertTrue(OverlayColorProfiles.readProfile(migrated, LookTheme.BERRY).isEmpty())
    }

    @Test
    fun migrationDoesNotResurrectAfterResetBecauseMarkerAndOldKeysAreGone() {
        val store = mutableMapOf<String, Any>(
            "look_theme" to "berry",
            "look_color_accent" to 0xFF336699.toInt()
        )
        OverlayColorProfiles.migrate(store).applyTo(store)
        OverlayColorProfiles.clearProfile(LookTheme.BERRY).applyTo(store)
        assertTrue(OverlayColorProfiles.readProfile(store, LookTheme.BERRY).isEmpty())
        assertTrue(OverlayColorProfiles.migrate(store).isEmpty)
        assertTrue(OverlayColorProfiles.readProfile(store, LookTheme.BERRY).isEmpty())
    }

    @Test
    fun unknownProfileKeysAndWrongTypesAreIgnored() {
        val map = mapOf<String, Any>(
            OverlayColorProfiles.profileKey(LookTheme.BERRY, ColorKey.BAR) to 0x00010203,
            OverlayColorProfiles.profileKey(LookTheme.BERRY, ColorKey.ACCENT) to "blue",
            "overlayColor.berry.unknownRole" to 0xFF112233.toInt(),
            "overlayColor.nope.bar" to 0xFF445566.toInt()
        )
        assertEquals(
            mapOf(ColorKey.BAR to 0xFF010203.toInt()),
            OverlayColorProfiles.readProfile(map, LookTheme.BERRY)
        )
    }

    @Test
    fun partialAndFullProfileResetOnlyTouchCurrentThemeAndKeepNonColourSettings() {
        val store = mutableMapOf<String, Any>(
            "look_theme" to "berry",
            "look_seeThrough" to 15,
            "look_lock" to true
        )
        val berry = sampleColors()
        val sage = mapOf(ColorKey.BAR to 0xFF778899.toInt(), ColorKey.SELECTED to 0xFFAABBCC.toInt())
        OverlayColorProfiles.replaceProfile(LookTheme.BERRY, berry).applyTo(store)
        OverlayColorProfiles.replaceProfile(LookTheme.SAGE, sage).applyTo(store)

        OverlayColorProfiles.replaceProfile(LookTheme.BERRY, mapOf(ColorKey.BAR to berry.getValue(ColorKey.BAR)))
            .applyTo(store)
        assertEquals(
            mapOf(ColorKey.BAR to berry.getValue(ColorKey.BAR)),
            OverlayColorProfiles.readProfile(store, LookTheme.BERRY)
        )
        assertEquals(sage, OverlayColorProfiles.readProfile(store, LookTheme.SAGE))
        assertEquals(15, store["look_seeThrough"])
        assertEquals(true, store["look_lock"])

        OverlayColorProfiles.clearProfile(LookTheme.BERRY).applyTo(store)
        assertTrue(OverlayColorProfiles.readProfile(store, LookTheme.BERRY).isEmpty())
        assertTrue(store.keys.none { it.startsWith("overlayColor.berry.") })
        assertEquals(sage, OverlayColorProfiles.readProfile(store, LookTheme.SAGE))
        assertEquals("berry", store["look_theme"])
        assertEquals(15, store["look_seeThrough"])
        assertEquals(true, store["look_lock"])
    }

    @Test
    fun lookForThemeKeepsNonColourSettingsAndReadsTargetProfileWithoutWriting() {
        val store = mutableMapOf<String, Any>()
        val sage = mapOf(ColorKey.BAR to 0xFF778899.toInt(), ColorKey.HANDLE to 0xFF102030.toInt())
        OverlayColorProfiles.replaceProfile(LookTheme.SAGE, sage).applyTo(store)
        val snapshot = store.toMap()

        val current = LookSettings(
            theme = LookTheme.BERRY,
            colors = mapOf(ColorKey.BAR to 0xFF010101.toInt()),
            seeThrough = 25,
            corners = Corners.SOFT,
            showFps = false,
            lock = true
        )
        val target = OverlayColorProfiles.lookForTheme(current, store, LookTheme.SAGE)

        assertEquals(LookTheme.SAGE, target.theme)
        assertEquals(sage, target.colors)
        assertEquals(25, target.seeThrough)
        assertEquals(Corners.SOFT, target.corners)
        assertEquals(false, target.showFps)
        assertEquals(true, target.lock)
        assertEquals("preview must not write storage", snapshot, store)
    }

    @Test
    fun resetAppearanceLookClearsCurrentProfileAndLoadsDestinationProfileWhenThemeDiffers() {
        val store = mutableMapOf<String, Any>("look_theme" to "berry")
        val berry = mapOf(ColorKey.BAR to 0xFF112233.toInt(), ColorKey.AWAKE to 0xFF445566.toInt())
        val graphite = mapOf(ColorKey.SELECTED to 0xFF778899.toInt(), ColorKey.STRIPE to 0xFFAABBCC.toInt())
        val sage = mapOf(ColorKey.BADGE to 0xFF102030.toInt())
        OverlayColorProfiles.replaceProfile(LookTheme.BERRY, berry).applyTo(store)
        OverlayColorProfiles.replaceProfile(LookTheme.GRAPHITE, graphite).applyTo(store)
        OverlayColorProfiles.replaceProfile(LookTheme.SAGE, sage).applyTo(store)
        val snapshot = store.toMap()

        val current = LookSettings(
            theme = LookTheme.BERRY,
            colors = berry,
            seeThrough = 30,
            corners = Corners.SHARP,
            haptics = true,
            longPress = dev.grumb13.hinter.bubble.HandleLongPress.OPEN
        )
        val result = OverlayColorProfiles.resetAppearanceLook(current, store)
        assertEquals("cancelling before applying must change nothing", snapshot, store)

        assertEquals(LookTheme.GRAPHITE, result.look.theme)
        assertEquals(graphite, result.look.colors)
        assertEquals(0, result.look.seeThrough)
        assertEquals(Corners.ROUND, result.look.corners)
        assertEquals(true, result.look.haptics)
        assertEquals(dev.grumb13.hinter.bubble.HandleLongPress.OPEN, result.look.longPress)

        result.edits.applyTo(store)
        assertTrue(OverlayColorProfiles.readProfile(store, LookTheme.BERRY).isEmpty())
        assertEquals(graphite, OverlayColorProfiles.readProfile(store, LookTheme.GRAPHITE))
        assertEquals(sage, OverlayColorProfiles.readProfile(store, LookTheme.SAGE))
        assertEquals("berry", store["look_theme"])
    }

    @Test
    fun resetAppearanceLookOnGraphiteClearsItsOwnProfileOnly() {
        val store = mutableMapOf<String, Any>()
        val graphite = mapOf(ColorKey.BAR to 0xFF112233.toInt())
        val sage = mapOf(ColorKey.BADGE to 0xFF445566.toInt())
        OverlayColorProfiles.replaceProfile(LookTheme.GRAPHITE, graphite).applyTo(store)
        OverlayColorProfiles.replaceProfile(LookTheme.SAGE, sage).applyTo(store)

        val current = LookSettings(theme = LookTheme.GRAPHITE, colors = graphite, seeThrough = 20)
        val result = OverlayColorProfiles.resetAppearanceLook(current, store)

        assertEquals(LookTheme.GRAPHITE, result.look.theme)
        assertTrue("same destination theme keeps reset palette empty", result.look.colors.isEmpty())
        result.edits.applyTo(store)
        assertTrue(OverlayColorProfiles.readProfile(store, LookTheme.GRAPHITE).isEmpty())
        assertEquals(sage, OverlayColorProfiles.readProfile(store, LookTheme.SAGE))
    }
}

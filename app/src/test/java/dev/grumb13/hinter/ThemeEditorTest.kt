package dev.grumb13.hinter

import dev.grumb13.hinter.bubble.ColorKey
import dev.grumb13.hinter.bubble.LookTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeEditorTest {
    @Test fun editorListsEveryRoleExactlyOnce() {
        val keys = overlayGroups.values.flatten()
        assertEquals(ColorKey.entries.toSet(), keys.toSet())
        assertEquals(keys.distinct(), keys)
        assertTrue(keys.any { it.name == "PLUS_SYMBOL" })
        assertTrue(keys.any { it.name == "AWAKE" })
    }

    @Test fun systemFirstAndNoDuplicateLight() {
        val ids = appThemeIds(true)
        assertEquals(listOf("system", "light", "dark"), ids.take(3))
        assertEquals(ids.distinct(), ids)
        assertTrue(ids.containsAll(LookTheme.entries.map { it.key }))
        assertFalse(appThemeIds(false).contains(LookTheme.YOU.key))
    }
}

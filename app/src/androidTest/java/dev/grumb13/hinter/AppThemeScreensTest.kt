package dev.grumb13.hinter

import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.grumb13.hinter.bubble.LookAndroid
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** A theme that cannot build a screen would crash at every start, because the choice is saved. */
@RunWith(AndroidJUnit4::class)
class AppThemeScreensTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val prefs = Prefs(instrumentation.targetContext)
    private val ids = appThemeIds(LookAndroid.hasSystemColors)
    private val accents = HashMap<String, Int?>()
    private lateinit var chosen: String

    @Before
    fun remember() {
        chosen = prefs.appThemeId
        ids.forEach { accents[it] = prefs.appAccent(it) }
    }

    @After
    fun restore() {
        prefs.appThemeId = chosen
        ids.forEach { prefs.setAppAccent(it, accents[it]) }
    }

    @Test
    fun everyThemeOpensEveryScreen() = openAll(null)

    @Test
    fun everyThemeOpensEveryScreenWithItsOwnAccent() = openAll(0xFFD81B60.toInt())

    private fun openAll(accent: Int?) {
        for (id in ids) {
            prefs.setAppAccent(id, accent)
            prefs.appThemeId = id
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    assertEquals(id, activity.colors.id)
                    if (accent != null) assertTrue("$id uses the accent", activity.colors.accentOverridden)
                }
                for (tab in TABS) {
                    scenario.onActivity { it.findViewById<View>(tab).performClick() }
                    instrumentation.waitForIdleSync()
                }
            }
            ActivityScenario.launch(LogsActivity::class.java).use { scenario ->
                instrumentation.waitForIdleSync()
                scenario.onActivity { assertEquals(id, it.colors.id) }
            }
        }
    }

    private companion object {
        val TABS = listOf(
            R.id.nav_appearance, R.id.nav_performance, R.id.nav_behavior, R.id.nav_settings, R.id.nav_status
        )
    }
}

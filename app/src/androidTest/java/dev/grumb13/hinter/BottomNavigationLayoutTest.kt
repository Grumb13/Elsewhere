package dev.grumb13.hinter

import android.app.ActivityOptions
import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.DialogFragment
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.google.android.material.bottomnavigation.BottomNavigationView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class BottomNavigationLayoutTest {
    private val destinations = listOf(
        R.id.nav_status to "tab_status",
        R.id.nav_appearance to "tab_appearance",
        R.id.nav_performance to "tab_performance",
        R.id.nav_behavior to "tab_behavior",
        R.id.nav_settings to "tab_settings"
    )

    @Test
    fun floatingDockShowsAllLabelsAndStaysAboveSystemGestureArea() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val navigation = navigationInDock(activity)
                assertTrue("bottom navigation is visible in the activity", navigation.isShown)
                assertEquals(
                    "bottom navigation lives in the activity's own window",
                    activity.window.decorView,
                    navigation.rootView
                )
                assertNull(
                    "the dock no longer lives in a dialog",
                    activity.supportFragmentManager.findFragmentByTag("glass_navigation")
                )
                assertTrue(
                    "no navigation dialog fragment remains",
                    activity.supportFragmentManager.fragments.none { it is DialogFragment }
                )
                val navigationBounds = Rect()
                assertTrue(navigation.getGlobalVisibleRect(navigationBounds))

                val decor = activity.window.decorView
                val decorPosition = IntArray(2)
                decor.getLocationOnScreen(decorPosition)
                val bottomInset = ViewCompat.getRootWindowInsets(decor)
                    ?.getInsets(
                        WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.systemGestures()
                    )?.bottom ?: 0
                val safeBottom = decorPosition[1] + decor.height - bottomInset
                assertTrue("dock is above system gesture area", navigationBounds.bottom <= safeBottom)

                // Public API only: item views carry their menu item's id (what withId(R.id.nav_*)
                // relies on below), and label and icon are found among the item's visible
                // descendants, so a Material update that renames its internal views does not
                // break the test.
                val menu = navigation.menu
                assertEquals(5, menu.size())
                val tolerancePx = (3 * activity.resources.displayMetrics.density).toInt()
                val air = ArrayList<Int>()

                repeat(menu.size()) { index ->
                    val menuItem = menu.getItem(index)
                    air += itemGap(navigation, menuItem, index, navigationBounds, tolerancePx)
                }
                assertTrue("the gaps between the names are equal: $air", air.max() - air.min() <= 3)
            }
        }
    }

    private fun itemGap(
        navigation: BottomNavigationView,
        menuItem: android.view.MenuItem,
        index: Int,
        navigationBounds: Rect,
        tolerancePx: Int
    ): Int {
        val item = navigation.findViewById<View>(menuItem.itemId)
        assertNotNull("navigation item $index has a view", item)
        val label = visibleDescendants<TextView>(item!!)
            .firstOrNull { it.text.toString() == menuItem.title.toString() }
        assertNotNull("navigation item $index shows its label '${menuItem.title}'", label)
        val labelBounds = Rect()
        assertTrue("navigation item $index label is visible", label!!.getGlobalVisibleRect(labelBounds))
        assertEquals("navigation item $index label is not clipped", label.height, labelBounds.height())
        assertTrue(labelBounds.top >= navigationBounds.top)
        assertTrue(labelBounds.bottom <= navigationBounds.bottom)

        val icon = visibleDescendants<ImageView>(item).firstOrNull()
        assertNotNull("navigation item $index has a visible icon", icon)
        val iconBounds = Rect()
        assertTrue("navigation item $index icon is visible", icon!!.getGlobalVisibleRect(iconBounds))
        assertEquals("navigation item $index icon is not clipped", icon.height, iconBounds.height())
        assertTrue(
            "navigation item $index is centred: ${iconBounds.top}..${labelBounds.bottom} in " +
                "$navigationBounds",
            abs((iconBounds.top + labelBounds.bottom) / 2 - navigationBounds.centerY()) <= tolerancePx
        )
        return item.width - label.paint.measureText(label.text.toString()).toInt()
    }

    @Test
    fun contentViewportEndsAboveFloatingDock() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            clickDestination(R.id.nav_appearance)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            // fullScroll() only moves one screenful, so scroll past the end: the
            // ScrollView clamps to its real maximum.
            scenario.onActivity { activity ->
                val scroll = appearanceScroll(activity)
                scroll.scrollTo(0, scroll.getChildAt(0).height)
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val navigationPosition = IntArray(2)
                navigationInDock(activity).getLocationOnScreen(navigationPosition)
                val scroll = appearanceScroll(activity)
                // The tab's own content must come to rest above the dock at full scroll.
                val contentBounds = Rect()
                assertTrue(scroll.getChildAt(0).getGlobalVisibleRect(contentBounds))
                assertTrue(
                    "the last card must end above the floating dock: " +
                        "contentBottom=${contentBounds.bottom}, dockTop=${navigationPosition[1]}",
                    contentBounds.bottom <= navigationPosition[1]
                )
                // The dock has its own area; no scrolling text behind the labels.
                val scrollBounds = Rect()
                assertTrue(scroll.getGlobalVisibleRect(scrollBounds))
                assertTrue(
                    "the scroll view must end above the dock: " +
                        "scrollBottom=${scrollBounds.bottom}, dockTop=${navigationPosition[1]}",
                    scrollBounds.bottom <= navigationPosition[1]
                )
            }
        }
    }

    private fun appearanceScroll(activity: MainActivity): ScrollView =
        activity.supportFragmentManager.findFragmentByTag("tab_appearance")!!
            .requireView().findViewById(R.id.appearanceScroll)

    @Test
    fun backPressLeavesActivityInsteadOfBeingConsumedByDock() {
        ActivityScenario.launch(MainActivity::class.java).use {
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            // Android 12+ sends a root launcher activity to the background instead of
            // finishing it, so the assertion is that it left the foreground at all.
            // Event-driven (no sleep polling), with a timeout generous enough for slow emulators.
            val left = CountDownLatch(1)
            var leftStage: Stage? = null
            val callback = ActivityLifecycleCallback { activity, stage ->
                if (activity is MainActivity && stage in setOf(Stage.PAUSED, Stage.STOPPED, Stage.DESTROYED)) {
                    leftStage = stage
                    left.countDown()
                }
            }
            ActivityLifecycleMonitorRegistry.getInstance().addLifecycleCallback(callback)
            try {
                InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                assertTrue("Back must leave the activity", left.await(10, TimeUnit.SECONDS))
            } finally {
                ActivityLifecycleMonitorRegistry.getInstance().removeLifecycleCallback(callback)
            }
            assertNotEquals("Back must leave the activity", Stage.RESUMED, leftStage)
        }
    }

    @Test
    fun dockKeepsWindowFocusOnTheActivityBetweenContentTaps() {
        // Instrumentation can inherit a focused bubble display that disappears on reconnect.
        val options = ActivityOptions.makeBasic().setLaunchDisplayId(Display.DEFAULT_DISPLAY)
        ActivityScenario.launch(MainActivity::class.java, options.toBundle()).use { scenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                assertEquals(Display.DEFAULT_DISPLAY, activity.window.decorView.display.displayId)
                assertTrue("the activity keeps window focus", activity.window.decorView.hasWindowFocus())
            }
            clickDestination(R.id.nav_appearance)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            touchInsideContent(scenario)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            clickDestination(R.id.nav_settings)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                assertTrue("the activity still keeps window focus", activity.window.decorView.hasWindowFocus())
                assertDestinationState(activity, R.id.nav_settings)
            }
        }
    }

    /** A touch inside the activity's own window, in between two dock taps. */
    private fun touchInsideContent(scenario: ActivityScenario<MainActivity>) {
        scenario.onActivity { activity ->
            val decor = activity.window.decorView
            val x = decor.width / 2f
            val y = 30f * activity.resources.displayMetrics.density
            val now = SystemClock.uptimeMillis()
            val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, x, y, 0)
            val up = MotionEvent.obtain(now, now + 40, MotionEvent.ACTION_UP, x, y, 0)
            decor.dispatchTouchEvent(down)
            decor.dispatchTouchEvent(up)
            down.recycle()
            up.recycle()
        }
    }

    @Test
    fun selectingDestinationUpdatesContentAndSurvivesActivityRecreation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            clickDestination(R.id.nav_settings)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                assertDestinationState(activity, R.id.nav_settings)
            }

            scenario.recreate()
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                assertDestinationState(activity, R.id.nav_settings)
            }
        }
    }

    @Test
    fun appearanceHeadingMatchesSettingsTitleTypographyAndAlignment() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            var appearanceLeft = 0
            var appearanceTop = 0
            var appearanceTextSize = 0f
            var appearanceIsBold = false

            clickDestination(R.id.nav_appearance)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val heading = headingIn(activity, "tab_appearance", activity.getString(R.string.look_title))
                val position = IntArray(2)
                heading.getLocationOnScreen(position)
                appearanceLeft = position[0]
                appearanceTop = position[1]
                appearanceTextSize = heading.textSize
                appearanceIsBold = heading.typeface.isBold
            }
            clickDestination(R.id.nav_settings)

            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val heading = headingIn(activity, "tab_settings", activity.getString(R.string.nav_settings))
                val position = IntArray(2)
                heading.getLocationOnScreen(position)
                val tolerancePx = (2 * activity.resources.displayMetrics.density).toInt()

                assertEquals("heading text size matches", heading.textSize, appearanceTextSize, 0f)
                assertEquals("heading weight matches", heading.typeface.isBold, appearanceIsBold)
                assertTrue("heading left edges align", abs(position[0] - appearanceLeft) <= tolerancePx)
                assertTrue("heading top edges align", abs(position[1] - appearanceTop) <= tolerancePx)
            }
        }
    }

    @Test
    fun repeatedNavigationTapsKeepSelectionAndVisibleDestinationInSync() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            repeat(3) {
                destinations.forEach { (menuId, _) ->
                    clickDestination(menuId)
                    InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                    scenario.onActivity { activity ->
                        assertDestinationState(activity, menuId)
                    }
                }
            }
        }
    }

    @Test
    fun rapidDestinationSelectionsLeaveOnlyTheLastDestinationVisible() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            val taps = listOf(
                R.id.nav_status,
                R.id.nav_appearance,
                R.id.nav_performance,
                R.id.nav_behavior,
                R.id.nav_settings,
                R.id.nav_status,
                R.id.nav_behavior
            )
            scenario.onActivity { activity ->
                val navigation = navigationInDock(activity)
                taps.forEach { id ->
                    navigation.findViewById<View>(id).performClick()
                    // Even during a burst of taps, the dock mark, the one visible fragment,
                    // and the primary navigation fragment must describe the same destination.
                    val expectedTag = destinations.first { it.first == navigation.selectedItemId }.second
                    val visible = destinations.map { it.second }
                        .filter { activity.supportFragmentManager.findFragmentByTag(it)?.isVisible == true }
                    assertEquals("only the marked destination is visible", listOf(expectedTag), visible)
                    assertEquals(
                        "primary navigation follows the dock mark",
                        expectedTag,
                        activity.supportFragmentManager.primaryNavigationFragment?.tag
                    )
                }
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()

            scenario.onActivity { activity ->
                assertDestinationState(activity, taps.last())
            }
        }
    }

    @Test
    fun launchingDirectlyToSettingsKeepsDockAndBackAndForthSwitchingInSync() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_DESTINATION, R.id.nav_settings)
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                assertDestinationState(activity, R.id.nav_settings)
            }
            listOf(
                R.id.nav_appearance to "tab_appearance",
                R.id.nav_settings to "tab_settings",
                R.id.nav_appearance to "tab_appearance",
                R.id.nav_performance to "tab_performance",
                R.id.nav_behavior to "tab_behavior",
                R.id.nav_status to "tab_status"
            ).forEach { (menuId, _) ->
                clickDestination(menuId)
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity { activity ->
                    assertDestinationState(activity, menuId)
                }
            }
        }
    }

    /** The bar's Settings button: the page is already open behind, on another tab. */
    @Test
    fun openingFromTheBarShowsThePageThatTheDockMarks() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            instrumentation.waitForIdleSync()
            val titles = HashMap<Int, IntArray>()
            // ActivityScenario loses an activity whose intent no longer looks like the one it sent.
            lateinit var launch: Intent
            scenario.onActivity { launch = Intent(it.intent) }
            repeat(3) {
                awaitStage(Stage.STOPPED) {
                    scenario.onActivity { it.moveTaskToBack(true) }
                }
                awaitStage(Stage.RESUMED) {
                    context.startActivity(
                        Intent(launch)
                            .putExtra(MainActivity.EXTRA_DESTINATION, R.id.nav_settings)
                            .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                    )
                }
                instrumentation.waitForIdleSync()
                SystemClock.sleep(1500)
                assertPageOnScreen(scenario, R.id.nav_settings, titles)
                listOf(
                    R.id.nav_appearance,
                    R.id.nav_status,
                    R.id.nav_performance,
                    R.id.nav_behavior,
                    R.id.nav_settings
                )
                    .forEach { menuId ->
                        clickDestination(menuId)
                        SystemClock.sleep(500)
                        assertPageOnScreen(scenario, menuId, titles)
                    }
            }
            assertEquals("each tab was seen", 5, titles.size)
        }
    }

    /** Compares the title on the real screen with how the same tab looked before, and with the other tabs. */
    private fun assertPageOnScreen(
        scenario: ActivityScenario<MainActivity>, menuId: Int, titles: HashMap<Int, IntArray>
    ) {
        val area = Rect()
        scenario.onActivity { activity ->
            assertDestinationState(activity, menuId)
            val root = activity.findViewById<View>(R.id.fragmentContainer)
            val density = activity.resources.displayMetrics.density
            val at = IntArray(2)
            root.getLocationOnScreen(at)
            area.set(at[0], at[1], at[0] + root.width / 2, at[1] + (80 * density).toInt())
        }
        val shot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            .copy(android.graphics.Bitmap.Config.ARGB_8888, false)
        val now = IntArray(area.width() * area.height())
        shot.getPixels(now, 0, area.width(), area.left, area.top, area.width(), area.height())
        // Compare glyph shapes, not antialiasing noise after the launcher transition.
        // Identical titles can vary by five RGB levels along their edges on API 37.
        for (i in now.indices) now[i] = if (android.graphics.Color.green(now[i]) >= 128) 1 else 0
        val was = titles.getOrPut(menuId) { now }
        fun changed(other: IntArray) = now.indices.count { now[it] != other[it] } / now.size.toFloat()
        assertTrue("the tab's own title is on screen", changed(was) < 0.005f)
        titles.forEach { (id, other) ->
            if (id != menuId) assertTrue("another tab's title is on screen", changed(other) > 0.005f)
        }
    }

    private fun clickDestination(menuId: Int) {
        onView(withId(menuId)).perform(click())
    }

    private fun navigationInDock(activity: MainActivity): BottomNavigationView {
        val navigation = activity.findViewById<BottomNavigationView>(R.id.bottomNavigation)
        assertNotNull("activity contains bottom navigation", navigation)
        return navigation!!
    }

    private fun assertDestinationState(activity: MainActivity, menuId: Int) {
        val expectedTag = destinations.first { it.first == menuId }.second
        assertEquals(
            "dock marks $expectedTag",
            menuId,
            navigationInDock(activity).selectedItemId
        )
        val visible = destinations.map { it.second }
            .filter { activity.supportFragmentManager.findFragmentByTag(it)?.isVisible == true }
        assertEquals("only $expectedTag is visible", listOf(expectedTag), visible)
        assertEquals(
            "primary navigation is $expectedTag",
            expectedTag,
            activity.supportFragmentManager.primaryNavigationFragment?.tag
        )
    }

    private fun awaitStage(stage: Stage, timeoutSeconds: Long = 10, action: () -> Unit) {
        val reached = CountDownLatch(1)
        val callback = ActivityLifecycleCallback { activity, observed ->
            if (activity is MainActivity && observed == stage) reached.countDown()
        }
        ActivityLifecycleMonitorRegistry.getInstance().addLifecycleCallback(callback)
        try {
            action()
            assertTrue(
                "activity did not reach $stage",
                reached.await(timeoutSeconds, TimeUnit.SECONDS)
            )
        } finally {
            ActivityLifecycleMonitorRegistry.getInstance().removeLifecycleCallback(callback)
        }
    }

    /** [root] and its descendants of type [T] that are visible on screen, depth first. */
    private inline fun <reified T : View> visibleDescendants(root: View): List<T> {
        val out = ArrayList<T>()
        val stack = ArrayDeque<View>().apply { addLast(root) }
        while (stack.isNotEmpty()) {
            val v = stack.removeFirst()
            if (v.visibility != View.VISIBLE) continue
            if (v is T) out += v
            if (v is ViewGroup) for (i in 0 until v.childCount) stack.addLast(v.getChildAt(i))
        }
        return out
    }

    @Test
    fun appearanceResetButtonIsDrawnWhole() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            clickDestination(R.id.nav_appearance)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            scenario.onActivity { activity ->
                val root = activity.supportFragmentManager.findFragmentByTag("tab_appearance")!!.requireView()
                val matches = ArrayList<View>()
                root.findViewsWithText(matches, activity.getString(R.string.look_reset), View.FIND_VIEWS_WITH_TEXT)
                val reset = matches.filterIsInstance<android.widget.Button>().single()
                val visible = android.graphics.Rect()
                assertTrue("Reset button is on screen", reset.getGlobalVisibleRect(visible))
                // getGlobalVisibleRect honours every parent's clip, padding included.
                assertEquals("Reset button height not clipped", reset.height, visible.height())
                assertEquals("Reset button width not clipped", reset.width, visible.width())
            }
        }
    }

    private fun headingIn(activity: MainActivity, fragmentTag: String, text: String): TextView {
        val root = activity.supportFragmentManager.findFragmentByTag(fragmentTag)!!.requireView()
        val matches = ArrayList<View>()
        root.findViewsWithText(matches, text, View.FIND_VIEWS_WITH_TEXT)
        // Android also finds views that only contain the text.
        return matches.filterIsInstance<TextView>().single { it.text.toString() == text }
    }
}

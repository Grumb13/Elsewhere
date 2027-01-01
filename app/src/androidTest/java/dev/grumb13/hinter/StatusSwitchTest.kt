package dev.grumb13.hinter

import android.view.View
import android.widget.Switch
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.Espresso.pressBack
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isNotChecked
import androidx.test.espresso.matcher.ViewMatchers.withContentDescription
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.material.materialswitch.MaterialSwitch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StatusSwitchTest {
    @Test
    fun tapPositionsRequireConsentAndFollowTheLiveSetting() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            fun logging(expected: Boolean) = scenario.onActivity {
                assertEquals(expected, Prefs(it).logTapPositions)
            }
            scenario.onActivity { Prefs(it).logTapPositions = false }
            onView(withId(R.id.nav_settings)).perform(click())
            val toggle = onView(withContentDescription(R.string.main_log_tap_positions))
            try {
                toggle.perform(click())
                logging(false)
                pressBack()
                toggle.check(matches(isNotChecked())).perform(click())
                onView(withId(android.R.id.button2)).perform(click())
                logging(false)
                toggle.check(matches(isNotChecked())).perform(click())
                onView(withId(android.R.id.button1)).perform(click())
                logging(true)
                toggle.perform(click())
                logging(false)
                toggle.perform(click())
                onView(withId(android.R.id.button1)).perform(click())
                onView(withId(R.id.nav_behavior)).perform(click())
                scenario.onActivity { Prefs(it).logTapPositions = false }
                onView(withId(R.id.nav_settings)).perform(click())
                toggle.check(matches(isNotChecked()))
            } finally {
                scenario.onActivity { Prefs(it).logTapPositions = false }
            }
        }
    }

    /** The whole card is the switch, so TalkBack must hear a switch and whether it is on. */
    @Test
    fun bubbleCardTellsTalkBackWhetherItIsOn() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val card = activity.findViewById<View>(R.id.bubbleCard)
                val switch = activity.findViewById<MaterialSwitch>(R.id.bubbleSwitch)
                val was = switch.isChecked
                for (on in listOf(true, false)) {
                    switch.isChecked = on
                    val info = card.createAccessibilityNodeInfo()
                    assertEquals(Switch::class.java.name, info.className)
                    assertTrue("can be switched", info.isCheckable)
                    @Suppress("DEPRECATION")
                    assertEquals(on, info.isChecked)
                }
                switch.isChecked = was
            }
        }
    }
}

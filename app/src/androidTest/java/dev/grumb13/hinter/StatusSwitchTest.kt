package dev.grumb13.hinter

import android.view.View
import android.widget.Switch
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.material.materialswitch.MaterialSwitch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StatusSwitchTest {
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

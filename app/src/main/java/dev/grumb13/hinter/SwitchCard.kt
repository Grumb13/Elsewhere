package dev.grumb13.hinter

import android.content.Context
import android.util.AttributeSet
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Switch
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch

/**
 * A card that is one big switch: TalkBack hears the state of [R.id.bubbleSwitch] inside it.
 * Not an accessibility delegate: MaterialCardView writes its own class and checked state after one.
 */
class SwitchCard(context: Context, attrs: AttributeSet?) : MaterialCardView(context, attrs) {
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = Switch::class.java.name
        info.isCheckable = true
        @Suppress("DEPRECATION") // Boolean setter also supports API 29–35.
        info.isChecked = findViewById<MaterialSwitch>(R.id.bubbleSwitch)?.isChecked == true
    }
}

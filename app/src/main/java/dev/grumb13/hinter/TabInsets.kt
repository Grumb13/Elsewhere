package dev.grumb13.hinter

import android.view.View

/** The activity reserves the dock and system insets. Keep only the page's end spacing. */
internal object TabInsets {
    fun apply(view: View) {
        val gap = view.resources.getDimensionPixelSize(R.dimen.tab_content_bottom_gap)
        view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, gap)
    }
}

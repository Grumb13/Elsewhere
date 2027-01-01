package dev.grumb13.hinter

import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.widget.ImageView
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.view.get
import androidx.core.view.size
import com.google.android.material.bottomnavigation.BottomNavigationView
import kotlin.math.ceil

/**
 * The bottom menu with the same gap between all names. Material gives every item the same
 * width, so long names nearly touched while short ones stood far apart.
 * The marked item shines in the theme's colour ([shine]).
 */
class DockBar @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    BottomNavigationView(context, attrs) {

    private val iconBounds = Rect()
    private var mark: Drawable? = null

    init {
        // Material's row is only as tall as its content, which put the marked tile off centre.
        getChildAt(0)?.minimumHeight = resources.getDimensionPixelSize(R.dimen.glass_navigation_dock_height)
    }

    fun shine(glow: Glow) {
        elevation = 0f
        background = glow.dock()
        mark = glow.frame(context, 14f, 0f, 0f)
        glow.marked(ContextCompat.getColor(context, R.color.glass_nav_content)).let {
            itemIconTintList = it
            itemTextColor = it
        }
        invalidate()
    }

    // Under the items, and by the bar: an item would cut the light off at its own edge.
    override fun dispatchDraw(canvas: Canvas) {
        val row = getChildAt(0) as? ViewGroup
        val item = (0 until menu.size).firstOrNull { menu[it].isChecked }?.let { row?.getChildAt(it) }
        val icon = item?.let { descendant(it, ImageView::class.java) }
        if (item != null && icon != null) mark?.let {
            icon.getDrawingRect(iconBounds)
            offsetDescendantRectToMyCoords(icon, iconBounds)
            val density = resources.displayMetrics.density
            val x = iconBounds.centerX()
            val y = iconBounds.centerY()
            val halfWidth = minOf((25 * density).toInt(), item.width / 2)
            val halfHeight = (16 * density).toInt()
            it.setBounds(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight)
            it.draw(canvas)
        }
        super.dispatchDraw(canvas)
    }

    // Only measuring: Material's own layout places the items by their measured width.
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val row = getChildAt(0) as? ViewGroup ?: return
        val labels = List(row.childCount) { descendant(row.getChildAt(it), TextView::class.java) ?: return }
        if (labels.isEmpty()) return
        val height = MeasureSpec.makeMeasureSpec(row.measuredHeight, MeasureSpec.EXACTLY)
        itemWidths(labels.map { ceil(it.paint.measureText(it.text.toString())).toInt() }, row.measuredWidth)
            .forEachIndexed { i, width ->
                row.getChildAt(i).measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), height)
            }
    }

    private fun <T : View> descendant(view: View, type: Class<T>): T? {
        if (type.isInstance(view)) return type.cast(view)
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) descendant(view.getChildAt(i), type)?.let { return it }
        }
        return null
    }

    companion object {
        /** Each name's own width plus an equal share of what is left; the sum is exactly [room]. */
        fun itemWidths(names: List<Int>, room: Int): List<Int> {
            val left = room - names.sum()
            return names.mapIndexed { i, name ->
                (name + Math.floorDiv(left * (i + 1), names.size) - Math.floorDiv(left * i, names.size)).coerceAtLeast(0)
            }
        }
    }
}

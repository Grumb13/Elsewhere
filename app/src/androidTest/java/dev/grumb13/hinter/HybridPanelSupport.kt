package dev.grumb13.hinter

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.hardware.display.DisplayManager
import android.os.SystemClock
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceControl
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.card.MaterialCardView
import dev.grumb13.hinter.bubble.AppPanelView
import dev.grumb13.hinter.bubble.BubbleFrameView
import dev.grumb13.hinter.bubble.DisplaySpec
import dev.grumb13.hinter.bubble.FrameConfig
import dev.grumb13.hinter.bubble.OverlayWindows
import org.junit.After
import org.junit.Assert.assertEquals
import java.io.File
import kotlin.math.abs

/** Shared stage, pictures and helpers for the hybrid panel tests. */
abstract class HybridPanelSupport {
    protected val inst = InstrumentationRegistry.getInstrumentation()
    protected val app = inst.targetContext
    protected val ctx: Context = ContextThemeWrapper(app, R.style.Theme_Hinter)
    protected val wm = app.getSystemService(WindowManager::class.java)
    protected val out = File(app.getExternalFilesDir(null), "surface-probe").apply { mkdirs() }
    protected val flag = File(app.filesDir, "lab-hybrid-panel")
    private val flagBefore = flag.exists()

    @After fun restore() {
        dev.grumb13.hinter.bubble.HybridPictureView.failed = false
        if (flagBefore) flag.createNewFile() else flag.delete()
    }

    protected inner class Stage(val hybrid: Boolean, val spec: DisplaySpec = SPEC, val expectHybrid: Boolean = hybrid) {
        val panel = AppPanelView(ctx)
        val card = MaterialCardView(ctx).apply { radius = RADIUS; cardElevation = 0f; strokeWidth = 0 }
        val root = FrameLayout(ctx)
        val under = View(ctx).apply { setBackgroundColor(Color.MAGENTA) }
        // As in the app: the border lies half over the picture, and something may lie on top of it.
        val frame = BubbleFrameView(ctx).apply {
            elevation = 4f
            configure(FrameConfig(W, H, 0, true, RADIUS, false))
        }
        val label = View(ctx).apply { elevation = 5f; setBackgroundColor(0x8000FFFF.toInt()) }
        @Volatile var surface: Surface? = null
        @Volatile var gone = 0

        init {
            panel.listener = object : AppPanelView.Listener {
                override fun onPanelSurface(key: String, surface: Surface) { this@Stage.surface = surface }
                override fun onPanelSurfaceGone(key: String, surface: Surface) { gone++; this@Stage.surface = null }
                override fun onPanelTouch(key: String, event: MotionEvent) = event.recycle()
            }
        }

        fun open() {
            if (hybrid) flag.createNewFile() else flag.delete()
            var error: String? = null
            inst.runOnMainSync {
                val content = FrameLayout(ctx).apply { setBackgroundColor(Color.BLACK) }
                content.addView(panel, FrameLayout.LayoutParams(FILL, FILL))
                card.addView(content, FrameLayout.LayoutParams(FILL, FILL))
                root.addView(
                    View(ctx).apply { setBackgroundColor(0xB3000000.toInt()) }, FrameLayout.LayoutParams(FILL, FILL)
                )
                root.addView(card, FrameLayout.LayoutParams(W, H, Gravity.CENTER))
                root.addView(frame, FrameLayout.LayoutParams(W + 2 * frame.padPx, H + 2 * frame.padPx, Gravity.CENTER))
                root.addView(label, FrameLayout.LayoutParams(300, 200, Gravity.CENTER))
                panel.show("test", spec)
                error = addWindows()
            }
            check(error == null) { "overlay refused: $error" }
            waitFor("surface") { surface != null }
            assertEquals(expectHybrid, panel.hybrid != null)
        }

        fun addWindows(): String? {
            val size = OverlayWindows.screenSize(wm)
            return OverlayWindows.add(wm, under, OverlayWindows.params(size.x, size.y, false))
                ?: OverlayWindows.add(wm, root, OverlayWindows.params(size.x, size.y, false))
        }

        fun removeWindows() { OverlayWindows.remove(wm, root); OverlayWindows.remove(wm, under) }

        fun reset() {
            card.alpha = 1f; card.scaleX = 1f; card.scaleY = 1f; card.translationX = 0f; card.translationY = 0f
            card.radius = RADIUS
            panel.alpha = 1f; panel.scaleX = 1f; panel.scaleY = 1f; panel.translationY = 0f; panel.rotation = 0f
        }

        fun use(body: Stage.() -> Unit) {
            try { open(); body() } finally {
                inst.runOnMainSync { removeWindows(); panel.clear() }
                SystemClock.sleep(200)
            }
        }
    }

    protected fun waitFor(what: String, ms: Long = 5000, ok: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + ms
        while (!ok()) {
            check(SystemClock.uptimeMillis() < end) { "no $what within $ms ms" }
            SystemClock.sleep(20)
        }
    }

    protected fun draw(s: Surface, vararg colors: Int) {
        val c = s.lockCanvas(null)
        try {
            val p = Paint()
            for ((i, color) in colors.withIndex()) {
                p.color = color
                val x = (i % 2) * SPEC.width / 2f
                val y = (i / 2) * SPEC.height / 2f
                c.drawRect(x, y, x + SPEC.width / 2f, y + SPEC.height / 2f, p)
            }
        } finally { s.unlockCanvasAndPost(c) }
    }

    protected fun shot(name: String? = null): Bitmap {
        val b = checkNotNull(inst.uiAutomation.takeScreenshot()).copy(Bitmap.Config.ARGB_8888, false)
        if (name != null) File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b
    }

    /** Differing pixels and the largest channel difference, [skip] rows at top and bottom left out. */
    protected fun diff(a: Bitmap, b: Bitmap, skip: Int = 200): Pair<Int, Int> {
        assertEquals(a.width to a.height, b.width to b.height)
        val w = a.width
        val n = a.height - 2 * skip
        val pa = IntArray(w * n).also { a.getPixels(it, 0, w, 0, skip, w, n) }
        val pb = IntArray(w * n).also { b.getPixels(it, 0, w, 0, skip, w, n) }
        var count = 0
        var worst = 0
        for (i in pa.indices) {
            if (pa[i] == pb[i]) continue
            val d = maxOf(
                abs(Color.red(pa[i]) - Color.red(pb[i])),
                abs(Color.green(pa[i]) - Color.green(pb[i])),
                abs(Color.blue(pa[i]) - Color.blue(pb[i])),
            )
            if (d > 8) { count++; worst = maxOf(worst, d) }
        }
        return count to worst
    }

    protected val poses = linkedMapOf<String, Stage.() -> Unit>(
        "rest" to {},
        "card-alpha" to { card.alpha = 0.5f },
        "panel-alpha" to { panel.alpha = 0.5f },
        "card-zoom" to { card.scaleX = 0.7f; card.scaleY = 0.7f; card.translationX = 90f; card.translationY = 140f },
        "card-squash" to { card.scaleX = 0.8f; card.scaleY = 0.5f; card.radius = 140f },
        "panel-shift" to { panel.translationY = 120f; panel.scaleX = 0.97f; panel.scaleY = 0.97f },
        "panel-turned" to { panel.rotation = 90f },
        "rest-again" to {},
    )

    companion object {
        const val TAG = "HybridPanelTest"
        const val RADIUS = 84f
        const val W = 1080
        const val H = 2340
        const val FILL = FrameLayout.LayoutParams.MATCH_PARENT
        val SPEC = DisplaySpec(1440, 3120, 560)

        // The anti-aliased edge of the card: 6840 px around at W x H.
        const val EDGE_PIXELS = 1500
        const val EDGE_WORST = 80
    }
}

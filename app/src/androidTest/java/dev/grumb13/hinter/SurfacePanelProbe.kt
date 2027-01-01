package dev.grumb13.hinter

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.PixelCopy
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.card.MaterialCardView
import dev.grumb13.hinter.bubble.OverlayWindows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Lab only: draws the same still picture through a TextureView (today's panel) and a
 * SurfaceView in the same kind of overlay window, and logs how far the screens differ.
 * It measures; only the TextureView repeat (the noise floor) is asserted.
 */
class SurfacePanelProbe {
    private enum class Kind { TEXTURE, SURFACE, SURFACE_ROUNDED }

    private class Pose(val name: String, val apply: (card: View, panel: View) -> Unit)

    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context = ContextThemeWrapper(inst.targetContext, R.style.Theme_Hinter)
    private val wm = inst.targetContext.getSystemService(WindowManager::class.java)
    private val out = File(inst.targetContext.getExternalFilesDir(null), "surface-probe").apply { mkdirs() }

    private val poses = listOf(
        Pose("rest") { _, _ -> },
        Pose("card-alpha") { c, _ -> c.alpha = 0.5f },
        Pose("panel-alpha") { _, p -> p.alpha = 0.5f },
        Pose("card-zoom") { c, _ ->
            c.pivotX = 0f; c.pivotY = 0f; c.scaleX = 0.7f; c.scaleY = 0.7f
            c.translationX = 90f; c.translationY = 140f
        },
        Pose("panel-shift") { _, p -> p.translationY = 120f; p.scaleX = 0.97f; p.scaleY = 0.97f },
        Pose("panel-turned") { _, p -> p.rotation = 90f },
    )

    @Test fun compareWithTextureView() {
        for (pose in poses) {
            val reference = shoot(Kind.TEXTURE, pose)
            val repeat = shoot(Kind.TEXTURE, pose)
            val noise = diff(reference, repeat)
            Log.i(TAG, "${pose.name} TEXTURE repeat: $noise")
            assertTrue("unstable reference in ${pose.name}: $noise", noise.pixels < 50)
            for (kind in listOf(Kind.SURFACE, Kind.SURFACE_ROUNDED)) {
                Log.i(TAG, "${pose.name} $kind: ${diff(reference, shoot(kind, pose))}")
            }
        }
    }

    private class Diff(val pixels: Int, val worst: Int, val box: String) {
        override fun toString() = "differing=$pixels worst=$worst box=$box"
    }

    private fun diff(a: Bitmap, b: Bitmap): Diff {
        val w = a.width
        val ra = IntArray(w)
        val rb = IntArray(w)
        var n = 0; var worst = 0
        var l = w; var t = a.height; var r = -1; var bot = -1
        // The status and navigation bars are not ours.
        for (y in 200 until a.height - 200) {
            a.getPixels(ra, 0, w, 0, y, w, 1)
            b.getPixels(rb, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val d = maxOf(
                    abs(Color.red(ra[x]) - Color.red(rb[x])),
                    abs(Color.green(ra[x]) - Color.green(rb[x])),
                    abs(Color.blue(ra[x]) - Color.blue(rb[x])),
                )
                if (d > 8) {
                    n++; worst = maxOf(worst, d)
                    l = minOf(l, x); r = maxOf(r, x); t = minOf(t, y); bot = maxOf(bot, y)
                }
            }
        }
        return Diff(n, worst, "[$l,$t][$r,$bot]")
    }

    private fun shoot(kind: Kind, pose: Pose): Bitmap {
        val under = View(ctx).apply { setBackgroundColor(Color.MAGENTA) }
        val root = FrameLayout(ctx)
        val size = OverlayWindows.screenSize(wm)
        val drawn = CountDownLatch(1)
        var error: String? = null
        try {
            inst.runOnMainSync {
                val card = MaterialCardView(ctx).apply { radius = RADIUS; cardElevation = 0f; strokeWidth = 0 }
                val content = FrameLayout(ctx).apply { setBackgroundColor(Color.BLACK) }
                val panel = FrameLayout(ctx)
                val fill = FrameLayout.LayoutParams.MATCH_PARENT
                panel.addView(picture(kind, drawn), FrameLayout.LayoutParams(fill, fill))
                content.addView(panel, FrameLayout.LayoutParams(fill, fill))
                card.addView(content, FrameLayout.LayoutParams(fill, fill))
                root.addView(
                    View(ctx).apply { setBackgroundColor(0xB3000000.toInt()) }, FrameLayout.LayoutParams(fill, fill)
                )
                root.addView(card, FrameLayout.LayoutParams(W, H, Gravity.CENTER))
                pose.apply(card, panel)
                // Touchable like the real panel: Android caps untouchable overlays at 80 % opacity.
                error = OverlayWindows.add(wm, under, OverlayWindows.params(size.x, size.y, false))
                    ?: OverlayWindows.add(wm, root, OverlayWindows.params(size.x, size.y, false))
            }
            check(error == null) { "overlay refused: $error" }
            check(drawn.await(3, TimeUnit.SECONDS)) { "$kind drew nothing" }
            SystemClock.sleep(500)
            val shot = checkNotNull(inst.uiAutomation.takeScreenshot()).copy(Bitmap.Config.ARGB_8888, false)
            File(out, "${pose.name}-$kind.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (kind == Kind.SURFACE_ROUNDED && pose.name == "rest") copyTiming(root)
            return shot
        } finally {
            inst.runOnMainSync { OverlayWindows.remove(wm, root); OverlayWindows.remove(wm, under) }
            SystemClock.sleep(150)
        }
    }

    private fun picture(kind: Kind, drawn: CountDownLatch): View = when (kind) {
        Kind.TEXTURE -> TextureView(ctx).apply {
            isOpaque = true
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
                    st.setDefaultBufferSize(BW, BH)
                    val s = Surface(st)
                    draw(s)
                    s.release()
                }
                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) = Unit
                override fun onSurfaceTextureDestroyed(st: SurfaceTexture) = true
                override fun onSurfaceTextureUpdated(st: SurfaceTexture) = drawn.countDown()
            }
        }
        else -> SurfaceView(ctx).apply {
            holder.setFixedSize(BW, BH)
            if (kind == Kind.SURFACE_ROUNDED) {
                SurfaceView::class.java.getDeclaredMethod("setCornerRadius", Float::class.javaPrimitiveType)
                    .invoke(this, RADIUS)
            }
            holder.addCallback(object : SurfaceHolder.Callback {
                override fun surfaceCreated(h: SurfaceHolder) = Unit
                override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) {
                    draw(h.surface)
                    drawn.countDown()
                }
                override fun surfaceDestroyed(h: SurfaceHolder) = Unit
            })
        }
    }

    /** Four colours, so a turned, moved or cropped picture cannot pass for the right one. */
    private fun draw(s: Surface) {
        val c: Canvas = s.lockCanvas(null)
        try {
            val p = Paint()
            val hw = BW / 2f
            val hh = BH / 2f
            for ((i, color) in intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW).withIndex()) {
                p.color = color
                val x = (i % 2) * hw
                val y = (i / 2) * hh
                c.drawRect(x, y, x + hw, y + hh, p)
            }
        } finally { s.unlockCanvasAndPost(c) }
    }

    /** SurfaceView has no getBitmap: how long the replacement takes, and whether it is full size and right. */
    private fun copyTiming(root: FrameLayout) {
        fun find(v: View): SurfaceView? = when (v) {
            is SurfaceView -> v
            is FrameLayout -> (0 until v.childCount).firstNotNullOfOrNull { find(v.getChildAt(it)) }
            else -> null
        }
        val sv = checkNotNull(find(root))
        for ((w, h) in listOf(BW to BH, W / 2 to H / 2, 24 to 40)) {
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val done = CountDownLatch(1)
            var result = -1
            val from = System.nanoTime()
            PixelCopy.request(sv, b, { result = it; done.countDown() }, Handler(Looper.getMainLooper()))
            done.await(2, TimeUnit.SECONDS)
            val ms = (System.nanoTime() - from) / 1e6
            val ok = b.getPixel(w / 4, h / 4) == Color.RED && b.getPixel(w * 3 / 4, h * 3 / 4) == Color.YELLOW
            Log.i(TAG, "PixelCopy ${w}x$h: result=$result right=$ok %.1f ms".format(ms))
        }
    }

    private companion object {
        const val TAG = "SurfaceProbe"
        const val RADIUS = 84f
        const val W = 1080
        const val H = 2340
        const val BW = 1440
        const val BH = 3120
    }
}

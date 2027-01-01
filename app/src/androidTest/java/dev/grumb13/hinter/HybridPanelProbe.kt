package dev.grumb13.hinter

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.hardware.HardwareBuffer
import android.hardware.display.DisplayManager
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.Surface
import android.view.SurfaceControl
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.card.MaterialCardView
import dev.grumb13.hinter.bubble.OverlayWindows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

/**
 * Lab only, Android 17: a panel whose frames go straight to a layer under the window while it
 * rests, and are drawn by the view (like TextureView) whenever it must fade, turn or move.
 * Both take the same buffer, so switching never re-points the virtual display.
 */
class HybridPanelProbe {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext
    private val ctx: Context = ContextThemeWrapper(app, R.style.Theme_Hinter)
    private val wm = app.getSystemService(WindowManager::class.java)
    private val out = File(app.getExternalFilesDir(null), "surface-probe").apply { mkdirs() }

    private interface Panel {
        val view: View
        val frames: AtomicInteger
        fun surface(): Surface?
        fun close()
    }

    private inner class TexturePanel : Panel {
        override val frames = AtomicInteger()
        @Volatile private var made: Surface? = null
        override val view = TextureView(ctx).apply {
            isOpaque = true
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                    st.setDefaultBufferSize(BW, BH)
                    made = Surface(st)
                }
                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) =
                    st.setDefaultBufferSize(BW, BH)
                override fun onSurfaceTextureDestroyed(st: SurfaceTexture) = true
                override fun onSurfaceTextureUpdated(st: SurfaceTexture) { frames.incrementAndGet() }
            }
        }
        override fun surface() = made
        override fun close() { made?.release() }
    }

    private inner class HybridPanel : Panel {
        override val frames = AtomicInteger()
        private val thread = HandlerThread("hybrid-panel").apply { start() }
        private val reader = ImageReader.newInstance(
            BW, BH, PixelFormat.RGBA_8888, 5,
            HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_COMPOSER_OVERLAY
        )
        private val layer = SurfaceControl.Builder().setName("ElsewhereLabPanel").setHidden(true).build()
        private var attached = false
        @Volatile var still: Bitmap? = null
        @Volatile var direct = true
        val errors = AtomicInteger()

        override val view = object : View(ctx) {
            override fun onDraw(canvas: Canvas) {
                val b = still
                // Clearing is cut by the card's own rounded clip, so the edge is the card's.
                if (direct && attached) canvas.drawColor(0, BlendMode.CLEAR)
                else if (b != null) {
                    canvas.drawBitmap(b, null, Rect(0, 0, width, height), Paint(Paint.FILTER_BITMAP_FLAG))
                }
            }
        }

        init { reader.setOnImageAvailableListener({ take() }, Handler(thread.looper)) }

        /** Main thread, once laid out. */
        fun attach() {
            val root = checkNotNull(view.rootSurfaceControl)
            val at = IntArray(2).also { view.getLocationInWindow(it) }
            val scale = view.width.toFloat() / BW
            val t = checkNotNull(root.buildReparentTransaction(layer))
            t.setLayer(layer, -1)
            t.setPosition(layer, at[0].toFloat(), at[1].toFloat())
            t.setScale(layer, scale, view.height.toFloat() / BH)
            t.setCrop(layer, Rect(0, 0, BW, BH))
            t.setOpaque(layer, true)
            // Hidden API: in the layer's own pixels, so undo the scale.
            SurfaceControl.Transaction::class.java
                .getMethod("setCornerRadius", SurfaceControl::class.java, Float::class.javaPrimitiveType)
                .invoke(t, layer, RADIUS / scale)
            t.setVisibility(layer, true)
            t.apply()
            attached = true
            view.invalidate()
        }

        private fun take() {
            val image: Image = try { reader.acquireLatestImage() } catch (e: Exception) {
                errors.incrementAndGet(); Log.w(TAG, "acquire", e); null
            } ?: return
            val buffer = checkNotNull(image.hardwareBuffer)
            if (keepStill) still = Bitmap.wrapHardwareBuffer(buffer, null)
            SurfaceControl.Transaction().use { t ->
                t.setBuffer(layer, buffer, image.fence) { released ->
                    try { image.setFence(released); image.close() } catch (e: Exception) {
                        errors.incrementAndGet(); Log.w(TAG, "release", e)
                    }
                }
                t.apply()
            }
            buffer.close()
            frames.incrementAndGet()
            if (!direct) view.postInvalidate()
        }

        var keepStill = true
        override fun surface(): Surface = reader.surface
        override fun close() {
            SurfaceControl.Transaction().use { it.reparent(layer, null).apply() }
            layer.release()
            reader.close()
            thread.quitSafely()
        }
    }

    private fun <T : Panel> onScreen(panel: T, body: (T) -> Unit) {
        val under = View(ctx).apply { setBackgroundColor(Color.MAGENTA) }
        val root = FrameLayout(ctx)
        val size = OverlayWindows.screenSize(wm)
        val fill = FrameLayout.LayoutParams.MATCH_PARENT
        var error: String? = null
        try {
            inst.runOnMainSync {
                val card = MaterialCardView(ctx).apply { radius = RADIUS; cardElevation = 0f; strokeWidth = 0 }
                val content = FrameLayout(ctx).apply { setBackgroundColor(Color.BLACK) }
                content.addView(panel.view, FrameLayout.LayoutParams(fill, fill))
                card.addView(content, FrameLayout.LayoutParams(fill, fill))
                root.addView(
                    View(ctx).apply { setBackgroundColor(0xB3000000.toInt()) }, FrameLayout.LayoutParams(fill, fill)
                )
                root.addView(card, FrameLayout.LayoutParams(W, H, Gravity.CENTER))
                error = OverlayWindows.add(wm, under, OverlayWindows.params(size.x, size.y, false))
                    ?: OverlayWindows.add(wm, root, OverlayWindows.params(size.x, size.y, false))
            }
            check(error == null) { "overlay refused: $error" }
            SystemClock.sleep(500)
            if (panel is HybridPanel) inst.runOnMainSync { panel.attach() }
            body(panel)
        } finally {
            inst.runOnMainSync { OverlayWindows.remove(wm, root); OverlayWindows.remove(wm, under) }
            SystemClock.sleep(200)
            panel.close()
        }
    }

    private fun draw(s: Surface) {
        val c = s.lockCanvas(null)
        try {
            val p = Paint()
            for ((i, color) in intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW).withIndex()) {
                p.color = color
                val x = (i % 2) * BW / 2f
                val y = (i / 2) * BH / 2f
                c.drawRect(x, y, x + BW / 2f, y + BH / 2f, p)
            }
        } finally { s.unlockCanvasAndPost(c) }
    }

    private fun shot(name: String? = null): Bitmap {
        val b = checkNotNull(inst.uiAutomation.takeScreenshot()).copy(Bitmap.Config.ARGB_8888, false)
        if (name != null) File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b
    }

    /** Differing pixels and the largest channel difference, without the system bars. */
    private fun diff(a: Bitmap, b: Bitmap): Pair<Int, Int> {
        val w = a.width
        val n = a.height - 400
        val pa = IntArray(w * n).also { a.getPixels(it, 0, w, 0, 200, w, n) }
        val pb = IntArray(w * n).also { b.getPixels(it, 0, w, 0, 200, w, n) }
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

    @Test fun looksTheSameAndSwitchesUnseen() {
        lateinit var reference: Bitmap
        onScreen(TexturePanel()) {
            draw(checkNotNull(it.surface()))
            SystemClock.sleep(500)
            reference = shot("hybrid-reference")
        }
        onScreen(HybridPanel()) { p ->
            draw(p.surface())
            SystemClock.sleep(500)
            Log.i(TAG, "layer vs TextureView: ${diff(reference, shot("hybrid-layer"))}")
            inst.runOnMainSync { p.direct = false; p.view.invalidate() }
            SystemClock.sleep(300)
            Log.i(TAG, "drawn vs TextureView: ${diff(reference, shot("hybrid-drawn"))}")
            // Switch every 3 frames while looking: any flash changes thousands of pixels.
            var run = true
            var switches = 0
            val flip = object : Runnable {
                override fun run() {
                    if (!run) return
                    p.direct = !p.direct; p.view.invalidate(); switches++
                    p.view.postDelayed(this, 50)
                }
            }
            inst.runOnMainSync { flip.run() }
            var worst = 0 to 0
            repeat(60) { val d = diff(reference, shot()); if (d.first > worst.first) worst = d }
            inst.runOnMainSync { run = false }
            Log.i(TAG, "60 looks during $switches switches, worst: $worst")
            assertEquals(0, p.errors.get())
        }
    }

    /** Same producer (a virtual display drawing every vsync), ABBA order; CPU of this process. */
    @Test fun cpuWhileResting() {
        val sums = mutableMapOf("texture" to 0L, "layer" to 0L)
        for (kind in listOf("texture", "layer", "layer", "texture", "texture", "layer", "layer", "texture")) {
            val panel: Panel = if (kind == "texture") TexturePanel() else HybridPanel().also { it.keepStill = false }
            onScreen(panel) { p ->
                val vd = checkNotNull(app.getSystemService(DisplayManager::class.java).createVirtualDisplay(
                    "ElsewhereLab", BW, BH, 560, checkNotNull(p.surface()),
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION or
                        DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                ))
                var show: Presentation? = null
                try {
                    inst.runOnMainSync {
                        show = Presentation(app, vd.display).apply {
                            window?.setType(WindowManager.LayoutParams.TYPE_PRIVATE_PRESENTATION)
                            setContentView(object : View(context) {
                                private var n = 0
                                override fun onDraw(c: Canvas) {
                                    c.drawColor(if (n++ % 2 == 0) Color.BLUE else Color.RED)
                                    postInvalidateOnAnimation()
                                }
                            })
                            show()
                        }
                    }
                    SystemClock.sleep(1000)
                    val f0 = p.frames.get()
                    val c0 = Process.getElapsedCpuTime()
                    SystemClock.sleep(5000)
                    val cpu = Process.getElapsedCpuTime() - c0
                    val frames = p.frames.get() - f0
                    sums[kind] = sums.getValue(kind) + cpu
                    Log.i(
                        TAG,
                        "$kind: cpu=$cpu ms frames=$frames perFrame=${cpu / maxOf(1, frames)} ms " +
                            "errors=${(p as? HybridPanel)?.errors?.get() ?: 0}"
                    )
                    // software GPU: about 15 fps at this size
                    assertTrue("$kind stalled at $frames frames", frames > 20)
                } finally {
                    inst.runOnMainSync { show?.dismiss() }
                    vd.release()
                }
            }
        }
        Log.i(TAG, "cpu total: $sums")
    }

    private companion object {
        const val TAG = "HybridProbe"
        const val RADIUS = 84f
        const val W = 1080
        const val H = 2340
        const val BW = 1440
        const val BH = 3120
    }
}

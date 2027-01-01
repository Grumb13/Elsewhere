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
import dev.grumb13.hinter.bubble.OverlayWindows
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/** Lab: the real [AppPanelView] with and without the hybrid picture, compared on screen. */
class HybridPanelTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext
    private val ctx: Context = ContextThemeWrapper(app, R.style.Theme_Hinter)
    private val wm = app.getSystemService(WindowManager::class.java)
    private val out = File(app.getExternalFilesDir(null), "surface-probe").apply { mkdirs() }
    private val flag = File(app.filesDir, "lab-hybrid-panel")
    private val flagBefore = flag.exists()

    @After fun restore() { dev.grumb13.hinter.bubble.HybridPictureView.failed = false; if (flagBefore) flag.createNewFile() else flag.delete() }

    private inner class Stage(val hybrid: Boolean, val spec: DisplaySpec = SPEC, val expectHybrid: Boolean = hybrid) {
        val panel = AppPanelView(ctx)
        val card = MaterialCardView(ctx).apply { radius = RADIUS; cardElevation = 0f; strokeWidth = 0 }
        val root = FrameLayout(ctx)
        val under = View(ctx).apply { setBackgroundColor(Color.MAGENTA) }
        // As in the app: the border lies half over the picture, and something may lie on top of it.
        val frame = BubbleFrameView(ctx).apply { elevation = 4f; configure(W, H, 0, true, RADIUS, false) }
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
                root.addView(View(ctx).apply { setBackgroundColor(0xB3000000.toInt()) }, FrameLayout.LayoutParams(FILL, FILL))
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

    private fun waitFor(what: String, ms: Long = 5000, ok: () -> Boolean) {
        val end = SystemClock.uptimeMillis() + ms
        while (!ok()) {
            check(SystemClock.uptimeMillis() < end) { "no $what within $ms ms" }
            SystemClock.sleep(20)
        }
    }

    private fun draw(s: Surface, vararg colors: Int) {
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

    @Test fun hiddenLayerSleepsAndResumesWithLastStillPicture() {
        Stage(true).use {
            val v = checkNotNull(panel.hybrid)
            fun paint(color: Int) = draw(surface!!, color, color, color, color)
            fun visible(green: Boolean): Boolean {
                val b = shot()
                val pixel = b.getPixel(b.width / 2, b.height / 2 - 240)
                b.recycle()
                return if (green) Color.green(pixel) > 160 && Color.red(pixel) < 70
                    else Color.red(pixel) > 160 && Color.green(pixel) < 70
            }
            paint(Color.RED)
            waitFor("initial layer") { v.direct && visible(false) }
            inst.runOnMainSync { card.alpha = 0.9f }
            waitFor("drawn") { !v.direct && visible(false) }
            val before = v.probeSent
            paint(Color.GREEN)
            waitFor("green view") { visible(true) }
            assertEquals(before, v.probeSent)
            inst.runOnMainSync { card.alpha = 1f }
            waitFor("green layer without another frame") { v.direct && visible(true) }
            assertEquals(before + 1, v.probeSent)
            assertEquals(0, v.errors.get())
        }
    }

    private fun shot(name: String? = null): Bitmap {
        val b = checkNotNull(inst.uiAutomation.takeScreenshot()).copy(Bitmap.Config.ARGB_8888, false)
        if (name != null) File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return b
    }

    /** Differing pixels and the largest channel difference, [skip] rows at top and bottom left out. */
    private fun diff(a: Bitmap, b: Bitmap, skip: Int = 200): Pair<Int, Int> {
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

    private val poses = linkedMapOf<String, Stage.() -> Unit>(
        "rest" to {},
        "card-alpha" to { card.alpha = 0.5f },
        "panel-alpha" to { panel.alpha = 0.5f },
        "card-zoom" to { card.scaleX = 0.7f; card.scaleY = 0.7f; card.translationX = 90f; card.translationY = 140f },
        "card-squash" to { card.scaleX = 0.8f; card.scaleY = 0.5f; card.radius = 140f },
        "panel-shift" to { panel.translationY = 120f; panel.scaleX = 0.97f; panel.scaleY = 0.97f },
        "panel-turned" to { panel.rotation = 90f },
        "rest-again" to {},
    )

    @Test fun everyPoseLooksLikeTheTextureView() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 33)
        val looks = HashMap<String, Bitmap>()
        val shots = ArrayList<Bitmap?>()
        for (hybrid in listOf(false, true)) Stage(hybrid).use {
            inst.runOnMainSync { assertFalse("picture before the first frame", panel.hasPicture()) }
            draw(surface!!, Color.BLACK, Color.BLACK, Color.BLACK, Color.BLACK)
            SystemClock.sleep(400)
            inst.runOnMainSync { assertFalse("black counts as a picture", panel.hasPicture()) }
            draw(surface!!, Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)
            SystemClock.sleep(400)
            inst.runOnMainSync {
                assertTrue("picture not seen", panel.hasPicture())
                shots += panel.capture()
                shots += panel.snapshot()?.copy(Bitmap.Config.ARGB_8888, false) // may be a hardware bitmap
            }
            val wrong = ArrayList<String>()
            for ((name, pose) in poses) {
                inst.runOnMainSync { reset(); pose() }
                SystemClock.sleep(600)
                val now = shot("panel-$name-${if (hybrid) "hybrid" else "texture"}")
                if (!hybrid) { looks[name] = now; continue }
                val d = diff(looks.getValue(name), now)
                Log.i(TAG, "$name: direct=${panel.hybrid?.direct} differing=${d.first} worst=${d.second}")
                if (d.first > EDGE_PIXELS || d.second > EDGE_WORST) wrong += "$name $d"
                if (name.startsWith("rest")) assertTrue("$name is not direct", panel.hybrid!!.direct)
                if (name.contains("alpha") || name == "panel-turned") assertFalse("$name is direct", panel.hybrid!!.direct)
            }
            if (hybrid) {
                assertEquals(0, panel.hybrid!!.errors.get())
                assertTrue("differs: $wrong", wrong.isEmpty())
            }
        }
        for (i in 0..1) {
            assertNotNull(shots[i]); assertNotNull(shots[i + 2])
            val d = diff(shots[i]!!, shots[i + 2]!!, 0)
            Log.i(TAG, "${if (i == 0) "capture" else "snapshot"} ${shots[i]!!.width}x${shots[i]!!.height}: $d")
            assertTrue("grab $i differs $d", d.first < 5000)
        }
    }

    /** No image queue for a size without width: the TextureView takes over, the panel does not stay black. */
    @Test fun withoutAnImageQueueTheTextureViewTakesOver() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 33)
        assertTrue(dev.grumb13.hinter.lib.RustPanel.ready)
        assertEquals(0L, dev.grumb13.hinter.lib.RustPanel.open(0, 3120, 0L, 4))
        Stage(true, DisplaySpec(0, 3120, 560), expectHybrid = false).use {
            assertTrue("surface not usable", surface!!.isValid)
            assertEquals(0, gone)
        }
        assertEquals("image queues left open", 0, dev.grumb13.hinter.lib.RustPanel.live())
    }

    /** A fade too weak to see forces the real change to drawn and back; any flash is thousands of pixels. */
    @Test fun changingOverIsNotSeen() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 33)
        Stage(true).use {
            draw(surface!!, Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)
            SystemClock.sleep(700)
            val still = shot()
            var run = true
            val flip = object : Runnable {
                override fun run() {
                    if (!run) return
                    card.alpha = if (card.alpha == 1f) 0.995f else 1f
                    card.postDelayed(this, 230)
                }
            }
            val before = panel.hybrid!!.switches
            inst.runOnMainSync { flip.run() }
            var worst = 0 to 0
            repeat(80) { val d = diff(still, shot()); if (d.first > worst.first) worst = d }
            inst.runOnMainSync { run = false }
            val n = panel.hybrid!!.switches - before
            Log.i(TAG, "80 looks during $n changes, worst: $worst")
            assertTrue("only $n changes", n >= 10)
            assertTrue("a flash: $worst", worst.first <= EDGE_PIXELS)
            assertEquals(0, panel.hybrid!!.errors.get())
        }
    }

    /** An app that draws a lot and then stops: its last picture must be the one that stays. */
    @Test fun lastPictureAlwaysArrives() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 33)
        Stage(true).use {
            val ends = intArrayOf(Color.GREEN, Color.BLUE, Color.YELLOW)
            repeat(24) { round ->
                val end = ends[round % ends.size]
                // Drawn by the view while fading, by the layer at rest, or with a busy main thread.
                inst.runOnMainSync { card.animate().cancel(); card.alpha = if (round % 2 == 0) 0.9f else 1f }
                if (round % 4 == 1) SystemClock.sleep(400)
                if (round % 4 >= 2) card.post { SystemClock.sleep(250) }
                repeat(30) { draw(surface!!, if (it % 2 == 0) Color.RED else Color.BLACK) }
                draw(surface!!, end, end, end, end)
                inst.runOnMainSync { card.alpha = 1f }
                SystemClock.sleep(700)
                val px = shot().getPixel(720, 1000)
                assertEquals("round $round shows ${Integer.toHexString(px)}", Integer.toHexString(end), Integer.toHexString(px))
            }
            Log.i(TAG, "last picture arrived 24 times, waits=${panel.hybrid!!.waits.get()}")
            assertEquals(0, panel.hybrid!!.errors.get())
        }
    }

    /**
     * Every fence from the screen is closed again. Drawn by the GPU, as apps are: on the emulator
     * lockCanvas itself leaves a file open for each fence it gets, whoever reads the pictures.
     */
    @Test fun fencesAreClosed() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 33)
        fun fences() = File("/proc/self/fd").listFiles()!!.count {
            try { "sync_file" in android.system.Os.readlink(it.path) } catch (_: Exception) { false }
        }
        val before = fences()
        Stage(true).use {
            SystemClock.sleep(500)
            repeat(150) {
                val c = surface!!.lockHardwareCanvas()
                c.drawColor(if (it % 2 == 0) Color.RED else Color.BLACK)
                surface!!.unlockCanvasAndPost(c)
                SystemClock.sleep(20)
            }
            assertEquals(0, panel.hybrid!!.errors.get())
        }
        System.gc()
        SystemClock.sleep(800)
        val after = fences()
        Log.i(TAG, "fences open: $before -> $after")
        assertTrue("fences left open: $before -> $after", after <= before + 5)
    }

    /** Rest: the layer shows every picture, and the main thread is told in batches, but no frame is lost to it. */
    @Test fun restingPanelLeavesTheMainThreadAlone() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 33)
        Stage(true).use {
            val v = checkNotNull(panel.hybrid)
            draw(surface!!, Color.RED, Color.RED, Color.RED, Color.RED)
            waitFor("layer") { v.direct }
            SystemClock.sleep(300)
            inst.runOnMainSync { panel.recentRate() }
            val sent = v.probeSent
            val told = v.told
            val start = SystemClock.uptimeMillis()
            repeat(60) { draw(surface!!, if (it % 2 == 0) Color.RED else Color.BLUE); SystemClock.sleep(16) }
            waitFor("all sent") { v.probeSent > sent }
            SystemClock.sleep(100)
            val shown = v.probeSent - sent
            var seen = 0L
            inst.runOnMainSync { val (fps, ms) = panel.recentRate(); seen = Math.round(fps * ms / 1000) }
            val calls = v.told - told
            Log.i(TAG, "shown=$shown counted=$seen main thread calls=$calls in ${SystemClock.uptimeMillis() - start} ms")
            assertTrue("only $shown shown", shown > 20)
            assertEquals("frames lost to the statistics", shown, seen)
            assertTrue("$calls calls for $shown frames", calls <= shown / 10)
            // Someone waiting for the next picture is told at once, also at rest.
            val next = java.util.concurrent.CountDownLatch(1)
            inst.runOnMainSync { panel.onNextFrame = { next.countDown() } }
            draw(surface!!, Color.GREEN)
            assertTrue("no next frame", next.await(500, java.util.concurrent.TimeUnit.MILLISECONDS))
            assertTrue(v.direct)
            assertEquals(0, v.errors.get())
        }
    }

    /** "Rotate within panel": a landscape video turned to fill the portrait card goes to the layer too. */
    @Test fun turnedVideoUsesTheLayer() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 33)
        val looks = ArrayList<Bitmap>()
        for (hybrid in listOf(false, true)) Stage(hybrid, DisplaySpec(SPEC.height, SPEC.width, SPEC.densityDpi)).use {
            fun paint() {
                val c = surface!!.lockCanvas(null)
                val p = Paint()
                for ((i, color) in intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW).withIndex()) {
                    p.color = color
                    val x = i % 2 * SPEC.height / 2f
                    val y = i / 2 * SPEC.width / 2f
                    c.drawRect(x, y, x + SPEC.height / 2f, y + SPEC.width / 2f, p)
                }
                surface!!.unlockCanvasAndPost(c)
            }
            inst.runOnMainSync {
                panel.rotation = 90f
                panel.layoutParams = FrameLayout.LayoutParams(H, W, Gravity.CENTER)
            }
            paint()
            SystemClock.sleep(900)
            if (hybrid) assertTrue("turned video is drawn by the view", panel.hybrid!!.direct)
            looks += shot("turned-${if (hybrid) "hybrid" else "texture"}")
            // Upright in the same card: stretched, so its corners would turn oval on the layer.
            inst.runOnMainSync { panel.rotation = 0f; panel.layoutParams = FrameLayout.LayoutParams(FILL, FILL) }
            SystemClock.sleep(900)
            looks += shot("stretched-${if (hybrid) "hybrid" else "texture"}")
            if (hybrid) assertFalse("stretched picture on the layer", panel.hybrid!!.direct)
            // Upright in a card of its own shape, on the same layer: the turn must not stay behind.
            inst.runOnMainSync { card.layoutParams = FrameLayout.LayoutParams(W, W * W / H, Gravity.CENTER) }
            SystemClock.sleep(900)
            looks += shot("unturned-${if (hybrid) "hybrid" else "texture"}")
            if (hybrid) { assertTrue(panel.hybrid!!.direct); assertEquals(0, panel.hybrid!!.errors.get()) }
        }
        for (i in 0..2) {
            val d = diff(looks[i], looks[i + 3])
            Log.i(TAG, "${listOf("turned", "stretched", "upright again")[i]}: differing=${d.first} worst=${d.second}")
            assertTrue("differs $d", d.first <= EDGE_PIXELS)
        }
    }

    /** The screenshot's slow read-back happens off the main thread and gives the same picture. */
    @Test fun screenshotDoesNotHoldUpTheMainThread() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 33)
        val io = java.util.concurrent.Executors.newSingleThreadExecutor()
        try {
            for (hybrid in listOf(false, true)) Stage(hybrid).use {
                draw(surface!!, Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)
                SystemClock.sleep(700)
                var now: Bitmap? = null
                var later: Bitmap? = null
                var onMain = false
                var asked = 0L
                val done = java.util.concurrent.CountDownLatch(1)
                inst.runOnMainSync {
                    now = panel.capture()
                    val t = System.nanoTime()
                    panel.captureLater(io) { later = it; onMain = android.os.Looper.myLooper() == android.os.Looper.getMainLooper(); done.countDown() }
                    asked = (System.nanoTime() - t) / 1_000_000
                }
                assertTrue(done.await(3, java.util.concurrent.TimeUnit.SECONDS))
                assertTrue(onMain)
                assertEquals(0, diff(now!!, later!!, 0).first)
                Log.i(TAG, "screenshot hybrid=$hybrid held the main thread $asked ms")
                if (hybrid) assertTrue("held the main thread $asked ms", asked < 10)
            }
        } finally { io.shutdown() }
    }

    /** Opened and closed again at any moment while the app draws at full speed. */
    @Test fun quickOpenAndCloseWhileDrawing() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 33)
        repeat(40) { round ->
            Stage(true).use {
                val v = panel.hybrid!!
                val s = surface!!
                val run = java.util.concurrent.atomic.AtomicBoolean(true)
                val app = kotlin.concurrent.thread {
                    while (run.get()) try { draw(s, Color.RED, Color.BLUE) } catch (_: Exception) { break }
                }
                SystemClock.sleep(round * 13L) // before the first picture, around the change to the layer, and after
                inst.runOnMainSync { removeWindows(); panel.clear() }
                run.set(false)
                app.join(3000)
                assertFalse("the app hangs after round $round", app.isAlive)
                assertEquals("round $round", 0, v.errors.get())
            }
        }
        assertEquals("image queues left open", 0, dev.grumb13.hinter.lib.RustPanel.live())
    }

    /** Rest: no Kotlin per picture, but each is shown and counted, and the newest is at hand at once. */
    @Test fun restNeedsNoKotlinPerPicture() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 36)
        Stage(true).use {
            val v = checkNotNull(panel.hybrid)
            fun paint(color: Int) = draw(surface!!, color, color, color, color)
            repeat(10) { paint(Color.RED); SystemClock.sleep(16) }
            waitFor("layer") { v.direct }
            repeat(40) { paint(if (it % 2 == 0) Color.RED else Color.BLUE); SystemClock.sleep(16) } // all buffers met
            inst.runOnMainSync { panel.recentRate() }
            val handled = v.handled
            val sent = v.probeSent
            repeat(120) { paint(if (it % 2 == 0) Color.RED else Color.BLUE); SystemClock.sleep(16) }
            SystemClock.sleep(100)
            var seen = 0L
            inst.runOnMainSync { val (fps, ms) = panel.recentRate(); seen = Math.round(fps * ms / 1000) }
            val shown = v.probeSent - sent
            Log.i(TAG, "at rest: shown=$shown counted=$seen through Kotlin=${v.handled - handled}")
            assertTrue("only $shown shown", shown > 40)
            assertEquals("lost to the statistics", shown, seen)
            assertTrue("${v.handled - handled} of $shown through Kotlin", v.handled - handled <= 6)

            // Whatever ends the rest finds the newest picture, though nobody told this view of it.
            val ends = intArrayOf(Color.GREEN, Color.BLUE, Color.YELLOW, Color.RED)
            repeat(16) { round ->
                val end = ends[round % ends.size]
                repeat(12) { paint(Color.BLACK); SystemClock.sleep(8) }
                paint(end)
                SystemClock.sleep(120)
                var got = 0
                inst.runOnMainSync {
                    if (round % 2 == 0) got = panel.capture()!!.getPixel(700, 1000) else card.alpha = 0.9f
                }
                if (round % 2 == 1) {
                    waitFor("drawn") { !v.direct }
                    SystemClock.sleep(150)
                    inst.runOnMainSync { got = panel.capture()!!.getPixel(700, 1000); card.alpha = 1f }
                    waitFor("layer again") { v.direct }
                }
                assertEquals("round $round", Integer.toHexString(end), Integer.toHexString(got))
                assertEquals("on the screen, round $round", Integer.toHexString(end), Integer.toHexString(shot().getPixel(720, 1000)))
            }
            assertEquals(0, v.errors.get())
        }
        assertEquals("image queues left open", 0, dev.grumb13.hinter.lib.RustPanel.live())
    }

    /** An image queue that fails while in use hands the app to a TextureView, for good. */
    @Test fun aFailingPictureEndsInTheTextureView() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 33)
        Stage(true).use {
            val v = checkNotNull(panel.hybrid)
            draw(surface!!, Color.RED, Color.RED, Color.RED, Color.RED)
            waitFor("layer") { v.direct }
            val old = surface!!
            v.probeFail = true
            waitFor("change") {
                val s = surface
                if (s === old) try { draw(s, Color.RED) } catch (_: Exception) { }
                panel.hybrid == null && surface != null && surface !== old
            }
            assertEquals(1, gone)
            draw(surface!!, Color.GREEN, Color.GREEN, Color.GREEN, Color.GREEN)
            SystemClock.sleep(400)
            assertEquals(Integer.toHexString(Color.GREEN), Integer.toHexString(shot().getPixel(720, 1000)))
        }
        assertEquals("image queues left open", 0, dev.grumb13.hinter.lib.RustPanel.live())
        Stage(true, expectHybrid = false).use { } // not tried again
    }

    /** Closing in the middle of a picture leaves no buffer behind. Drawn by the GPU, see [fencesAreClosed]. */
    @Test fun closedPanelsKeepNoBuffers() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 33)
        // The TextureView and lockCanvas are there to compare with: -e compare true.
        val all = androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("compare") == "true"
        val ways = if (all) listOf(false to true, false to false, true to false, true to true) else listOf(true to true)
        for ((hybrid, gpu) in ways) {
            val open = ArrayList<Int>()
            repeat(16) {
                Stage(hybrid).use {
                    val s = surface!!
                    val run = java.util.concurrent.atomic.AtomicBoolean(true)
                    val app = kotlin.concurrent.thread {
                        while (run.get()) try {
                            if (gpu) {
                                val c = s.lockHardwareCanvas()
                                c.drawColor(Color.RED)
                                s.unlockCanvasAndPost(c)
                            } else draw(s, Color.RED, Color.BLUE)
                        } catch (_: Exception) { break }
                    }
                    SystemClock.sleep(100 + it * 13L)
                    inst.runOnMainSync { removeWindows(); panel.clear() } // in the middle of a picture
                    run.set(false)
                    app.join(3000)
                    assertFalse("the app hangs", app.isAlive)
                }
                System.gc()
                System.runFinalization()
                SystemClock.sleep(300)
                open += File("/proc/self/fd").listFiles()!!.count {
                    val to = try { android.system.Os.readlink(it.path) } catch (_: Exception) { "" }
                    "goldfish" in to || "dmabuf" in to
                }
            }
            Log.i(TAG, "buffer files hybrid=$hybrid gpu=$gpu: $open")
            if (hybrid && gpu) assertTrue("buffers left open: $open", open.takeLast(4).min() <= open.subList(2, 6).max() + 4)
        }
    }

    /**
     * Android's screen process must know every buffer a display draws into as writable. One kept as
     * read-only, because the layer showed it first, crashes that process the next time it is drawn into.
     */
    @Test fun buffersStayWritableForTheScreenProcess() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 34)
        var good = 0
        val bad = ArrayList<String>()
        repeat(8) { round ->
            Stage(true).use {
                // Not at rest from the start, as while the panel opens.
                inst.runOnMainSync { card.alpha = 0.9f }
                val vd = app.getSystemService(DisplayManager::class.java).createVirtualDisplay(
                    "ElsewhereLab", SPEC.width, SPEC.height, SPEC.densityDpi, surface,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION or DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                )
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
                    repeat(4) { turn ->
                        SystemClock.sleep(150L + 37 * round)
                        inst.runOnMainSync { card.alpha = 1f }
                        waitFor("layer in round $round, turn $turn") { panel.hybrid!!.direct }
                        SystemClock.sleep(100)
                        // Only the panel's own: other windows' buffers may well be read-only.
                        val ids = panel.hybrid!!.bufferIds().map { "0x%x ".format(it) }
                        val kept = android.os.ParcelFileDescriptor.AutoCloseInputStream(
                            inst.uiAutomation.executeShellCommand("dumpsys SurfaceFlinger")
                        ).bufferedReader().useLines { all ->
                            all.filter { "isOutputBuffer=" in it && ids.any { id -> id in it } }.toList()
                        }
                        good += kept.count { "isOutputBuffer=true" in it }
                        kept.filter { "isOutputBuffer=false" in it }.forEach { bad += "round $round, turn $turn: ${it.trim()}" }
                        inst.runOnMainSync { card.alpha = 0.9f }
                    }
                } finally {
                    inst.runOnMainSync { show?.dismiss() }
                    vd.release()
                }
            }
        }
        Log.i(TAG, "buffers kept as writable: $good, as read-only: ${bad.size}")
        assertTrue("nothing to look at", good > 0)
        assertEquals("kept as read-only: $bad", 0, bad.size)
    }

    /** A virtual display drawing all the time, fades and zooms on top, windows taken off and put back. */
    @Test fun keepsRunningThroughFadesAndReopening() {
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 33)
        val fds = ArrayList<Int>()
        repeat(12) { round ->
            Stage(true).use {
                val vd = app.getSystemService(DisplayManager::class.java).createVirtualDisplay(
                    "ElsewhereLab", SPEC.width, SPEC.height, SPEC.densityDpi, surface,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION or DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                )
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
                        panel.recentRate()
                    }
                    SystemClock.sleep(600)
                    inst.runOnMainSync { card.animate().alpha(0.2f).scaleX(0.6f).scaleY(0.6f).setDuration(300).start() }
                    SystemClock.sleep(400)
                    inst.runOnMainSync { card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(300).start() }
                    SystemClock.sleep(900)
                    var rate = 0.0
                    inst.runOnMainSync { rate = panel.recentRate().first }
                    assertTrue("round $round stalled at $rate fps", rate > 3)
                    assertTrue("round $round never went back to the layer", panel.hybrid!!.direct)
                    if (round % 3 == 0) {
                        val goneBefore = gone
                        inst.runOnMainSync { vd.surface = null; removeWindows() }
                        waitFor("surface gone") { gone == goneBefore + 1 }
                        inst.runOnMainSync { check(addWindows() == null) }
                        waitFor("new surface") { surface != null }
                        inst.runOnMainSync { vd.surface = surface; panel.recentRate() }
                        SystemClock.sleep(900)
                        inst.runOnMainSync { rate = panel.recentRate().first }
                        assertTrue("round $round stalled after coming back: $rate fps", rate > 3)
                    }
                    assertEquals(0, panel.hybrid!!.errors.get())
                } finally {
                    inst.runOnMainSync { show?.dismiss() }
                    vd.release()
                }
            }
            System.gc()
            SystemClock.sleep(300)
            val open = File("/proc/self/fd").listFiles()!!
            fds += open.size
        }
        Log.i(TAG, "open files after each round: $fds")
        assertEquals("image queues left open", 0, dev.grumb13.hinter.lib.RustPanel.live())
        assertTrue("files left open: $fds", fds.takeLast(3).min() <= fds.subList(2, 5).max() + 3)
    }

    /** Opt-in dual-path experiment. Never redirects a real app or a Shizuku display. */
    @Test fun directAtRestLiveHybridInMotion() {
        val rounds = InstrumentationRegistry.getArguments().getString("switchRounds")?.toInt() ?: return
        require(rounds in 1..200)
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 33)
        val colors = intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)
        val references = HashMap<String, Bitmap>()
        val wrong = ArrayList<String>()
        val dm = app.getSystemService(DisplayManager::class.java)
        val flipped = java.util.concurrent.atomic.AtomicBoolean()
        fun display(output: Surface) = dm.createVirtualDisplay("SwitchProbe", SPEC.width, SPEC.height, SPEC.densityDpi, output,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION or DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY)
        fun present(vd: android.hardware.display.VirtualDisplay) = Presentation(app, vd.display).apply {
            setContentView(object : View(context) {
                val paint = Paint()
                override fun onDraw(canvas: Canvas) {
                    val reverse = flipped.get()
                    for (i in colors.indices) {
                        val x = i % 2 * width / 2f
                        val y = i / 2 * height / 2f
                        paint.color = colors[if (reverse) 3 - i else i]
                        canvas.drawRect(x, y, x + width / 2f, y + height / 2f, paint)
                    }
                    postInvalidateOnAnimation()
                }
            })
            show()
        }
        Stage(false).use {
            val vd = display(surface!!)
            var show: Presentation? = null
            try {
                inst.runOnMainSync { show = present(vd) }
                for ((name, pose) in poses) {
                    inst.runOnMainSync { reset(); pose() }
                    SystemClock.sleep(450)
                    references[name] = shot()
                }
            } finally {
                inst.runOnMainSync { show?.dismiss() }
                vd.release()
            }
        }
        Stage(true).use {
            val live = checkNotNull(surface)
            val layer = SurfaceControl.Builder().setName("ElsewhereSwitchProbe")
                .setBufferSize(SPEC.width, SPEC.height).setHidden(true).build()
            val flat = Surface(layer)
            val vd = display(live)
            var show: Presentation? = null
            var hole = false
            val cutout = object : View(ctx) {
                override fun onDraw(canvas: Canvas) {
                    if (hole) canvas.drawColor(0, android.graphics.BlendMode.CLEAR)
                }
            }
            val sample = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
            val handler = android.os.Handler(android.os.Looper.getMainLooper())
            val hidden = dev.grumb13.hinter.lib.ImageReaderConsumer(SPEC.width, SPEC.height, "switch-test")
            fun memory(tag: String) {
                val dump = android.os.ParcelFileDescriptor.AutoCloseInputStream(
                    inst.uiAutomation.executeShellCommand("dumpsys SurfaceFlinger")
                ).bufferedReader().use { it.readText() }
                val imported = dump.lineSequence().first { "Total imported by gralloc:" in it }.substringAfter(':').trim()
                val files = File("/proc/self/fd").listFiles()!!
                val fences = files.count { runCatching { android.system.Os.readlink(it.path) }.getOrNull()?.contains("sync_file") == true }
                Log.i(TAG, "switch=$tag pssKiB=${android.os.Debug.getPss()} gralloc=$imported fd=${files.size} fences=$fences")
            }
            try {
                inst.runOnMainSync {
                    card.addView(cutout, FrameLayout.LayoutParams(FILL, FILL))
                    val rootControl = checkNotNull(root.rootSurfaceControl)
                    val window = Class.forName("android.view.ViewRootImpl").getMethod("getSurfaceControl")
                        .invoke(rootControl) as SurfaceControl
                    val xy = IntArray(2).also { panel.getLocationInWindow(it) }
                    val scale = W.toFloat() / SPEC.width
                    checkNotNull(rootControl.buildReparentTransaction(layer)).use { t ->
                        val sc = SurfaceControl::class.java
                        t.javaClass.getMethod("setRelativeLayer", sc, sc, Int::class.javaPrimitiveType).invoke(t, layer, window, -1)
                        t.javaClass.getMethod("setCornerRadius", sc, Float::class.javaPrimitiveType).invoke(t, layer, RADIUS / scale)
                        t.setCrop(layer, android.graphics.Rect(0, 0, SPEC.width, SPEC.height))
                            .setPosition(layer, xy[0].toFloat(), xy[1].toFloat()).setScale(layer, scale, scale).setOpaque(layer, true).apply()
                    }
                    show = present(vd)
                }
                SystemClock.sleep(500)
                fun poseAndRoute(name: String) {
                    val rest = name.startsWith("rest")
                    if (rest) {
                        inst.runOnMainSync { reset(); panel.alpha = 0.999f }
                        // Keep the drawn view covering the layer until the new producer is readable.
                        vd.surface = flat
                        val expected = if (flipped.get()) Color.YELLOW else Color.RED
                        waitFor("new direct image") {
                            val done = java.util.concurrent.CountDownLatch(1)
                            var result = -1
                            android.view.PixelCopy.request(flat, sample, { result = it; done.countDown() }, handler)
                            done.await(1, java.util.concurrent.TimeUnit.SECONDS) && result == 0 && sample.getPixel(1, 1) == expected
                        }
                    } else if (hole) {
                        val ready = java.util.concurrent.CountDownLatch(1)
                        inst.runOnMainSync { panel.onNextFrame = { ready.countDown() } }
                        vd.surface = live
                        check(ready.await(2, java.util.concurrent.TimeUnit.SECONDS)) { "no live frame" }
                    }
                    inst.runOnMainSync {
                        if (!rest) {
                            reset()
                            if (name != "motion") poses.getValue(name).invoke(this)
                        }
                        hole = rest
                        val t = SurfaceControl.Transaction().setVisibility(layer, rest)
                        if (root.rootSurfaceControl?.applyTransactionOnDraw(t) != true) t.use { it.apply() }
                        cutout.invalidate()
                    }
                }
                for (name in poses.keys) {
                    poseAndRoute(name)
                    SystemClock.sleep(450)
                    val now = shot()
                    val ref = references.remove(name)!!
                    val d = diff(ref, now)
                    if (d.first > EDGE_PIXELS) {
                        fun changes(y: Int) = (0 until now.width).filter { x ->
                            val a = now.getPixel(x, y); val b = ref.getPixel(x, y)
                            abs(Color.red(a) - Color.red(b)) > 8 || abs(Color.green(a) - Color.green(b)) > 8 || abs(Color.blue(a) - Color.blue(b)) > 8
                        }.take(12)
                        Log.i(TAG, "dual rows 700=${changes(700)} 1559=${changes(1559)} 2000=${changes(2000)}")
                    }
                    now.recycle(); ref.recycle()
                    Log.i(TAG, "dual $name: diff=$d")
                    if (d.first > EDGE_PIXELS || d.second > EDGE_WORST) wrong += "$name $d"
                }
                memory("start")
                repeat(rounds) { i ->
                    poseAndRoute("motion")
                    val done = java.util.concurrent.CountDownLatch(1)
                    inst.runOnMainSync {
                        card.animate().alpha(0.5f).scaleX(0.8f).scaleY(0.8f).setDuration(340).withEndAction {
                            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(390).withEndAction { done.countDown() }.start()
                        }.start()
                    }
                    check(done.await(3, java.util.concurrent.TimeUnit.SECONDS)) { "transition stalled" }
                    val n = hidden.frames
                    vd.surface = hidden.surface
                    waitFor("background") { hidden.frames > n }
                    flipped.set(!flipped.get())
                    poseAndRoute("rest")
                    SystemClock.sleep(300)
                    val b = checkNotNull(inst.uiAutomation.takeScreenshot())
                    val pixel = Bitmap.createBitmap(b, b.width / 2 - 300, b.height / 2 - 400, 1, 1)
                    val cpu = pixel.copy(Bitmap.Config.ARGB_8888, false)
                    val c = cpu.getPixel(0, 0)
                    cpu.recycle(); pixel.recycle()
                    b.recycle()
                    check(c == if (flipped.get()) Color.YELLOW else Color.RED) { "stale image on round $i: $c" }
                    if (i % 5 == 4 || i == rounds - 1) memory("${i + 1}")
                }
                check(hidden.errors == 0L && panel.hybrid!!.errors.get() == 0)
                check(wrong.isEmpty()) { "visual mismatch $wrong" }
            } finally {
                inst.runOnMainSync { show?.dismiss(); card.removeView(cutout) }
                vd.release(); hidden.stop(); flat.release(); sample.recycle()
                SurfaceControl.Transaction().use { it.reparent(layer, null).apply() }
                layer.release()
                references.values.forEach { it.recycle() }
            }
        }
    }

    private companion object {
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

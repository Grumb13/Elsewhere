package dev.grumb13.hinter

import android.app.Presentation
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.PixelCopy
import android.view.Surface
import android.view.SurfaceControl
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.test.platform.app.InstrumentationRegistry
import dev.grumb13.hinter.bubble.DisplaySpec
import dev.grumb13.hinter.bubble.HybridPictureView
import dev.grumb13.hinter.bubble.OverlayWindows
import dev.grumb13.hinter.lib.RustPanel
import org.junit.Test
import org.junit.Assume.assumeTrue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Opt-in steady-state experiment, NOT an app backend. Producer CPU included. */
class EngineProbe {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val app = inst.targetContext
    private val wm = app.getSystemService(WindowManager::class.java)
    private val args = InstrumentationRegistry.getArguments()
    private val w = args.getString("width", "360").toInt()
    private val h = args.getString("height", "640").toInt()
    private external fun start(layer: SurfaceControl, width: Int, height: Int): Surface
    private external fun submitted(): Long
    private external fun stop(): Long

    @Test fun compare() {
        val modes = args.getString("engines") ?: return
        assumeTrue(Build.VERSION.SDK_INT >= 36 && RustPanel.ready)
        for (mode in modes.split(',')) {
            require(mode in listOf(
                "texture", "h3", "quiet", "draw", "skip", "native", "direct", "turned", "turnedtexture", "h4"
            ))
            runWindow(mode)
        }
    }

    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
        inst.uiAutomation.executeShellCommand(command)
    ).bufferedReader().use { it.readText().trim() }
    private val sfPid by lazy { shell("pidof surfaceflinger").toInt() }
    private fun sfTicks(): Long {
        val stat = shell("cat /proc/$sfPid/stat").substringAfterLast(") ").split(' ')
        return stat[11].toLong() + stat[12].toLong()
    }

    private fun runWindow(mode: String) {
        val native = mode == "native"
        if (native) System.loadLibrary("engine_probe")
        WindowRun(mode).run()
    }

    private fun slowHybrid(hybrid: Boolean, mode: String, turned: Boolean) =
        hybrid && mode != "skip" && !turned

    private fun errorCount(view: HybridPictureView?): Int = view?.errors?.get() ?: 0

    private inner class WindowRun(private val mode: String) {
        private val native = mode == "native"
        private val texture = mode == "texture" || mode == "turnedtexture"
        private val hybrid = !texture && !native && mode != "direct"
        private val drawn = mode == "draw" || mode == "skip"
        private val turned = mode.startsWith("turned") // a landscape video turned to fill a portrait panel
        private val dw = if (turned) h else w
        private val dh = if (turned) w else h
        private val ready = CountDownLatch(1)
        private val root = FrameLayout(app)
        private val callbacks = AtomicInteger()
        private val produced = AtomicInteger()
        private val color = AtomicInteger(Color.RED)
        private var surface: Surface? = null
        private var view: HybridPictureView? = null
        private var layer: SurfaceControl? = null
        private var vd: VirtualDisplay? = null
        private var show: Presentation? = null
        private lateinit var target: Surface
        private lateinit var display: VirtualDisplay

        fun run() {
            try {
                buildWindow()
                createDisplay()
                SystemClock.sleep(900)
                verify(true)
                inst.runOnMainSync {
                    view?.let {
                        if (turned) Log.i("EngineProbe", "turned direct=${it.direct}") else check(it.direct != drawn)
                        it.probeQuiet = mode == "quiet"
                        it.probeAlwaysSend = mode == "draw"
                    }
                }
                measure()
                color.set(Color.GREEN)
                SystemClock.sleep(400)
                verify(false)
                directChecks()
            } finally {
                cleanup()
            }
        }

        private fun buildWindow() {
            inst.runOnMainSync {
                addViews()
                check(OverlayWindows.add(
                    wm, root, OverlayWindows.params(w, h, false).apply { gravity = Gravity.CENTER }
                ) == null)
                if (!hybrid && !texture) root.postOnAnimation { createLayer() }
            }
        }

        private fun addViews() {
            if (texture) {
                root.addView(TextureView(app).apply {
                    if (turned) rotation = 90f
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(
                            st: android.graphics.SurfaceTexture, width: Int, height: Int
                        ) {
                            st.setDefaultBufferSize(dw, dh)
                            surface = Surface(st)
                            ready.countDown()
                        }
                        override fun onSurfaceTextureUpdated(st: android.graphics.SurfaceTexture) {
                            callbacks.incrementAndGet()
                        }
                        override fun onSurfaceTextureSizeChanged(
                            st: android.graphics.SurfaceTexture, width: Int, height: Int
                        ) = Unit
                        override fun onSurfaceTextureDestroyed(st: android.graphics.SurfaceTexture) = true
                    }
                }, FrameLayout.LayoutParams(dw, dh, Gravity.CENTER))
            } else if (hybrid) {
                view = HybridPictureView(app, DisplaySpec(dw, dh, 160)).apply {
                    if (turned) rotation = 90f
                    if (drawn) alpha = 0.95f
                    probeKotlin = mode == "h4"
                    listener = object : HybridPictureView.Listener {
                        override fun onSurface(surfaceIn: Surface) { surface = surfaceIn; ready.countDown() }
                        override fun onSurfaceGone(surface: Surface) = Unit
                        override fun onFrame(readyNs: Long, madeNs: Long) { callbacks.incrementAndGet() }
                        override fun onUnavailable() = error("no queue")
                    }
                }
                root.addView(view, FrameLayout.LayoutParams(dw, dh, Gravity.CENTER))
            }
            if (!hybrid && !texture && args.getString("behind") == "true") root.addView(object : View(app) {
                var drawnTimes = 0
                override fun onDraw(canvas: Canvas) {
                    canvas.drawColor(0, android.graphics.BlendMode.CLEAR)
                    // so the window has all its buffers, as after an opening
                    if (++drawnTimes < 6) postInvalidateOnAnimation()
                }
            }, FrameLayout.LayoutParams(w, h))
        }

        private fun createLayer() {
            val control =
                SurfaceControl.Builder().setName("EngineProbe").setOpaque(true).setBufferSize(w, h).build()
            layer = control
            root.rootSurfaceControl!!.buildReparentTransaction(control)!!.use {
                if (args.getString("behind") == "true") {
                    // As the hybrid panel in the app: behind the window, seen through a hole in it.
                    val window = Class.forName("android.view.ViewRootImpl").getMethod("getSurfaceControl")
                        .invoke(root.rootSurfaceControl) as SurfaceControl
                    val sc = SurfaceControl::class.java
                    it.javaClass.getMethod(
                        "setRelativeLayer", sc, sc, Int::class.javaPrimitiveType
                    ).invoke(it, control, window, -1)
                } else it.setLayer(control, 1)
                it.setVisibility(control, true).apply()
            }
            surface = if (native) start(control, w, h) else Surface(control)
            ready.countDown()
        }

        private fun createDisplay() {
            check(ready.await(3, TimeUnit.SECONDS))
            target = checkNotNull(surface)
            display = app.getSystemService(DisplayManager::class.java).createVirtualDisplay(
                "EngineProbe", dw, dh, 160, target,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
            )
            vd = display
            inst.runOnMainSync { show = createPresentation(display) }
        }

        private fun createPresentation(display: VirtualDisplay): Presentation =
            Presentation(app, display.display).apply {
                setContentView(object : View(context) {
                    override fun onDraw(canvas: Canvas) {
                        canvas.drawColor(color.get() or (produced.incrementAndGet() and 127))
                        postInvalidateOnAnimation()
                    }
                })
                show()
            }

        private fun verify(red: Boolean) {
            val b = checkNotNull(inst.uiAutomation.takeScreenshot()).copy(Bitmap.Config.ARGB_8888, false)
            val px = b.getPixel(b.width / 2, b.height / 2)
            b.recycle()
            val (strong, weak) = if (red) Color.red(px) to Color.green(px) else Color.green(px) to Color.red(px)
            check(strong > 200 && weak < 60) { "$mode pixel=${px.toUInt().toString(16)}" }
        }

        private fun measure() {
            fun told() = view?.told ?: callbacks.get().toLong()
            fun sent() = if (native) submitted() else view?.probeSent ?: -1L
            val before = sent()
            val calls = told()
            val frames = produced.get()
            fun busy(): Long {
                val fields = shell("head -1 /proc/stat").trim().split(Regex("\\s+"))
                return listOf(1, 2, 3, 6, 7).sumOf { fields[it].toLong() }
            }
            fun allocated() = Debug.getRuntimeStat("art.gc.bytes-allocated").toLong()
            val total = busy()
            val alloc = allocated()
            val sf = sfTicks()
            val cpu = Process.getElapsedCpuTime()
            val wall = SystemClock.elapsedRealtime()
            SystemClock.sleep(args.getString("ms", "3000").toLong())
            val elapsed = SystemClock.elapsedRealtime() - wall
            val used = Process.getElapsedCpuTime() - cpu
            val sfMs = (sfTicks() - sf) * 10
            val allocKb = (allocated() - alloc) / 1024
            val count = produced.get() - frames
            val sent = sent() - before
            val posted = told() - calls
            val busyMs = (busy() - total) * 10
            val gralloc = shell("dumpsys SurfaceFlinger").lineSequence()
                .first { it.contains("Total imported by gralloc:") }.substringAfterLast(':').trim()
            check(gralloc.removeSuffix("KiB").toDouble() > 0)
            Log.i("EngineProbe", "$mode gralloc=$gralloc")
            Log.i(
                "EngineProbe",
                "$mode wall=$elapsed cpu=$used sf=$sfMs producer=$count sent=$sent ui=$posted busy=$busyMs " +
                    "allocKb=$allocKb errors=${errorCount(view)}"
            )
            check(count > 5 && errorCount(view) == 0)
            if (mode == "skip") check(sent <= 2)
            if (mode == "quiet") check(posted <= 2)
            if (native || slowHybrid(hybrid, mode, turned)) check(sent > 5)
        }

        private fun directChecks() {
            if (mode == "direct") {
                val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val done = CountDownLatch(1)
                var result = -1
                PixelCopy.request(target, b, { result = it; done.countDown() }, Handler(Looper.getMainLooper()))
                check(done.await(2, TimeUnit.SECONDS))
                Log.i("EngineProbe", "PixelCopy=$result green=${Color.green(b.getPixel(w/2,h/2))}")
                check(result == PixelCopy.SUCCESS && Color.green(b.getPixel(w/2,h/2)) > 200)
                b.recycle()
                // Exercise switching the same live display away and back without recreating it.
                val parked = dev.grumb13.hinter.lib.ImageReaderConsumer(w, h, "probe", preferRust = true)
                try {
                    check(parked.usingRust)
                    repeat(3) {
                        val n = parked.frames
                        display.surface = parked.surface
                        color.set(Color.RED)
                        SystemClock.sleep(350)
                        check(parked.frames > n && parked.errors == 0L)
                        verify(false)
                        display.surface = target
                        SystemClock.sleep(350)
                        verify(true)
                        color.set(Color.GREEN)
                        SystemClock.sleep(350)
                        verify(false)
                    }
                } finally {
                    display.surface = target
                    parked.stop()
                }
            }
        }

        private fun cleanup() {
            inst.runOnMainSync { show?.dismiss() }
            vd?.release()
            if (!hybrid) surface?.release()
            layer?.let { l ->
                SurfaceControl.Transaction().use { it.setBuffer(l, null).reparent(l, null).apply() }
                if (native && surface != null) check(stop() == 0L)
                l.release()
            }
            inst.runOnMainSync { OverlayWindows.remove(wm, root) }
            SystemClock.sleep(200)
            check(RustPanel.live() == 0)
        }
    }
}

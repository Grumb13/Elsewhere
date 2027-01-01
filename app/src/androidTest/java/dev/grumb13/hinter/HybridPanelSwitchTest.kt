package dev.grumb13.hinter

import android.app.Presentation
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.PixelCopy
import android.view.Surface
import android.view.SurfaceControl
import android.view.View
import android.widget.FrameLayout
import androidx.test.platform.app.InstrumentationRegistry
import dev.grumb13.hinter.lib.ImageReaderConsumer
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/** Opt-in dual-path experiment. Never redirects a real app or a Shizuku display. */
class HybridPanelSwitchTest : HybridPanelSupport() {
    private val dm = app.getSystemService(DisplayManager::class.java)

    @Test fun directAtRestLiveHybridInMotion() {
        val rounds = InstrumentationRegistry.getArguments().getString("switchRounds")?.toInt() ?: return
        require(rounds in 1..200)
        assumeTrue(android.os.Build.VERSION.SDK_INT >= 33)
        val colors = intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)
        val references = HashMap<String, Bitmap>()
        val wrong = ArrayList<String>()
        val flipped = AtomicBoolean()
        captureReferences(colors, flipped, references)
        Stage(true).use {
            val run = LiveSwitch(this, colors, flipped, references, wrong)
            run.execute(rounds)
        }
    }

    private fun display(output: Surface) = dm.createVirtualDisplay(
        "SwitchProbe", SPEC.width, SPEC.height, SPEC.densityDpi, output,
        DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION or
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY)

    private fun present(colors: IntArray, flipped: AtomicBoolean, vd: VirtualDisplay) =
        Presentation(app, vd.display).apply {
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

    private fun captureReferences(
        colors: IntArray, flipped: AtomicBoolean, references: MutableMap<String, Bitmap>
    ) {
        Stage(false).use {
            val vd = display(surface!!)
            var show: Presentation? = null
            try {
                inst.runOnMainSync { show = present(colors, flipped, vd) }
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
    }

    private inner class LiveSwitch(
        private val stage: Stage,
        private val colors: IntArray,
        private val flipped: AtomicBoolean,
        private val references: MutableMap<String, Bitmap>,
        private val wrong: MutableList<String>
    ) {
        private val live = checkNotNull(stage.surface)
        private val layer = SurfaceControl.Builder().setName("ElsewhereSwitchProbe")
            .setBufferSize(SPEC.width, SPEC.height).setHidden(true).build()
        private val flat = Surface(layer)
        private val vd = display(live)
        private var show: Presentation? = null
        private var hole = false
        private val cutout = object : View(ctx) {
            override fun onDraw(canvas: Canvas) {
                if (hole) canvas.drawColor(0, android.graphics.BlendMode.CLEAR)
            }
        }
        private val sample = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
        private val handler = Handler(Looper.getMainLooper())
        private val hidden = ImageReaderConsumer(SPEC.width, SPEC.height, "switch-test")

        fun execute(rounds: Int) {
            try {
                setup()
                comparePoses()
                memory("start")
                runRounds(rounds)
                check(hidden.errors == 0L && stage.panel.hybrid!!.errors.get() == 0)
                check(wrong.isEmpty()) { "visual mismatch $wrong" }
            } finally {
                cleanup()
            }
        }

        private fun setup() {
            inst.runOnMainSync {
                stage.card.addView(cutout, FrameLayout.LayoutParams(FILL, FILL))
                val rootControl = checkNotNull(stage.root.rootSurfaceControl)
                val window = Class.forName("android.view.ViewRootImpl").getMethod("getSurfaceControl")
                    .invoke(rootControl) as SurfaceControl
                val xy = IntArray(2).also { stage.panel.getLocationInWindow(it) }
                val scale = W.toFloat() / SPEC.width
                checkNotNull(rootControl.buildReparentTransaction(layer)).use { t ->
                    val sc = SurfaceControl::class.java
                    t.javaClass.getMethod(
                        "setRelativeLayer", sc, sc, Int::class.javaPrimitiveType
                    ).invoke(t, layer, window, -1)
                    t.javaClass.getMethod(
                        "setCornerRadius", sc, Float::class.javaPrimitiveType
                    ).invoke(t, layer, RADIUS / scale)
                    t.setCrop(layer, android.graphics.Rect(0, 0, SPEC.width, SPEC.height))
                        .setPosition(
                            layer, xy[0].toFloat(), xy[1].toFloat()
                        ).setScale(layer, scale, scale).setOpaque(layer, true).apply()
                }
                show = present(colors, flipped, vd)
            }
            SystemClock.sleep(500)
        }

        private fun memory(tag: String) {
            val dump = android.os.ParcelFileDescriptor.AutoCloseInputStream(
                inst.uiAutomation.executeShellCommand("dumpsys SurfaceFlinger")
            ).bufferedReader().use { it.readText() }
            val imported =
                dump.lineSequence().first { "Total imported by gralloc:" in it }.substringAfter(':').trim()
            val files = File("/proc/self/fd").listFiles()!!
            val fences = files.count {
                runCatching { android.system.Os.readlink(it.path) }.getOrNull()?.contains("sync_file") == true
            }
            Log.i(
                TAG,
                "switch=$tag pssKiB=${android.os.Debug.getPss()} gralloc=$imported fd=${files.size} fences=$fences"
            )
        }

        private fun flatShows(expected: Int): Boolean {
            val done = CountDownLatch(1)
            var result = -1
            PixelCopy.request(flat, sample, { result = it; done.countDown() }, handler)
            return done.await(1, TimeUnit.SECONDS) &&
                result == 0 &&
                sample.getPixel(1, 1) == expected
        }

        private fun poseAndRoute(name: String) {
            val rest = name.startsWith("rest")
            if (rest) {
                inst.runOnMainSync { stage.reset(); stage.panel.alpha = 0.999f }
                // Keep the drawn view covering the layer until the new producer is readable.
                vd.surface = flat
                val expected = if (flipped.get()) Color.YELLOW else Color.RED
                waitFor("new direct image") { flatShows(expected) }
            } else if (hole) {
                val ready = CountDownLatch(1)
                inst.runOnMainSync { stage.panel.onNextFrame = { ready.countDown() } }
                vd.surface = live
                check(ready.await(2, TimeUnit.SECONDS)) { "no live frame" }
            }
            inst.runOnMainSync {
                if (!rest) {
                    stage.reset()
                    if (name != "motion") poses.getValue(name).invoke(stage)
                }
                hole = rest
                val t = SurfaceControl.Transaction().setVisibility(layer, rest)
                if (stage.root.rootSurfaceControl?.applyTransactionOnDraw(t) != true) t.use { it.apply() }
                cutout.invalidate()
            }
        }

        private fun comparePoses() {
            for (name in poses.keys) {
                poseAndRoute(name)
                SystemClock.sleep(450)
                val now = shot()
                val ref = references.remove(name)!!
                val d = diff(ref, now)
                if (d.first > EDGE_PIXELS) {
                    fun changes(y: Int) = (0 until now.width).filter { x ->
                        val a = now.getPixel(x, y); val b = ref.getPixel(x, y)
                        abs(Color.red(a) - Color.red(b)) > 8 ||
                            abs(Color.green(a) - Color.green(b)) > 8 ||
                            abs(Color.blue(a) - Color.blue(b)) > 8
                    }.take(12)
                    Log.i(TAG, "dual rows 700=${changes(700)} 1559=${changes(1559)} 2000=${changes(2000)}")
                }
                now.recycle(); ref.recycle()
                Log.i(TAG, "dual $name: diff=$d")
                if (d.first > EDGE_PIXELS || d.second > EDGE_WORST) wrong += "$name $d"
            }
        }

        private fun runRounds(rounds: Int) {
            repeat(rounds) { i ->
                poseAndRoute("motion")
                val done = CountDownLatch(1)
                inst.runOnMainSync { animateAway(done) }
                check(done.await(3, TimeUnit.SECONDS)) { "transition stalled" }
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
        }

        private fun animateAway(done: CountDownLatch) {
            stage.card.animate().alpha(0.5f).scaleX(0.8f).scaleY(0.8f).setDuration(340)
                .withEndAction { animateBack(done) }.start()
        }

        private fun animateBack(done: CountDownLatch) {
            stage.card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(390)
                .withEndAction { done.countDown() }.start()
        }

        private fun cleanup() {
            inst.runOnMainSync { show?.dismiss(); stage.card.removeView(cutout) }
            vd.release(); hidden.stop(); flat.release(); sample.recycle()
            SurfaceControl.Transaction().use { it.reparent(layer, null).apply() }
            layer.release()
            references.values.forEach { it.recycle() }
        }
    }
}

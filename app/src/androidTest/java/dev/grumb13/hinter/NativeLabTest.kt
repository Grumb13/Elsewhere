package dev.grumb13.hinter

import android.app.Presentation
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.View
import androidx.test.platform.app.InstrumentationRegistry
import dev.grumb13.hinter.lib.ImageReaderConsumer
import dev.grumb13.hinter.lib.RustReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

// Run in a fresh process, without the library preloaded by NativeLabTest.
class ReaderStartupTest {
    @Test fun defaultReaderDrainsWithOrWithoutLibrary() {
        val missing = InstrumentationRegistry.getArguments().getString("missingReader") == "true"
        repeat(3) {
            val c = ImageReaderConsumer(360, 640, "startup")
            try {
                assertEquals(!missing, c.usingRust)
                repeat(5) { n ->
                    val canvas = c.surface.lockCanvas(null)
                    try { canvas.drawColor(Color.BLUE) } finally { c.surface.unlockCanvasAndPost(canvas) }
                    val end = SystemClock.elapsedRealtime() + 2000
                    while (c.frames <= n && SystemClock.elapsedRealtime() < end) SystemClock.sleep(5)
                    assertEquals(n + 1L, c.frames)
                }
                assertEquals(0L, c.errors)
            } finally { c.stop() }
        }
    }
}

class NativeLabTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private fun await(condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 3000
        while (!condition()) {
            check(SystemClock.elapsedRealtime() < end) { "no progress within 3 s" }
            Thread.sleep(5)
        }
    }

    @org.junit.Before fun requireLibrary() { System.loadLibrary("elsewhere_reader") }

    @Test fun rejectsInvalidAndRetiredHandles() {
        assertEquals(0L, RustReader.open(0, 100))
        val id = RustReader.open(128, 128)
        assertTrue(id > 0)
        RustReader.close(id)
        val next = RustReader.open(128, 128)
        try {
            assertTrue(next > id)
            RustReader.close(id)
            assertNull(RustReader.surface(id))
            assertNull(RustReader.segment(id))
            assertEquals(-1L, RustReader.count(id, false))
            assertEquals(0L, RustReader.count(next, false))
        } finally { RustReader.close(next) }
        assertEquals(0, RustReader.live())
    }

    @Test fun defaultBackendAndConcurrentStop() {
        repeat(30) {
            val c = ImageReaderConsumer(360, 640, "default")
            try {
                assertTrue(c.usingRust)
                post(c, 1)
                await { c.frames > 0 }
                val stops = List(4) { kotlin.concurrent.thread { c.stop() } }
                stops.forEach { it.join(2000); assertFalse(it.isAlive) }
                await { !c.surface.isValid && RustReader.live() == 0 }
                assertTrue(c.frames > 0)
            } finally { c.stop() }
        }
    }

    private fun post(c: ImageReaderConsumer, n: Int) {
        val canvas = c.surface.lockCanvas(null)
        try { canvas.drawColor(if (n % 2 == 0) Color.RED else Color.BLUE) }
        finally { c.surface.unlockCanvasAndPost(canvas) }
    }

    @Test fun pacedComparison() {
        val order = listOf(false, true, false, true, true, false, true, false, false, true)
        for ((index, rust) in order.withIndex()) {
            val c = ImageReaderConsumer(320, 180, "paced", rust)
            try {
                assertEquals(rust, c.usingRust)
                c.changeSegment("bench")
                val cpu = Process.getElapsedCpuTime()
                val start = SystemClock.elapsedRealtime()
                repeat(100) { i ->
                    post(c, i)
                    SystemClock.sleep((start + (i + 1) * 10 - SystemClock.elapsedRealtime()).coerceAtLeast(0))
                }
                val elapsed = SystemClock.elapsedRealtime() - start
                val used = Process.getElapsedCpuTime() - cpu
                Log.i(
                    "NativeLab",
                    "sample=$index rust=$rust posted=100 read=${c.frames} wall=$elapsed cpu=$used errors=${c.errors}"
                )
                assertTrue(c.frames in 90L..100L)
                assertTrue(c.recentFps() > 0)
                assertTrue(c.lastWindowMs > 0)
                assertEquals(0L, c.errors)
            } finally { c.stop() }
        }
        await { RustReader.live() == 0 }
    }

    // The line the app logs when a cap or screen state ends, from either backend.
    @Test fun segmentLineNamesTheLongGap() {
        for (rust in listOf(false, true)) {
            val c = ImageReaderConsumer(320, 180, "segment", rust)
            try {
                repeat(5) { post(c, it); SystemClock.sleep(20) }
                assertNull(c.changeSegment("cap 30"))
                repeat(150) { post(c, it); SystemClock.sleep(if (it == 75) 400 else 33) }
                val line = c.changeSegment(null)!!
                Log.i("NativeLab", "segment rust=$rust $line")
                assertTrue(line, line.contains("(cap 30); ") && line.contains("callback gaps: typical 3"))
                assertTrue(line, Regex("longest gaps: 4\\d\\d ms at").containsMatchIn(line))
            } finally { c.stop() }
            await { RustReader.live() == 0 }
            assertNull(c.changeSegment("after stop"))
        }
    }

    @Test fun concurrentAndIndependent() {
        for (rust in listOf(false, true)) {
            val readers = List(3) { ImageReaderConsumer(256, 128, "multi", rust) }
            try {
                val workers = readers.map { reader -> kotlin.concurrent.thread {
                    repeat(80) { post(reader, it); SystemClock.sleep(5) }
                } }
                workers.forEach { it.join(5000); assertFalse(it.isAlive) }
                Log.i("NativeLab", "multi rust=$rust read=${readers.map { it.frames }}")
                readers.forEach {
                    assertEquals(rust, it.usingRust)
                    assertTrue(it.frames >= 65)
                    assertEquals(0L, it.errors)
                }
                readers.first().stop()
                readers.drop(1).forEach { val before = it.frames; post(it, 0); await { it.frames > before } }
            } finally { readers.forEach { it.stop() } }
            await { RustReader.live() == 0 }
        }
    }

    @Test fun churn() {
        val dir = File("/proc/self/fd")
        fun cycle(i: Int) {
            val w = if (i % 2 == 0) 320 else 180
            val c = ImageReaderConsumer(w, 500 - w, "churn", true)
            try {
                assertTrue(c.usingRust)
                post(c, 1)
                await { c.frames > 0 }
                post(c, 2)
            } finally { c.stop(); c.stop() }
        }
        repeat(5, ::cycle)
        await { RustReader.live() == 0 }
        SystemClock.sleep(150)
        val before = dir.list()!!.size
        repeat(100, ::cycle)
        await { RustReader.live() == 0 }
        SystemClock.sleep(200)
        val after = dir.list()!!.size
        Log.i("NativeLab", "cycles=100 fd=$before->$after live=${RustReader.live()}")
        assertTrue(after <= before + 8)
    }

    @Test fun liveVirtualDisplaySurfaceSwap() = exerciseDisplay(12, 0)

    @Test fun rotateAndRetireReaders() = exerciseDisplay(16, 0, rotate = true)

    @Test fun compareWorkerModels() {
        val fd = File("/proc/self/fd")
        val before = fd.list()!!.size
        for (size in 1..3) {
            for (mode in listOf("shared", "dedicated", "native", "async")) {
                runWorkerMode(size, mode)
            }
        }
        SystemClock.sleep(300)
        val after = fd.list()!!.size
        Log.i("NativeLab", "workers fd=$before->$after")
        assertTrue(after <= before + 8)
    }

    private fun runWorkerMode(size: Int, mode: String) {
        val threads = mutableListOf<android.os.HandlerThread>()
        val readers = mutableListOf<ImageReaderConsumer>()
        try {
            repeat(size) {
                val worker = if (mode == "dedicated") {
                    android.os.HandlerThread("LabDrain", Process.THREAD_PRIORITY_BACKGROUND).apply {
                        start(); threads.add(this)
                    }
                } else null
                val native = mode == "native" || mode == "async"
                val c = ImageReaderConsumer(
                    360, 640, mode, native, worker?.let { android.os.Handler(it.looper) }, mode == "async"
                )
                readers.add(c)
                assertEquals(native, c.usingRust)
                post(c, 0)
                await { c.frames == 1L }
            }
            val start = SystemClock.elapsedRealtime()
            val cpu = Process.getElapsedCpuTime()
            repeat(60) { frame ->
                readers.forEach { post(it, frame) }
                SystemClock.sleep(
                    (start + (frame + 1) * 1000L / 30 - SystemClock.elapsedRealtime()).coerceAtLeast(0)
                )
            }
            val used = Process.getElapsedCpuTime() - cpu
            val counts = readers.map { it.frames - 1 }
            Log.i(
                "NativeLab",
                "workers=$mode size=$size cpu=$used read=$counts fences=${readers.sumOf { it.fences }}"
            )
            assertTrue(counts.all { it in 55L..60L })
            readers.forEach { assertEquals(0L, it.errors) }
        } finally {
            readers.forEach { it.stop() }
            threads.forEach { it.quitSafely(); it.join(2000); assertFalse(it.isAlive) }
        }
        await { RustReader.live() == 0 }
    }

    // Same producer, display and process. ABBA balances drift; allow each new surface to warm up.
    @Test fun sustainedDisplayKeepsDelivering() = exerciseDisplay(4, 5000)

    // Delivery while the app itself produces garbage: does the reader stall behind the runtime?
    @Test fun displayKeepsDeliveringUnderGcPressure() {
        val run = java.util.concurrent.atomic.AtomicBoolean(true)
        val load = kotlin.concurrent.thread {
            val keep = arrayOfNulls<ByteArray>(64)
            var i = 0
            while (run.get()) { keep[i++ % 64] = ByteArray(256 * 1024); if (i % 8 == 0) Thread.sleep(1) }
        }
        try { exerciseDisplay(8, 5000) } finally { run.set(false); load.join(2000) }
    }

    @Test fun asyncDisplayReturnsFences() {
        val fd = File("/proc/self/fd")
        // First Presentation initializes graphics resources even without async acquisition.
        val cold = fd.list()!!.size
        exerciseDisplay(2, 0)
        SystemClock.sleep(300)
        fun syncFiles() = fd.listFiles()!!.count {
            try { android.system.Os.readlink(it.path).contains("sync_file") }
            catch (_: android.system.ErrnoException) { false } // directory FD closed after listing
        }
        val syncBefore = syncFiles()
        val before = fd.list()!!.size
        exerciseDisplay(4, 2500, compareAsync = true)
        SystemClock.sleep(300)
        val after = fd.list()!!.size
        val syncAfter = syncFiles()
        Log.i("NativeLab", "async fd=$cold->$before->$after sync=$syncBefore->$syncAfter")
        assertTrue(syncAfter <= syncBefore)
        assertTrue(after <= before + 8)
    }

    private fun runtimeStat(name: String) = android.os.Debug.getRuntimeStat(name).toLongOrNull() ?: 0L

    private fun openPresentation(ctx: android.content.Context, display: android.view.Display): Presentation =
        Presentation(ctx, display).apply {
            setContentView(object : View(context) {
                init { setWillNotDraw(false) }
                override fun onDraw(canvas: android.graphics.Canvas) {
                    canvas.drawColor(if (drawingTime % 2L == 0L) Color.BLUE else Color.RED)
                    postInvalidateOnAnimation()
                }
            })
            show()
        }

    private fun sampleDisplay(next: ImageReaderConsumer, i: Int, rust: Boolean, sampleMs: Long, async: Boolean) {
        SystemClock.sleep(500)
        val startFrames = next.frames
        val start = SystemClock.elapsedRealtime()
        val cpu = Process.getElapsedCpuTime()
        next.takePacing()
        val gc = runtimeStat("art.gc.gc-count")
        val bytes = runtimeStat("art.gc.bytes-allocated")
        var last = startFrames
        var seenAt = start
        var stall = 0L
        while (SystemClock.elapsedRealtime() - start < sampleMs) {
            SystemClock.sleep(4)
            val now = next.frames
            val at = SystemClock.elapsedRealtime()
            stall = maxOf(stall, at - seenAt)
            if (now > last) { last = now; seenAt = at }
        }
        val allocated = (runtimeStat("art.gc.bytes-allocated") - bytes) / 1024
        val collections = runtimeStat("art.gc.gc-count") - gc
        assertTrue("display stalled $stall ms: rust=$rust", stall < sampleMs / 5)
        val used = Process.getElapsedCpuTime() - cpu
        val wall = SystemClock.elapsedRealtime() - start
        val pacing = next.takePacing()!!
        assertTrue(kotlin.math.abs(pacing[0] - (last - startFrames)) <= 3)
        assertEquals(0L, next.takePacing()!![0] / 5) // a report starts a new segment
        Log.i(
            "NativeLab",
            "pacing=$i rust=$rust ${dev.grumb13.hinter.bubble.FrameStats.describe(pacing, null, pacing[2])}"
        )
        val pss = android.os.Debug.getPss()
        Log.i(
            "NativeLab",
            "display=$i rust=$rust frames=${last-startFrames} wall=$wall cpu=$used pssKiB=$pss " +
                "errors=${next.errors} async=$async fences=${next.fences} stallMs=$stall " +
                "allocKiB=$allocated gc=$collections"
        )
        if (!async) assertEquals(0L, next.fences)
    }

    private fun exerciseDisplay(rounds: Int, sampleMs: Long, rotate: Boolean = false, compareAsync: Boolean = false) {
        val ctx = inst.targetContext
        val dm = ctx.getSystemService(DisplayManager::class.java)
        val first = ImageReaderConsumer(360, 640, "first", true)
        var current = first
        val vd = dm.createVirtualDisplay("ElsewhereLab", 360, 640, 160, first.surface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION)
        var dialog: Presentation? = null
        try {
            inst.runOnMainSync { dialog = openPresentation(ctx, vd.display) }
            await { first.frames >= 3 }
            repeat(rounds) { i ->
                val rust = compareAsync || rotate || if (sampleMs == 0L) i % 2 == 1 else i % 4 in 1..2
                val landscape = rotate && i % 2 == 0
                val w = if (landscape) 640 else 360
                val h = if (landscape) 360 else 640
                if (rotate) { vd.surface = null; vd.resize(w, h, 160) }
                val async = (rotate || compareAsync) && i % 4 in 1..2
                val next = ImageReaderConsumer(w, h, "swap", rust, asyncDrain = async)
                val previous = current
                current = next
                try { vd.surface = next.surface } finally { previous.stop() }
                assertEquals(rust, next.usingRust)
                await { next.frames >= 3 }
                if (rotate) Log.i("NativeLab", "rotate=$i ${w}x$h fences=${next.fences}")
                if (sampleMs > 0) sampleDisplay(next, i, rust, sampleMs, async)
                assertEquals(0L, next.errors)
            }
        } finally {
            inst.runOnMainSync { dialog?.dismiss() }
            vd.release()
            current.stop()
        }
        await { RustReader.live() == 0 }
    }
}

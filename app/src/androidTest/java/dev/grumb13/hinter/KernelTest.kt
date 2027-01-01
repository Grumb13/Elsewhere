package dev.grumb13.hinter

import android.os.Debug
import android.util.Log
import dev.grumb13.hinter.bubble.FrameStats
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Test-only JNI. Never used to throttle a real game or to read a hidden image. */
class KernelTest {
    init { System.loadLibrary("elsewhere_reader") }
    private external fun stats(pairs: LongArray): LongArray?
    private external fun deadline(origin: Long, now: Long, hz: Int): Long

    @Test fun pacedLiveProducer() {
        for (rate in listOf(30, 60)) {
            val c = dev.grumb13.hinter.lib.ImageReaderConsumer(360, 640, "pacedLive", true)
            try {
                assertTrue(c.usingRust)
                val origin = System.nanoTime()
                val times = LongArray(rate * 2)
                repeat(rate) { i ->
                    val target = deadline(origin, System.nanoTime(), rate)
                    var left = target - System.nanoTime()
                    while (left > 0) {
                        java.util.concurrent.locks.LockSupport.parkNanos(left)
                        left = target - System.nanoTime()
                    }
                    val canvas = c.surface.lockCanvas(null)
                    try { canvas.drawColor(i or 0xff000000.toInt()) } finally { c.surface.unlockCanvasAndPost(canvas) }
                    times[2*i] = System.nanoTime()
                }
                val s = stats(times)!!
                android.os.SystemClock.sleep(60)
                Log.i("NativeLab", "live=$rate read=${c.frames} p50=${s[3]} p95=${s[4]} worst=${s[9]}")
                assertTrue(c.frames >= rate * 0.9)
                assertEquals(0L, c.errors)
                assertTrue(reference(times).summary()!!.contains("typical ${s[3]} ms, p95 ${s[4]} ms, p99 ${s[5]} ms"))
            } finally { c.stop() }
        }
    }

    @Test fun pacingSkipsLateSlotsWithoutDrift() {
        assertEquals(-1L, deadline(0, 1, 0))
        assertEquals(-1L, deadline(0, Long.MAX_VALUE, 60))
        for (hz in listOf(15, 30, 45, 60, 90, 120)) {
            var now = 100L
            repeat(hz * 60) { now = deadline(100, now, hz) }
            assertEquals(60_000_000_100L, now)
            assertEquals(100L + 3_000_000_000L + (1_000_000_000L + hz - 1) / hz, deadline(100, 3_000_000_100L, hz))
        }
    }

    private fun trace(): LongArray {
        var t = 1_000_000_000L
        return LongArray(1200) { i ->
            if (i % 2 == 0) { t += if (i % 68 == 0) 1_500_000_000L else 16_666_667L; t }
            else if (i % 7 == 0) 0L else t - (i % 11) * 1_000_000L
        }
    }
    private fun reference(a: LongArray): FrameStats = FrameStats().apply {
        for (i in a.indices step 2) onFrame(a[i], a[i+1])
    }

    @Test fun frameStatsAgainstApp() {
        assertNull(stats(longArrayOf(1)))
        assertArrayEquals(reference(trace()).snapshot(), stats(trace()))
        assertEquals(1500L, stats(trace())!![9])
        val random = kotlin.random.Random(7)
        repeat(300) {
            var t = 1_000_000_000L
            // Mixed gaps, unknown, backward and foreign producer clocks, and backward arrivals.
            val a = LongArray(2 * random.nextInt(1, 400)) { i ->
                if (i % 2 == 0) {
                    t += random.nextLong(-3_000_000L, if (random.nextInt(9) == 0) 2_000_000_000L else 40_000_000L)
                    t
                }
                else when (random.nextInt(8)) { 0 ->
                    0L
                    1 -> t + random.nextLong(1L shl 40)
                    else -> t - random.nextLong(90_000_000L)
                }
            }
            assertArrayEquals(reference(a).snapshot(), stats(a))
        }
    }

    @Test fun benchmarkIncludingJni() {
        val a = trace()
        fun bench(name: String, n: Int, f: () -> Int) {
            var sum = 0L
            repeat(minOf(200, n)) { sum += f() }
            val start = Debug.threadCpuTimeNanos()
            repeat(n) { sum += f() }
            Log.i("NativeLab", "kernel=$name nsPerCall=${(Debug.threadCpuTimeNanos()-start)/n} sum=$sum")
        }
        bench("Kcollect", 500) { reference(a).snapshot()[9].toInt() }
        bench("RcollectAndReduce", 500) { stats(a)!![9].toInt() }
    }
}

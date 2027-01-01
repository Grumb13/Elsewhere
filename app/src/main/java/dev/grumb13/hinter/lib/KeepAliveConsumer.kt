package dev.grumb13.hinter.lib

import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import dev.grumb13.hinter.bubble.FrameStats
import java.util.concurrent.atomic.AtomicBoolean

private const val MS_PER_SECOND = 1000.0
private const val SEGMENT_MIN_MS = 5000

/**
 * A surface that a minimized app's VirtualDisplay can keep rendering into.
 *
 * A consumer is created [before] the popup window is removed: [surface] must be
 * live when [dev.grumb13.hinter.MediaCore.updateSurface] re-points
 * the display, so the constructor takes the geometry and the listener drains
 * from the first frame. [start] exists only for API symmetry with future
 * implementations and is a no-op for the ImageReader consumer.
 *
 * On battery-saver mode the display instead points at [DummyKeepAlive.shared],
 * which is never drained: the app keeps rendering, nothing is copied to CPU.
 */
interface KeepAliveConsumer {
    val surface: Surface
    fun start()
    fun stop()
}

/**
 * Drains a VirtualDisplay through an [ImageReader] while the app is minimized.
 *
 * Drain policy: acquire the newest frame and immediately close it. No pixels
 * are ever read into CPU memory and no processing happens - the close releases
 * the buffer back to the producer so the app never stalls. [acquireLatestImage]
 * drops stale frames, so at most 2 buffers are in flight ([maxImages] = 2).
 */
class ImageReaderConsumer(
    width: Int,
    height: Int,
    private val logName: String,
    preferRust: Boolean = USE_RUST_READER,
    private val worker: Handler? = null,
    asyncDrain: Boolean = false
) : KeepAliveConsumer {

    @Volatile
    private var reader: ImageReader? = null

    // True once stop() ran; guards against drain callbacks racing the release.
    private val stopped = AtomicBoolean(false)

    private val startedAt = SystemClock.elapsedRealtime()
    private val native = if (preferRust) RustReader.create(width, height, asyncDrain) else null
    internal val fences get() = native?.let { RustReader.fences(it.id) } ?: 0L
    internal val usingRust get() = native != null
    // Debug only, so both backends report the same numbers. Guarded by itself.
    private val kotlinStats = if (USE_RUST_READER) FrameStats() else null
    @Volatile private var kotlinFrames = 0L
    @Volatile private var kotlinErrors = 0L
    // Keep a final snapshot: a delayed status read must not expose the retired JNI handle's -1.
    internal val frames get() = native?.let { RustReader.count(it.id, false).takeIf { n -> n >= 0 } } ?: kotlinFrames
    internal val errors get() = native?.let { RustReader.count(it.id, true).takeIf { n -> n >= 0 } } ?: kotlinErrors

    // Lab 8: the sidebar's ring shows the speed since its last look (main thread).
    private var lookedFrames = 0L
    private var lookedAt = startedAt

    /** Lab 8d: how many ms the last [recentFps] covered (short looks say little). */
    var lastWindowMs = 0L
        private set

    /** Frames per second received since the previous call (since the start on the first one). */
    fun recentFps(): Double {
        val now = SystemClock.elapsedRealtime()
        val f = frames
        val ms = now - lookedAt
        val fps = if (ms > 0) (f - lookedFrames) * MS_PER_SECOND / ms else 0.0
        lookedFrames = f
        lookedAt = now
        lastWindowMs = ms
        return fps
    }

    /** Milliseconds this reader has been draining, and the frames per second it received. */
    fun rate(): Pair<Long, Double> {
        val ms = SystemClock.elapsedRealtime() - startedAt
        return ms to (if (ms > 0) frames * MS_PER_SECOND / ms else 0.0)
    }

    // A segment belongs to one requested cap and phone power state, not the game itself.
    private var segmentAt = startedAt
    private var segmentFrames = 0L
    private var segmentLabel: String? = null

    /** Main thread. Only actual changes close a measurement, never a UI refresh. */
    fun changeSegment(label: String?): String? {
        if (segmentLabel == label) return null
        val now = SystemClock.elapsedRealtime()
        val count = frames
        val ms = now - segmentAt
        val previous = segmentLabel
        val rate = (count - segmentFrames) * MS_PER_SECOND / ms.coerceAtLeast(1L)
        val pacing = takePacing()
        segmentLabel = label
        segmentAt = now
        segmentFrames = count
        lookedAt = now
        lookedFrames = count
        lastWindowMs = 0L
        val result = if (previous == null || ms < SEGMENT_MIN_MS) {
            null
        } else {
            val line = java.lang.String.format(
                java.util.Locale.ROOT, "reader received %.1f fps over %.1f s (%s)", rate, ms / MS_PER_SECOND, previous)
            val detail = pacing?.let { FrameStats.describe(it, System.currentTimeMillis(), System.nanoTime()) }
            if (detail == null) line else "$line; $detail"
        }
        return result
    }

    /** Debug: pacing measured at the reader since the previous call ([FrameStats.snapshot]); starts over. */
    internal fun takePacing(): LongArray? =
        if (native != null) RustReader.segment(native.id)
        else kotlinStats?.let { synchronized(it) { it.snapshot().also { _ -> it.reset() } } }

    override val surface: Surface

    init {
        if (native != null) {
            surface = native.output
            Log.i("NativeLab", "Rust reader active: ${width}x$height")
        } else {
            val r = ImageReader.newInstance(
                width,
                height,
                PixelFormat.RGBA_8888,
                maxImages,
                HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE
            )
            r.setOnImageAvailableListener({ acquired ->
                if (stopped.get()) return@setOnImageAvailableListener
                // Drain only: take the newest frame and hand it straight back to the
                // producer. acquireLatestImage may transiently hold two images, hence
                // maxImages = 2. A closed reader throws here - already stopping.
                try {
                    acquired.acquireLatestImage()?.use { image ->
                        kotlinFrames++
                        kotlinStats?.let { synchronized(it) { it.onFrame(System.nanoTime(), image.timestamp) } }
                    }
                } catch (expected: Exception) {
                    if (!stopped.get()) kotlinErrors++
                    if (!stopped.get()) Log.i(TAG, "$logName drain skipped: ${expected.message}")
                }
            }, worker ?: drainHandler)
            reader = r
            surface = r.surface
        }
    }

    override fun start() {
        // Draining is already live from construction: updateSurface must point at
        // this surface before the popup window is removed, so the listener cannot
        // wait for start(). Kept for interface symmetry.
    }

    override fun stop() {
        if (!stopped.compareAndSet(false, true)) return
        val nativeReader = native
        if (nativeReader != null) {
            drainHandler.post {
                kotlinFrames = frames
                kotlinErrors = errors
                try {
                    nativeReader.output.release()
                } finally {
                    RustReader.close(nativeReader.id)
                }
            }
        } else {
            val r = reader ?: return
            reader = null
            val closeReader = Runnable {
                try {
                    // Detach the listener and close on the drain thread so no callback
                    // can ever race ImageReader.close().
                    r.setOnImageAvailableListener(null, null)
                    r.close()
                } catch (expected: Exception) {
                    Log.i(TAG, "$logName release: ${expected.message}")
                }
            }
            val handler = worker ?: drainHandler
            if (Looper.myLooper() == handler.looper) {
                closeReader.run()
            } else {
                handler.post(closeReader)
            }
        }
    }

    companion object {
        private const val TAG = "KeepAlive"
        private const val maxImages = 2

        // One shared background drain thread across all minimized apps.
        private val drainHandler: Handler by lazy {
            val thread = HandlerThread("keepalive-drain", Process.THREAD_PRIORITY_BACKGROUND).apply {
                isDaemon = true
                start()
            }
            Handler(thread.looper)
        }
    }
}

/**
 * One process-wide, never-drained surface for battery-saver mode. Pointing a
 * display at it keeps the app's buffers flowing without any consumer work.
 * Intentionally a singleton: one allocation, no per-app resources to release.
 */
object DummyKeepAlive {
    // Keep a strong reference to the SurfaceTexture so GC can never finalize it
    // while displays still point at [shared].
    private val texture = SurfaceTexture(0)
    val shared: Surface = Surface(texture)
}

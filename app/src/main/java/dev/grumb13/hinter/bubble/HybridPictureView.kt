package dev.grumb13.hinter.bubble

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Picture
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.hardware.HardwareBuffer
import android.hardware.SyncFence
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.MessageQueue
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.util.Log
import android.view.Display
import android.view.AttachedSurfaceControl
import android.view.Surface
import android.view.SurfaceControl
import android.view.View
import android.view.ViewTreeObserver
import androidx.annotation.RequiresApi
import com.google.android.material.card.MaterialCardView
import dev.grumb13.hinter.lib.RustPanel
import java.lang.reflect.Method
import java.time.Duration
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

private const val NEXT_SIZE = 7
private const val NEXT_FAILED = 5
private const val NEXT_FENCE = 3
private const val NEXT_MORE = 4
private const val NEXT_SENT = 6
private const val MATRIX_VALUES = 9
private const val ROUND_TOLERANCE_PX = 0.5f
private const val SCALE_TOLERANCE = 0.001f
private const val WHOLE_PIXEL_TOLERANCE = 0.01f

/**
 * Lab: an app's picture that goes straight to a layer under the window while the panel
 * rests ([direct]), and is drawn by this view, like a TextureView, whenever anything about
 * it fades, turns, scales or moves. One reader feeds both, so a change never re-points the
 * virtual display. Off unless LabConfig says otherwise; TextureView stays the default.
 */
@SuppressLint("ViewConstructor")
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal class HybridPictureView(ctx: Context, private val spec: DisplaySpec) : View(ctx) {

    /** All on the main thread. */
    interface Listener {
        fun onSurface(surface: Surface)
        fun onSurfaceGone(surface: Surface)
        /**
         * A picture was finished at [readyNs] (System.nanoTime), made by the app at [madeNs]. At
         * rest these come in batches; [eager] and [deliver] bring them at once.
         */
        fun onFrame(readyNs: Long, madeNs: Long)
        /** No image queue, or one that keeps failing: something else must show the app. */
        fun onUnavailable()
    }

    /** One of the few buffers the app draws into in turn. Its Java objects are made once, not per frame. */
    private class Buffer(val address: Long, val hardware: HardwareBuffer) {
        var seen = 0L                     // guarded by lock
        /**
         * Android's screen process has it as writable, guarded by lock. That process crashes, and
         * the whole phone's picture with it, when it first meets a buffer in a layer and a virtual
         * display draws into it later: it is then kept as read-only. While the display has only
         * just drawn into the buffer it is writable, and stays so once a layer has had it too. So
         * each is shown to [greeter] straight from the queue, and to the real layer only after that.
         */
        var known = false
        private var picture: Bitmap? = null
        private var closed = false
        @Synchronized fun bitmap(): Bitmap? {
            if (closed) return null
            return picture ?: Bitmap.wrapHardwareBuffer(hardware, null).also { picture = it }
        }
        /** One of its own, for use on any thread: [close] does not take it away. The caller recycles it. */
        @Synchronized fun fresh(): Bitmap? = if (closed) null else Bitmap.wrapHardwareBuffer(hardware, null)
        @Synchronized fun close() { closed = true; picture?.recycle(); picture = null; hardware.close() }
    }

    /** One image, given back when neither the layer nor this view needs it. */
    private class Frame(val reader: Long, val image: Long, val buffer: Buffer, val made: Long, val fence: SyncFence?) {
        private val users = AtomicInteger(1)
        var submitted = false // guarded by lock; only one layer release fence per frame
        private var released = -1         // the screen's fence, passed on to whoever draws next

        /** Reader thread: waits until the app's picture is finished, so nobody else has to. */
        fun finished(): Boolean {
            val ok = try {
                fence?.await(Duration.ofMillis(FENCE_MS)) != false
            } catch (expected: Exception) {
                Log.w(TAG, "frame not readable", expected)
                false
            }
            // Unsubmitted frames have no layer release callback. On timeout the
            // producer still needs its own fence back before reusing this buffer.
            if (!ok && !submitted && fence != null) released = fdOf(fence)
            return ok
        }

        /** Only while kept, and [finished]. */
        fun bitmap(): Bitmap? = try {
            buffer.bitmap()
        } catch (expected: Exception) {
            Log.w(TAG, "frame not readable", expected)
            null
        }

        /** False when it is already given back. */
        fun keep(): Boolean {
            while (true) {
                val n = users.get()
                if (n == 0) return false
                if (users.compareAndSet(n, n + 1)) return true
            }
        }

        fun drop(released: Int = -1) {
            if (released >= 0) this.released = released // at most once, by the layer
            if (users.decrementAndGet() == 0) {
                fence?.close()
                RustPanel.giveBack(reader, image, this.released)
            }
        }
    }

    var listener: Listener? = null

    /** True while the layer shows the picture and this view is a hole in the window. */
    @Volatile var direct = false // turned off under lock, see [take]
        private set

    /** Someone waits for the next picture: the main thread is told at once, also while [direct]. */
    @Volatile var eager = false
        set(value) {
            field = value
            if (value) synchronized(lock) { wake() }
        }

    /** Lab counters: changes to the layer and back, frames that failed, and waits for a free image. */
    var switches = 0
        private set
    val errors = AtomicInteger()
    val waits = AtomicInteger()

    // Instrumentation-only steady-state switches. Never enabled by the app.
    @Volatile internal var probeQuiet = false
    @Volatile internal var probeAlwaysSend = false
    @Volatile internal var probeFail = false
        set(value) { field = value; synchronized(lock) { wake() } } // only Kotlin's look fails
    @Volatile internal var probeKotlin = false // no rest, for comparing
    @Volatile private var sentHere = 0L
    internal val probeSent get() = sentHere + synchronized(lock) { if (reader != 0L) RustPanel.sent(reader) else 0L }

    /** Lab counter: pictures that went through Kotlin; at rest nearly none. */
    @Volatile var handled = 0L
        private set

    /** Lab counter: how often the main thread was woken for pictures. */
    @Volatile var told = 0L
        private set

    private val lock = Any()
    private var feedLayer = false // guarded by lock; includes the pending reveal
    private var wanting = false // main thread: go to the layer once there is another picture
    private var reveal = 0L // main thread: invalidate stale commit callbacks
    private var closed = false            // guarded by lock
    private var latest: Frame? = null     // guarded by lock; always finished
    private var drawn: Frame? = null      // main thread
    private val retiring = ArrayList<Frame>() // main thread
    private var root: AttachedSurfaceControl? = null
    private var layer: SurfaceControl? = null
    private var greeter: SurfaceControl? = null // guarded by lock; never on the screen, see Buffer.known
    private var reader = 0L              // guarded by lock
    private val buffers = HashMap<Long, Buffer>() // guarded by lock
    private var taken = 0L                // guarded by lock
    private var sender: SurfaceControl.Transaction? = null // guarded by lock; reused, not made per frame
    private var batch = LongArray(2 * BATCH) // guarded by lock; ready and made time per frame not told yet
    private var batched = 0               // guarded by lock
    private var telling = false           // guarded by lock
    private val next = LongArray(NEXT_SIZE)       // guarded by lock; see RustPanel.next
    private var resting = false           // guarded by lock; [latest] is with RustPanel then, see [wake]
    private var restTimes: LongArray? = null // guarded by lock
    private val retryGuard = MoreRetryGuard() // guarded by lock
    private val retry = Any()             // marks the retries, so that only they are taken back
    private var badInRow = 0              // reader thread
    private var events: ParcelFileDescriptor? = null
    private var thread: HandlerThread? = null
    private var surface: Surface? = null
    private var announced = false

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val target = Rect()
    private val pose = Pose()
    private val seen = Pose()

    /** Where the picture lies in the window, and whether the layer can show exactly that. */
    private class Pose {
        val box = RectF()
        var radius = 0f
        var plain = false
        var turn = SurfaceControl.BUFFER_TRANSFORM_IDENTITY
        val sideways get() = turn != SurfaceControl.BUFFER_TRANSFORM_IDENTITY
        fun set(o: Pose) { box.set(o.box); radius = o.radius; plain = o.plain; turn = o.turn }
        fun same(o: Pose) = box == o.box && radius == o.radius && plain == o.plain && turn == o.turn
    }

    private val preDraw = ViewTreeObserver.OnPreDrawListener {
        if (!announced && width > 0) {
            announced = true
            surface?.let { listener?.onSurface(it) }
        }
        look()
        pick()
        true
    }
    private val settle = Runnable { goDirect() }
    private val tell = Runnable {
        synchronized(lock) { telling = false }
        if (!isAttachedToWindow) return@Runnable
        told++
        forgetOld()
        if (!direct) invalidate()
        if (wanting) {
            wanting = false
            postDelayed(settle, SETTLE_MS)
        }
        deliver()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // The same view can come back with its window; it then starts over, as a TextureView does.
        announced = false
        seen.set(Pose())
        val r = RustPanel.open(
            spec.width, spec.height,
            HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_COMPOSER_OVERLAY,
            MAX_IMAGES
        )
        val s = RustPanel.surface(r)
        val fd = RustPanel.events(r)
        if (s == null || fd < 0) {
            errors.incrementAndGet()
            Log.w(TAG, "no image queue")
            s?.release()
            if (fd >= 0) ParcelFileDescriptor.adoptFd(fd).close()
            RustPanel.close(r)
            // Later: the parent is still attaching its children and must not change them now.
            post { if (isAttachedToWindow) listener?.onUnavailable() }
            return
        }
        val t = HandlerThread("panel-picture").apply { start() }
        val h = Handler(t.looper)
        thread = t
        synchronized(lock) { reader = r; closed = false; retryGuard.reset() }
        surface = s
        events = ParcelFileDescriptor.adoptFd(fd).also {
            t.looper.queue.addOnFileDescriptorEventListener(
                it.fileDescriptor, MessageQueue.OnFileDescriptorEventListener.EVENT_INPUT
            ) { _, _ ->
                take(r, h)
                // Once given up nobody empties the event any more: listening on would spin.
                if (synchronized(lock) { retryGuard.tripped }) 0
                else MessageQueue.OnFileDescriptorEventListener.EVENT_INPUT
            }
        }
        root = rootSurfaceControl
        layer = SurfaceControl.Builder().setName("ElsewherePanel").setHidden(true).build()
        synchronized(lock) { greeter = SurfaceControl.Builder().setName("ElsewhereGreeter").setHidden(true).build() }
        viewTreeObserver.addOnPreDrawListener(preDraw)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(preDraw)
        removeCallbacks(settle)
        removeCallbacks(tell)
        surface?.let { if (announced) listener?.onSurfaceGone(it) }
        val t = thread
        val e = events
        thread = null
        events = null
        val r = synchronized(lock) {
            closed = true
            if (reader != 0L) RustPanel.stop(reader)
            feedLayer = false
            resting = false
            reveal++
            latest?.drop()
            latest = null
            batched = 0
            telling = false
            sender?.close()
            sender = null
            greeter?.release()
            greeter = null
            retryGuard.reset()
            reader.also { reader = 0L }
        }
        val old = synchronized(lock) { buffers.values.toList().also { buffers.clear() } }
        drawn?.drop()
        drawn = null
        retiring.forEach { it.drop() }
        retiring.clear()
        // The layer leaves together with the window's next picture, which has no hole. Also when
        // not [direct]: the picture without the hole may still be on its way to the screen.
        layer?.let { l ->
            withNextPicture(SurfaceControl.Transaction().setBuffer(l, null).reparent(l, null))
            l.release()
        }
        layer = null
        root = null
        direct = false
        surface?.release()
        surface = null
        // Closing the queue waits for its own thread: not on the main thread, in the middle of a closing.
        if (t != null) Handler(t.looper).post {
            e?.let { t.looper.queue.removeOnFileDescriptorEventListener(it.fileDescriptor); it.close() }
            RustPanel.close(r)
            old.forEach { it.close() }
            t.quitSafely()
        }
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        synchronized(lock) { retryGuard.reset() } // a hidden window is a lifecycle pause, not a stuck queue
        if (direct) goDrawn()
        seen.set(Pose())
    }

    /** Under lock. Never wait here: the layer accepts the acquire fence. */
    private fun submit(l: SurfaceControl, frame: Frame): Boolean {
        if (frame.submitted) return true
        return if (!frame.buffer.known || !frame.keep()) false else applyFrame(l, frame)
    }

    private fun applyFrame(l: SurfaceControl, frame: Frame): Boolean = try {
        val t = sender ?: SurfaceControl.Transaction().also { sender = it }
        t.setBuffer(l, frame.buffer.hardware, frame.fence) { released -> frame.drop(fdOf(released)) }
        t.apply()
        frame.submitted = true
        sentHere++
        true
    } catch (expected: Exception) {
        errors.incrementAndGet()
        Log.w(TAG, "frame not shown", expected)
        sender?.close()
        sender = null
        frame.drop()
        false
    }

    /**
     * Under lock, only with a [frame] the display has just made: see [Buffer.known]. Once per buffer.
     * Nothing is read from the picture, so there is no fence to wait for and no release to hear of.
     * A release callback would even do harm: Android keeps one per buffer, so the real layer's
     * would replace it, and the image would never come back.
     */
    private fun greet(frame: Frame) {
        val g = greeter ?: return
        try {
            val t = sender ?: SurfaceControl.Transaction().also { sender = it }
            t.setBuffer(g, frame.buffer.hardware).apply()
            frame.buffer.known = true
            RustPanel.known(frame.reader, frame.buffer.address, true)
            t.setBuffer(g, null).apply() // nothing ever replaces it here
        } catch (expected: Exception) {
            errors.incrementAndGet()
            Log.w(TAG, "buffer not shown", expected)
            sender?.close()
            sender = null
        }
    }

    /**
     * Under lock: from now on this view hears about every picture again, and [latest] is the
     * newest finished one. Before anything that needs [latest].
     */
    private fun wake() {
        if (!resting) return
        resting = false
        restTimes()
        if (RustPanel.wake(reader, next)) takeWoken()
    }

    /** Under lock. */
    private fun takeWoken() {
        val buffer = bufferOf(next[0], next[1])
        if (buffer == null) {
            RustPanel.giveBack(reader, next[0], -1)
            return
        }
        buffer.seen = ++taken
        latest?.drop()
        // wake only returns readable images. An unfinished one goes to take() on the worker.
        latest = Frame(reader, next[0], buffer, next[2], null).apply { submitted = true }
    }

    /** Under lock: the pictures shown without this view are counted too. */
    private fun restTimes() {
        val t = restTimes ?: LongArray(2 * RustPanel.TIMES + 2).also { restTimes = it }
        for (i in 0 until RustPanel.times(reader, t)) note(t[2 * i], t[2 * i + 1])
    }

    /** Under lock. */
    private fun bufferOf(image: Long, address: Long): Buffer? =
        buffers[address] ?: RustPanel.buffer(reader, image)?.let { Buffer(address, it) }?.also { buffers[address] = it }

    /** Reader thread. The queue works no longer, or never did for this app: a TextureView may. */
    private fun giveUp() {
        failed = true
        Log.w(TAG, "the picture keeps failing; a TextureView takes over")
        post { if (isAttachedToWindow) listener?.onUnavailable() }
    }

    /** Reader thread. */
    private fun take(r: Long, h: Handler) {
        val bad = errors.get()
        val frame = synchronized(lock) { takeUnderLock(r, h, bad) } ?: return
        // A visible layer waits by itself. For everyone else it counts once it is
        // finished; until then they keep the one before, and the main thread never waits.
        val ok = frame.finished()
        var say = false
        val before = synchronized(lock) {
            if (replacesLatest(r, ok)) frame else latest.also {
                submitLatestIfNeeded(frame)
                latest = frame
                say = markTell(frame)
                restIfClean(frame, bad)
            }
        }
        before?.drop()
        if (!ok) errors.incrementAndGet()
        count(bad)
        if (say) post(tell)
    }

    /** Under lock. */
    private fun replacesLatest(r: Long, ok: Boolean): Boolean = !ok || closed || reader != r

    /** Under lock. A reveal can start while this frame is waiting on its fence. */
    private fun submitLatestIfNeeded(frame: Frame) {
        if (feedLayer && !frame.submitted) layer?.let { submit(it, frame) }
    }

    /** Under lock. */
    private fun markTell(frame: Frame): Boolean {
        if (probeQuiet) return false
        note(System.nanoTime(), frame.made)
        // At rest the layer has the picture already, and the main thread may sleep on.
        // Same lock as goDrawn: it either finds this frame, or is told about it here.
        val say = canTell()
        if (say) telling = true
        return say
    }

    /** Under lock. */
    private fun canTell(): Boolean {
        if (telling) return false
        return !direct || eager || batched >= BATCH
    }

    /** Under lock. */
    private fun restIfClean(frame: Frame, bad: Int) {
        if (errors.get() == bad) rest(frame)
    }

    /** Under lock. */
    private fun takeUnderLock(r: Long, h: Handler, bad: Int): Frame? {
        val l = layer
        val unavailable = closed || reader != r
        return if (unavailable || l == null || retryGuard.tripped) {
            null
        } else {
            wake()
            if (!RustPanel.next(r, next)) null else takeNext(r, h, l, bad)
        }
    }

    /** Under lock. */
    private fun takeNext(r: Long, h: Handler, l: SurfaceControl, bad: Int): Frame? {
        if (probeFail) next[NEXT_FAILED] = 1L
        val image = next[0]
        val fd = next[NEXT_FENCE].toInt()
        val more = next[NEXT_MORE] != 0L
        if (next[NEXT_FAILED] != 0L) errors.incrementAndGet()
        // Native says "more" when a newer picture waits for a free image slot. It clears by
        // itself once the screen gives one back; fruitless 8 ms retries for long mean the queue
        // is stuck, and the TextureView takes over instead of spinning forever.
        // A dark screen may keep its images for as long as it is dark.
        if (retryGuard.observe(more && display?.state == Display.STATE_ON, image != 0L)) {
            h.removeCallbacksAndMessages(retry)
            giveUp()
            return null
        }
        // All images are still on their way through the screen. Try again: this may be the
        // app's last picture, and nothing else would bring it.
        if (more) {
            waits.incrementAndGet()
            h.removeCallbacksAndMessages(retry)
            h.postDelayed({ take(r, h) }, retry, RETRY_MS)
        }
        return if (image == 0L) {
            // No picture alone is not an error.
            if (errors.get() != bad) count(bad)
            null
        } else {
            takeFrame(r, l, bad, image, fd)
        }
    }

    /** Under lock. */
    private fun takeFrame(
        r: Long, l: SurfaceControl, bad: Int, image: Long, fd: Int
    ): Frame? {
        val buffer = bufferOf(image, next[1])
        if (buffer == null) {
            errors.incrementAndGet()
            if (next[NEXT_SENT] == 0L) RustPanel.giveBack(r, image, fd) else {
                // Already submitted by Rust: keep the actual layer release fence.
                if (fd >= 0) ParcelFileDescriptor.adoptFd(fd).close()
                RustPanel.giveBack(r, image, -1)
            }
            count(bad)
            return null
        }
        handled++
        buffer.seen = ++taken
        val frame = Frame(r, image, buffer, next[2], fenceOf(fd)).apply { submitted = next[NEXT_SENT] != 0L }
        // With a newer picture waiting this one is not fresh from the display any more.
        if (!buffer.known && next[NEXT_MORE] == 0L) greet(frame)
        if (feedLayer || probeAlwaysSend) submit(l, frame)
        return frame
    }

    /** Reader thread: [before] is [errors] before this picture. */
    private fun count(before: Int) {
        badInRow = if (errors.get() == before) 0 else badInRow + 1
        if (badInRow == MAX_BAD) giveUp()
    }

    /** Under lock: while the layer shows everything and nobody waits, pictures need no Kotlin at all. */
    private fun rest(frame: Frame) {
        if (!canRest(frame)) return
        startRest(frame)
    }

    private fun canRest(frame: Frame): Boolean {
        if (!direct || eager || !feedLayer) return false
        return frame.submitted && notProbed()
    }

    private fun notProbed(): Boolean = !probeAlwaysSend && !probeQuiet && !probeKotlin

    private fun startRest(frame: Frame) {
        val l = layer ?: return
        if (!RustPanel.rest(reader, l, frame.image, frame.buffer.address, frame.made)) return
        resting = true
        latest = null // RustPanel holds it now
        frame.drop()
    }

    /** For tests: the numbers Android's screen process knows the buffers by. */
    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    internal fun bufferIds(): List<Long> = synchronized(lock) { buffers.values.map { it.hardware.id } }

    /** Under lock. */
    private fun note(readyNs: Long, madeNs: Long) {
        if (2 * batched == batch.size) batch = batch.copyOf(2 * batch.size) // the main thread is held up
        batch[2 * batched] = readyNs
        batch[2 * batched + 1] = madeNs
        batched++
    }

    /** Main thread: the frames not told about yet go to the [listener] now. */
    fun deliver() {
        val times = synchronized(lock) {
            if (resting) restTimes()
            if (batched == 0) return
            batch.copyOf(2 * batched).also { batched = 0 }
        }
        for (i in times.indices step 2) listener?.onFrame(times[i], times[i + 1])
    }

    /** Main thread: buffers the app no longer draws into, as after its display was pointed elsewhere and back. */
    private fun forgetOld() = synchronized(lock) {
        if (buffers.size <= MAX_IMAGES) return
        val all = buffers.values.iterator()
        while (all.hasNext()) {
            val b = all.next()
            if (taken - b.seen > OLD_FRAMES && b !== drawn?.buffer && retiring.none { it.buffer === b }) {
                all.remove()
                RustPanel.known(reader, b.address, false)
                b.close()
            }
        }
    }

    /** Before every picture of the window: a changed pose is drawn by the view in that same picture. */
    private fun look() {
        measurePose(pose)
        if (!pose.same(seen)) {
            seen.set(pose)
            if (direct) goDrawn()
            removeCallbacks(settle)
            wanting = false
            if (pose.plain) postDelayed(settle, SETTLE_MS)
        }
    }

    private fun goDrawn() {
        reveal++
        synchronized(lock) { wake(); feedLayer = false; direct = false }
        switches++
        invalidate()
        val l = layer ?: return
        withNextPicture(SurfaceControl.Transaction().setVisibility(l, false))
    }

    /**
     * Applies [t] together with the window's next picture. The window may hold on to it until then, so only we close it
     * when it is refused.
     */
    private fun withNextPicture(t: SurfaceControl.Transaction) {
        if (root?.applyTransactionOnDraw(t) != true) t.use { it.apply() }
    }

    private fun goDirect() {
        val l = layer ?: return
        if (!canGoDirect()) {
            if (!direct) postDelayed(settle, SETTLE_MS)
            return
        }
        showLayerDirect(l)
    }

    private fun canGoDirect(): Boolean =
        !direct && !synchronized(lock) { latest == null }

    private fun showLayerDirect(l: SurfaceControl) {
        measurePose(pose)
        if (!pose.plain || !pose.same(seen)) return
        val sx = pose.box.width() / if (pose.sideways) spec.height else spec.width
        val sy = pose.box.height() / if (pose.sideways) spec.width else spec.height
        // Each time: the window has no surface yet when this view is attached, and gets a new one after being hidden.
        root?.buildReparentTransaction(l)?.use { showDirect(it, l, sx, sy) }
    }

    private fun showDirect(t: SurfaceControl.Transaction, l: SurfaceControl, sx: Float, sy: Float) {
        if (!prepareDirectLayer(t, l, sx, sy)) return
        if (!synchronized(lock) { submitLatest(l) }) return
        val ticket = ++reveal
        val requested = Pose().apply { set(pose) }
        // First the layer, hidden behind the drawn picture; the hole only once it is there.
        t.setVisibility(l, true)
        t.addTransactionCommittedListener(context.mainExecutor) {
            if (layer !== l || ticket != reveal) return@addTransactionCommittedListener
            measurePose(pose)
            if (pose.plain && pose.same(seen) && pose.same(requested)) {
                direct = true
                switches++
                invalidate()
            } else {
                synchronized(lock) { feedLayer = false }
                SurfaceControl.Transaction().use { it.setVisibility(l, false).apply() }
            }
        }
        t.apply()
    }

    private fun prepareDirectLayer(t: SurfaceControl.Transaction, l: SurfaceControl, sx: Float, sy: Float): Boolean {
        if (!setBehind(t, l, root)) return false
        t.setOpaque(l, true)
            .setPosition(l, pose.box.left, pose.box.top)
            .setScale(l, sx, sy)
            .setBufferTransform(l, pose.turn)
            .setCrop(l, if (pose.sideways) Rect(0, 0, spec.height, spec.width) else Rect(0, 0, spec.width, spec.height))
        return setCorners(t, l, pose.radius / sx)
    }

    /** Under lock. */
    private fun submitLatest(l: SurfaceControl): Boolean {
        val frame = latest ?: return false
        val ok = submit(l, frame)
        if (!ok) wanting = true else feedLayer = true
        return ok
    }

    // Measured before every picture of the window: made once, not each time.
    private val poseMatrix = Matrix()
    private val poseValues = FloatArray(MATRIX_VALUES)
    private val poseCard = RectF()
    private val poseOwn = RectF()
    private var poseOpaque = true

    private fun measurePose(out: Pose) {
        out.plain = false
        out.radius = 0f
        out.box.setEmpty()
        if (width <= 0 || !isShown) return
        val card = tracePose(out)
        val values = poseValues.also { poseMatrix.getValues(it) }
        // Rounded corners fit only when the picture fills its card.
        val fills = poseFillsCard(card, poseCard)
        val a = values[Matrix.MSCALE_X]
        val b = values[Matrix.MSCALE_Y]
        val c = values[Matrix.MSKEW_X]
        val d = values[Matrix.MSKEW_Y]
        // A quarter turn comes with rounding errors, so "zero" and whole pixels are nearly so.
        val upright = isUpright(a, b, c, d)
        out.turn = poseTurn(a, b, c, d)
        if (out.sideways) {
            out.box.set(whole(out.box.left), whole(out.box.top), whole(out.box.right), whole(out.box.bottom))
        }
        out.radius = (card?.radius ?: 0f) * if (out.sideways) abs(d) else a
        // The layer's corners are scaled with the picture: stretched one way, they turn oval.
        val sx = out.box.width() / if (out.sideways) spec.height else spec.width
        val sy = out.box.height() / if (out.sideways) spec.width else spec.height
        val round = out.radius * abs(1f - sy / sx) < ROUND_TOLERANCE_PX
        out.plain = isPosePlain(poseOpaque, fills, round, upright, out)
    }

    private fun tracePose(out: Pose): MaterialCardView? {
        val m = poseMatrix.apply { reset() }
        poseOwn.set(0f, 0f, width.toFloat(), height.toFloat())
        var card: MaterialCardView? = null
        val cardBox = poseCard.apply { setEmpty() }
        var opaque = true
        var v: View = this
        while (true) {
            // A view with its own layer would take the hole itself, not the window.
            if (v.alpha < 1f || v.layerType != LAYER_TYPE_NONE) opaque = false
            m.postConcat(v.matrix)
            m.postTranslate(v.left.toFloat(), v.top.toFloat())
            val p = v.parent as? View ?: break
            m.postTranslate(-p.scrollX.toFloat(), -p.scrollY.toFloat())
            if (p is MaterialCardView) {
                card = p
                m.mapRect(cardBox, poseOwn)
            }
            v = p
        }
        m.mapRect(out.box, poseOwn)
        poseOpaque = opaque
        return card
    }

    private fun poseFillsCard(card: MaterialCardView?, cardBox: RectF): Boolean {
        if (card == null) return true
        val leftTop = near(cardBox.left, 0f) && near(cardBox.top, 0f)
        return leftTop && near(cardBox.right, card.width.toFloat()) && near(cardBox.bottom, card.height.toFloat())
    }

    private fun isUpright(a: Float, b: Float, c: Float, d: Float): Boolean =
        a > 0f && b > 0f && c == 0f && d == 0f

    private fun poseTurn(a: Float, b: Float, c: Float, d: Float): Int {
        val right = near(a, 0f) && near(b, 0f) && c < 0f && d > 0f
        val left = near(a, 0f) && near(b, 0f) && c > 0f && d < 0f
        return when {
            right -> SurfaceControl.BUFFER_TRANSFORM_ROTATE_90
            left -> SurfaceControl.BUFFER_TRANSFORM_ROTATE_270
            else -> SurfaceControl.BUFFER_TRANSFORM_IDENTITY
        }
    }

    private fun isPosePlain(opaque: Boolean, fills: Boolean, round: Boolean, upright: Boolean, out: Pose): Boolean =
        opaque && fills && round && (upright || out.sideways) && canLayer

    private fun near(a: Float, b: Float) = abs(a - b) < SCALE_TOLERANCE
    private fun whole(a: Float) = Math.round(a).toFloat().let { if (abs(a - it) < WHOLE_PIXEL_TOLERANCE) it else a }

    /**
     * Chooses the picture this view draws. Before drawing, not in [onDraw]: a commit callback
     * registered there waits for the window's next picture, and at rest there is none.
     */
    private fun pick() {
        if (direct) {
            drawn?.let { retire(it) }
            drawn = null
            return
        }
        val now = synchronized(lock) { latest?.takeIf { it !== drawn && it.keep() } } ?: return
        drawn?.let { retire(it) }
        drawn = now
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        if (direct) return canvas.drawColor(0, BlendMode.CLEAR)
        val b = drawn?.bitmap() ?: return
        target.set(0, 0, width, height)
        canvas.drawBitmap(b, null, target, paint)
    }

    /** The old picture may be reused only when the window's new one is on its way. */
    private fun retire(old: Frame) {
        retiring += old
        viewTreeObserver.registerFrameCommitCallback { post { if (retiring.remove(old)) old.drop() } }
    }

    /** [grab] on the reader thread, then [then] on the main thread; false when there is no reader. */
    fun grabLater(w: Int, h: Int, then: (Bitmap?) -> Unit): Boolean {
        val t = thread ?: return false
        return Handler(t.looper).post {
            val b = try { grab(w, h) } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
            context.mainExecutor.execute { then(b) }
        }
    }

    /**
     * The picture shown now at full size, copied on [on], then [then] on the main thread. Its own
     * executor: the reader thread must go on bringing pictures. False when there is none.
     */
    fun copyLater(on: Executor, then: (Bitmap?) -> Unit): Boolean {
        val f = synchronized(lock) { wake(); latest?.takeIf { it.keep() } } ?: return false
        return copyFrameLater(on, then, f)
    }

    private fun copyFrameLater(on: Executor, then: (Bitmap?) -> Unit, f: Frame): Boolean {
        val b = try { f.buffer.fresh() } catch (_: Exception) { null }
        if (b == null) { f.drop(); return false }
        return try {
            on.execute {
                val copy = try {
                    b.copy(Bitmap.Config.ARGB_8888, true)
                } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null } finally { b.recycle(); f.drop() }
                context.mainExecutor.execute { then(copy) }
            }
            true
        } catch (_: RejectedExecutionException) {
            b.recycle()
            f.drop()
            false
        }
    }

    /**
     * The picture shown now at [w] x [h], or null before the first frame. Not [readable]: stays
     * on the GPU, for showing only, which saves the caller the slow read-back.
     */
    fun grab(w: Int, h: Int, readable: Boolean = true): Bitmap? {
        val f = synchronized(lock) { wake(); latest?.takeIf { it.keep() } } ?: return null
        return try {
            copyFrame(f, w, h, readable)
        } finally {
            f.drop()
        }
    }

    private fun copyFrame(f: Frame, w: Int, h: Int, readable: Boolean): Bitmap? {
        val b = f.bitmap() ?: return null
        return if (readable && w == b.width && h == b.height) b.copy(Bitmap.Config.ARGB_8888, true)
        else renderCopy(b, w, h, readable)
    }

    private fun renderCopy(b: Bitmap, w: Int, h: Int, readable: Boolean): Bitmap {
        val p = Picture()
        p.beginRecording(w, h).drawBitmap(b, null, Rect(0, 0, w, h), paint)
        p.endRecording()
        val small = Bitmap.createBitmap(p, w, h, Bitmap.Config.HARDWARE)
        return if (readable) small.copy(Bitmap.Config.ARGB_8888, true).also { small.recycle() } else small
    }

    companion object {
        private const val TAG = "HybridPicture"
        private const val SETTLE_MS = 150L
        private const val FENCE_MS = 1000L
        private const val RETRY_MS = 8L

        /** At rest the main thread hears about the pictures once for this many. */
        private const val BATCH = 30

        /** Layer 2, drawn 1, being taken 1. When more are needed a frame waits, see [take]. */
        private const val MAX_IMAGES = 4
        private const val OLD_FRAMES = 60L

        /** After this many failed pictures in a row, a TextureView shows the app instead. */
        private const val MAX_BAD = 8

        /** That happened: later panels do not try again before Elsewhere starts anew. */
        @Volatile var failed = false

        // SyncFence has no public way in or out except as a parcel.
        private fun fenceOf(fd: Int): SyncFence? {
            if (fd < 0) return null
            val p = Parcel.obtain()
            return ParcelFileDescriptor.adoptFd(fd).use {
                try {
                    p.writeBoolean(true)
                    p.writeFileDescriptor(it.fileDescriptor)
                    p.setDataPosition(0)
                    SyncFence.CREATOR.createFromParcel(p)
                } finally { p.recycle() }
            }
        }

        /** Closes [fence]; -1 when there is nothing to wait for. */
        private fun fdOf(fence: SyncFence): Int = fence.use {
            val p = Parcel.obtain()
            try {
                it.writeToParcel(p, 0)
                p.setDataPosition(0)
                if (p.readBoolean()) p.readFileDescriptor().detachFd() else -1
            } finally { p.recycle() }
        }

        // Hidden API; without all three the picture is always drawn by the view.
        private val corners: Method? = try {
            SurfaceControl.Transaction::class.java
                .getMethod("setCornerRadius", SurfaceControl::class.java, Float::class.javaPrimitiveType)
        } catch (_: ReflectiveOperationException) { null }
        private val relative: Method? = try {
            SurfaceControl.Transaction::class.java.getMethod(
                "setRelativeLayer", SurfaceControl::class.java, SurfaceControl::class.java, Int::class.javaPrimitiveType
            )
        } catch (_: ReflectiveOperationException) { null }
        @SuppressLint("PrivateApi") // looked up safely; missing means drawn by the view
        private val windowLayer: Method? = try {
            Class.forName("android.view.ViewRootImpl").getMethod("getSurfaceControl")
        } catch (_: ReflectiveOperationException) { null }
        private val canLayer get() = corners != null && relative != null && windowLayer != null

        /**
         * Behind the window's own picture. A plain setLayer(-1) is not: the layer hangs under the
         * window's "Bounds" layer, which lies on top, and would cover the card's border.
         */
        private fun setBehind(t: SurfaceControl.Transaction, l: SurfaceControl, root: AttachedSurfaceControl?) = try {
            val window = windowLayer?.invoke(root) as? SurfaceControl
            window?.isValid == true && relative?.invoke(t, l, window, -1) != null
        } catch (_: ReflectiveOperationException) { false } catch (_: IllegalArgumentException) { false }

        private fun setCorners(t: SurfaceControl.Transaction, l: SurfaceControl, r: Float) = try {
            corners?.invoke(t, l, r) != null
        } catch (_: ReflectiveOperationException) { false }
    }
}

/**
 * Guards the 8 ms retries in `HybridPictureView.take`. Native `next` sets `more` only when a
 * newer picture is waiting for a free image slot (see native/panel.rs `newest`), so it clears as
 * soon as the screen releases one. A run of looks that see `more` without taking a picture means
 * the queue is stuck; then the existing fallback must take over.
 */
internal class MoreRetryGuard(private val limit: Int = LIMIT) {
    private var fruitless = 0
    var tripped = false
        private set

    /** True once [limit] fruitless looks in a row were seen; stays true until [reset]. */
    fun observe(more: Boolean, acquired: Boolean): Boolean {
        if (tripped) return true
        return if (more && !acquired) {
            fruitless++
            finishObserve()
        } else {
            fruitless = 0
            false
        }
    }

    private fun finishObserve(): Boolean {
        if (fruitless < limit) return false
        tripped = true
        return true
    }

    /** A new attach, detach or visibility change starts with a fresh budget. */
    fun reset() {
        fruitless = 0
        tripped = false
    }

    companion object {
        /** 8 ms retries: about 2 s of no slot freeing while a picture waits. */
        const val LIMIT = 250
    }
}

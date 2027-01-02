package dev.grumb13.hinter.bubble

import android.os.SystemClock
import android.view.MotionEvent
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Where TouchInjector's log lines go and whether they include tap positions. */
internal data class TouchLog(
    val postMain: (Runnable) -> Unit,
    val write: (String) -> Unit,
    /** Troubleshooting opt-in (Prefs.logTapPositions): include tap positions in the log. */
    val consent: () -> Any? = { null }
) {
    fun finish(probe: TouchInjector.TapProbe, end: String, result: String) {
        postMain {
            val current = consent()
            write(probe.line(end, result, current != null && current === probe.consent))
        }
    }
}

/**
 * Serializes and injects touch events from the bubble panel into a virtual
 * display via the root process, keeping gestures balanced with proper
 * `ACTION_CANCEL` termination and coalescing backlogged `ACTION_MOVE` events.
 */
internal class TouchInjector(
    private val displayForKey: (String) -> Int?,
    private val sizeLabelForKey: (String) -> String,
    private val dispatchEvent: (event: MotionEvent, displayId: Int, checked: Boolean) -> String,
    private val log: TouchLog,
    private val input: ExecutorService = Executors.newSingleThreadExecutor(),
    private val uptimeMs: () -> Long = { SystemClock.uptimeMillis() }
) {
    // The touch in progress in the panel: the display its DOWN went to, a copy
    // of the last event sent there (to end it with a proper CANCEL) and, for
    // the first taps per run, its probe. Main thread only.
    private var gestureDisplay: Int? = null
    private var lastSent: MotionEvent? = null
    private var tap: TapProbe? = null

    // Bounded gesture context for diagnostics (no coordinates, no raw errors).
    private var gestureNo = 0L
    private var gestureEventNo = 0
    private var gestureDownAt = 0L

    // Diagnosis of taps that don't reach the app: the first taps per service
    // run are logged with their result and latency (capped, the Logs page is
    // small). Positions only with the troubleshooting opt-in: exported logs get
    // shared, and positions on a PIN pad or keyboard reveal what was typed.
    private var tapsLogged = 0

    // Failed touches are logged once per touch and at most
    // MAX_TOUCH_ERRORS_LOGGED times per run (each log line is a disk write).
    @Volatile
    private var touchErrorLogged = false

    @Volatile
    private var touchErrorsLogged = 0

    private val queue = CoalescingTouchQueue<MotionEvent>(recycle = { it.recycle() })

    fun onPanelTouch(key: String, event: MotionEvent) {
        val action = event.actionMasked
        if (action == MotionEvent.ACTION_DOWN && !beginTouch(key, event)) return
        // Every event of a touch goes to the display its DOWN went to, even if
        // the panel has switched apps meanwhile.
        val id = gestureDisplay
        if (id == null) {
            event.recycle()
            return
        }
        if (action == MotionEvent.ACTION_CANCEL) {
            cancelTouch(event)
        } else {
            forwardTouch(event, id, action)
        }
    }

    private fun beginTouch(key: String, event: MotionEvent): Boolean {
        // A touch that never ended keeps its display's input open, and
        // Android then refuses that display's next DOWN (one lost tap).
        if (gestureDisplay != null) endGesture("a new touch began before the last one ended")
        val id = displayForKey(key)
        if (id == null) {
            event.recycle()
            return false
        }
        gestureDisplay = id
        gestureNo++
        gestureEventNo = 0
        gestureDownAt = uptimeMs()
        touchErrorLogged = false
        tap = if (tapsLogged < MAX_TAPS_LOGGED) {
            tapsLogged++
            val token = log.consent()
            val withPosition = token != null
            TapProbe(
                tapsLogged, id,
                if (withPosition) event.x.toInt() else null,
                if (withPosition) event.y.toInt() else null,
                sizeLabelForKey(key), token
            )
        } else null
        return true
    }

    private fun cancelTouch(event: MotionEvent) {
        // A CANCEL made by the view system carries none of the touch's
        // pointers and no FLAG_CANCELED: end the touch from the last event
        // sent instead.
        event.recycle()
        endGesture(null)
    }

    private fun forwardTouch(event: MotionEvent, id: Int, action: Int) {
        lastSent?.recycle()
        lastSent = if (action == MotionEvent.ACTION_UP) null else MotionEvent.obtain(event)
        val probe = tap
        val checked = probe != null && (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_UP)
        if (action == MotionEvent.ACTION_UP) {
            gestureDisplay = null
            tap = null
        }
        val now = uptimeMs()
        gestureEventNo++
        val ctx = GestureContext(gestureNo, gestureEventNo, action, event.pointerCount, now - gestureDownAt, now)
        // The event is queued first; logging (a disk write) never delays it.
        send(event, id, if (checked) probe else null, ctx)
    }

    /** Starts the capped tap log over (main thread), e.g. when position logging is switched on. */
    fun restartTapLog() {
        tapsLogged = 0
    }

    /**
     * Ends the touch in progress with a proper CANCEL on its display (the
     * touch's own pointers plus FLAG_CANCELED), so Android does not refuse that
     * display's next DOWN. [why] is logged when the panel itself cut it off.
     */
    fun endGesture(why: String?) {
        val id = gestureDisplay ?: return
        val last = lastSent
        val probe = tap
        gestureDisplay = null
        lastSent = null
        tap = null
        if (last != null) finishGesture(id, last, probe, why)
    }

    private fun finishGesture(id: Int, last: MotionEvent, probe: TapProbe?, why: String?) {
        val cancel = try {
            cancelOf(last)
        } catch (expected: Throwable) {
            log.write("ending the touch on display $id failed: ${expected.javaClass.simpleName}")
            null
        } finally {
            last.recycle()
        }
        if (cancel == null) return
        if (why != null) log.write("touch on display $id cancelled: $why")
        val now = uptimeMs()
        gestureEventNo++
        val ctx = GestureContext(
            gestureNo, gestureEventNo, MotionEvent.ACTION_CANCEL, cancel.pointerCount, now - gestureDownAt, now
        )
        send(cancel, id, probe, ctx)
    }

    /** Drops active gesture state without sending CANCEL (displays already died). */
    fun resetGesture() {
        lastSent?.recycle()
        lastSent = null
        gestureDisplay = null
        tap = null
    }

    /** Runs a serialized input action (such as key injection) on the input thread. */
    fun runInput(block: () -> Unit) {
        try {
            input.execute(block)
        } catch (_: Exception) {
        }
    }

    fun shutdown() {
        input.shutdownNow()
        queue.clear()
        resetGesture()
    }

    private fun send(
        event: MotionEvent, id: Int, probe: TapProbe?, ctx: GestureContext
    ) {
        val shouldSchedule = queue.enqueue(event, id, probe, ctx.action, ctx)
        if (shouldSchedule) {
            try {
                input.execute(::drainQueue)
            } catch (_: Exception) {
                // Input thread already shut down (service stopping).
                queue.clear()
            }
        }
    }

    private fun drainQueue() {
        while (true) {
            val next = queue.pollOrFinish() ?: return
            dispatchTouch(next)
        }
    }

    private fun dispatchTouch(entry: CoalescingTouchQueue.Entry<MotionEvent>) {
        val event = entry.event
        val id = entry.id
        val probe = entry.probe
        val action = entry.action
        val t0 = uptimeMs()
        val waitMs = (t0 - entry.enqueuedAt).coerceAtLeast(0L)
        val r = try {
            dispatchEvent(event, id, probe != null)
        } catch (expected: Throwable) {
            "error:${expected.javaClass.simpleName}"
        } finally {
            event.recycle()
        }
        val dispatchMs = (uptimeMs() - t0).coerceAtLeast(0L)
        if (r != "ok" && !touchErrorLogged && touchErrorsLogged < MAX_TOUCH_ERRORS_LOGGED) {
            touchErrorLogged = true
            touchErrorsLogged++
            val line = failureLine(entry, waitMs, dispatchMs, failureKind(r), touchErrorsLogged)
            log.postMain { log.write(line) }
        }
        if (probe != null) {
            val result = "${safeResult(r)} ($dispatchMs ms)"
            if (action == MotionEvent.ACTION_DOWN) {
                probe.down = result
            } else {
                log.finish(probe, actionLabel(action), result)
            }
        }
    }

    /** ACTION_CANCEL with the pointers still down after [last], flagged FLAG_CANCELED. */
    private fun cancelOf(last: MotionEvent): MotionEvent {
        // After POINTER_UP that pointer is no longer down.
        val lifted = if (last.actionMasked == MotionEvent.ACTION_POINTER_UP) last.actionIndex else -1
        val indices = (0 until last.pointerCount).filter { it != lifted }
        val props = Array(indices.size) {
            MotionEvent.PointerProperties().also { p -> last.getPointerProperties(indices[it], p) }
        }
        val coords = Array(indices.size) {
            MotionEvent.PointerCoords().also { c -> last.getPointerCoords(indices[it], c) }
        }
        // Event times must never go backwards within a touch.
        val now = maxOf(last.eventTime, uptimeMs())
        return MotionEvent.obtain(
            last.downTime, now, MotionEvent.ACTION_CANCEL, indices.size, props, coords,
            last.metaState, last.buttonState, last.xPrecision, last.yPrecision, last.deviceId,
            last.edgeFlags, last.source, last.flags or FLAG_CANCELED
        )
    }

    /** One logged tap. Written on the input thread only; logged once, when it ends. */
    internal class TapProbe(
        val n: Int, val display: Int, val x: Int?, val y: Int?, val size: String, val consent: Any? = null
    ) {
        @Volatile
        var down = "not sent"

        fun line(end: String, result: String, allowed: Boolean = true): String {
            val where = if (allowed && x != null && y != null) "at ($x, $y) of $size" else "($size)"
            return "tap $n/$MAX_TAPS_LOGGED on display $display $where: DOWN=$down, $end=$result"
        }
    }

    /** Immutable gesture context carried with a queued event (never coordinates). */
    internal data class GestureContext(
        val gesture: Long,
        val index: Int,
        val action: Int,
        val pointers: Int,
        val elapsedMs: Long,
        val enqueuedAt: Long = 0L
    )

    /**
     * Thread-safe touch queue that coalesces consecutive pending ACTION_MOVE
     * events for the same display (recycling superseded events) while preserving
     * exact ordering for DOWN/POINTER/UP/CANCEL and probed events.
     */
    internal class CoalescingTouchQueue<E>(
        private val recycle: (E) -> Unit
    ) {
        class Entry<E>(
            var event: E,
            val id: Int,
            val probe: TapProbe?,
            val action: Int,
            var ctx: GestureContext? = null,
            var enqueuedAt: Long = 0L
        )

        private val lock = Any()
        private val items = ArrayDeque<Entry<E>>()
        private var drainScheduled = false

        /** Enqueues [event]; returns true when the caller must schedule a drain pass. */
        fun enqueue(
            event: E,
            id: Int,
            probe: TapProbe?,
            action: Int,
            ctx: GestureContext? = null
        ): Boolean {
            synchronized(lock) {
                val last = items.lastOrNull()
                val sameSource = action == MotionEvent.ACTION_MOVE && probe == null && last != null
                val sameAction = sameSource && last?.action == MotionEvent.ACTION_MOVE && last?.id == id
                if (sameAction && last?.probe == null) {
                    val superseded = last.event
                    last.event = event
                    last.ctx = ctx
                    last.enqueuedAt = ctx?.enqueuedAt ?: 0L
                    recycle(superseded)
                } else {
                    items.addLast(Entry(event, id, probe, action, ctx, ctx?.enqueuedAt ?: 0L))
                }
                if (!drainScheduled) {
                    drainScheduled = true
                    return true
                }
                return false
            }
        }

        /** Pops the next queued event, or marks draining complete and returns null. */
        fun pollOrFinish(): Entry<E>? {
            synchronized(lock) {
                if (items.isEmpty()) {
                    drainScheduled = false
                    return null
                }
                return items.removeFirst()
            }
        }

        fun clear() {
            synchronized(lock) {
                drainScheduled = false
                while (items.isNotEmpty()) {
                    recycle(items.removeFirst().event)
                }
            }
        }
    }

    companion object {
        const val MAX_TAPS_LOGGED = 40
        const val MAX_TOUCH_ERRORS_LOGGED = 20

        /** MotionEvent.FLAG_CANCELED (public only from API 33). */
        const val FLAG_CANCELED = 0x20

        internal fun actionLabel(action: Int): String = when (action) {
            MotionEvent.ACTION_DOWN -> "DOWN"
            MotionEvent.ACTION_UP -> "UP"
            MotionEvent.ACTION_MOVE -> "MOVE"
            MotionEvent.ACTION_CANCEL -> "CANCEL"
            MotionEvent.ACTION_OUTSIDE -> "OUTSIDE"
            MotionEvent.ACTION_POINTER_DOWN -> "POINTER_DOWN"
            MotionEvent.ACTION_POINTER_UP -> "POINTER_UP"
            else -> "ACTION_$action"
        }

        /** Failure category without raw error text or coordinates. */
        internal fun failureKind(result: String): String = when {
            result == "ok" -> ""
            result.startsWith("not sent:") -> "not connected"
            result.startsWith("error:") -> {
                val cls = result.removePrefix("error:").trim().substringBefore(':').trim()
                when (cls.substringAfterLast('.')) {
                    "SecurityException" -> "error SecurityException"
                    "DeadObjectException" -> "error DeadObjectException"
                    "RemoteException" -> "error RemoteException"
                    else -> "error"
                }
            }
            result == "failed" -> "inject refused"
            else -> "failed"
        }

        /** Tap-probe result: success stays "ok", failures never carry raw messages. */
        internal fun safeResult(result: String): String = if (result == "ok") "ok" else failureKind(result)

        internal fun failureLine(
            entry: CoalescingTouchQueue.Entry<MotionEvent>,
            waitMs: Long,
            dispatchMs: Long,
            kind: String,
            n: Int
        ): String {
            val ctx = entry.ctx
            val display = entry.id
            val where = if (ctx == null) "gesture ?"
            else "${actionLabel(ctx.action)}, gesture #${ctx.gesture} event ${ctx.index}, " +
                "${ctx.pointers} pointer(s), ${ctx.elapsedMs} ms into gesture"
            return "touch failure $n/$MAX_TOUCH_ERRORS_LOGGED: display $display, $where, " +
                "queue wait $waitMs ms, dispatch $dispatchMs ms, $kind"
        }
    }
}

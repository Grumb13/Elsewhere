package dev.grumb13.hinter.bubble

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.SystemClock
import android.view.Display
import dev.grumb13.hinter.lib.ActivityHelper
import dev.grumb13.hinter.lib.MediaCore
import dev.grumb13.hinter.services.ExtendService
import dev.grumb13.hinter.services.IRootService

private const val BACKGROUND_MOVE_DELAY_MS = 500L
private const val RECENTS_ANSWER_CHARS = 300
private const val MOVE_SETTLE_MS = 150L
private const val ERROR_CHARS = 80
private const val LAUNCH_ANSWER_CHARS = 200

/**
 * Coordinates moving apps between the bubble and the phone's main screen
 * (zoom-to-full handoff, Recents-based `FRONT_R` bring-to-front, background
 * parking, home-swipe guard) and manages the opaque [Curtain] during front-app adds.
 */
internal class FullScreenHandoff(
    private val ctx: Context,
    private val main: Handler,
    private val registry: SessionRegistry<BubbleSession>,
    private val core: () -> MediaCore?,
    private val isRunning: () -> Boolean,
    private val isShutDown: () -> Boolean,
    private val isExpandedShowing: () -> Boolean,
    private val isExpandedHiding: () -> Boolean,
    private val shownKey: () -> String?,
    private val clearShownIfMatches: (String) -> Unit,
    private val clearPickerOpen: () -> Unit,
    private val endGesture: (String) -> Unit,
    private val parkForMove: (String) -> Unit,
    private val removeFpsLimit: (String) -> Unit,
    private val forgetStall: (String) -> Unit,
    private val stopKeepAlive: (BubbleSession) -> Unit,
    private val zoomToFull: (onDone: () -> Unit) -> Boolean,
    private val dropCard: () -> Unit,
    private val hideExpandedNow: () -> Unit,
    private val showHandlePopped: () -> Unit,
    private val updateCount: () -> Unit,
    private val collapse: () -> Unit,
    /** 1.6.6: an app left the open panel for the background: [key], and whether the panel showed it. */
    private val afterBackgroundMove: (key: String, wasShown: Boolean, rowDrop: Boolean) -> Unit,
    private val runIo: (() -> Unit) -> Boolean,
    private val log: (String) -> Unit,
    private val toast: (String) -> Unit
) {
    private var zoomingToFull = false
    private var zoomGen = 0
    private var fullHandoff = false
    private var handoffGen = 0
    private var handoffStart = 0L

    // Lab 3: when the user last left the front app (home/recents), uptime ms.
    // Written on main, read on io.
    @Volatile
    private var userLeftAt = 0L

    // Sessions on their way to full screen: their keep-alive is released when
    // the move has finished, or at shutdown if the move never ran.
    private val moving = HashSet<BubbleSession>()
    // A move can finish before its stability check. Keep its cancellation token until then.
    private val rechecking = HashSet<BubbleSession>()
    private val pendingMoves = ArrayList<Runnable>()
    private var curtainGen = 0
    private var curtainTimeout: Runnable? = null
    private var curtainCloseCap: Runnable? = null

    val isBusy: Boolean get() = zoomingToFull || fullHandoff
    val isFullHandoff: Boolean get() = fullHandoff

    fun onUserLeft() {
        userLeftAt = SystemClock.uptimeMillis()
    }

    /** Cancels an active zoom-to-full transition; returns true if one was interrupted. */
    fun interruptZoom(): Boolean {
        if (!zoomingToFull) return false
        zoomingToFull = false
        zoomGen++
        log("zoom to full screen interrupted - the app stays in the bubble")
        return true
    }

    fun resetState(finishPendingMoves: Boolean = false) {
        rechecking.forEach { it.superseded = true }
        rechecking.clear()
        zoomingToFull = false
        zoomGen++
        fullHandoff = false
        handoffGen++
        curtainGen++
        curtainTimeout?.let { main.removeCallbacks(it) }
        curtainTimeout = null
        curtainCloseCap?.let { main.removeCallbacks(it) }
        curtainCloseCap = null
        pendingMoves.forEach { main.removeCallbacks(it) }
        // Close-all owns only registry sessions. Detached moves already own their displays.
        if (finishPendingMoves) pendingMoves.toList().forEach { it.run() }
        pendingMoves.clear()
    }

    fun clearMoving() {
        moving.forEach { stopKeepAlive(it) }
        moving.clear()
    }

    /** Marks any in-flight move for [pkg] as superseded because the user re-added it. */
    fun markSuperseded(pkg: String) {
        (moving + rechecking).filter { it.pkg == pkg }.forEach {
            it.superseded = true
            log("$pkg added again while it was still moving to full screen: that move no longer brings it forward")
        }
    }

    // ---- Lab 7: the curtain ------------------------------------------------

    fun openCurtain(pkg: String, picture: Bitmap, then: () -> Unit) {
        val gen = ++curtainGen
        curtainTimeout?.let { main.removeCallbacks(it) }
        curtainTimeout = null
        val once = CurtainPlan.Once()
        val go = { how: String ->
            if (gen == curtainGen && once.take()) {
                curtainTimeout?.let { main.removeCallbacks(it) }
                curtainTimeout = null
                log("$pkg: curtain $how")
                then()
            }
        }
        val failed = Curtain.open(ctx, picture, { log(it) }) { how -> go("up ($how)") }
        if (failed != null) {
            go("not opened ($failed) - the add goes on without it")
            return
        }
        val t = Runnable {
            if (gen != curtainGen) return@Runnable
            if (Curtain.isUp) {
                go("no onEnterAnimationComplete within $CURTAIN_WAIT_MS ms - going on without waiting for it")
            } else {
                Curtain.close("it did not come within $CURTAIN_WAIT_MS ms")
                go("did not come within $CURTAIN_WAIT_MS ms - the add goes on without it")
            }
        }
        curtainTimeout = t
        main.postDelayed(t, CURTAIN_WAIT_MS)
    }

    fun closeCurtain(why: String, then: (() -> Unit)? = null) {
        val gen = ++curtainGen
        curtainTimeout?.let { main.removeCallbacks(it) }
        curtainTimeout = null
        curtainCloseCap?.let { main.removeCallbacks(it) }
        curtainCloseCap = null
        if (!Curtain.isOpen) {
            then?.invoke()
            return
        }
        if (then == null && Curtain.isClosing) return
        val once = CurtainPlan.Once()
        Curtain.whenGone { how -> onCurtainGone(how, gen, once, then) }
        if (then != null && Curtain.isOpen) armCurtainCloseCap(gen, once, then)
        Curtain.close(why)
    }

    private fun onCurtainGone(how: String, gen: Int, once: CurtainPlan.Once, then: (() -> Unit)?) {
        log("curtain gone: $how")
        if (then != null && gen == curtainGen && once.take()) {
            curtainCloseCap?.let { main.removeCallbacks(it) }
            curtainCloseCap = null
            main.postDelayed({ if (gen == curtainGen) then() }, CURTAIN_GONE_LEAD_MS)
        }
    }

    private fun armCurtainCloseCap(gen: Int, once: CurtainPlan.Once, then: () -> Unit) {
        val c = Runnable {
            if (gen == curtainGen && once.take()) {
                curtainCloseCap = null
                log(
                    "curtain: no stop/destroy callback within $CURTAIN_CLOSE_MAX_MS ms of close request; continuing"
                )
                then()
            }
        }
        curtainCloseCap = c
        main.postDelayed(c, CURTAIN_CLOSE_MAX_MS)
    }

    // ---- Full-screen move & handoff ----------------------------------------

    fun sendToFullScreen(key: String, foreground: Boolean = false, rowDrop: Boolean = false) {
        if (registry.get(key) == null || core() == null) return
        if (canZoomInFront(key, foreground)) {
            val gen = ++zoomGen
            endGesture("the app is zooming to full screen")
            zoomingToFull = true
            log("$key -> full screen, in front: zooming the panel to the whole screen first")
            val started = zoomToFull { onZoomToFullDone(key, gen) }
            if (started) return
            zoomingToFull = false
            log("zoom to full screen not possible (picture not the screen's shape) - the plain way")
        }
        moveToFullScreen(key, foreground, zoomed = false, rowDrop = rowDrop)
    }

    private fun canZoomInFront(key: String, foreground: Boolean): Boolean {
        val inFrontShowing = foreground && isExpandedShowing()
        val activePanel = inFrontShowing && !isExpandedHiding() && shownKey() == key
        return activePanel && !zoomingToFull && !fullHandoff
    }

    private fun onZoomToFullDone(key: String, gen: Int) {
        if (gen != zoomGen || !zoomingToFull) return
        zoomingToFull = false
        if (shownKey() != key || registry.get(key) == null || !isExpandedShowing()) {
            log("zoom to full screen ended, but $key is no longer shown - closing zoom cleanly")
            if (isExpandedShowing()) {
                clearPickerOpen()
                hideExpandedNow()
                if (isRunning()) showHandlePopped()
            }
            return
        }
        moveToFullScreen(key, foreground = true, zoomed = true)
    }

    private fun moveToFullScreen(key: String, foreground: Boolean, zoomed: Boolean, rowDrop: Boolean = false) {
        val s = registry.get(key) ?: return
        val c = core() ?: return
        log("$key -> full screen${if (foreground) ", in front" else ""}" +
            "${if (zoomed) " (under the full-size panel)" else ""}")
        val wasShown = shownKey() == key
        if (wasShown) {
            endGesture("the app went to full screen")
            parkForMove(key)
        }
        removeFpsLimit(key)
        forgetStall(key)
        registry.remove(key)
        clearShownIfMatches(key)
        val id = c.virtualDisplayIds.remove(key)
        val owner = ExtendService.svc
        moving += s
        if (isExpandedShowing() && foreground && !zoomed) dropCard()
        val hGen = if (zoomed) startFullHandoff() else -1
        val move = Move(id, owner, s, foreground, zoomed, hGen)
        val task = Runnable { runMoveTask(move) }
        move.task = task
        pendingMoves += task
        main.postDelayed(task, if (foreground) 0L else BACKGROUND_MOVE_DELAY_MS)
        updateCount()
        if (!zoomed && isExpandedShowing()) {
            if (foreground) collapse() else afterBackgroundMove(key, wasShown, rowDrop)
        }
    }

    /** One move from the bubble to the main screen, shared by its task and io steps. */
    private class Move(
        val id: Int?,
        val owner: IRootService?,
        val s: BubbleSession,
        val foreground: Boolean,
        val zoomed: Boolean,
        val hGen: Int
    ) {
        val key: String get() = s.pkg
        var task: Runnable? = null
    }

    private fun runMoveTask(move: Move) {
        move.task?.let { pendingMoves.remove(it) }
        val s = move.s
        if (isShutDown()) {
            moving -= s
            stopKeepAlive(s)
            if (move.zoomed) endFullHandoff("the bubble shut down", move.hGen)
            return
        }
        val posted = SystemClock.uptimeMillis()
        val queued = runIo { runMoveIo(move, posted) }
        if (!queued) {
            moving -= s
            stopKeepAlive(s)
            if (move.zoomed) endFullHandoff("the move could not be queued", move.hGen)
        }
    }

    private fun runMoveIo(move: Move, posted: Long) {
        val queueMs = SystemClock.uptimeMillis() - posted
        val id = move.id
        val owner = move.owner
        val s = move.s
        val r = when {
            owner == null || owner !== ExtendService.svc -> "Error: connection changed"
            s.superseded -> releaseOnly(id)
            move.foreground -> moveToFront(move.key, id, s) { why ->
                if (move.zoomed) main.post { endFullHandoff(why, move.hGen) }
            }
            else -> try {
                if (id != null) owner.moveToMainScreenInBackground(move.key, id)
                else owner.moveTaskToBack(move.key)
            } catch (expected: Exception) {
                "Error: ${expected.javaClass.simpleName}: ${expected.message}"
            }
        }
        // A failed Binder call may have left the detached display alive.
        // Plain release moves its task to the phone; never destroy a task.
        val cleanup = cleanupAfterMove(r, move.foreground, id, owner, s)
        postMoveResult(move, queueMs, r, cleanup)
    }

    private fun cleanupAfterMove(
        r: String?,
        foreground: Boolean,
        id: Int?,
        owner: IRootService?,
        s: BubbleSession
    ): String {
        val backgroundId = !foreground && id != null && owner != null
        val sameOwner = backgroundId && owner === ExtendService.svc
        return if (!sameOwner || s.superseded) "" else fallbackRelease(r, id!!, owner!!)
    }

    private fun fallbackRelease(r: String?, id: Int, owner: IRootService): String {
        val failed = r == null || r.startsWith("Error")
        if (!failed) return ""
        return try {
            owner.destroyVirtualDisplay(id)
            "; fallback release requested for display $id"
        } catch (expected: Exception) {
            "; fallback release failed: ${expected.javaClass.simpleName}"
        }
    }

    private fun postMoveResult(move: Move, queueMs: Long, r: String?, cleanup: String) {
        main.post {
            log(
                "${move.key} to the main screen, ${if (move.foreground) "in front" else "in the background"} (queue " +
                    "$queueMs ms): $r$cleanup"
            )
            if (r == null || r.startsWith("Error")) {
                toast("Could not move ${move.s.label} to full screen: $r")
            }
            moving -= move.s
            stopKeepAlive(move.s)
            if (move.zoomed) endFullHandoff("the move finished without an earlier answer", move.hGen)
        }
    }

    private fun startFullHandoff(): Int {
        fullHandoff = true
        val gen = ++handoffGen
        handoffStart = SystemClock.uptimeMillis()
        main.postDelayed({ endFullHandoff("not in front within $HANDOFF_MAX_MS ms", gen) }, HANDOFF_MAX_MS)
        return gen
    }

    fun endFullHandoff(why: String, gen: Int = handoffGen) {
        if (!fullHandoff || gen != handoffGen) return
        fullHandoff = false
        clearPickerOpen()
        val ms = SystemClock.uptimeMillis() - handoffStart
        hideExpandedNow()
        if (isRunning()) showHandlePopped()
        log("full screen: the full-size panel removed $ms ms after the move began ($why)")
    }

    private fun moveToFront(key: String, id: Int?, s: BubbleSession, onInFront: (String) -> Unit = {}): String {
        val svc = ExtendService.svc ?: return "Error: not connected to Shizuku"
        return moveToFrontVia(svc, key, id, s, onInFront)
    }

    private fun moveToFrontVia(
        svc: IRootService,
        key: String,
        id: Int?,
        s: BubbleSession,
        onInFront: (String) -> Unit
    ): String {
        val steps = ArrayList<String>()
        val began = SystemClock.uptimeMillis()
        val viaRecentsDone = if (id != null) tryRecentsFront(svc, key, id, steps) else false
        val result = if (s.superseded) {
            steps += "added to the bubble again meanwhile: not brought forward"
            steps.joinToString("; ")
        } else {
            val start = SystemClock.uptimeMillis()
            val (top, proceed) = waitForMainScreenTop(svc, key, start)
            if (!proceed) {
                steps.joinToString("; ")
            } else {
                completeMoveToFront(FrontMove(svc, key, s, steps, began, onInFront), start, viaRecentsDone, top)
            }
        }
        return result
    }

    private fun tryRecentsFront(svc: IRootService, key: String, id: Int, steps: ArrayList<String>): Boolean {
        val viaRecents = try {
            svc.moveToMainScreenInFront(key, id)
        } catch (expected: Exception) {
            "Error: ${expected.javaClass.simpleName}: ${expected.message}"
        }
        return when (classifyFrontReply(viaRecents)) {
            FrontReply.DONE -> {
                steps += viaRecents!!.removePrefix(ActivityHelper.FRONT_DONE)
                true
            }
            FrontReply.KEEP -> {
                steps += viaRecents!!.removePrefix(ActivityHelper.FRONT_KEEP)
                true
            }
            FrontReply.FALLBACK -> {
                steps += "FRONT_R not done (${viaRecents?.take(RECENTS_ANSWER_CHARS) ?: "no answer"}), old path"
                steps += try {
                    svc.destroyVirtualDisplay(id)
                    "display $id released"
                } catch (expected: Exception) {
                    "releasing display $id failed: ${expected.javaClass.simpleName}: ${expected.message}"
                }
                false
            }
        }
    }

    private fun waitForMainScreenTop(svc: IRootService, key: String, start: Long): Pair<String?, Boolean> {
        var top = topOnMainScreen(svc)
        var cancelled = false
        while (!cancelled && top != key && SystemClock.uptimeMillis() - start < FRONT_WAIT_MS) {
            if (isShutDown()) {
                cancelled = true
            } else {
                try {
                    Thread.sleep(MOVE_SETTLE_MS)
                } catch (_: InterruptedException) {
                    cancelled = true
                }
            }
            if (!cancelled) top = topOnMainScreen(svc)
        }
        val proceed = if (cancelled) false else !isShutDown()
        return top to proceed
    }

    /** The shared pieces of one bubble-to-main-screen front move. */
    private class FrontMove(
        val svc: IRootService,
        val key: String,
        val s: BubbleSession,
        val steps: ArrayList<String>,
        val began: Long,
        val onInFront: (String) -> Unit
    )

    private fun completeMoveToFront(
        front: FrontMove,
        start: Long,
        viaRecentsDone: Boolean,
        top: String?
    ): String {
        val waited = SystemClock.uptimeMillis() - start
        val aborted = decideFront(front, waited, viaRecentsDone, top)
        if (aborted != null) return aborted
        val focus = mainScreenFocus(front.svc)
        front.steps += "focus on the main screen: $focus"
        scheduleRecheck(front.key, front.s, front.svc, front.began)
        return front.steps.joinToString("; ")
    }

    private fun decideFront(
        front: FrontMove,
        waited: Long,
        viaRecentsDone: Boolean,
        top: String?
    ): String? {
        val key = front.key
        val steps = front.steps
        return when {
            top == key -> {
                val what = if (viaRecentsDone) "in front after $waited ms" else "in front by itself after $waited ms"
                steps += what
                front.onInFront(what)
                null
            }
            front.s.superseded -> {
                steps += "added to the bubble again meanwhile: not brought forward"
                steps.joinToString("; ")
            }
            userLeftAt >= front.began -> {
                steps += "not in front after $waited ms, but the user went home/to recents meanwhile: " +
                    "not brought forward"
                front.onInFront("the user left")
                steps.joinToString("; ")
            }
            else -> {
                val order = mainScreenOrder(front.svc, key)
                val (ok, first) = launchOnMainScreen(front.svc, key)
                if (!ok) {
                    "Error: not in front after $waited ms (front: $top; main screen top first: $order) and the " +
                        "launch failed: $first; ${steps.joinToString("; ")}"
                } else {
                    steps += "not in front after $waited ms (front: $top; main screen top first: $order), " +
                        "brought forward: $first"
                    front.onInFront("brought forward after $waited ms")
                    null
                }
            }
        }
    }

    private fun scheduleRecheck(key: String, s: BubbleSession, svc: IRootService, began: Long) {
        // Posted before the move's completion callback removes s from moving.
        main.post { if (!isShutDown() && !s.superseded && s in moving) rechecking += s }
        main.postDelayed({
            if (skipRecheck(s, key)) {
                rechecking.remove(s)
                return@postDelayed
            }
            val queued = runIo {
                try {
                    recheckFront(svc, s, key, began)
                } finally {
                    main.post { rechecking.remove(s) }
                }
            }
            if (!queued) rechecking.remove(s)
        }, FRONT_RECHECK_MS)
    }

    private fun skipRecheck(s: BubbleSession, key: String): Boolean {
        if (s !in rechecking || isShutDown()) return true
        return s.superseded || registry.contains(key)
    }

    private fun recheckFront(original: IRootService, s: BubbleSession, key: String, began: Long) {
        fun userLeft() = userLeftAt >= began
        fun stale() = ExtendService.svc !== original || isShutDown() || s.superseded
        if (stale()) return
        val nowTop = topOnMainScreen(original)
        val note = when (classifyRecheck(nowTop, key, s.superseded, userLeft())) {
            RecheckVerdict.STILL_IN_FRONT -> "still in front after $FRONT_RECHECK_MS ms"
            RecheckVerdict.UNKNOWN -> "front unknown after $FRONT_RECHECK_MS ms"
            RecheckVerdict.SUPERSEDED -> "added to the bubble again within $FRONT_RECHECK_MS ms: not brought forward " +
                "again"
            RecheckVerdict.USER_LEFT -> "the user went home/to recents within $FRONT_RECHECK_MS ms (front: $nowTop): " +
                "not brought forward again"
            RecheckVerdict.RELAUNCH -> {
                if (stale() || userLeft()) return
                val (ok, first) = launchOnMainScreen(original, key)
                "pushed behind $nowTop within $FRONT_RECHECK_MS ms, " +
                    if (ok) "brought forward again: $first" else "bringing it forward again failed: $first"
            }
        }
        main.post { log("$key main-screen recheck: $note") }
    }

    /**
     * The app was added to the bubble again before its move to full screen began: it
     * has already left [id] for its new display, so [id] goes in DESTROY mode. A plain
     * release would let SystemUI pull the app off its new display to the main screen.
     */
    private fun releaseOnly(id: Int?): String {
        val what = "added to the bubble again before the move began"
        if (id == null) return "$what; no display to release"
        return "$what; old display $id only: ${LeftDisplayRelease.release(ExtendService.svc, id)}"
    }

    private fun mainScreenFocus(svc: IRootService): String {
        val dump = try {
            svc.executeCommand("/system/bin/dumpsys window displays")
        } catch (expected: Exception) {
            return "unavailable (${expected.javaClass.simpleName})"
        }
        return describeWindowDump(dump)
    }

    private fun describeWindowDump(dump: String?): String {
        if (dump == null || dump.startsWith("Error")) return "unavailable (${dump?.take(ERROR_CHARS)})"
        return MainScreenFocus.describe(dump, Display.DEFAULT_DISPLAY)
    }

    fun topOnMainScreen(svc: IRootService): String? = try {
        svc.getTopAppOnDisplay(Display.DEFAULT_DISPLAY)
    } catch (_: Exception) {
        null
    }

    private fun mainScreenOrder(svc: IRootService, key: String): String {
        val dump = try {
            svc.executeCommand("/system/bin/dumpsys activity activities")
        } catch (expected: Exception) {
            return "unavailable (${expected.javaClass.simpleName})"
        }
        return describeActivityDump(dump, key)
    }

    private fun describeActivityDump(dump: String?, key: String): String {
        if (dump == null || dump.startsWith("Error")) return "unavailable (${dump?.take(ERROR_CHARS)})"
        val top = MainScreenOrder.rootTasks(dump, Display.DEFAULT_DISPLAY, max = 5).joinToString(", ").ifEmpty {
            "no tasks found"
        }
        val at = MainScreenOrder.positionOf(dump, Display.DEFAULT_DISPLAY, key)
        return "$top; the app ${if (at != null) "is $at" else "is not on the main screen"}"
    }

    private fun launchOnMainScreen(svc: IRootService, key: String): Pair<Boolean, String> {
        val r = try {
            svc.launchAppOnDisplay(key, Display.DEFAULT_DISPLAY)
        } catch (expected: Exception) {
            "Error: ${expected.javaClass.simpleName}: ${expected.message}"
        }
        return (
            r?.startsWith("Launched") == true
        ) to r?.lineSequence()?.firstOrNull().orEmpty().take(LAUNCH_ANSWER_CHARS)
    }

    internal enum class FrontReply { DONE, KEEP, FALLBACK }
    internal enum class RecheckVerdict { STILL_IN_FRONT, UNKNOWN, SUPERSEDED, USER_LEFT, RELAUNCH }

    companion object {
        const val FRONT_WAIT_MS = 500L
        const val FRONT_RECHECK_MS = 800L
        const val HANDOFF_MAX_MS = 1200L
        const val CURTAIN_WAIT_MS = 600L
        const val CURTAIN_GONE_LEAD_MS = 50L
        const val CURTAIN_CLOSE_MAX_MS = 600L

        internal fun classifyFrontReply(reply: String?): FrontReply = when {
            reply?.startsWith(ActivityHelper.FRONT_DONE) == true -> FrontReply.DONE
            reply?.startsWith(ActivityHelper.FRONT_KEEP) == true -> FrontReply.KEEP
            else -> FrontReply.FALLBACK
        }

        internal fun classifyRecheck(
            top: String?,
            key: String,
            superseded: Boolean,
            userLeft: Boolean
        ): RecheckVerdict = when {
            top == key -> RecheckVerdict.STILL_IN_FRONT
            top == null -> RecheckVerdict.UNKNOWN
            superseded -> RecheckVerdict.SUPERSEDED
            userLeft -> RecheckVerdict.USER_LEFT
            else -> RecheckVerdict.RELAUNCH
        }
    }
}

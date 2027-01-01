package dev.grumb13.hinter.services

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Process
import android.util.Log
import android.view.MotionEvent
import android.view.Surface
import dev.grumb13.hinter.lib.ActivityHelper
import dev.grumb13.hinter.lib.DisplayHelper
import dev.grumb13.hinter.lib.OrientationEventFilter
import dev.grumb13.hinter.lib.PackageManagerHelper
import dev.grumb13.hinter.lib.RecentsExclusion
import dev.grumb13.hinter.lib.StaleRootProcessCleanup
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

private const val READ_BUFFER_BYTES = 1024
private const val READER_JOIN_MS = 1000L
private const val REFUSAL_CHARS = 120
private const val SNAPSHOT_ERROR_CHARS = 200


class RootService() : IRootService.Stub() {
    var context: Context? = null

    init {
        Log.i("RootService", "Service started! PID=${android.os.Process.myPid()} UID=${android.os.Process.myUid()}")
        // 1.7.0: HinterApplication never runs in this process, so the hidden-API exemption
        // the engine's reflection relies on (display cutout, input, groups, task moves,
        // Recents, VirtualDevice) was missing here; today it works only because the shell
        // uid is not enforced. Before any engine class loads. A failure changes nothing.
        try {
            val ok = org.lsposed.hiddenapibypass.HiddenApiBypass.addHiddenApiExemptions("")
            Log.i("RootService", "hidden API exemption: ${if (ok) "set" else "refused"}")
        } catch (expected: Throwable) {
            Log.w("RootService", "hidden API exemption failed: ${expected.javaClass.simpleName}: ${expected.message}")
        }
    }

    constructor(context: Context) : this() {
        this.context = context
    }

    private fun requireCtx(): Context =
        context ?: error("RootService context not initialized")


    override fun executeCommand(cmd: String?): String? = when {
        cmd.isNullOrBlank() -> ""
        else -> {
            // Review F5: this process runs as the shell user, so only the app's own
            // command shapes run (CommandPolicy); anything else is refused and logged.
            val why = CommandPolicy.refusal(cmd)
            if (why != null) {
                Log.w(TAG, "executeCommand refused ($why)")
                "Error: $why"
            } else {
                val out = runCommand(cmd)
                cleanupTracker.noteCommand(CommandPolicy.tokenize(cmd), out)
                out
            }
        }
    }

    /** Runs [cmd] without the CommandPolicy check: for this process's own fixed commands only. */
    private fun runCommand(cmd: String): String {
        var process: java.lang.Process? = null
        return try {
            val p = Runtime.getRuntime().exec(cmd)
            process = p
            try {
                p.outputStream.close()
            } catch (_: Exception) {
            }
            val out = StringBuffer()
            val readFailed = java.util.concurrent.atomic.AtomicBoolean()
            val outThread = startOutReader(p, out, readFailed)
            // Drain stderr concurrently so commands writing lots of stderr never deadlock the pipe,
            // while keeping stdout output identical to before.
            val errorPrefix = StringBuffer()
            val errThread = startErrDrain(p, errorPrefix)
            val finished = p.waitFor(COMMAND_TIMEOUT_SEC, TimeUnit.SECONDS)
            if (!finished) {
                p.destroyForcibly()
                try { p.inputStream.close() } catch (_: Exception) {}
                try { p.errorStream.close() } catch (_: Exception) {}
            }
            outThread.join(READER_JOIN_MS)
            errThread.join(READER_JOIN_MS)
            finishCommand(
                if (finished) p.exitValue() else null,
                CommandIo(out, errorPrefix, readFailed), outThread, errThread
            )
        } catch (expected: Exception) {
            "Error: " + expected.message
        } finally {
            process?.let { p ->
                try { p.inputStream.close() } catch (_: Exception) {}
                try { p.errorStream.close() } catch (_: Exception) {}
                try { p.outputStream.close() } catch (_: Exception) {}
                if (p.isAlive) p.destroyForcibly()
            }
        }
    }

    private class CommandIo(
        val out: StringBuffer, val errorPrefix: StringBuffer,
        val readFailed: java.util.concurrent.atomic.AtomicBoolean
    )

    private fun finishCommand(
        status: Int?, io: CommandIo, outThread: Thread, errThread: Thread
    ): String {
        return commandOutcome(status, if (status == 0) io.out.toString() else "${io.out} ${io.errorPrefix}",
            !outThread.isAlive && !errThread.isAlive && !io.readFailed.get())
    }

    private fun startOutReader(
        p: java.lang.Process, out: StringBuffer, readFailed: java.util.concurrent.atomic.AtomicBoolean
    ): Thread = Thread({
        try {
            BufferedReader(InputStreamReader(p.inputStream)).use { r ->
                var line: String?
                while (r.readLine().also { line = it } != null) {
                    out.append(line).append('\n')
                }
            }
        } catch (_: Exception) {
            readFailed.set(true)
        }
    }, "rootsvc-stdout-read").apply {
        isDaemon = true
        start()
    }

    private fun startErrDrain(p: java.lang.Process, errorPrefix: StringBuffer): Thread = Thread({
        try {
            p.errorStream.use { es ->
                val buf = ByteArray(READ_BUFFER_BYTES)
                while (true) {
                    val n = es.read(buf)
                    if (n < 0) break
                    // Only recognize known refusal categories. Never log raw stderr.
                    if (errorPrefix.length < READ_BUFFER_BYTES) {
                        errorPrefix.append(String(buf, 0, n, Charsets.UTF_8))
                    }
                }
            }
        } catch (_: Exception) {
        }
    }, "rootsvc-stderr-drain").apply {
        isDaemon = true
        start()
    }

    override fun launchAppOnDisplay(packageName: String, displayId: Int): String =
        launchAppOnDisplayNow(packageName, displayId).also { recentsSoon(RECENTS_AFTER_LAUNCH_MS) }

    private fun launchAppOnDisplayNow(packageName: String, displayId: Int): String {
        val ctx = requireCtx()
        val cmpNm = ActivityHelper.getLauncherActivityComponentName(ctx, packageName)
        return if (cmpNm == null) {
            "Error: No launcher activity found for package $packageName"
        } else {
            // An app that already runs elsewhere (usually in the background of the
            // main screen) is moved over first, while it is hidden: launching it
            // directly makes Android show it in front of the main screen for a
            // moment before moving it (a visible flash). If the move is refused,
            // the launch below works exactly as before.
            val running = ActivityHelper.hasTask(ctx, packageName)
            // v1.4.8 (ADD_R): a running app comes in the way Recents brings it,
            // with no animation: the move below made Android lay its grey Recents
            // background over the whole screen for half a second. Lab4: visible
            // apps too (from full screen). Lab5: a visible app first gets the
            // ordinary app under it brought forward quietly (UNDER_R), or that app
            // surfaced with the grey. Cold starts and anything refused take the
            // path below.
            val quietly = try {
                ActivityHelper.moveRunningTaskToDisplay(ctx, packageName, displayId)
            } catch (expected: Throwable) {
                ActivityHelper.MoveIn(false, "ADD_R failed: ${expected.javaClass.simpleName}: ${expected.message}")
            }
            if (quietly != null && quietly.done) {
                "Launched on display $displayId (${quietly.log}; no new launch)"
            } else {
                launchAfterQuiet(AppLaunch(ctx, packageName, displayId, cmpNm, running, quietly))
            }
        }
    }

    /** One app launch after the quiet path did not finish: where, which component, and what came before. */
    private class AppLaunch(
        val ctx: Context, val packageName: String, val displayId: Int,
        val cmpNm: ComponentName, val running: Boolean, val quietly: ActivityHelper.MoveIn?
    )

    private fun launchAfterQuiet(launch: AppLaunch): String {
        val ctx = launch.ctx
        val packageName = launch.packageName
        val displayId = launch.displayId
        val cmpNm = launch.cmpNm
        val running = launch.running
        val quietly = launch.quietly
        val moved = try {
            ActivityHelper.moveExistingTaskToDisplay(ctx, packageName, displayId)
        } catch (expected: Throwable) {
            "existing task not moved: ${expected.javaClass.simpleName}: ${expected.message}"
        }
        // v1.4.7: the move already brings the app to the top of the display,
        // resumed and focused. A launch on top of it played Android's "open
        // app" animation (a zoom in the panel) and sent the app a new intent.
        if (moved != null && moved.startsWith("moved") && ActivityHelper.isTopOnDisplay(ctx, packageName, displayId)) {
            return "Launched on display $displayId (${listOfNotNull(quietly?.log, moved).joinToString("; ")}; on top " +
                "already, no new launch)"
        }
        // An app that already runs comes forward without the "open app"
        // animation; a cold start looks as before (its splash screen stays).
        val quiet = if (running) ActivityHelper.quietLaunchOptions(ctx, displayId) else null
        var r = ActivityHelper.launchActivityOnDisplayID(cmpNm, displayId, options = quiet)
        var how: String? = if (quiet != null) "no animation" else null
        if (quiet != null && !r.startsWith("Launched")) {
            val refused = r.lineSequence().firstOrNull()?.take(REFUSAL_CHARS)
            r = ActivityHelper.launchActivityOnDisplayID(cmpNm, displayId)
            how = "animated (no animation refused: $refused)"
        }
        val notes = listOfNotNull(quietly?.log, moved, how)
        return if (notes.isEmpty()) r else "$r (${notes.joinToString("; ")})"
    }

    override fun moveToMainScreenInBackground(packageName: String, displayId: Int): String =
        moveToMainScreenInBackgroundNow(packageName, displayId).also { recentsSoon(RECENTS_AFTER_MOVE_MS) }

    private fun moveToMainScreenInBackgroundNow(packageName: String, displayId: Int): String {
        return try {
            // What the user sees on the main screen now goes back in front once
            // Android has put the app there (it lands in front of everything).
            val ctx = requireCtx()
            val front = ActivityHelper.frontTaskOnMainScreen(ctx, packageName)
            // Move the app over ourselves and switch back in the same instant,
            // then release the (now empty) display. When that cannot be done in
            // full, release first and park as before.
            val behind = try {
                ActivityHelper.moveToMainScreenBehind(ctx, packageName, displayId, front)
            } catch (expected: Throwable) {
                ActivityHelper.MoveBehind(false, "PARK_B failed: ${expected.javaClass.simpleName}: ${expected.message}")
            }
            finishMoveBehind(ctx, packageName, displayId, front, behind)
        } catch (expected: Exception) {
            "Error: ${expected.javaClass.simpleName}: ${expected.message}"
        }
    }

    private fun finishMoveBehind(
        ctx: Context, packageName: String, displayId: Int, front: Int?, behind: ActivityHelper.MoveBehind
    ): String {
        return if (!behind.done) {
            destroyDisplayAndUnwatch(displayId)
            "${behind.log}; old path: ${ActivityHelper.parkWhenOnMainScreen(ctx, packageName, front)}"
        } else {
            // v1.4.7: the display is empty now. Release it without SystemUI's
            // disconnect handling too (as the front path does), so no queued
            // display transition is left for the user's next action.
            val mode = releaseMode(ctx, displayId)
            if (!mode.safe) {
                "${behind.log}; ${mode.log}; display $displayId kept so nothing on it is closed"
            } else {
                destroyDisplayAndUnwatch(displayId)
                "${behind.log}; ${mode.log}"
            }
        }
    }

    private fun destroyDisplayAndUnwatch(displayId: Int) {
        try {
            DisplayHelper.destroyVirtualDisplay(displayId)
        } finally {
            unregisterOrientationWatch(displayId)
        }
    }

    override fun moveToMainScreenInFront(packageName: String, displayId: Int): String =
        moveToMainScreenInFrontNow(packageName, displayId).also { recentsSoon(RECENTS_AFTER_MOVE_MS) }

    private fun moveToMainScreenInFrontNow(packageName: String, displayId: Int): String {
        return try {
            // The app goes to the front of the main screen the way Recents does
            // it; only then is the (now empty) display released, so Android's
            // display-disconnect handling has nothing left to put at the bottom.
            val ctx = requireCtx()
            val front = try {
                ActivityHelper.moveToMainScreenInFront(ctx, packageName, displayId)
            } catch (expected: Throwable) {
                ActivityHelper.MoveFront(false, "FRONT_R failed: ${expected.javaClass.simpleName}: ${expected.message}")
            }
            finishMoveFront(ctx, displayId, front)
        } catch (expected: Exception) {
            "Error: ${expected.javaClass.simpleName}: ${expected.message}"
        }
    }

    private fun finishMoveFront(ctx: Context, displayId: Int, front: ActivityHelper.MoveFront): String {
        return if (!front.done) {
            front.log
        } else {
            // v1.4.6: release the empty display without SystemUI's disconnect
            // handling, which could still put the app at the bottom. v1.4.7:
            // never release it when that would close what is still on it.
            val mode = releaseMode(ctx, displayId)
            if (!mode.safe) {
                "${ActivityHelper.FRONT_KEEP}${front.log}; ${mode.log}; display $displayId kept so nothing on " +
                    "it is closed"
            } else {
                destroyDisplayAndUnwatch(displayId)
                "${ActivityHelper.FRONT_DONE}${front.log}; ${mode.log}; display $displayId released"
            }
        }
    }

    override fun releaseEmptyDisplay(displayId: Int): String =
        releaseEmptyDisplayNow(displayId).also { recentsSoon(RECENTS_AFTER_MOVE_MS) }

    private fun releaseEmptyDisplayNow(displayId: Int): String {
        return try {
            // Lab 8b: a plain release runs SystemUI's display-disconnect
            // handling, which moves every task its (possibly stale) list still
            // places on this display to the BOTTOM of the main screen - the app
            // that just moved to its new display included (lab8 log 12/12
            // 14:22). DESTROY mode skips that handling, as on the full-screen
            // path since v1.4.6; it is only set when nothing but a launcher is
            // left on the display.
            val mode = releaseMode(requireCtx(), displayId)
            if (!mode.safe) return "KEEP ${mode.log}; display $displayId kept so nothing on it is closed"
            try {
                DisplayHelper.destroyVirtualDisplay(displayId)
            } finally {
                unregisterOrientationWatch(displayId)
            }
            "DONE ${mode.log}; display $displayId released"
        } catch (expected: Exception) {
            "Error: ${expected.javaClass.simpleName}: ${expected.message}"
        }
    }

    override fun snapshotOfFront(packageName: String): android.os.Bundle {
        val out = android.os.Bundle()
        val snap = try {
            ActivityHelper.snapshotOfFront(requireCtx(), packageName)
        } catch (expected: Throwable) {
            ActivityHelper.Snapshot(
                null, "SNAP failed: ${expected.javaClass.simpleName}: ${expected.message}".take(SNAPSHOT_ERROR_CHARS)
            )
        }
        snap.buffer?.let { out.putParcelable("buffer", it) }
        out.putString("log", snap.log)
        out.putInt("colorSpace", snap.colorSpaceId)
        out.putInt("rotation", snap.rotation)
        return out
    }

    /** ActivityHelper.setDestroyOnRelease that never throws (an unexpected error leaves the mode alone). */
    private fun releaseMode(ctx: android.content.Context, displayId: Int): ActivityHelper.ReleaseMode = try {
        ActivityHelper.setDestroyOnRelease(ctx, displayId)
    } catch (expected: Throwable) {
        ActivityHelper.ReleaseMode(true, "release mode unchanged (${expected.javaClass.simpleName})")
    }

    override fun describeDisplayWindows(displayId: Int): String {
        val created = (DisplayHelper.creationReport(displayId)?.let { "$it | " } ?: "") +
            "${RecentsExclusion.lastLog} | "
        return try {
            created + ActivityHelper.describeDisplayWindows(displayId)
        } catch (expected: Exception) {
            // Keep the creation report (VD_CUTOUT, ownFocus) even when the
            // window listing fails.
            "${created}Error: ${expected.javaClass.simpleName}: ${expected.message}"
        }
    }

    override fun hideTransientBars(displayId: Int): String = try {
        ActivityHelper.hideTransientBars(displayId)
        "ok"
    } catch (expected: Exception) {
        val cause = (expected as? java.lang.reflect.InvocationTargetException)?.targetException ?: expected
        "Error: ${cause.javaClass.simpleName}: ${cause.message}"
    }

    override fun grantPermissions(perms: List<String>): String {
        val ctx = requireCtx()
        return PackageManagerHelper.grantPermissions(
            ctx.packageName, perms, ctx.packageManager
        )
    }

    override fun moveTaskToBack(packageName: String): String {
        return try {
            ActivityHelper.movePackageTaskToBack(requireCtx(), packageName)
        } catch (expected: Exception) {
            "Error: ${expected.message}"
        }
    }

    override fun exitTasks(packageName: String): String {
        try {
            // A task hidden from Recents is invisible to removePackageTask's lookup
            // (getRecentTasks): give it back first, or Close leaves the app running.
            val recents = RecentsExclusion.giveBack(requireCtx(), packageName)
            ActivityHelper.removePackageTask(requireCtx(), packageName)
            recentsSoon(RECENTS_AFTER_MOVE_MS)
            return "success ($recents)"
        } catch (expected: Exception) {
            return "Error: ${expected.message}"
        }
    }

    override fun dispatchKey(keyCode: Int, action: Int, displayID: Int, metaState: Int): String {
        return try {
            DisplayHelper.injectKeyEventToDisplay(displayID, action, keyCode, metaState)
            "success"
        } catch (expected: Exception) {
            expected.stackTraceToString()
        }
    }

    override fun dispatch(event: MotionEvent, displayID: Int): String {
        return try {
            DisplayHelper.injectMotionEvent(event, displayID)
        } catch (expected: Exception) {
            "error: ${expected.javaClass.simpleName}: ${expected.message}"
        }
    }

    override fun dispatchChecked(event: MotionEvent, displayID: Int, waitForResult: Boolean): String {
        return try {
            DisplayHelper.injectMotionEvent(event, displayID, waitForResult)
        } catch (expected: Exception) {
            "error: ${expected.javaClass.simpleName}: ${expected.message}"
        }
    }

    @SuppressLint("WrongConstant")
    override fun createVirtualDisplay(name: String, width: Int, height: Int, dpi: Int, surface: Surface): Int {
        return DisplayHelper.createVirtualDisplay(name, width, height, dpi, surface)
    }

    override fun resizeVirtualDisplay(displayId: Int, width: Int, height: Int, dpi: Int) {
        DisplayHelper.resizeVirtualDisplay(displayId, width, height, dpi)
    }

    override fun updateVirtualDisplaySurface(displayId: Int, surface: Surface) {
        DisplayHelper.updateVirtualDisplaySurface(displayId, surface)
    }

    override fun destroyVirtualDisplay(displayId: Int) {
        try {
            DisplayHelper.destroyVirtualDisplay(displayId)
        } finally {
            unregisterOrientationWatch(displayId)
            recentsSoon(RECENTS_AFTER_MOVE_MS)
        }
    }

    override fun destroyAllVirtualDisplays(): Int {
        return DisplayHelper.destroyAllVirtualDisplays().also {
            stopAllOrientationWatches()
            recentsSoon(RECENTS_AFTER_MOVE_MS)
        }
    }

    override fun cleanupStaleRootProcesses(): String {
        return try {
            StaleRootProcessCleanup.terminateStaleSiblings(context?.packageName)
        } catch (expected: Exception) {
            "Error: ${expected.javaClass.simpleName}: ${expected.message}"
        }
    }

    override fun rehomeTaskDisplay(packageName: String, oldId: Int, newId: Int): Int = try {
        ActivityHelper.rehomeTaskDisplay(requireCtx(), packageName, oldId, newId)
    } catch (_: Exception) {
        -1
    }

    override fun getTopAppOnDisplay(displayId: Int): String? {
        val top = topAppOnDisplayNow(displayId)
        // An app that opened another app (or a new task) inside the bubble:
        // Recents is synced only when the top app of a display changes.
        val key = top.orEmpty()
        if (lastTopByDisplay.put(displayId, key) != key) recentsSoon(RECENTS_NOW_MS)
        return top
    }

    private fun topAppOnDisplayNow(displayId: Int): String? {
        context?.let { ctx ->
            val res = ActivityHelper.topAppOnDisplayResult(ctx, displayId)
            if (res.readable) return res.pkg
        }
        return parseTopAppOnDisplay(runCommand("dumpsys activity activities"), displayId)
    }

    // ---- Recents (RecentsExclusion) -------------------------------------------
    // Apps in a bubble stay out of the main screen's Recents (Samsung lists
    // every display there). Synced after each move in or out, again after the
    // delays (tasks settle asynchronously, a cold start takes a while), and when
    // a display's top app changes: no polling of its own.

    private val lastTopByDisplay = java.util.concurrent.ConcurrentHashMap<Int, String>()

    private fun recentsSoon(delaysMs: LongArray) {
        val ctx = context ?: return
        for (d in delaysMs) {
            try {
                watchdog.schedule(
                    {
                        val active = DisplayHelper.activeDisplayIds()
                        // Released bubble displays never come back (ids are not
                        // reused); the main screen's entry stays.
                        lastTopByDisplay.keys.removeIf { it != 0 && it !in active }
                        RecentsExclusion.sync(ctx, active)
                    },
                    d, TimeUnit.MILLISECONDS,
                )
            } catch (_: Exception) {
            }
        }
    }

    override fun updateVirtualDisplaySurfaceChecked(displayId: Int, surface: Surface): Boolean =
        DisplayHelper.updateVirtualDisplaySurface(displayId, surface)

    // ---- client watchdog (review F2) -----------------------------------------
    // This process is a Shizuku daemon: it outlives the app. When the app's
    // process dies without stopping the bubble (force-stop, crash), its wake
    // locks, 30 fps caps and virtual displays would stay until the next start.

    private val cleanupTracker = ClientCleanupTracker()
    private val watchdogLock = ClientCleanupGate()
    private var client: IBinder? = null
    private var clientDeath: IBinder.DeathRecipient? = null
    private var pendingCleanup: ScheduledFuture<*>? = null
    private var lastCleanupReport = ""
    private val watchdog = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "rootsvc-watchdog").apply { isDaemon = true }
    }

    override fun registerClient(token: IBinder): String {
        synchronized(watchdogLock) {
            // A dead replacement must not cancel cleanup of the previous client.
            val death = IBinder.DeathRecipient { onClientDied(token) }
            token.linkToDeath(death, 0)
            watchdogLock.next()
            pendingCleanup?.cancel(false)
            pendingCleanup = null
            val old = client
            val oldDeath = clientDeath
            if (old != null && oldDeath != null) {
                try { old.unlinkToDeath(oldDeath, 0) } catch (_: Exception) {}
            }
            client = token
            clientDeath = death
            val report = lastCleanupReport
            lastCleanupReport = ""
            return report
        }
    }

    private fun onClientDied(token: IBinder) {
        synchronized(watchdogLock) {
            if (token !== client) return
            client = null
            clientDeath = null
            // A restarted app registers again within the grace period and then
            // does its own start-up cleanup; only a gone app is cleaned up here.
            val generation = watchdogLock.next()
            pendingCleanup = try {
                watchdog.schedule({
                    watchdogLock.ifCurrent(generation) { cleanupAfterClientDeath() }
                }, CLIENT_GRACE_SEC, TimeUnit.SECONDS)
            } catch (_: Exception) {
                null
            }
        }
        Log.w(TAG, "the app process died; cleanup in ${CLIENT_GRACE_SEC} s unless it registers again")
    }

    // Called with watchdogLock held until all old resources have been released.
    private fun cleanupAfterClientDeath() {
        if (client != null) return
        pendingCleanup = null
        val cleanup = cleanupTracker.cleanup(CLEANUP_ATTEMPTS, ::runCommand)
        // Plain release (not DESTROY): Android moves the apps to the main screen
        // instead of closing them.
        val displays = try {
            DisplayHelper.destroyAllVirtualDisplays()
        } catch (expected: Throwable) {
            Log.w(TAG, "watchdog: releasing the displays failed", expected)
            -1
        }
        cleanupTracker.clear()
        stopAllOrientationWatches()
        recentsSoon(RECENTS_AFTER_MOVE_MS)
        val report = "the app stopped without turning the bubble off; ${CLIENT_GRACE_SEC} s later this undid " +
            "${cleanup.commands} wake lock / fps cap " +
                "command(s)${if (cleanup.failed > 0) " (${cleanup.failed} failed)" else ""} " +
            "and released ${if (displays < 0) "no" else displays} virtual display(s) (their apps moved to the main " +
                "screen)"
        Log.w(TAG, "watchdog: $report")
        lastCleanupReport = report
    }

    // ---- Beta3: task orientation events -------------------------------------
    // One hidden ITaskStackListener for the whole service (see
    // ActivityHelper.TaskOrientationWatcher), fanned out per watched display.
    // Nothing polls: the framework reports requested orientation changes. A
    // task that is not on a watched display is ignored. Every failure path
    // (no task read, missing framework API, dead callback) fails closed.

    private class OrientationWatch(
        val displayId: Int,
        val listener: IOrientationListener,
        val binder: IBinder,
        val death: IBinder.DeathRecipient
    ) {
        @Volatile var lastTopActivity: String? = null
    }

    private val orientationLock = Any()
    private val orientationWatchers = HashMap<Int, OrientationWatch>()
    private val orientationWatcher = ActivityHelper.TaskOrientationWatcher()
    private var orientationThread: HandlerThread? = null
    private var orientationHandler: Handler? = null
    private var stackCheckRunnable: Runnable? = null

    private fun ensureOrientationHandlerLocked(): Handler? {
        orientationHandler?.let { return it }
        return try {
            val thread = HandlerThread("rootsvc-orientation", Process.THREAD_PRIORITY_BACKGROUND)
            thread.start()
            val handler = Handler(thread.looper)
            orientationThread = thread
            orientationHandler = handler
            stackCheckRunnable = Runnable { deliverTopActivities() }
            handler
        } catch (expected: Throwable) {
            Log.w(TAG, "orientation handler unavailable: ${expected.javaClass.simpleName}: ${expected.message}")
            null
        }
    }

    private fun stopOrientationThreadIfIdleLocked() {
        if (orientationWatchers.isNotEmpty()) return
        orientationHandler?.removeCallbacksAndMessages(null)
        orientationHandler = null
        stackCheckRunnable = null
        orientationThread?.quitSafely()
        orientationThread = null
    }

    /** Event-driven, coalesced: a burst of stack changes reads the top activity once. */
    private fun scheduleTopActivityCheck() {
        val h = synchronized(orientationLock) { orientationHandler } ?: return
        val r = synchronized(orientationLock) { stackCheckRunnable } ?: return
        try {
            h.removeCallbacks(r)
            h.post(r)
        } catch (_: Throwable) {
        }
    }

    override fun watchOrientation(displayId: Int, listener: IOrientationListener?): Boolean = when {
        listener == null -> unregisterOrientationWatch(displayId)
        displayId < 0 || context == null -> false
        else -> synchronized(orientationLock) { registerOrientationWatchLocked(displayId, listener) }
    }

    private class PreparedListener(val binder: IBinder, val death: IBinder.DeathRecipient)

    private fun registerOrientationWatchLocked(displayId: Int, listener: IOrientationListener): Boolean {
        val prepared = prepareOrientationListenerLocked(displayId, listener) ?: return false
        return installPreparedWatchLocked(displayId, listener, prepared)
    }

    private fun prepareOrientationListenerLocked(
        displayId: Int, listener: IOrientationListener
    ): PreparedListener? {
        val handler = ensureOrientationHandlerLocked()
        val binder = if (handler == null) {
            null
        } else {
            try {
                listener.asBinder()
            } catch (_: Throwable) {
                null
            }
        }
        if (handler == null || binder == null || !binder.isBinderAlive) {
            if (handler != null) stopOrientationThreadIfIdleLocked()
            return null
        }
        val death = IBinder.DeathRecipient {
            handler.post { removeOrientationWatchIfSame(displayId, binder) }
        }
        return try {
            binder.linkToDeath(death, 0)
            PreparedListener(binder, death)
        } catch (_: Throwable) {
            stopOrientationThreadIfIdleLocked()
            null
        }
    }

    private fun installPreparedWatchLocked(
        displayId: Int, listener: IOrientationListener, prepared: PreparedListener
    ): Boolean {
        val binder = prepared.binder
        val death = prepared.death
        val replacing = orientationWatchers.containsKey(displayId)
        if (!replacing && orientationWatchers.isEmpty() &&
            !startOrientationWatcherLocked(displayId, binder, death)
        ) {
            return false
        }
        val old = orientationWatchers.put(displayId, OrientationWatch(displayId, listener, binder, death))
        if (old != null) {
            try { old.binder.unlinkToDeath(old.death, 0) } catch (_: Throwable) {}
        }
        Log.i(TAG, "orientation watch ${if (replacing) "replaced" else "started"} for display $displayId")
        // Establish the initial top activity (not a poll; one read per new watch).
        scheduleTopActivityCheck()
        return true
    }

    private fun startOrientationWatcherLocked(
        displayId: Int, binder: IBinder, death: IBinder.DeathRecipient
    ): Boolean {
        val started = try {
            orientationWatcher.start(
                onChange = { taskId, orientation ->
                    val h = synchronized(orientationLock) { orientationHandler }
                    h?.post { deliverOrientationEvent(taskId, orientation) }
                },
                onStackChanged = { scheduleTopActivityCheck() }
            )
        } catch (_: Throwable) {
            false
        }
        if (!started) {
            try { binder.unlinkToDeath(death, 0) } catch (_: Throwable) {}
            stopOrientationThreadIfIdleLocked()
            Log.w(TAG, "orientation watch refused for display $displayId")
        }
        return started
    }

    /** Null-listener path: removes the watch for [displayId]; safe to call twice. */
    private fun unregisterOrientationWatch(displayId: Int): Boolean {
        synchronized(orientationLock) {
            val old = orientationWatchers.remove(displayId)
            if (old != null) {
                try { old.binder.unlinkToDeath(old.death, 0) } catch (_: Throwable) {}
            }
            if (orientationWatchers.isEmpty()) {
                try { orientationWatcher.stop() } catch (_: Throwable) {}
                stopOrientationThreadIfIdleLocked()
            }
            Log.i(
                TAG, "orientation watch removed for display $displayId (${if (old != null) "was active" else "none"})"
            )
            return true
        }
    }

    private fun removeOrientationWatchIfSame(displayId: Int, binder: IBinder) {
        synchronized(orientationLock) {
            val current = orientationWatchers[displayId] ?: return
            if (current.binder !== binder) return
            orientationWatchers.remove(displayId)
            try { current.binder.unlinkToDeath(current.death, 0) } catch (_: Throwable) {}
            if (orientationWatchers.isEmpty()) {
                try { orientationWatcher.stop() } catch (_: Throwable) {}
                stopOrientationThreadIfIdleLocked()
            }
            Log.i(TAG, "orientation watch removed for display $displayId (callback gone)")
        }
    }

    private fun stopAllOrientationWatches() {
        synchronized(orientationLock) {
            for (watch in orientationWatchers.values) {
                try { watch.binder.unlinkToDeath(watch.death, 0) } catch (_: Throwable) {}
            }
            orientationWatchers.clear()
            try { orientationWatcher.stop() } catch (_: Throwable) {}
            stopOrientationThreadIfIdleLocked()
        }
    }

    private fun deliverOrientationEvent(taskId: Int, orientation: Int) {
        val ctx = context
        val tasks = if (ctx == null) null else ActivityHelper.taskDisplays(ctx)
        if (ctx == null || tasks == null) return
        val target = orientationTarget(taskId, tasks) ?: return
        val (displayId, watch) = target
        try {
            watch.listener.onOrientation(displayId, orientation)
        } catch (expected: Throwable) {
            Log.w(TAG, "orientation callback for display $displayId failed: ${expected.javaClass.simpleName}")
            removeOrientationWatchIfSame(displayId, watch.binder)
        }
    }

    private fun orientationTarget(taskId: Int, tasks: List<Pair<Int, Int>>): Pair<Int, OrientationWatch>? {
        val watched = synchronized(orientationLock) {
            if (orientationWatchers.isEmpty()) null else orientationWatchers.keys.toSet()
        }
        val displayId = watched?.let { OrientationEventFilter.targetDisplay(taskId, tasks, it) } ?: return null
        return synchronized(orientationLock) { orientationWatchers[displayId] }?.let { displayId to it }
    }

    /**
     * Beta4: on an event-driven stack change, read the watched display's top
     * activity and notify only when it changed. No polling; the stack callback
     * is coalesced on [orientationHandler]. A missing/unreadable top fails closed.
     */
    private fun deliverTopActivities() {
        val ctx = context ?: return
        val displays = synchronized(orientationLock) {
            if (orientationWatchers.isEmpty()) null else orientationWatchers.keys.toList()
        } ?: return
        for (displayId in displays) {
            deliverTopActivity(ctx, displayId)
        }
    }

    private fun deliverTopActivity(ctx: Context, displayId: Int) {
        val top = ActivityHelper.topActivityOnDisplayResult(ctx, displayId)
        val pkg = top.packageName
        val activity = top.activityName
        if (!top.readable || pkg == null || activity == null) return
        val key = "$pkg/$activity"
        val watch = synchronized(orientationLock) { orientationWatchers[displayId] }
        if (watch == null || watch.lastTopActivity == key) return
        watch.lastTopActivity = key
        try {
            watch.listener.onTopActivity(displayId, pkg, activity)
        } catch (expected: Throwable) {
            Log.w(TAG, "top-activity callback for display $displayId failed: ${expected.javaClass.simpleName}")
            removeOrientationWatchIfSame(displayId, watch.binder)
        }
    }

    companion object {
        private const val TAG = "RootService"
        private const val COMMAND_TIMEOUT_SEC = 30L
        /** How long a dead app gets to come back before the watchdog cleans up after it. */
        private const val CLIENT_GRACE_SEC = 10L
        /** Cleanup commands are retried this many times in total before giving up. */
        private const val CLEANUP_ATTEMPTS = 2
        private val RECENTS_NOW_MS = longArrayOf(0L)
        private val RECENTS_AFTER_LAUNCH_MS = longArrayOf(0L, 400L, 1_500L, 4_000L)
        private val RECENTS_AFTER_MOVE_MS = longArrayOf(0L, 500L, 2_000L)
        private val DISPLAY_REGEX = Regex("Display #(\\d+)")
        private val RESUMED_PKG_REGEX = Regex("u\\d+ ([a-zA-Z0-9._]+)/")

        internal fun parseTopAppOnDisplay(dumpsysOutput: String?, displayId: Int): String? {
            if (dumpsysOutput == null) return null
            return findTopAppPackage(dumpsysOutput, displayId)
        }

        private fun findTopAppPackage(dumpsysOutput: String, displayId: Int): String? {
            var currentDisplay = -1
            for (line in dumpsysOutput.lineSequence()) {
                val dispMatch = DISPLAY_REGEX.find(line)
                if (dispMatch != null) {
                    currentDisplay = dispMatch.groupValues[1].toIntOrNull() ?: -1
                }
                if (currentDisplay == displayId &&
                    (line.contains("mResumedActivity:") || line.contains("topResumedActivity="))
                ) {
                    val pkgMatch = RESUMED_PKG_REGEX.find(line)
                    if (pkgMatch != null) {
                        return pkgMatch.groupValues[1]
                    }
                }
            }
            return null
        }
    }
}

/** Registration and cleanup share this monitor; stale scheduled jobs are harmless. */
internal class ClientCleanupGate {
    private var generation = 0L

    @Synchronized fun next(): Long = ++generation

    @Synchronized fun ifCurrent(expected: Long, cleanup: () -> Unit) {
        if (generation == expected) cleanup()
    }
}

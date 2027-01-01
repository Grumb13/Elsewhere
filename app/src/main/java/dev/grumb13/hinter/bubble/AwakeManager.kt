package dev.grumb13.hinter.bubble

import android.content.Context
import android.os.Handler
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import dev.grumb13.hinter.Prefs
import dev.grumb13.hinter.R
import dev.grumb13.hinter.lib.AwakeDisplayName
import dev.grumb13.hinter.lib.ImageReaderConsumer
import dev.grumb13.hinter.lib.MediaCore
import dev.grumb13.hinter.lib.VirtualDeviceDisplays
import dev.grumb13.hinter.services.ExtendService
import dev.grumb13.hinter.services.IRootService
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executor

private const val POLL_MS = 80L
private const val WINDOW_LOG_DELAY_MS = 2500L

/**
 * Owns per-app anti-sleep state: display wake-locks, silent status-bar
 * notifications, and display rehoming (moving an app between a regular and an
 * `ALWAYS_UNLOCKED` virtual display).
 */
internal class AwakeManager(
    private val ctx: Context,
    private val main: Handler,
    private val prefs: Prefs,
    private val registry: SessionRegistry<BubbleSession>,
    private val wakeIo: Executor,
    private val runIo: (() -> Unit) -> Boolean,
    private val shellOrNull: (String) -> String?,
    private val core: () -> MediaCore?,
    private val isShutDown: () -> Boolean,
    private val shownKey: () -> String?,
    private val hideSystemDecors: (String) -> Boolean,
    /** Beta5: a video app's display must not copy the phone's camera cutout (survives anti-sleep rehome). */
    private val dropCutout: (String) -> Boolean,
    private val homePackages: () -> Set<String>,
    private val endGesture: (String) -> Unit,
    private val coverContent: () -> Unit,
    private val parkForRehome: (String) -> Unit,
    private val setAwakeSwitch: (Boolean, Boolean) -> Unit,
    private val reshowIfVisible: (BubbleSession) -> Unit,
    private val refreshRings: () -> Unit,
    private val onDisplayRehomed: (oldId: Int, newId: Int, key: String) -> Unit,
    private val logWindowsOn: (key: String, id: Int) -> Unit,
    private val relaunchOnDisplay: (BubbleSession, Int) -> Unit,
    private val log: (String) -> Unit
) {
    private val awakeHeld: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    private val awakeNotifier = AwakeNotifier(ctx.applicationContext)
    private val lastRecoveryAt = HashMap<String, Long>()
    private val recordLock = Any()

    /** Android counts every start of the phone; display ids begin again then. */
    private fun currentBootId(): String? = try {
        Settings.Global.getInt(ctx.contentResolver, Settings.Global.BOOT_COUNT, -1).takeIf { it >= 0 }?.toString()
    } catch (expected: RuntimeException) {
        log("anti-sleep: boot count unavailable (${expected.javaClass.simpleName})")
        null
    }

    /** Records that our instance holds (or is about to take) [id], so a crash leaves a trustworthy trail. */
    private fun recordAwake(id: Int) {
        val boot = currentBootId() ?: return
        synchronized(recordLock) {
            val rec = AwakeLocks.parseRecord(prefs.awakeLockRecord)?.takeIf { it.bootId == boot }
            prefs.awakeLockRecord = AwakeLocks.record(boot, rec?.displays.orEmpty() + id)
        }
    }

    private fun unrecordAwake(id: Int) {
        synchronized(recordLock) {
            val rec = AwakeLocks.parseRecord(prefs.awakeLockRecord) ?: return
            val ids = rec.displays - id
            prefs.awakeLockRecord = if (ids.isEmpty()) null else AwakeLocks.record(rec.bootId, ids)
        }
    }

    var rehoming: String? = null
        private set
    private var rehomeGen = 0

    /**
     * 1.6.9: this phone keeps the bubble's displays in the phone screen's power group
     * (Samsung One UI, the emulator). A wake lock there would keep the phone screen on,
     * so anti-sleep cannot work: the moon is grey and a tap explains why instead of
     * moving the app to a new display that would only switch back.
     * Later in 1.6.9: set only when the moon's OWN display lands in group 0, i.e. when even the
     * VirtualDevice display (VirtualDeviceDisplays, own group) could not be made.
     */
    @Volatile var sharesPhoneGroup = false
        private set

    /** 1.6.9: the group Android gave a bubble display; true when it newly shows the phone's group. */
    fun noteDisplayGroup(groupId: Int?): Boolean {
        if (sharesPhoneGroup || !AwakeLocks.sharesPhoneGroup(groupId)) return false
        sharesPhoneGroup = true
        log(
            "anti-sleep is not possible on this phone: its bubble displays share the phone screen's power (group 0), " +
                "so they sleep with the screen - the moon is greyed out"
        )
        return true
    }

    private fun explainNoAwake() {
        main.post {
            Toast.makeText(ctx.applicationContext, ctx.getString(R.string.awake_not_possible), Toast.LENGTH_LONG).show()
        }
    }

    fun isRehoming(pkg: String): Boolean = rehoming == pkg

    fun anyAwake(): Boolean = awakeHeld.isNotEmpty()

    fun onDisplayRemoved(displayId: Int) {
        if (displayId in awakeHeld) syncAwake("display $displayId was released")
    }

    /** Clears dead wake-lock/rehome state and ongoing notifications when the root process dies. */
    fun onEngineLost() {
        // Shell locks can survive the engine. Keep their ids for reconnect/teardown.
        lastRecoveryAt.clear()
        rehoming = null
        rehomeGen++
        awakeNotifier.cancelAll()
    }

    fun forgetRecovery(pkg: String) {
        lastRecoveryAt.remove(pkg)
    }

    fun clearRecoveryHistory() {
        lastRecoveryAt.clear()
    }

    /**
     * Moves [s]'s app to a fresh virtual display (preserving its current
     * anti-sleep state) when the panel drew nothing despite the display already
     * being ON (e.g. a Unity/EGL surface-swap stall). Rate-limited per package
     * by [RECOVERY_COOLDOWN_MS] so genuinely hung apps still expose Restart.
     */
    fun recoverDisplay(s: BubbleSession): Boolean {
        val key = s.pkg
        if (!canRecover(s, key)) return false
        val now = SystemClock.uptimeMillis()
        val allowed = shouldAttemptRecovery(lastRecoveryAt[key], now)
        if (!allowed) log("$key drew nothing while display is ON - auto-recovery skipped (cooldown)")
        if (allowed) {
            lastRecoveryAt[key] = now
            rehome(s, awake = prefs.isAwake(key), isRecovery = true)
        }
        return allowed
    }

    private fun canRecover(s: BubbleSession, key: String): Boolean {
        if (isShutDown() || rehoming != null) return false
        return registry.get(key) === s && core()?.virtualDisplayIds?.get(key) != null
    }

    /** Toggles anti-sleep for [s] and moves it to a display with/without ALWAYS_UNLOCKED. */
    fun toggleAwake(s: BubbleSession) {
        val key = s.pkg
        if (rehoming != null) {
            log("anti-sleep switch ignored - $rehoming is still moving to its new display")
            return
        }
        val on = !prefs.isAwake(key)
        if (on && sharesPhoneGroup) {
            log(
                "anti-sleep not turned on for $key: this phone's bubble displays share the phone screen's power " +
                    "(group 0)"
            )
            setAwakeSwitch(false, true)
            explainNoAwake()
            return
        }
        prefs.setAwake(key, on)
        setAwakeSwitch(on, true)
        log("anti-sleep turned ${if (on) "on" else "off"} for $key")
        refreshRings()
        rehome(s, on)
    }

    /**
     * Holds a wake lock on the display of every app with anti-sleep (never on
     * the phone's own group), lets go of the others, and shows a notification
     * for each app that is really kept awake. Runs the commands on [wakeIo].
     */
    fun syncAwake(why: String) {
        if (isShutDown()) return
        val ids = core()?.virtualDisplayIds ?: return
        val wanted = registry.ordered().filter { prefs.isAwake(it.pkg) }
            .mapNotNull { s -> ids[s.pkg]?.let { it to s.pkg } }.toMap()
        // Always queue the reconciliation: a previous acquire may still be in flight.
        if (wanted.isEmpty()) awakeNotifier.cancelAll()
        try {
            wakeIo.execute { reconcileAwake(wanted, ids, why) }
        } catch (_: Exception) {
            // Executor already shut down (service stopping).
        }
    }

    private fun reconcileAwake(wanted: Map<Int, String>, ids: Map<String, Int>, why: String) {
        val (take, drop) = AwakeLocks.plan(wanted.keys, awakeHeld.toSet())
        val lines = ArrayList<String>()
        val unsafeDisplays = mutableMapOf<String, Int>()
        releaseDropped(drop, lines)
        if (take.isNotEmpty()) {
            val dump = shellOrNull("/system/bin/dumpsys display")
            if (dump == null) {
                lines += "skipped for displays $take: dumpsys display unavailable (transient Shizuku/IPC drop)"
            } else {
                val pass = AcquirePass(wanted, ids, dump, lines, unsafeDisplays)
                take.forEach { id -> acquireOne(id, pass) }
            }
        }
        val keptAwake = awakeHeld.mapNotNull { wanted[it] }.toSet()
        main.post { postAwakeSync(wanted, lines, unsafeDisplays, keptAwake, why) }
    }

    private fun releaseDropped(drop: Collection<Int>, lines: ArrayList<String>) {
        drop.forEach { id ->
            val out = shellOrNull(AwakeLocks.release(id))
            // 1.7.0: only an answer that shows the lock counts; an "Error: ..." kept
            // the lock held while it was dropped from tracking (battery).
            if (AwakeLocks.releaseConfirmed(out)) {
                awakeHeld.remove(id)
                unrecordAwake(id)
                lines += "released on display $id: ${AwakeLocks.oneLine(out)}"
            } else {
                lines += "release FAILED on display $id " +
                    "(${if (out == null) "no Shizuku" else AwakeLocks.oneLine(out)}) - keeping tracked, " +
                    "tried again at the next look"
            }
        }
    }

    /** Shared state of one wake-lock acquire pass over all wanted displays. */
    private class AcquirePass(
        val wanted: Map<Int, String>,
        val ids: Map<String, Int>,
        val dump: String,
        val lines: ArrayList<String>,
        val unsafeDisplays: MutableMap<String, Int>
    )

    private fun acquireOne(id: Int, pass: AcquirePass) {
        val pkg = pass.wanted[id]
        // Teardown may have started while this task waited: its
        // release pass has already snapshotted awakeHeld.
        if (isShutDown()) {
            pass.lines += "not taken on display $id ($pkg): the bubble is shutting down"
            return
        }
        acquireWhenOpen(id, pkg, pass)
    }

    private fun acquireWhenOpen(
        id: Int,
        pkg: String?,
        pass: AcquirePass
    ) {
        // 1.7.0: the app's own view of the display as a second source.
        val group = DisplayDiag.display(pass.dump, id)?.groupId ?: VirtualDeviceDisplays.groupOf(id)
        when {
            group == null ->
                // Unreadable is not the phone's group: keep the user's choice,
                // take no lock, look again at the next sync.
                pass.lines += "not taken yet on display $id ($pkg): its group could not be read - trying " +
                    "again at the next look"
            !AwakeLocks.safeGroup(group) -> noteUnsafeDisplay(id, pkg, group, pass.lines, pass.unsafeDisplays)
            pkg == null || pass.ids[pkg] != id || isShutDown() -> Unit
            else -> holdLock(id, pkg, group, pass.lines)
        }
    }

    private fun noteUnsafeDisplay(
        id: Int,
        pkg: String?,
        group: Int,
        lines: ArrayList<String>,
        unsafeDisplays: MutableMap<String, Int>
    ) {
        if (AwakeLocks.sharesPhoneGroup(group)) {
            main.post { if (noteDisplayGroup(group)) explainNoAwake() }
        }
        if (pkg != null) unsafeDisplays[pkg] = id
        lines += "NOT taken on display $id ($pkg): group ${group ?: "unknown"} - it could " +
            "keep the phone screen on"
    }

    private fun holdLock(id: Int, pkg: String, group: Int, lines: ArrayList<String>) {
        // Before the command, and kept until a confirmed release: a lost answer may still mean a
        // held lock.
        recordAwake(id)
        val out = shellOrNull(AwakeLocks.acquire(id))
        if (out == null) {
            lines += "acquire skipped (no Shizuku) on display $id ($pkg, group $group)"
        } else {
            val ok = AwakeLocks.answered(out)
            if (ok) awakeHeld.add(id)
            else lines += "acquire not confirmed for $pkg; keeping the choice for the next sync"
            lines += "${if (ok) "held" else "FAILED"} on display $id ($pkg, group $group): " +
                "${AwakeLocks.oneLine(out)}"
            if (ok && isShutDown() && AwakeLocks.releaseConfirmed(shellOrNull(AwakeLocks.release(id)))) {
                // Shut down while the acquire ran: let go at once.
                awakeHeld.remove(id)
                unrecordAwake(id)
                lines += "released again on display $id: the bubble shut down meanwhile"
            }
        }
    }

    private fun postAwakeSync(
        wanted: Map<Int, String>,
        lines: ArrayList<String>,
        unsafeDisplays: Map<String, Int>,
        keptAwake: Set<String>,
        why: String
    ) {
        lines.forEach { log("anti-sleep wake lock $it ($why)") }
        if (isShutDown()) return
        if (unsafeDisplays.isNotEmpty()) {
            unsafeDisplays.forEach { (pkg, id) ->
                if (core()?.virtualDisplayIds?.get(pkg) != id) return@forEach
                prefs.setAwake(pkg, false)
                if (shownKey() == pkg) setAwakeSwitch(false, true)
            }
            refreshRings()
        }
        val sessions = registry.ordered().filter { s ->
            s.pkg in keptAwake && prefs.isAwake(s.pkg) &&
                core()?.virtualDisplayIds?.get(s.pkg)?.let { wanted[it] } == s.pkg
        }
        if (sessions.isNotEmpty() && !awakeNotifier.allowed) {
            log(
                "anti-sleep: notifications are off for this app - nothing shows in the status bar or the " +
                    "island"
            )
        }
        awakeNotifier.sync(sessions)
    }

    /** At start: wake locks a crash left behind on bubble displays this run does not know. */
    fun releaseLeftoverAwake() {
        try {
            wakeIo.execute {
                val out = shellOrNull(AwakeLocks.LIST)
                if (!AwakeLocks.listed(out)) return@execute // keep the record for the next start
                val boot = currentBootId() ?: return@execute // cannot establish ownership; preserve the journal
                val rec = AwakeLocks.parseRecord(prefs.awakeLockRecord)
                val known = core()?.virtualDisplayIds?.values?.toSet().orEmpty()
                val left = AwakeLocks.leftovers(
                    rec, boot, AwakeLocks.held(out), known + awakeHeld
                )
                val failed = AwakeLocks.releaseLeftovers(left, known, shellOrNull)
                awakeHeld.addAll(failed)
                synchronized(recordLock) {
                    val keep = awakeHeld.toSet()
                    prefs.awakeLockRecord = if (keep.isNotEmpty()) AwakeLocks.record(boot, keep) else null
                }
                val released = left - failed.toSet()
                if (released.isNotEmpty()) {
                    main.post { log("anti-sleep: released wake locks left behind on displays $released") }
                }
                if (failed.isNotEmpty()) {
                    main.post { log("anti-sleep: release unconfirmed for displays $failed; retrying on sync") }
                }
            }
        } catch (_: Exception) {
        }
        syncAwake("the bubble started")
    }

    /**
     * Lets go of every wake lock now, on the calling thread (service teardown).
     * With [sweep] (background threads only) it also releases our recorded locks
     * that `set-wakelock list` still shows, so a lock taken by a task that raced the
     * teardown is not left behind until the next start.
     */
    fun releaseAllAwake(why: String, sweep: Boolean = false) {
        val listed = if (!sweep) emptyList() else AwakeLocks.leftovers(
            AwakeLocks.parseRecord(prefs.awakeLockRecord), currentBootId(),
            AwakeLocks.held(shellOrNull(AwakeLocks.LIST)), emptySet()
        )
        val held = (awakeHeld.toList() + listed).distinct()
        val released = ArrayList<Int>()
        val failed = ArrayList<Int>()
        held.forEach { id ->
            val out = shellOrNull(AwakeLocks.release(id))
            // 1.7.0: an "Error: ..." answer is no release (see syncAwake).
            if (AwakeLocks.releaseConfirmed(out)) {
                awakeHeld.remove(id)
                unrecordAwake(id)
                released += id
            } else {
                failed += id
            }
        }
        awakeNotifier.cancelAll()
        if (released.isNotEmpty()) log("anti-sleep wake locks released on displays $released ($why)")
        if (failed.isNotEmpty()) {
            log("anti-sleep wake lock release failed on displays $failed ($why) - released at the next start")
        }
    }

    private fun revertAwakeChoice(s: BubbleSession, targetAwake: Boolean, reshow: Boolean) {
        val key = s.pkg
        prefs.setAwake(key, !targetAwake)
        if (shownKey() == key) setAwakeSwitch(!targetAwake, true)
        if (reshow) reshowIfVisible(s)
        refreshRings()
    }

    /**
     * Moves [s]'s app to a new display made with ([awake]) or without the
     * lock flag: park it, create the new display into a fresh keep-alive
     * reader, move the app's task there, release the emptied old display and
     * show the app again.
     */
    private fun rehome(s: BubbleSession, awake: Boolean, isRecovery: Boolean = false) {
        val key = s.pkg
        val oldId = core()?.virtualDisplayIds?.get(key)
        if (oldId == null) {
            if (!isRecovery) revertAwakeChoice(s, awake, reshow = false)
            return
        }
        val r2 = try {
            ImageReaderConsumer(s.spec.width, s.spec.height, key)
        } catch (expected: Exception) {
            log(
                "${if (isRecovery) "display recovery" else "anti-sleep"} for $key not applied: no keep-alive reader " +
                    "(${expected.javaClass.simpleName})"
            )
            if (!isRecovery) revertAwakeChoice(s, awake, reshow = false)
            return
        }
        rehoming = key
        val gen = ++rehomeGen
        val t0 = SystemClock.uptimeMillis()
        endGesture("the app moves to a new display")
        if (shownKey() == key) coverContent()
        parkForRehome(key)
        val name = AwakeDisplayName.of(key, awake, hideSystemDecors(key), dropCutout(key))
        val rehome = Rehome(s, awake, isRecovery, oldId, gen, t0)
        val display = RehomeDisplay(name, r2)
        val queued = runIo { runRehomeIo(rehome, display) }
        if (!queued) {
            if (gen == rehomeGen) rehoming = null
            r2.stop()
            if (isRecovery) reshowIfVisible(s) else revertAwakeChoice(s, awake, reshow = true)
        }
    }

    /** The stable inputs of one anti-sleep or recovery rehome attempt. */
    private class Rehome(
        val s: BubbleSession,
        val awake: Boolean,
        val isRecovery: Boolean,
        val oldId: Int,
        val gen: Int,
        val t0: Long
    ) {
        val key: String get() = s.pkg
    }

    /** The new display's name and the keep-alive reader made for it. */
    private class RehomeDisplay(val name: String, val r2: ImageReaderConsumer)

    private fun runRehomeIo(rehome: Rehome, display: RehomeDisplay) {
        val svc = ExtendService.svc
        val move = RehomeMove()
        moveToNewDisplay(svc, rehome, display, move)
        val newId = move.newId
        if (isShutDown()) {
            destroyNewDisplay(svc, newId)
            display.r2.stop()
            main.post { if (rehoming == rehome.key) rehoming = null }
            return
        }
        val taskDisplay = rehomedTaskDisplay(svc, rehome.key, rehome.oldId, move)
        move.ok = acceptMove(rehome.key, move.top, move.oldTop, newId, taskDisplay)
        val release = if (move.ok) releaseLeftDisplay(svc, rehome.oldId) else {
            destroyNewDisplay(svc, newId)
            null
        }
        move.detail = "move: ${move.moved ?: "-"}; top there: ${move.top ?: "-"}; " +
            "old display top: ${move.oldTop ?: "-"}; task display: $taskDisplay" +
            (release?.let { "; old display: $it" } ?: "")
        main.post {
            finishRehome(rehome, display, move)
        }
    }

    /** How far a move to a new display got; kept up to date so a failure still tells what was seen. */
    private class RehomeMove {
        var newId = -1
        var moved: String? = null
        var top: String? = null
        var oldTop: String? = null
        var ok = false
        var detail = ""
    }

    private fun moveToNewDisplay(
        svc: IRootService?, rehome: Rehome, display: RehomeDisplay, move: RehomeMove
    ) {
        try {
            val s = rehome.s
            move.newId = svc?.createVirtualDisplay(
                display.name, s.spec.width, s.spec.height, s.spec.densityDpi, display.r2.surface
            ) ?: -1
            if (move.newId != -1) {
                move.moved = svc?.launchAppOnDisplay(s.pkg, move.newId)
                waitForApp(svc, s.pkg, move)
                move.oldTop = svc?.getTopAppOnDisplay(rehome.oldId)
            }
        } catch (expected: Exception) {
            move.moved = "${move.moved ?: ""} ${expected.javaClass.simpleName}: ${expected.message}".trim()
        }
    }

    /** Waits until [key] is on top of the new display, the time is up or the wait is interrupted. */
    private fun waitForApp(svc: IRootService?, key: String, move: RehomeMove) {
        val until = SystemClock.uptimeMillis() + REHOME_WAIT_MS
        var settled = false
        while (!settled && !isShutDown()) {
            move.top = svc?.getTopAppOnDisplay(move.newId)
            settled = move.top == key || SystemClock.uptimeMillis() > until || !pausePoll()
        }
    }

    /** False when the pause was interrupted. */
    private fun pausePoll(): Boolean = try {
        Thread.sleep(POLL_MS)
        true
    } catch (_: InterruptedException) {
        false
    }

    private fun rehomedTaskDisplay(svc: IRootService?, key: String, oldId: Int, move: RehomeMove): Int {
        if (move.newId <= 0 || move.top == key || move.oldTop == key) return -1
        return try { svc?.rehomeTaskDisplay(key, oldId, move.newId) ?: -1 } catch (_: Exception) { -1 }
    }

    private fun destroyNewDisplay(svc: IRootService?, newId: Int) {
        if (newId == -1) return
        try { svc?.destroyVirtualDisplay(newId) } catch (_: Exception) {}
    }

    private fun finishRehome(rehome: Rehome, display: RehomeDisplay, move: RehomeMove) {
        if (rehome.gen == rehomeGen) rehoming = null
        if (isShutDown() || rehome.gen != rehomeGen) {
            abandonStaleRehome(move.newId, move.ok, display.r2)
            return
        }
        val key = rehome.key
        val ms = SystemClock.uptimeMillis() - rehome.t0
        val c = core()
        when {
            registry.get(key) !== rehome.s || c == null ->
                // Closed or sent away meanwhile.
                dropLeftRehome(key, move.newId, move.ok, display.r2, rehome.isRecovery)
            !move.ok -> revertFailedRehome(rehome, display, move, ms)
            else -> completeRehome(rehome, display, move, ms, c)
        }
    }

    private fun abandonStaleRehome(newId: Int, ok: Boolean, r2: ImageReaderConsumer) {
        if (ok) {
            val svc = ExtendService.svc
            if (svc != null) startRehomeCleanup(svc, newId)
            r2.stop()
        } else {
            r2.stop()
        }
    }

    private fun startRehomeCleanup(svc: IRootService, newId: Int) {
        Thread({
            try { svc.destroyVirtualDisplay(newId) } catch (_: Exception) {}
        }, "awake-rehome-cleanup").apply {
            isDaemon = true
            start()
        }
    }

    private fun dropLeftRehome(
        key: String, newId: Int, ok: Boolean, r2: ImageReaderConsumer, isRecovery: Boolean
    ) {
        if (ok) runIo { try { ExtendService.svc?.destroyVirtualDisplay(newId) } catch (_: Exception) {} }
        r2.stop()
        log(
            "${if (isRecovery) "display recovery" else "anti-sleep"} move of $key dropped - it left the bubble " +
                "meanwhile"
        )
    }

    private fun revertFailedRehome(
        rehome: Rehome, display: RehomeDisplay, move: RehomeMove, ms: Long
    ) {
        val label = if (rehome.isRecovery) "display recovery" else "anti-sleep ${if (rehome.awake) "on" else "off"}"
        display.r2.stop()
        log("$label for ${rehome.key} not confirmed - reverting to display ${rehome.oldId} " +
            "($ms ms; new display ${move.newId}; ${move.detail})")
        if (rehome.isRecovery) reshowIfVisible(rehome.s)
        else revertAwakeChoice(rehome.s, rehome.awake, reshow = true)
    }

    private fun completeRehome(
        rehome: Rehome, display: RehomeDisplay, move: RehomeMove, ms: Long, c: MediaCore
    ) {
        val s = rehome.s
        val key = rehome.key
        val newId = move.newId
        val label = if (rehome.isRecovery) "display recovery" else "anti-sleep ${if (rehome.awake) "on" else "off"}"
        c.virtualDisplayIds[key] = newId
        onDisplayRehomed(rehome.oldId, newId, key)
        val r1 = s.keepAlive
        s.keepAlive = display.r2
        if (r1 !== display.r2) r1?.stop()
        log("$label for $key: display ${rehome.oldId} -> $newId " +
            "(${if (rehome.awake) "lock flag asked" else "no lock flag"}) in $ms ms; ${move.detail}")
        main.postDelayed(
            { if (core()?.virtualDisplayIds?.get(key) == newId) logWindowsOn(key, newId) }, WINDOW_LOG_DELAY_MS
        )
        syncAwake(if (rehome.isRecovery) "display recovered for $key" else "anti-sleep switched for $key")
        reshowIfVisible(s)
        refreshRings()
        checkStillOn(s, newId, SystemClock.uptimeMillis(), isRecovery = rehome.isRecovery)
    }

    /** Releases display [id], which an app has just left (anti-sleep), in DESTROY mode. */
    private fun releaseLeftDisplay(svc: IRootService?, id: Int): String =
        LeftDisplayRelease.release(svc, id)

    /**
     * Lab 8b: verifies that [s]'s app stayed on top of its new display [id]
     * at each delay in [checksMs], relaunching it if a home launcher appeared.
     */
    private fun checkStillOn(
        s: BubbleSession,
        id: Int,
        t0: Long,
        step: Int = 0,
        isRecovery: Boolean = false
    ) {
        val checksMs = REHOME_CHECKS_MS
        if (step >= checksMs.size) return
        val at = checksMs[step]
        val delay = (t0 + at - SystemClock.uptimeMillis()).coerceAtLeast(0L)
        main.postDelayed({
            if (registry.get(s.pkg) !== s || core()?.virtualDisplayIds?.get(s.pkg) != id || rehoming == s.pkg) {
                return@postDelayed
            }
            val homes = homePackages()
            runIo {
                val top = try {
                    ExtendService.svc?.getTopAppOnDisplay(id)
                } catch (_: Exception) {
                    null
                }
                main.post {
                    if (registry.get(s.pkg) !== s || core()?.virtualDisplayIds?.get(s.pkg) != id) return@post
                    val why = if (isRecovery) "display recovery" else "the anti-sleep switch"
                    val what = "${s.pkg} on display $id $at ms after $why"
                    when (classifyTopAfterRehome(top, s.pkg, ctx.packageName, homes)) {
                        TopCheck.ON_TOP ->
                            if (step == checksMs.size - 1) log("$what: still on top")
                            else checkStillOn(s, id, t0, step + 1, isRecovery = isRecovery)
                        TopCheck.NONE -> log("$what: nothing is resumed there")
                        TopCheck.LEFT_TO_HOME -> {
                            log("$what: it left (the display shows $top) - bringing it back")
                            relaunchOnDisplay(s, id)
                        }
                        TopCheck.OTHER_APP -> log("$what: $top is on top - left as it is")
                    }
                }
            }
        }, delay)
    }

    internal enum class TopCheck { ON_TOP, NONE, LEFT_TO_HOME, OTHER_APP }

    companion object {
        const val REHOME_WAIT_MS = 1200L
        const val RECOVERY_COOLDOWN_MS = 15_000L
        val REHOME_CHECKS_MS = longArrayOf(600L, 2000L)

        internal fun acceptMove(pkg: String, top: String?, oldTop: String?, newId: Int, taskDisplay: Int): Boolean =
            newId > 0 && (top == pkg || (oldTop != pkg && taskDisplay == newId))

        internal fun shouldAttemptRecovery(
            lastAtMs: Long?,
            nowMs: Long,
            cooldownMs: Long = RECOVERY_COOLDOWN_MS
        ): Boolean = lastAtMs == null || (nowMs - lastAtMs) >= cooldownMs

        internal fun isExplicitReleaseAnswer(reply: String?): Boolean =
            LeftDisplayRelease.isExplicitAnswer(reply)

        internal fun classifyTopAfterRehome(
            top: String?,
            pkg: String,
            ownPkg: String,
            homes: Set<String>
        ): TopCheck = when {
            top == pkg -> TopCheck.ON_TOP
            top == null -> TopCheck.NONE
            top in homes || top == ownPkg -> TopCheck.LEFT_TO_HOME
            else -> TopCheck.OTHER_APP
        }
    }
}

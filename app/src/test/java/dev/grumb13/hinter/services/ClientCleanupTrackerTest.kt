package dev.grumb13.hinter.services

import dev.grumb13.hinter.bubble.AwakeLocks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClientCleanupTrackerTest {
    @Test fun failedCapCannotLendItsObservationToAnotherWrite() {
        val t = ClientCleanupTracker()
        val game = "/system/bin/cmd game"
        t.run("$game list-modes $pkg", "current mode: battery")
        t.run("$game set --fps 30 $pkg", "Error: refused")
        t.run("$game set --fps 60 $pkg", "")
        assertTrue(t.cleanupCommands().isEmpty())
    }

    @Test fun laterModeBlocksPendingWatchdogReset() {
        val t = ClientCleanupTracker()
        val game = "/system/bin/cmd game"
        t.run("$game list-modes $pkg", "current mode: battery")
        t.run("$game set --fps 30 $pkg", "")
        t.run("$game mode battery $pkg", "")
        val writes = mutableListOf<String>()
        t.cleanup(2) { c -> if (" list-modes " in c) "current mode: performance" else { writes.add(c); "" } }
        assertTrue(writes.toString(), writes.isEmpty())
    }

    @Test fun newerExternalChoicesAreNotOverwrittenOnDeath() {
        val tracker = ClientCleanupTracker()
        val game = "/system/bin/cmd game"
        val audio = "/system/bin/cmd appops"
        tracker.run("$game list-modes $pkg", "current mode: battery")
        tracker.run("$game set --fps 30 $pkg", "")
        tracker.run("$audio get $pkg PLAY_AUDIO", "PLAY_AUDIO: allow")
        tracker.run("$audio set $pkg PLAY_AUDIO ignore", "")
        val writes = mutableListOf<String>()
        tracker.cleanup(2) { c -> when {
            " list-modes " in c -> "current mode: performance"
            " get " in c -> "PLAY_AUDIO: foreground"
            else -> { writes.add(c); "" }
        } }
        assertTrue(writes.toString(), writes.isEmpty())
    }

    @Test
    fun aPreviousDeathCannotConsumeTheNewClientsGracePeriod() {
        val gate = ClientCleanupGate()
        val old = gate.next()
        gate.next() // reconnect
        val current = gate.next() // the new client also died
        var cleanups = 0
        gate.ifCurrent(old) { cleanups++ }
        assertEquals(0, cleanups)
        gate.ifCurrent(current) { cleanups++ }
        assertEquals(1, cleanups)
    }

    @Test
    fun registrationCannotFinishInTheMiddleOfCleanup() {
        val gate = ClientCleanupGate()
        val generation = gate.next()
        val entered = java.util.concurrent.CountDownLatch(1)
        val done = java.util.concurrent.CountDownLatch(1)
        gate.ifCurrent(generation) {
            kotlin.concurrent.thread(isDaemon = true) {
                entered.countDown()
                gate.next()
                done.countDown()
            }
            assertTrue(entered.await(2, java.util.concurrent.TimeUnit.SECONDS))
            assertTrue(!done.await(100, java.util.concurrent.TimeUnit.MILLISECONDS))
        }
        assertTrue(done.await(2, java.util.concurrent.TimeUnit.SECONDS))
    }

    private val pkg = "com.example.game"
    private val held = "Display 7, wakelock type: SCREEN_BRIGHT_WAKE_LOCK: WakeLock{1a2b held=true, refCount=1}"

    private fun ClientCleanupTracker.run(cmd: String, out: String?) = noteCommand(CommandPolicy.tokenize(cmd), out)

    @Test
    fun lostMutationRepliesStillNeedUndoAfterClientDeath() {
        for (error in listOf("Error: command timed out", "Error: incomplete command output")) {
            val t = ClientCleanupTracker()
            val game = "/system/bin/cmd game"
            val audio = "/system/bin/cmd appops"
            t.run("$game list-modes $pkg", "current mode: battery")
            t.run("$game set --fps 30 $pkg", error)
            t.run("$audio get $pkg PLAY_AUDIO", "PLAY_AUDIO: foreground")
            t.run("$audio set $pkg PLAY_AUDIO ignore", error)
            t.run("$audio set $pkg PLAY_AUDIO foreground", error)
            t.run("$game reset $pkg", error)
            assertEquals(
                listOf("$audio set $pkg PLAY_AUDIO foreground", "$game mode battery $pkg", "$game reset $pkg"),
                t.cleanupCommands()
            )
            t.run("$audio set $pkg PLAY_AUDIO foreground", "")
            t.run("$game reset $pkg", "")
            assertTrue(t.cleanupCommands().isEmpty())
        }
    }

    @Test
    fun deathRestoresOnlySuccessfulMutesWithKnownPriorMode() {
        val t = ClientCleanupTracker()
        val cmd = "/system/bin/cmd appops"
        for ((p, mode) in listOf(
            pkg to "foreground", "com.quiet" to "ignore", "com.failed" to "allow", "com.unknown" to "other"
        )) {
            t.run("$cmd get $p PLAY_AUDIO", "PLAY_AUDIO: $mode")
            t.run("$cmd set $p PLAY_AUDIO ignore", if (p == "com.failed") "Permission denied" else "")
        }
        t.run("$cmd set com.unread PLAY_AUDIO ignore", "")
        t.run("$cmd get $pkg PLAY_AUDIO", "PLAY_AUDIO: ignore")
        t.run("$cmd set $pkg PLAY_AUDIO foreground", "Error: failed")
        assertEquals(listOf("$cmd set $pkg PLAY_AUDIO foreground"), t.cleanupCommands())
        t.run("$cmd set $pkg PLAY_AUDIO foreground", "")
        assertTrue(t.cleanupCommands().isEmpty())
    }

    @Test
    fun repeatedCapAfterOemSwitchPreservesLatestMode() {
        val t = ClientCleanupTracker()
        val cmd = "/system/bin/cmd game"
        t.run("$cmd list-modes $pkg", "current mode: battery")
        t.run("$cmd set --fps 30 $pkg", "")
        t.run("$cmd list-modes $pkg", "current mode: standard")
        t.run("$cmd set --fps 15 $pkg", "")
        t.run("$cmd reset $pkg", "Failed: not available")
        assertEquals("$cmd mode standard $pkg", t.cleanupCommands().firstOrNull())
    }

    @Test
    fun heldWakeLocksAreReleasedAndReleasedOnesForgotten() {
        val t = ClientCleanupTracker()
        t.run(AwakeLocks.acquire(7), held)
        t.run(AwakeLocks.acquire(9), held.replace("7", "9"))
        t.run(AwakeLocks.release(9), "released")
        assertEquals(listOf(AwakeLocks.release(7)), t.cleanupCommands())
    }

    @Test
    fun unconfirmedAcquireNeedsCleanupUntilReleaseIsConfirmed() {
        val t = ClientCleanupTracker()
        t.run(AwakeLocks.acquire(7), "Error: command timed out")
        t.run(AwakeLocks.release(7), "Error: incomplete command output")
        assertEquals(listOf(AwakeLocks.release(7)), t.cleanupCommands())
        t.run(AwakeLocks.release(7), "released")
        assertTrue(t.cleanupCommands().isEmpty())
    }

    @Test
    fun failedAcquireIsNotTracked() {
        val t = ClientCleanupTracker()
        t.run(AwakeLocks.acquire(7), "Error: java.lang.SecurityException")
        t.run(AwakeLocks.acquire(8), null)
        assertTrue(t.cleanupCommands().isEmpty())
    }

    @Test
    fun fpsCapRestoresTheModeSeenBeforeIt() {
        val t = ClientCleanupTracker()
        t.run(
            "/system/bin/cmd game list-modes $pkg",
            "package: $pkg, current mode: performance, available game modes: [standard,performance]"
        )
        t.run("/system/bin/cmd game set --fps 30 $pkg", "")
        assertEquals(
            listOf("/system/bin/cmd game mode performance $pkg", "/system/bin/cmd game reset $pkg"),
            t.cleanupCommands()
        )
        // The app removed the cap itself: nothing left to undo.
        t.run("/system/bin/cmd game mode performance $pkg", "")
        t.run("/system/bin/cmd game reset $pkg", "")
        assertTrue(t.cleanupCommands().isEmpty())
    }

    @Test
    fun unknownModeDoesNotAuthoriseAGuessedRestore() {
        val t = ClientCleanupTracker()
        t.run("/system/bin/cmd game set --fps 30 $pkg", "")
        assertTrue(t.cleanupCommands().isEmpty())
    }

    @Test
    fun failedCapIsNotTracked() {
        val t = ClientCleanupTracker()
        t.run("/system/bin/cmd game set --fps 30 $pkg", "Package $pkg is not of game type")
        assertTrue(t.cleanupCommands().isEmpty())
    }

    @Test
    fun modeRestoreLeavesOnlyResetForWatchdog() {
        val t = ClientCleanupTracker()
        t.run("/system/bin/cmd game list-modes $pkg", "current mode: battery")
        t.run("/system/bin/cmd game set --fps 30 $pkg", "")
        t.run("/system/bin/cmd game mode battery $pkg", "")
        t.run("/system/bin/cmd game reset $pkg", "Error: failed")
        assertEquals(listOf("/system/bin/cmd game reset $pkg"), t.cleanupCommands())
    }

    @Test
    fun watchdogTriesAFailedResetAgainWithoutReplayingTheMode() {
        val t = ClientCleanupTracker()
        t.run("/system/bin/cmd game list-modes $pkg", "current mode: battery")
        t.run("/system/bin/cmd game set --fps 30 $pkg", "")
        t.run("/system/bin/cmd game mode battery $pkg", "")
        val commands = ArrayList<String>()
        val outcome = t.cleanup(2) { c ->
            if (" list-modes " in c) "current mode: battery" else {
                commands += c
                if (commands.size == 1) "Failed: busy" else ""
            }
        }
        assertEquals(List(2) { "/system/bin/cmd game reset $pkg" }, commands)
        assertEquals(CleanupOutcome(1, 0), outcome)
    }

    @Test
    fun aRefusedModeDoesNotAuthoriseBlindReset() {
        val t = ClientCleanupTracker()
        t.run("/system/bin/cmd game list-modes $pkg", "current mode: battery")
        t.run("/system/bin/cmd game set --fps 30 $pkg", "")
        val mode = "/system/bin/cmd game mode battery $pkg"
        val commands = ArrayList<String>()
        val outcome = t.cleanup(2) { c ->
            if (" list-modes " in c) "current mode: custom" else {
                commands += c
                if (c == mode) "Error: failed" else ""
            }
        }
        assertEquals(listOf(mode, mode), commands)
        assertEquals(CleanupOutcome(2, 1), outcome)
    }

    @Test
    fun eachKindOfCommandIsJudgedByItsOwnAnswer() {
        val t = ClientCleanupTracker()
        t.run(AwakeLocks.acquire(7), held)
        t.run("/system/bin/cmd appops get $pkg PLAY_AUDIO", "PLAY_AUDIO: allow")
        t.run("/system/bin/cmd appops set $pkg PLAY_AUDIO ignore", "")
        assertEquals(CleanupOutcome(2, 0), t.cleanup(1) {
            when {
                "wakelock" in it -> held
                " get " in it -> "PLAY_AUDIO: ignore"
                else -> ""
            }
        })
        assertEquals(CleanupOutcome(2, 2), t.cleanup(1) { if ("wakelock" in it) "" else "Unknown operation" })
    }

    @Test
    fun clearForgetsEverything() {
        val t = ClientCleanupTracker()
        t.run(AwakeLocks.acquire(7), held)
        t.run("/system/bin/cmd game set --fps 30 $pkg", "")
        t.clear()
        assertTrue(t.cleanupCommands().isEmpty())
    }
}

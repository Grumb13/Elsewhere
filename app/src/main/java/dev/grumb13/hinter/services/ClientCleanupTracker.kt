package dev.grumb13.hinter.services

import dev.grumb13.hinter.bubble.AwakeLocks
import dev.grumb13.hinter.bubble.HiddenAudioMuter
import dev.grumb13.hinter.bubble.HiddenFpsLimiter
import dev.grumb13.hinter.bubble.RestoreDecision

private const val AUDIO_OP_ARG = 4
private const val AUDIO_PACKAGE_ARG = 3
private const val AUDIO_MODE_ARG = 5
private const val WAKE_DISPLAY_ARG = 5
private const val WAKE_ACTION_ARG = 3

/**
 * Root-process bookkeeping for the client watchdog (review F2): what the app has
 * changed in the system through executeCommand and not yet undone. When the app's
 * process dies without stopping the bubble, [cleanupCommands] undoes it.
 *
 * Tracked from the commands themselves (CommandPolicy shapes), so the app sends
 * nothing extra:
 * - `cmd power set-wakelock acquire|release -d N …`: the bubble-display wake locks held.
 * - `cmd game list-modes <pkg>`: the game mode a later cap has to restore.
 * - `cmd game set --fps N <pkg>` / `cmd game reset <pkg>`: the 30 fps caps in force.
 *
 * Thread-safe: executeCommand runs on several binder threads.
 */
internal class ClientCleanupTracker {
    private val lock = Any()
    private val wakeLocks = LinkedHashSet<Int>()
    private val games = GameCleanup()
    private val lastAudio = HashMap<String, String>()
    private val muted = LinkedHashMap<String, String>()

    /** Records [argv] (already allowed by CommandPolicy) after it ran with [output]. */
    fun noteCommand(argv: List<String>, output: String?) {
        if (argv.getOrNull(0) != "/system/bin/cmd") return
        synchronized(lock) {
            when (argv.getOrNull(1)) {
                "appops" -> if (argv.getOrNull(AUDIO_OP_ARG) == "PLAY_AUDIO") noteAudio(argv, output)
                "power" -> if (argv.getOrNull(2) == "set-wakelock") noteWakeLock(argv, output)
                "game" -> games.note(argv, output)
            }
        }
    }

    // The methods below run under [lock].

    private fun noteAudio(argv: List<String>, output: String?) {
        val pkg = argv[AUDIO_PACKAGE_ARG]
        when (argv[2]) {
            "get" -> {
                lastAudio.remove(pkg)
                val mode = HiddenAudioMuter.currentMode(output) ?: return
                if (mode != "ignore") {
                    muted.remove(pkg)
                    lastAudio[pkg] = mode
                }
            }
            "set" -> {
                val before = lastAudio.remove(pkg)
                // A lost reply can hide a successful mute, never confirm an undo.
                if (
                    HiddenAudioMuter.isFailed(output) &&
                        !(argv[AUDIO_MODE_ARG] == "ignore" && commandUncertain(output))
                ) {
                    return
                }
                if (argv[AUDIO_MODE_ARG] != "ignore") muted.remove(pkg)
                else if (before != null) muted.putIfAbsent(pkg, HiddenAudioMuter.restoreModeFor(before))
            }
        }
    }

    private fun noteWakeLock(argv: List<String>, output: String?) {
        val id = argv.getOrNull(WAKE_DISPLAY_ARG)?.toIntOrNull() ?: return
        when (argv.getOrNull(WAKE_ACTION_ARG)) {
            "acquire" -> if (AwakeLocks.answered(output) || commandUncertain(output)) wakeLocks += id
            "release" -> if (AwakeLocks.releaseConfirmed(output)) wakeLocks -= id
        }
    }

    /** Undo only changes still owned by this client. */
    fun cleanupCommands(): List<String> = synchronized(lock) {
        wakeLocks.map { AwakeLocks.release(it) } +
            muted.map { (pkg, mode) -> "/system/bin/cmd appops set $pkg PLAY_AUDIO $mode" } +
            games.commands()
    }

    /** Snapshot work under lock, then verify ownership again before every retry. */
    fun cleanup(attempts: Int, run: (String) -> String?): CleanupOutcome {
        val (commands, phases) = synchronized(lock) { cleanupCommands() to games.snapshot() }
        var failed = 0
        for (command in commands) {
            val pkg = command.substringAfterLast(' ')
            val mode = command.startsWith("$GAME mode ")
            val reset = command == "$GAME reset $pkg"
            if (reset && pkg !in phases) continue
            val done = (1..attempts).any {
                val decision = if (reset) {
                    HiddenFpsLimiter.resetDecision(phases.getValue(pkg), run("$GAME list-modes $pkg"))
                } else checkOwner(command, run)
                when (decision) {
                    RestoreDecision.UNKNOWN -> false
                    RestoreDecision.EXTERNAL -> {
                        if (mode) phases.remove(pkg)
                        true
                    }
                    RestoreDecision.OWNED -> {
                        val ok = worked(command, run(command))
                        if (mode && ok) {
                            phases[pkg] = HiddenFpsLimiter.pending(CommandPolicy.tokenize(command)[GAME_MODE_ARG])
                        }
                        ok
                    }
                }
            }
            if (!done) {
                if (mode) phases.remove(pkg)
                failed++
            }
        }
        return CleanupOutcome(commands.size, failed)
    }

    private fun checkOwner(command: String, run: (String) -> String?): RestoreDecision = when {
        command.startsWith("$GAME mode ") ->
            HiddenFpsLimiter.restoreDecision(run("$GAME list-modes ${command.substringAfterLast(' ')}"))
        " appops set " in command -> {
            val pkg = CommandPolicy.tokenize(command)[AUDIO_PACKAGE_ARG]
            when (HiddenAudioMuter.currentMode(run("/system/bin/cmd appops get $pkg PLAY_AUDIO"))) {
                null -> RestoreDecision.UNKNOWN
                "ignore" -> RestoreDecision.OWNED
                else -> RestoreDecision.EXTERNAL
            }
        }
        else -> RestoreDecision.OWNED
    }

    private fun worked(cmd: String, out: String?): Boolean = when {
        " set-wakelock " in cmd -> AwakeLocks.releaseConfirmed(out)
        " appops " in cmd -> !HiddenAudioMuter.isFailed(out)
        else -> !HiddenFpsLimiter.isSetFailed(out)
    }

    /** Forgets everything (after a cleanup ran). */
    fun clear() = synchronized(lock) {
        wakeLocks.clear()
        games.clear()
        lastAudio.clear()
        muted.clear()
    }
}

internal data class CleanupOutcome(val commands: Int, val failed: Int)

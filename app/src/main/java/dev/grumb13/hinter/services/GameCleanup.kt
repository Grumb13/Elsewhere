package dev.grumb13.hinter.services

import dev.grumb13.hinter.bubble.HiddenFpsLimiter

internal const val GAME_MODE_ARG = 3
internal const val GAME = "/system/bin/cmd game"

/** Accessed only under ClientCleanupTracker's lock; each set consumes one observation, even on failure. */
internal class GameCleanup {
    private val lastMode = HashMap<String, String>()
    private val capped = LinkedHashMap<String, String>()

    fun note(argv: List<String>, output: String?) {
        val pkg = argv.last()
        when (argv.getOrNull(2)) {
            "list-modes" -> {
                lastMode.remove(pkg)
                HiddenFpsLimiter.currentMode(output)?.let { lastMode[pkg] = it }
            }
            "set" -> {
                val observed = lastMode.remove(pkg)
                if (HiddenFpsLimiter.isSetFailed(output) && !commandUncertain(output)) return
                val prev = capped[pkg]
                if (observed != null && observed != "custom" && HiddenFpsLimiter.restoreModeFor(observed) == observed) {
                    capped[pkg] = observed
                } else if (prev != null && HiddenFpsLimiter.isPending(prev)) {
                    // A reset marker is not evidence of the current mode. Do not replay an old choice.
                    capped.remove(pkg)
                }
            }
            "mode" -> if (!HiddenFpsLimiter.isSetFailed(output) && capped.containsKey(pkg)) {
                capped[pkg] = HiddenFpsLimiter.pending(argv[GAME_MODE_ARG])
            }
            "reset" -> if (!HiddenFpsLimiter.isSetFailed(output)) {
                capped.remove(pkg)
                lastMode.remove(pkg)
            }
        }
    }

    fun snapshot() = HashMap(capped)

    fun commands() = capped.flatMap { (pkg, prev) ->
        if (HiddenFpsLimiter.isPending(prev)) listOf("$GAME reset $pkg")
        else listOf("$GAME mode ${HiddenFpsLimiter.restoreModeFor(prev)} $pkg", "$GAME reset $pkg")
    }

    fun clear() {
        lastMode.clear()
        capped.clear()
    }
}

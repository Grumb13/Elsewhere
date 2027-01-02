package dev.grumb13.hinter.bubble

import java.util.concurrent.ConcurrentHashMap

/** Called under the owning policy's operation lock. Publish only committed state. */
internal class RestoreJournal(
    private val save: (Map<String, String>) -> Unit,
    private val log: (String) -> Unit
) {
    fun record(current: ConcurrentHashMap<String, String>, pkg: String, mode: String?): Boolean {
        val next = HashMap(current)
        if (mode == null) next.remove(pkg) else next[pkg] = mode
        try {
            save(next)
        } catch (failure: Exception) {
            log("could not persist restore state ($pkg): ${failure.javaClass.simpleName}")
            return false
        }
        if (mode == null) current.remove(pkg) else current[pkg] = mode
        return true
    }
}

package dev.grumb13.hinter.bubble

private const val HELD_GROUP = 3
private const val ANSWER_CHARS = 140

/**
 * Lab 8, anti-sleep: a screen wake lock tied to ONE bubble display keeps that
 * display's power group awake when the phone screen times out.
 *
 * Verified in source (android17-release):
 * - `cmd power set-wakelock acquire|release -d <display> <type>` creates the
 *   lock with that display id (PowerManagerShellCommand.java:198-275).
 * - The locks live in the ONE shell command object that PowerManagerService
 *   keeps (PowerManagerService.java:6324-6328), so a later `release` finds
 *   the lock an earlier `acquire` made. They also outlive this app: a crash
 *   leaves them held, so every start releases what `list` shows ([held]).
 * - A lock with a display id counts for that display's group only
 *   (PowerManagerService.java:6077-6080), and a group with a stay-awake lock
 *   does not time out (:3719-3725).
 *
 * Never on a display in the phone's own group (0): the phone screen would
 * never turn off. All bubble displays share one group, so one held lock
 * keeps every bubble display on; the lock FLAG decides who runs while locked.
 */
object AwakeLocks {
    const val TYPE = "SCREEN_BRIGHT_WAKE_LOCK"
    const val LIST = "/system/bin/cmd power set-wakelock list"

    /** Our own wake-lock record: the boot it belongs to and the bubble display ids we acquired. */
    data class Record(val bootId: String, val displays: Set<Int>)

    fun acquire(displayId: Int) = "/system/bin/cmd power set-wakelock acquire -d $displayId $TYPE"
    fun release(displayId: Int) = "/system/bin/cmd power set-wakelock release -d $displayId $TYPE"

    // "Display 34, wakelock type: SCREEN_BRIGHT_WAKE_LOCK: WakeLock{1a2b3c held=true, refCount=1}"
    // 1.7.0: any letter case and spacing (a maker's build may print it differently).
    private val LINE = Regex(
        """display\s+(-?\d+)\s*,\s*wakelock\s+type\s*:\s*([A-Za-z_]+)\s*:.*\bheld\s*=\s*(true|false)""",
        RegexOption.IGNORE_CASE
    )

    /** Stores [displays] together with the boot id so ids reused after a reboot are never mistaken for ours. */
    fun record(bootId: String, displays: Collection<Int>): String {
        if (bootId.isBlank()) return ""
        val ids = displays.filter { it > 0 }.distinct().sorted()
        return "$bootId|${ids.joinToString(",")}"
    }

    /** Reads a record written by [record], or null when it is missing or malformed. */
    fun parseRecord(raw: String?): Record? {
        if (raw.isNullOrBlank()) return null
        val sep = raw.indexOf('|')
        val boot = if (sep > 0) raw.substring(0, sep).trim() else ""
        val idsPart = if (sep > 0 && boot.isNotEmpty()) raw.substring(sep + 1).trim() else null
        val ids = if (idsPart != null) parseIds(idsPart) else null
        return if (ids == null) null else Record(boot, ids)
    }

    private fun parseIds(idsPart: String): HashSet<Int>? {
        val ids = HashSet<Int>()
        var valid = true
        if (idsPart.isNotEmpty()) {
            for (part in idsPart.split(',')) {
                val id = part.trim().toIntOrNull()
                if (id == null || id <= 0) {
                    valid = false
                    break
                }
                ids += id
            }
        }
        return if (valid) ids else null
    }

    /**
     * Displays safe to release as crash leftovers: recorded by our instance, same boot,
     * still listed held, and not a live display of this run.
     */
    fun leftovers(record: Record?, bootId: String?, listed: List<Int>, live: Set<Int>): List<Int> {
        if (record == null || bootId.isNullOrBlank() || record.bootId != bootId) return emptyList()
        return listed.filter { it > 0 && it in record.displays && it !in live }.distinct()
    }

    /** Whether [LIST] was answered at all; an error says nothing about which locks are held. */
    fun listed(out: String?): Boolean =
        out != null && listOf("error", "exception", "denial", "permission").none { out.contains(it, ignoreCase = true) }

    /** Bubble displays (id > 0) whose [TYPE] lock is held, from the output of [LIST]. */
    fun held(listOutput: String?): List<Int> = listOutput.orEmpty().lineSequence()
        .mapNotNull { LINE.find(it) }
        .filter {
            it.groupValues[2].equals(TYPE, ignoreCase = true) &&
                it.groupValues[HELD_GROUP].equals("true", ignoreCase = true)
        }
        .map { it.groupValues[1].toInt() }
        .filter { it > 0 }
        .distinct()
        .toList()

    /** Only a bubble's own group: never the phone's (0), never an unknown one. */
    fun safeGroup(groupId: Int?): Boolean = groupId != null && groupId > 0

    /**
     * 1.6.9: Android put a bubble display in the phone screen's own power group (0).
     * Samsung One UI and the emulator do this; a Pixel gives each bubble its own group.
     * Unknown (null) is not this: it says nothing about the phone.
     */
    fun sharesPhoneGroup(groupId: Int?): Boolean = groupId == 0

    /** Whether the answer of [acquire] / [release] reports success (it prints the lock). */
    fun answered(out: String?): Boolean {
        if (out.isNullOrBlank()) return false
        val o = out.lowercase()
        return "wakelock" in o && "error" !in o && "exception" !in o && "denial" !in o && "permission" !in o
    }

    fun releaseConfirmed(out: String?): Boolean = out?.trim().equals("released", true) || answered(out)

    /** Returns the ids whose release was not confirmed, for the next cleanup pass. */
    fun releaseLeftovers(listed: List<Int>, live: Set<Int>, shell: (String) -> String?): List<Int> =
        listed.filter { it !in live && !releaseConfirmed(shell(release(it))) }

    /** Displays to lock and displays to let go, from the wanted and the held ones. */
    fun plan(wanted: Set<Int>, held: Set<Int>): Pair<Set<Int>, Set<Int>> = (wanted - held) to (held - wanted)

    /** One short line of a command's answer for the log. */
    fun oneLine(out: String?): String = when {
        out == null -> "the command did not run"
        out.isBlank() -> "no answer"
        else -> out.trim().replace(Regex("\\s+"), " ").take(ANSWER_CHARS)
    }
}

package dev.grumb13.hinter.services

/**
 * The shell commands RootService.executeCommand runs. The root process runs as the
 * shell user, so executeCommand must not be a general exec for whatever holds its
 * binder: only the fixed command shapes the app itself sends pass, and every
 * argument is checked (package names, numbers, fixed words).
 *
 * Shapes (argv, split on whitespace as Runtime.exec(String) does):
 * - /system/bin/dumpsys display | power | window displays | activity activities
 * - /system/bin/dumpsys activity processes <pkg>
 * - /system/bin/dumpsys SurfaceFlinger --scheduler (1.7.0: is a frame-rate limit in place)
 * - /system/bin/pidof <pkg>
 * - /system/bin/ps -T -p <pid> -o TID,S,WCHAN,CMD
 * - /system/bin/cmd game list-modes|reset <pkg>
 * - /system/bin/cmd game set --fps <n> <pkg>
 * - /system/bin/cmd game mode standard|performance|battery <pkg>
 * - /system/bin/cmd power set-wakelock list
 * - /system/bin/cmd power set-wakelock acquire|release -d <display> SCREEN_BRIGHT_WAKE_LOCK
 * - /system/bin/cmd power wakeup --display-id <display>
 * - /system/bin/am force-stop <pkg>
 * - /system/bin/cmd appops get <pkg> PLAY_AUDIO (1.7.0: Mute hidden apps)
 * - /system/bin/cmd appops set <pkg> PLAY_AUDIO allow|ignore|deny|foreground
 *
 * Display ids must be bubble displays (> 0), never the phone's own screen.
 * A new command in the app needs its shape here, or it is refused (and logged).
 */
internal object CommandPolicy {
    private val PKG = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")
    private val WHITESPACE = Regex("\\s+")
    private val GAME_MODES = setOf("standard", "performance", "battery")
    private val AUDIO_MODES = setOf("allow", "ignore", "deny", "foreground")
    private const val AUDIO_OP = "PLAY_AUDIO"
    private const val WAKE_LOCK_TYPE = "SCREEN_BRIGHT_WAKE_LOCK"

    /** One line per allowed command: as many arguments as listed, each checked on its own. */
    private val SHAPES: List<List<(String) -> Boolean>> = listOf(
        shape("/system/bin/dumpsys", setOf("display", "power")),
        shape("/system/bin/dumpsys", "window", "displays"),
        shape("/system/bin/dumpsys", "activity", "activities"),
        shape("/system/bin/dumpsys", "SurfaceFlinger", "--scheduler"),
        shape("/system/bin/dumpsys", "activity", "processes", ::pkg),
        shape("/system/bin/pidof", ::pkg),
        shape("/system/bin/ps", "-T", "-p", ::positive, "-o", "TID,S,WCHAN,CMD"),
        shape("/system/bin/cmd", "game", setOf("list-modes", "reset"), ::pkg),
        shape("/system/bin/cmd", "game", "set", "--fps", ::positive, ::pkg),
        shape("/system/bin/cmd", "game", "mode", GAME_MODES, ::pkg),
        shape("/system/bin/cmd", "power", "set-wakelock", "list"),
        shape(
            "/system/bin/cmd", "power", "set-wakelock", setOf("acquire", "release"), "-d", ::positive, WAKE_LOCK_TYPE
        ),
        shape("/system/bin/cmd", "power", "wakeup", "--display-id", ::positive),
        shape("/system/bin/cmd", "appops", "get", ::pkg, AUDIO_OP),
        shape("/system/bin/cmd", "appops", "set", ::pkg, AUDIO_OP, AUDIO_MODES),
        shape("/system/bin/am", "force-stop", ::pkg)
    )

    /** Each part is a fixed word, a set of words or a check. */
    private fun shape(vararg parts: Any): List<(String) -> Boolean> = parts.map { part ->
        when (part) {
            is String -> { arg -> arg == part }
            is Set<*> -> { arg -> arg in part }
            else -> @Suppress("UNCHECKED_CAST") (part as (String) -> Boolean)
        }
    }

    /** Splits [cmd] the way Runtime.exec(String) does (on whitespace). */
    fun tokenize(cmd: String): List<String> = cmd.trim().split(WHITESPACE).filter { it.isNotEmpty() }

    /** Null when [cmd] may run; otherwise the reason (names only the program, never the arguments). */
    fun refusal(cmd: String): String? {
        val argv = tokenize(cmd)
        if (argv.isEmpty()) return "empty command"
        return if (allowed(argv)) null else "command not allowed: ${argv[0]}"
    }

    internal fun allowed(a: List<String>): Boolean = SHAPES.any { shape ->
        shape.size == a.size && shape.indices.all { shape[it](a[it]) }
    }

    private fun pkg(s: String) = PKG.matches(s)

    private fun positive(s: String) = (s.toIntOrNull() ?: 0) > 0
}

package dev.grumb13.hinter.lib

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.core.content.edit
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val KB_PER_MB = 1024
private const val REASON_LOW_MEMORY = 3
private const val REASON_CRASH = 4
private const val REASON_CRASH_NATIVE = 5
private const val REASON_ANR = 6
private const val REASON_INITIALIZATION_FAILURE = 7
private const val REASON_PERMISSION_CHANGE = 8
private const val REASON_EXCESSIVE_RESOURCE_USAGE = 9
private const val REASON_USER_REQUESTED = 10
private const val REASON_USER_STOPPED = 11
private const val REASON_DEPENDENCY_DIED = 12
private const val REASON_OTHER = 13
private const val REASON_FREEZER = 14
private const val REASON_PACKAGE_STATE_CHANGE = 15
private const val REASON_PACKAGE_UPDATED = 16
private const val IMPORTANCE_FOREGROUND = 100
private const val IMPORTANCE_FOREGROUND_SERVICE = 125
private const val IMPORTANCE_VISIBLE = 200
private const val IMPORTANCE_PERCEPTIBLE = 230
private const val IMPORTANCE_SERVICE = 300
private const val IMPORTANCE_TOP_SLEEPING = 325
private const val IMPORTANCE_CANT_SAVE_STATE = 350
private const val IMPORTANCE_CACHED = 400
private const val IMPORTANCE_GONE = 1000

/**
 * Lab 8c: why the app stopped. The lab8b log shows a restart (15:08:22
 * "Attempting to start RootService" with no "bubble shut down" before it)
 * that nothing in the log explains.
 *
 * - [install]: an uncaught exception is written to the log, to disk at once,
 *   before Android's own handler ends the process.
 * - [logLastExits]: at start, Android's record of the app's last stops
 *   (ApplicationExitInfo, Android 11+): crash, killed for memory, killed by
 *   the system, force stop, update... Each stop is logged once.
 */
object CrashLog {
    private const val TAG = "Crash"
    private const val PREFS = "crashlog"
    private const val KEY_SEEN = "lastExitLogged"

    @Volatile
    private var installed = false

    fun install(ctx: Context) {
        if (installed) return
        installed = true
        val app = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            try {
                Logging(app).saveNow(Logging.Level.ERROR, TAG, ExitText.crash(thread.name, e))
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, e)
        }
    }

    fun logLastExits(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val log = Logging(ctx.applicationContext)
        try {
            logExits(ctx, log)
        } catch (expected: Exception) {
            log.i(
                "why the app stopped last time: unavailable (${expected.javaClass.simpleName}: ${expected.message})",
                TAG
            )
        }
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.R)
    private fun logExits(ctx: Context, log: Logging) {
        val am = ctx.getSystemService(ActivityManager::class.java) ?: return
        val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val seen = prefs.getLong(KEY_SEEN, 0L)
        val exits = am.getHistoricalProcessExitReasons(ctx.packageName, 0, MAX_EXITS)
            .filter { it.timestamp > seen }
            .sortedBy { it.timestamp }
        if (exits.isEmpty()) return
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT)
        exits.forEach { x ->
            log.i(
                ExitText.exit(
                    fmt.format(Date(x.timestamp)),
                    ExitText.ExitDetails(x.reason, x.status, x.importance, x.description, x.pss / KB_PER_MB)
                ),
                TAG
            )
        }
        prefs.edit { putLong(KEY_SEEN, exits.last().timestamp) }
    }

    private const val MAX_EXITS = 5
}

/** Lab 8c: the log text of [CrashLog] (pure, unit-tested). */
object ExitText {
    private const val MAX_TRACE_LINES = 40

    fun crash(thread: String, e: Throwable): String {
        val trace = e.stackTraceToString().lineSequence().take(MAX_TRACE_LINES).joinToString("\n")
        return "the app crashed (thread $thread): $trace"
    }

    /** Exit facts of one app stop, without the time. [pssMb] 0 = unknown. */
    data class ExitDetails(
        val reason: Int, val status: Int, val importance: Int, val description: String?, val pssMb: Long
    )

    /** One line per stop. */
    fun exit(time: String, details: ExitDetails): String =
        buildString {
            append("the app stopped at $time: ${reasonName(details.reason)}")
            if (details.reason == REASON_SIGNALED) append(" (signal ${details.status})")
            if (details.reason == REASON_EXIT_SELF) append(" (status ${details.status})")
            details.description?.takeIf { it.isNotBlank() }?.let { append(" - ").append(it.trim()) }
            append("; it was ${importanceName(details.importance)}")
            if (details.pssMb > 0) append(", ${details.pssMb} MB")
        }

    // ApplicationExitInfo.REASON_* (API 30+, written out so this runs on the JVM).
    private const val REASON_EXIT_SELF = 1
    private const val REASON_SIGNALED = 2

    private val REASONS = mapOf(
        0 to "unknown reason",
        REASON_EXIT_SELF to "it exited by itself",
        REASON_SIGNALED to "killed by a signal",
        REASON_LOW_MEMORY to "killed for low memory",
        REASON_CRASH to "CRASH (Java)",
        REASON_CRASH_NATIVE to "CRASH (native)",
        REASON_ANR to "ANR (not responding)",
        REASON_INITIALIZATION_FAILURE to "failed to start",
        REASON_PERMISSION_CHANGE to "a permission changed",
        REASON_EXCESSIVE_RESOURCE_USAGE to "killed for using too much (CPU/battery)",
        REASON_USER_REQUESTED to "stopped by the user (force stop or swiped away)",
        REASON_USER_STOPPED to "stopped by the user (restricted)",
        REASON_DEPENDENCY_DIED to "a process it depends on died",
        REASON_OTHER to "killed by the system",
        REASON_FREEZER to "frozen",
        REASON_PACKAGE_STATE_CHANGE to "the app's state changed (disabled)",
        REASON_PACKAGE_UPDATED to "the app was updated",
    )

    fun reasonName(reason: Int): String = REASONS[reason] ?: "reason $reason"

    // ActivityManager.RunningAppProcessInfo.IMPORTANCE_*.
    fun importanceName(importance: Int): String = when (importance) {
        IMPORTANCE_FOREGROUND -> "in front"
        IMPORTANCE_FOREGROUND_SERVICE -> "a foreground service"
        IMPORTANCE_VISIBLE -> "visible"
        IMPORTANCE_PERCEPTIBLE -> "perceptible"
        IMPORTANCE_SERVICE -> "a service"
        IMPORTANCE_TOP_SLEEPING -> "in front, screen off"
        IMPORTANCE_CANT_SAVE_STATE -> "a heavy app"
        IMPORTANCE_CACHED -> "cached"
        IMPORTANCE_GONE -> "gone"
        else -> "importance $importance"
    }
}

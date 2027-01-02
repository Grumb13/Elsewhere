package dev.grumb13.hinter.lib

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

private const val HOURS_PER_DAY = 24L
private const val MINUTES_PER_HOUR = 60L
private const val SECONDS_PER_MINUTE = 60L
private const val MS_PER_SECOND = 1000L

class Logging(val ctx: Context) {
    private val appCtx = ctx.applicationContext
    private val store: LogFileStore = storeFor(File(appCtx.filesDir, LOG_DIR_NAME))

    init {
        if (legacyPrefsCleaned.compareAndSet(false, true)) {
            writer.execute {
                try {
                    appCtx.deleteSharedPreferences(LEGACY_PREFS_NAME)
                } catch (_: Throwable) {
                }
            }
        }
    }

    /**
     * Lab 8c: writes the line to disk before it returns. For a crash: async
     * writes may be lost when the dying process exits.
     */
    fun saveNow(level: Level, tag: String?, message: String) = saveLog(level, tag, message, sync = true)

    fun saveLog(level: Level, tag: String?, message: String, sync: Boolean = false) {
        val now = System.currentTimeMillis()
        if (sync) {
            store.append(level, tag, message, now, fsync = true)
        } else {
            writer.execute {
                store.append(level, tag, message, now, fsync = false)
            }
        }
    }

    fun d(debug: String, tag: String?) {
        saveLog(Level.DEBUG, tag, debug)
    }

    fun i(info: String, tag: String?) {
        saveLog(Level.INFO, tag, info)
    }

    fun e(error: String, tag: String?) {
        saveLog(Level.ERROR, tag, error)
        Log.e(tag ?: "Hinter", error)
    }

    fun e(error: Throwable, tag: String?) {
        saveLog(Level.ERROR, tag, "${error.message}\n${error.cause}\n${error.stackTraceToString()}")
        Log.e(tag ?: "Hinter", error.message ?: error.javaClass.simpleName, error)
    }

    /** Called on the activity IO queue, never from the writer itself. */
    fun clearLogsOlderThan(days: Int): Boolean = try {
        writer.submit<Boolean> {
            if (days == 0) {
                val cleared = store.clearAll()
                appCtx.deleteSharedPreferences(LEGACY_PREFS_NAME) && cleared
            } else {
                store.clearOlderThan(cutoffFor(System.currentTimeMillis(), days))
            }
        }.get()
    } catch (interrupted: InterruptedException) {
        Thread.currentThread().interrupt()
        false
    } catch (_: Exception) {
        false
    }

    fun getLogsOf(days: Int, descendingOrder: Boolean): Map<String, String> {
        flushPendingWrites()
        val cutoff = cutoffFor(System.currentTimeMillis(), days)
        return store.readSince(cutoff, descendingOrder)
    }

    private fun flushPendingWrites() {
        try {
            writer.submit {}.get(2, TimeUnit.SECONDS)
        } catch (_: Exception) {
        }
    }

    enum class Level(val key: String) {
        INFO("i"),
        ERROR("e"),
        DEBUG("d"),
        NOTIFICATION("n");

        companion object {
            fun fromKey(key: String?): Level? {
                return Level.entries.find { it.key == key }
            }
        }
    }

    companion object {
        private const val LOG_DIR_NAME = "logs"
        private const val LEGACY_PREFS_NAME = "logs"

        /**
         * The cutoff for "older than [days] days". Long arithmetic on purpose: the
         * 32-bit form `days * 24 * 60 * 60 * 1000` wrapped to a negative number at 25
         * days, and every log then counted as older than the cutoff.
         */
        fun cutoffFor(nowMillis: Long, days: Int): Long =
            nowMillis - days * HOURS_PER_DAY * MINUTES_PER_HOUR * SECONDS_PER_MINUTE * MS_PER_SECOND

        internal val logDateFormat: ThreadLocal<SimpleDateFormat> = ThreadLocal.withInitial {
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT)
        }

        private val writer = Executors.newSingleThreadExecutor { r ->
            Thread(r, "hinter-log-writer").apply { isDaemon = true }
        }

        private val stores = ConcurrentHashMap<String, LogFileStore>()
        private val legacyPrefsCleaned = AtomicBoolean(false)

        private fun storeFor(dir: File): LogFileStore {
            val key = try {
                dir.canonicalPath
            } catch (_: Exception) {
                dir.absolutePath
            }
            return stores.computeIfAbsent(key) { LogFileStore(dir) }
        }
    }
}
